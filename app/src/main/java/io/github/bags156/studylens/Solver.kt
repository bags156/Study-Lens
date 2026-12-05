package io.github.bags156.studylens

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.bags156.studylens.ai.Answer
import io.github.bags156.studylens.ai.Choice
import io.github.bags156.studylens.ai.Exam
import io.github.bags156.studylens.ai.Gemini
import io.github.bags156.studylens.ai.GemmaEngine
import io.github.bags156.studylens.ai.PageReader
import io.github.bags156.studylens.ai.PageText
import io.github.bags156.studylens.ai.Prompts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/** Gemini's second opinion on one question. */
sealed class Check {
    data object None : Check()
    data object Running : Check()
    data class Done(val answer: Answer, val model: String) : Check()
    data class Failed(val message: String) : Check()
}

/** One answered question, as shown on the card and kept in History. */
data class Solved(
    val id: Long,
    val time: Long,
    val exam: Exam,
    val local: Answer,
    val check: Check = Check.None,
    /** Your pick in "Let me answer first" mode. */
    val picked: String? = null,
    /** True when the photo is still on the phone (only for the latest question). */
    val hasPhoto: Boolean = false,
    /** Choices that aren't on the page: the model may have made them up. */
    val missing: List<String> = emptyList(),
    /** The page as read by OCR (empty when the photo was read directly). */
    val page: String = "",
    /** Still being written. */
    val partial: Boolean = false,
    /** The on-demand breakdown is being written. */
    val explaining: Boolean = false,
    val explainError: String = "",
    /** Gemma's raw breakdown, kept so History can show it again. */
    val explainRaw: String = "",
    /** How long each step took, for the line at the bottom of the card. */
    val timing: String = "",
    /** Who answered: "gemma" or "gemini". */
    val by: String = "gemma",
    /** The model still named more than one choice after being asked for exactly one. */
    val unsettled: Boolean = false,
    /** The figure worked out with the choices hidden, if the question was solved that way. */
    val blind: String = "",
    /** Whether that figure equalled one of the choices (null: not solved that way). */
    val matched: Boolean? = null,
) {
    val doubtful: Boolean get() = local.isLow || missing.isNotEmpty() || matched == false || (local.answer.isEmpty() && local.answerText.isBlank())
}

/** Runs the frames the camera hands over, one at a time, and keeps the current card. */
object Solver {
    sealed class Status {
        data object Idle : Status()
        data class Reading(val sinceMs: Long, val firstLoad: Boolean, val phase: String) : Status()
        data class Note(val message: String) : Status()
    }

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    var status by mutableStateOf<Status>(Status.Idle)
        private set
    var current by mutableStateOf<Solved?>(null)
        private set
    var warming by mutableStateOf(false)
        private set
    private var working by mutableStateOf(false)

    val busy: Boolean get() = working

    /** Something can answer: Gemma is installed, or Gemini is chosen and has a key. */
    val canAnswer: Boolean get() = ModelSetup.ready || Prefs.useGemini

    /** The last page text that went to Gemma, so the same page isn't answered twice. */
    private var lastPage = ""

    private fun photo(context: Context) = File(context.filesDir, "current.jpg")

    private fun now() = System.currentTimeMillis()

    private fun secs(ms: Long) = String.format(Locale.US, "%.1f s", ms / 1000.0)

    /** Loads Gemma in the background as soon as it's installed, so the first answer doesn't wait for it. */
    fun warm(ctx: Context) {
        if (GemmaEngine.loaded || warming || !ModelSetup.ready || Prefs.useGemini) return
        val context = ctx.applicationContext
        warming = true
        scope.launch {
            try {
                GemmaEngine.warm(context)
                KeepWarm.shown(context)
            } catch (t: Throwable) {
                status = Status.Note("Gemma couldn't start: ${t.message ?: t.javaClass.simpleName}")
            } finally {
                warming = false
            }
        }
    }

    /**
     * A frame from the camera. The page is read first (fast, on-device OCR); if it's the page already
     * answered, nothing else happens. [forced] is a Solve now tap: answer even if it's the same page.
     */
    fun solve(ctx: Context, frame: File, forced: Boolean) {
        val context = ctx.applicationContext
        if (working || !canAnswer) {
            Gate.busy = false
            frame.delete()
            return
        }
        working = true
        val exam = Prefs.exam
        val start = SystemClock.elapsedRealtime()
        if (forced) status = Status.Reading(start, false, "Reading the page")
        scope.launch {
            try {
                val page = PageReader.read(frame)
                val readMs = SystemClock.elapsedRealtime() - start
                val useText = page.text.count { it.isLetterOrDigit() } >= 60
                if (!forced && useText && (PageText.samePage(page.text, current?.page) || PageText.samePage(page.text, lastPage))) {
                    return@launch
                }
                lastPage = if (useText) page.text else ""
                status = Status.Reading(start, !GemmaEngine.loaded, "Working it out")

                val (choices, stem) = if (useText) PageText.split(page.text) else (emptyList<Choice>() to "")
                // All-amount choices: work it out with them hidden, then match the figure here, in code.
                val blindFirst = useText && PageText.numeric(choices)

                val before = current
                val id = now()
                val gemini = Prefs.useGemini
                val by = if (gemini) "gemini" else "gemma"
                val image = if (useText) null else page.image
                val loadsBefore = GemmaEngine.loads
                var done = false
                var shown = false
                var firstMs = 0L
                var lastPost = 0L

                suspend fun generate(system: String, prompt: String, pattern: String?, maxTokens: Int, toCard: (String) -> Answer?): String =
                    if (gemini) {
                        Gemini.ask(Prefs.geminiKey, Prefs.geminiModel, system, image, prompt)
                    } else {
                        GemmaEngine.ask(context, system, image, prompt, maxTokens, pattern) { soFar ->
                            val t = SystemClock.elapsedRealtime()
                            if (firstMs == 0L) firstMs = t - start
                            if (t - lastPost < 150) return@ask
                            lastPost = t
                            scope.launch {
                                if (done) return@launch
                                val a = toCard(soFar) ?: return@launch
                                shown = true
                                current = Solved(id, id, exam, a, page = page.text, partial = true, by = by)
                            }
                        }
                    }

                // Choosing with the choices visible (conceptual questions, or when solving alone didn't match).
                val quickSystem = if (useText) Prompts.system(context, exam, Prompts.QUICK) else Prompts.system(context, exam)
                val quickUser = if (useText) Prompts.quick(page.text, choices) else Prompts.USER
                // Constrain Gemma's reply when the page's choices are known: ANSWER must be exactly one of them.
                val quickPattern = if (useText && choices.size >= 2) Prompts.quickPattern(choices.map { it.label }) else null
                val quickCard: (String) -> Answer? = { t ->
                    withChoices(Answer.parse(t), choices).takeIf { it.none.isEmpty() && (it.answer.isNotEmpty() || it.answerText.isNotBlank()) }
                }
                suspend fun choose(extra: String = ""): Answer =
                    withChoices(Answer.parse(generate(quickSystem, quickUser + extra, quickPattern, if (useText) 450 else 900, quickCard)), choices)

                var matched: Boolean? = null
                var blindResult = ""
                var a: Answer
                if (blindFirst) {
                    val reply = generate(Prompts.system(context, exam, Prompts.BLIND), Prompts.blind(stem), Prompts.blindPattern(), 500) { t ->
                        // Only once the RESULT line is complete, and only if it matches exactly one choice.
                        if (!Regex("RESULT:[^\n]*\n").containsMatchIn(t)) null else matchedCard(Answer.parse(t), choices)
                    }
                    val b = Answer.parse(reply)
                    blindResult = b.result
                    val card = if (b.none.isEmpty()) matchedCard(b, choices) else null
                    if (card != null) {
                        matched = true
                        a = card
                    } else {
                        if (b.none.isEmpty() && b.result.isNotBlank()) matched = false
                        status = Status.Reading(start, false, "Checking against the choices")
                        a = choose()
                        if (matched == false) a = a.copy(confidence = "low")
                    }
                } else {
                    a = choose()
                }

                // "A, B and C" or "all of them" isn't an answer: ask once more for exactly one.
                val needsOne = matched != true && (a.ambiguous || (choices.isNotEmpty() && a.answer.isEmpty() && a.none.isEmpty()))
                if (needsOne) {
                    status = Status.Reading(start, false, "Settling on one answer")
                    a = choose(Prompts.ONE_ANSWER)
                }
                val unsettled = matched != true && (a.ambiguous || (choices.isNotEmpty() && a.answer.isEmpty() && a.none.isEmpty()))
                if (GemmaEngine.loads > loadsBefore) KeepWarm.shown(context)
                done = true
                val totalMs = SystemClock.elapsedRealtime() - start
                val missing = when {
                    choices.isEmpty() -> if (useText) PageText.missingChoices(a, page.text) else emptyList()
                    a.answer.isNotEmpty() && choices.none { it.label == a.answer } -> listOf(a.answer)
                    else -> emptyList()
                }
                val timing = listOfNotNull(
                    "Read ${secs(readMs)}",
                    if (GemmaEngine.loads > loadsBefore) "loading Gemma ${secs(GemmaEngine.lastLoadMs)}" else null,
                    if (firstMs > 0) "first words ${secs(firstMs)}" else null,
                    "done ${secs(totalMs)}",
                    when (matched) {
                        true -> "solved without the choices"
                        false -> "solved alone, no match, then chose"
                        null -> null
                    },
                    if (needsOne) "asked twice" else null,
                    if (gemini) "Gemini ${Prefs.geminiModel}" else "Gemma 4 ${GemmaEngine.model.name} on ${GemmaEngine.backend}",
                    if (!gemini && (quickPattern != null || blindFirst)) (if (GemmaEngine.constrainedWorks) "output lock on" else "output lock unavailable") else null,
                ).joinToString(" · ")

                if (a.none.isNotEmpty() || (a.answer.isEmpty() && a.answerText.isBlank() && !(forced && a.raw.isNotBlank()))) {
                    if (shown) current = before
                    status = Status.Note(a.none.ifBlank { "Couldn't find a question there. Move closer and hold steady." })
                } else {
                    show(
                        context,
                        page.image,
                        Solved(
                            id, id, exam, a, hasPhoto = true, missing = missing, page = if (useText) page.text else "", timing = timing,
                            by = by, unsettled = unsettled, blind = blindResult, matched = matched,
                        ),
                    )
                }
            } catch (t: Throwable) {
                status = Status.Note("${if (Prefs.useGemini) "Gemini" else "Gemma"} couldn't answer: ${t.message ?: t.javaClass.simpleName}")
            } finally {
                frame.delete()
                Gate.busy = false
                working = false
                if (status is Status.Reading) status = Status.Idle
            }
        }
    }

    /** A result worked out without the choices, as an answer card, if it equals exactly one choice. */
    private fun matchedCard(b: Answer, choices: List<Choice>): Answer? {
        val hits = PageText.match(b.result, choices)
        if (hits.size != 1) return null
        val c = choices.first { it.label == hits[0] }
        return b.copy(choices = choices, answer = c.label, answerText = c.text)
    }

    /** The choices as printed on the page win over the model's own reading of them. */
    private fun withChoices(a: Answer, choices: List<Choice>): Answer = if (choices.isEmpty()) a else a.copy(choices = choices)

    private fun show(context: Context, frame: File, s: Solved) {
        runCatching { frame.copyTo(photo(context), overwrite = true) }
        current = s
        status = Status.Idle
        History.add(context, s.copy(hasPhoto = false))
        if (s.by == "gemma" && Prefs.autoCheck && Prefs.geminiKey.isNotBlank() && (s.doubtful || s.unsettled)) doubleCheck(context)
    }

    /** Writes the full breakdown (working, why each other choice is wrong) for the card on screen. */
    fun explain(ctx: Context) {
        val context = ctx.applicationContext
        val s = current ?: return
        if (s.explaining || s.partial) return
        update(s.id) { it.copy(explaining = true, explainError = "") }
        scope.launch {
            var lastPost = 0L
            var done = false
            try {
                val system = Prompts.system(context, s.exam, Prompts.EXPLAIN)
                val prompt = Prompts.explain(s.local, s.page)
                val reply = if (s.by == "gemini" && Prefs.geminiKey.isNotBlank()) {
                    Gemini.ask(Prefs.geminiKey, Prefs.geminiModel, system, null, prompt)
                } else {
                    GemmaEngine.ask(context, system, null, prompt, 700) { soFar ->
                        val t = SystemClock.elapsedRealtime()
                        if (t - lastPost < 200) return@ask
                        lastPost = t
                        scope.launch {
                            if (!done) update(s.id) { it.copy(local = s.local.withExplanation(Answer.parse(soFar))) }
                        }
                    }
                }
                done = true
                val e = Answer.parse(reply)
                update(s.id) { it.copy(local = s.local.withExplanation(e), explaining = false, explainRaw = reply) }
                History.update(context, s.id) { it.copy(local = it.local.withExplanation(e), explainRaw = reply) }
            } catch (t: Throwable) {
                done = true
                update(s.id) { it.copy(explaining = false, explainError = "Couldn't explain: ${t.message ?: t.javaClass.simpleName}") }
            }
        }
    }

    private fun update(id: Long, change: (Solved) -> Solved) {
        current?.let { if (it.id == id) current = change(it) }
    }

    /** Shows a question from History (the camera pauses so it isn't replaced right away). */
    fun open(s: Solved) {
        Gate.live = false
        current = s.copy(hasPhoto = false)
        status = Status.Idle
    }

    fun pick(context: Context, label: String) {
        val s = current ?: return
        if (s.picked != null) return
        current = s.copy(picked = label)
        History.update(context, s.id) { it.copy(picked = label) }
    }

    /** Notes ("couldn't find a question") fade after a few seconds. */
    fun dismissNote() {
        if (status is Status.Note) status = Status.Idle
    }

    fun clear() {
        current = null
        status = Status.Idle
    }

    fun doubleCheck(ctx: Context) {
        val context = ctx.applicationContext
        val s = current ?: return
        if (s.check is Check.Running || s.partial) return
        set(context, s.id, Check.Running)
        val model = Prefs.geminiModel.ifBlank { Gemini.DEFAULT_MODEL }
        scope.launch {
            val result = try {
                val image = if (s.hasPhoto) photo(context).takeIf { it.exists() } else null
                val user = when {
                    image != null -> Prompts.photoAndPage(s.page)
                    s.page.isNotBlank() -> Prompts.fromPage(s.page)
                    else -> Prompts.textOnly(s.local)
                }
                val reply = Gemini.ask(Prefs.geminiKey, model, Prompts.system(context, s.exam), image, user)
                Check.Done(Answer.parse(reply), model)
            } catch (t: Throwable) {
                Check.Failed(t.message ?: "Gemini couldn't be reached. Check your connection.")
            }
            set(context, s.id, result)
        }
    }

    private fun set(context: Context, id: Long, check: Check) {
        update(id) { it.copy(check = check) }
        if (check !is Check.Running) History.update(context, id) { it.copy(check = check) }
    }
}
