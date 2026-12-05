package io.github.bags156.studylens.ai

import android.content.Context

/** The instructions both models get. The on-device and Gemini answers use the same format and parser. */
object Prompts {
    private var sheet: Map<String, String>? = null

    /** The 2025 tax sheet (assets/tax2025.txt), split at its "## NAME" headings. */
    fun sections(context: Context): Map<String, String> = sheet ?: splitSheet(
        context.assets.open("tax2025.txt").bufferedReader().use { it.readText() },
    ).also { sheet = it }

    fun splitSheet(text: String): Map<String, String> {
        val out = linkedMapOf<String, String>()
        var name: String? = null
        val buf = StringBuilder()
        for (line in text.lines()) {
            if (line.startsWith("## ")) {
                name?.let { out[it] = buf.toString().trim() }
                name = line.removePrefix("## ").trim()
                buf.clear()
            } else {
                buf.appendLine(line)
            }
        }
        name?.let { out[it] = buf.toString().trim() }
        return out
    }

    fun reference(context: Context, exam: Exam): String =
        exam.sheet.mapNotNull { sections(context)[it] }.joinToString("\n\n")

    fun system(context: Context, exam: Exam, format: String = FORMAT): String {
        val ref = reference(context, exam)
        val cpaNote = if (exam.isCpa && exam.sheet.isNotEmpty()) {
            "\nThe CPA exam can lag new tax law. If the question's own figures or year point to older law, answer under that law and say so in WHY."
        } else {
            ""
        }
        return buildString {
            appendLine("You are an expert tutor for the ${exam.full}.")
            appendLine("The student points a phone camera at a practice question in their study materials (Becker, Gleim, Surgent, IRS sample questions and similar).")
            appendLine("Read the question nearest the center of the image, work it out carefully, and teach why the answer is right.")
            if (ref.isNotEmpty()) {
                appendLine()
                appendLine(ref)
                append(cpaNote)
                appendLine()
            }
            appendLine()
            appendLine(format)
        }
    }

    /**
     * The fast first answer: one line of working, then the answer, then a short why. About a fifth of
     * the full format's length, so it arrives in seconds. The full breakdown is asked for only on demand.
     */
    const val QUICK = """Reply in exactly this format, plain text, no markdown, each tag at the start of a line, and keep it short:
WORK: one line: the rule, any calculation, then a few words on each choice (for example: A too low, leaves out X; B correct; C ...)
ANSWER: the letter of the one correct choice (or the answer itself if there are no choices)
ANSWER_TEXT: the correct answer in words or as a figure
CONFIDENCE: high, medium or low
WHY: 2 or 3 short sentences on why it is correct
RULE: the governing authority, for example IRC section 164
QUESTION: the sentence of the question that asks what to find
Exactly one choice is correct. Read the question for NOT, EXCEPT, LEAST or MOST, and if several choices look right, pick the single best one.
If there is no practice question in the text, reply with one line only: NONE: what to change (closer, steadier, more light).
Say CONFIDENCE: low if the text is unclear, a choice seems cut off, or you are unsure."""

    /**
     * The quick format as a regular expression, used to constrain Gemma's output when the page's choices
     * are known: ANSWER can only be one of their letters, so it can't name several or make one up.
     */
    fun quickPattern(labels: List<String>): String {
        val line = "[^\\n]"
        val letters = labels.joinToString("|")
        return "NONE: $line{1,200}\\n?|" +
            "WORK: $line{1,500}\\n" +
            "ANSWER: ($letters)\\n" +
            "ANSWER_TEXT: $line{1,160}\\n" +
            "CONFIDENCE: (high|medium|low)\\n" +
            "WHY: $line{1,600}\\n" +
            "RULE: $line{1,120}\\n" +
            "QUESTION: $line{1,300}\\n?"
    }

    /**
     * Solving without the choices: for questions whose choices are all amounts, Gemma works the figure out
     * from the facts alone and the app matches it to a choice. The wrong choices are usually the results of
     * common mistakes, so not seeing them keeps the model from being pulled toward one.
     */
    const val BLIND = """Reply in exactly this format, plain text, no markdown, each tag at the start of a line:
WORK: one line: the rule and the full calculation
RESULT: the final answer as a single figure, for example 3,500 or 15%
CONFIDENCE: high, medium or low
WHY: 2 or 3 short sentences on why
RULE: the governing authority, for example IRC section 164
QUESTION: the sentence of the question that asks what to find
The answer choices were removed on purpose: work the answer out from the facts alone.
If the question can't be answered with a figure, write RESULT: none.
If there is no practice question in the text, reply with one line only: NONE: what to change."""

    fun blindPattern(): String {
        val line = "[^\\n]"
        return "NONE: $line{1,200}\\n?|" +
            "WORK: $line{1,800}\\n" +
            "RESULT: $line{1,60}\\n" +
            "CONFIDENCE: (high|medium|low)\\n" +
            "WHY: $line{1,600}\\n" +
            "RULE: $line{1,120}\\n" +
            "QUESTION: $line{1,300}\\n?"
    }

    /** The question without its choice rows. */
    fun blind(stem: String): String = buildString {
        appendLine("Text read from a photo of the page, with the answer choices taken out. It may include screen clutter such as menus, timers, taskbar or keyboard text: ignore that.")
        appendLine("\"\"\"")
        appendLine(PageText.forPrompt(stem))
        appendLine("\"\"\"")
        appendLine("Work out the answer from the facts alone.")
    }

    /** Sent once more when an unconstrained reply named several choices. */
    const val ONE_ANSWER = "\nYour last reply named more than one choice. Exactly one choice is correct: decide, and reply again in the format with a single letter after ANSWER."

    /** Extra lines when the choices couldn't be picked out of the page text: the model lists them. */
    const val QUICK_CHOICES = """After QUESTION, list the answer choices you can see, one per line as A) text. Only list choices that appear in the text. Never invent one."""

    /** The on-demand breakdown for a question already answered. */
    const val EXPLAIN = """Reply in exactly this format, plain text, no markdown, each tag at the start of a line:
WORK: step-by-step reasoning and any calculation
NOT_B: why choice B is wrong (one NOT_ line for each wrong choice, using its letter)
TAKEAWAY: one sentence to remember on exam day"""

    /** The page text with the choices spelled out when they were found, for the quick answer. */
    fun quick(page: String, choices: List<Choice>): String = buildString {
        appendLine("Text read from a photo of the page. It may include screen clutter such as menus, timers, taskbar or keyboard text: ignore that. Rows keep the page's layout.")
        appendLine("\"\"\"")
        appendLine(PageText.forPrompt(page))
        appendLine("\"\"\"")
        if (choices.isNotEmpty()) {
            appendLine("The answer choices on the page are:")
            choices.forEach { appendLine("${it.label}) ${it.text}") }
            appendLine("Answer with one of these letters.")
        } else {
            appendLine(QUICK_CHOICES)
        }
    }

    fun explain(a: Answer, page: String): String = buildString {
        if (page.isNotBlank()) {
            appendLine("Page text:")
            appendLine("\"\"\"")
            appendLine(PageText.forPrompt(page, 2500))
            appendLine("\"\"\"")
        }
        if (a.question.isNotBlank()) appendLine("QUESTION: ${a.question}")
        a.choices.forEach { appendLine("${it.label}) ${it.text}") }
        appendLine("The correct answer is ${a.answer.ifEmpty { a.answerText }}${if (a.answer.isNotEmpty() && a.answerText.isNotBlank()) " (" + a.answerText + ")" else ""}.")
        appendLine("Explain the working, and why each other choice is wrong.")
    }

    const val FORMAT = """Reply in exactly this format, plain text, no markdown, each tag at the start of a line:
QUESTION: the full question, including every fact and amount it gives, transcribed exactly
A) first answer choice, transcribed exactly
B) second answer choice
(one line per choice, only the choices you can actually see; leave them out if it isn't multiple choice)
WORK: short step-by-step reasoning and any calculation
ANSWER: the letter of the correct choice (or the answer itself if there are no choices)
ANSWER_TEXT: the correct answer in words or as a figure
CONFIDENCE: high, medium or low
WHY: 2 to 4 plain sentences on why it is correct
NOT_B: why choice B is wrong (one NOT_ line for each wrong choice, using its letter)
RULE: the governing authority, for example IRC section 121, ASC 842, AU-C 240 or Circular 230 section 10.29
TAKEAWAY: one sentence to remember on exam day
If no question is readable, reply with one line only: NONE: what to change (closer, steadier, more light).
Never invent answer choices. If some choices are cut off, list only the visible ones and say CONFIDENCE: low.
Say CONFIDENCE: low if the text is unclear or you are unsure."""

    const val USER = "Answer the practice question in this photo. Only use answer choices you can see in it."

    /** The page as read by on-device OCR, for a text-only answer (faster and more exact than reading the photo). */
    fun fromPage(text: String): String = buildString {
        appendLine("Here is the text read from a photo of the page. It may include screen clutter such as menus, timers, taskbar or keyboard text: ignore that. Rows keep the page's layout.")
        appendLine("\"\"\"")
        appendLine(text.take(6000))
        appendLine("\"\"\"")
        appendLine("Answer the practice question in it. Use only the answer choices that appear above. If the choices have no letters, label them A, B, C, D in the order shown.")
    }

    /** For Gemini: the photo plus the text read from it. */
    fun photoAndPage(text: String): String =
        if (text.isBlank()) USER else "$USER\nText read from the photo (may contain OCR mistakes and screen clutter):\n\"\"\"\n${text.take(6000)}\n\"\"\""

    /** For a double-check of a saved question when the photo is gone. */
    fun textOnly(a: Answer): String = buildString {
        appendLine("Answer this practice question.")
        appendLine("QUESTION: ${a.question}")
        a.choices.forEach { appendLine("${it.label}) ${it.text}") }
    }
}
