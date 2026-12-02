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

    fun system(context: Context, exam: Exam): String {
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
            appendLine(FORMAT)
        }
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
