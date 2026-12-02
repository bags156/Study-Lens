package io.github.bags156.studylens

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.bags156.studylens.ai.Answer
import io.github.bags156.studylens.ai.Exam
import io.github.bags156.studylens.ai.Gemini
import io.github.bags156.studylens.ai.GemmaEngine
import io.github.bags156.studylens.ai.Prompts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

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
)

/** Runs the questions the camera hands over, one at a time, and keeps the current card. */
object Solver {
    sealed class Status {
        data object Idle : Status()
        data class Reading(val sinceMs: Long, val firstLoad: Boolean) : Status()
        data class Note(val message: String) : Status()
    }

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    var status by mutableStateOf<Status>(Status.Idle)
        private set
    var current by mutableStateOf<Solved?>(null)
        private set

    val busy: Boolean get() = status is Status.Reading

    private fun photo(context: Context) = File(context.filesDir, "current.jpg")

    /** A frame from the camera. [forced] is a Solve now tap: answer even if it's the same question. */
    fun solve(context: Context, frame: File, forced: Boolean) {
        if (busy || !ModelSetup.ready) {
            Gate.busy = false
            frame.delete()
            return
        }
        val exam = Prefs.exam
        status = Status.Reading(SystemClock.elapsedRealtime(), firstLoad = !GemmaEngine.loaded)
        scope.launch {
            try {
                val reply = GemmaEngine.ask(context, Prompts.system(context, exam), frame, Prompts.USER)
                val a = Answer.parse(reply)
                val shown = current
                when {
                    // A Solve now tap whose reply didn't follow the format: show the reply as it is.
                    forced && a.none.isEmpty() && a.question.isBlank() && a.raw.isNotBlank() -> {
                        show(context, frame, Solved(now(), now(), exam, a, hasPhoto = true))
                    }
                    !a.readable -> {
                        status = Status.Note(a.none.ifBlank { "Couldn't find a question there. Move closer and hold steady." })
                    }
                    !forced && shown != null && Answer.sameQuestion(shown.local.question, a.question) -> {
                        status = Status.Idle
                    }
                    else -> {
                        show(context, frame, Solved(now(), now(), exam, a, hasPhoto = true))
                    }
                }
                Unit
            } catch (t: Throwable) {
                status = Status.Note("Gemma couldn't answer: ${t.message ?: t.javaClass.simpleName}")
            } finally {
                frame.delete()
                Gate.busy = false
            }
        }
    }

    private fun now() = System.currentTimeMillis()

    private fun show(context: Context, frame: File, s: Solved) {
        runCatching { frame.copyTo(photo(context), overwrite = true) }
        current = s
        status = Status.Idle
        History.add(context, s.copy(hasPhoto = false))
        if (Prefs.autoCheck && Prefs.geminiKey.isNotBlank() && (s.local.isLow || s.local.answer.isEmpty() && s.local.answerText.isEmpty())) {
            doubleCheck(context)
        }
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

    fun clear() {
        current = null
        status = Status.Idle
    }

    fun doubleCheck(context: Context) {
        val s = current ?: return
        if (s.check is Check.Running) return
        set(context, s.id, Check.Running)
        val model = Prefs.geminiModel.ifBlank { Gemini.DEFAULT_MODEL }
        scope.launch {
            val result = try {
                val image = if (s.hasPhoto) photo(context) else null
                val user = if (image != null && image.exists()) Prompts.USER else Prompts.textOnly(s.local)
                val reply = Gemini.ask(Prefs.geminiKey, model, Prompts.system(context, s.exam), image, user)
                Check.Done(Answer.parse(reply), model)
            } catch (t: Throwable) {
                Check.Failed(t.message ?: "Gemini couldn't be reached. Check your connection.")
            }
            set(context, s.id, result)
        }
    }

    private fun set(context: Context, id: Long, check: Check) {
        current?.let { if (it.id == id) current = it.copy(check = check) }
        if (check !is Check.Running) History.update(context, id) { it.copy(check = check) }
    }
}
