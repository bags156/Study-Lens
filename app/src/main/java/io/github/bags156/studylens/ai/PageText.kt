package io.github.bags156.studylens.ai

import kotlin.math.abs
import kotlin.math.max

/** One line of text found on the page, with its box in upright image coordinates. */
data class OcrLine(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val cy: Float get() = (top + bottom) / 2f
    val h: Int get() = max(1, bottom - top)
}

/** Turns OCR lines back into the page's layout, and checks the model's answer against what's really on it. */
object PageText {
    /**
     * Groups lines that sit side by side into one row (so "A" and "$2,500" in separate boxes come out as
     * "A   $2,500"), keeps rows top to bottom, and drops keyboard rows ("Q W E R T Y") that a laptop photo picks up.
     */
    fun layout(lines: List<OcrLine>): String {
        val rows = mutableListOf<MutableList<OcrLine>>()
        for (l in lines.filter { it.text.isNotBlank() }.sortedBy { it.cy }) {
            val row = rows.lastOrNull()
            if (row != null) {
                val cy = row.map { it.cy }.average()
                val h = max(row.map { it.h }.average(), l.h.toDouble())
                if (abs(l.cy - cy) < 0.6 * h) {
                    row += l
                    continue
                }
            }
            rows += mutableListOf(l)
        }
        return rows
            .map { r -> r.sortedBy { it.left }.joinToString("   ") { it.text.trim() } }
            .filterNot { keyboardRow(it) }
            .joinToString("\n")
    }

    fun keyboardRow(s: String): Boolean {
        val t = s.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return t.size >= 4 && t.all { it.length <= 2 }
    }

    /** How much real text a reading found: letters and digits in lines of 3+ characters. */
    fun score(lines: List<OcrLine>): Int = lines.filter { it.text.trim().length >= 3 }.sumOf { l -> l.text.count { it.isLetterOrDigit() } }

    /** Amounts as written ("2,500", "3,000"), with trailing zero cents dropped. */
    fun numbers(s: String): List<String> =
        Regex("""\d[\d,]*(\.\d+)?""").findAll(s)
            .map { it.value.trimEnd(',').replace(Regex("""\.0+$"""), "") }
            .toList()

    /** "2,500" and "2500" are well formed; "2,50" and "1,00000" are misreadings. */
    private val wellFormed = Regex("""^\d{1,3}(,\d{3})+(\.\d+)?$|^\d+(\.\d+)?$""")

    private fun words(s: String): Set<String> = s.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length > 2 && !it.all(Char::isDigit) }.toSet()

    /** True when a choice's amounts all appear on the page, and most of its words do. */
    fun onPage(choice: String, page: String): Boolean {
        val nums = numbers(choice)
        val w = words(choice)
        if (nums.isEmpty() && w.isEmpty()) return true
        val pageNums = numbers(page).toSet()
        val pagePlain = pageNums.map { it.replace(",", "") }.toSet()
        val pageWords = words(page)
        val numsOk = nums.all { t -> t in pageNums || (wellFormed.matches(t) && t.replace(",", "") in pagePlain) }
        val wordsOk = w.isEmpty() || w.count { it in pageWords } >= w.size * 0.7
        return numsOk && wordsOk
    }

    /** Letters of the choices the model listed that can't be found in the page text. */
    fun missingChoices(a: Answer, page: String): List<String> =
        if (page.isBlank()) emptyList() else a.choices.filterNot { onPage(it.text, page) }.map { it.label }
}
