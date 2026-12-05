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

    private val choiceRow = Regex("""^\(?([A-Fa-f])(?:\)\s*|\.\s+|:\s+|\s{2,})(\S.*)$""")

    /**
     * The answer choices as printed on the page: rows that start with A, B, C… in order ("A   $2,500",
     * "(B) Form W-2", "c. Schedule C"). A row between two choices that isn't itself a choice is taken as
     * the previous choice wrapping onto a second line. Empty when fewer than two are found.
     */
    fun choices(page: String): List<Choice> = split(page).first

    /** The page with its choice rows taken out: the question alone, for solving without seeing the choices. */
    fun stem(page: String): String = split(page).second

    /** Choices, and the page text without the rows they came from. */
    fun split(page: String): Pair<List<Choice>, String> {
        val rows = page.lines().map { it.trim() }.filter { it.isNotEmpty() }
        var best = emptyList<Choice>()
        var bestRows = emptySet<Int>()
        var run = mutableListOf<Pair<String, StringBuilder>>()
        var runRows = mutableSetOf<Int>()
        var pending = mutableListOf<Int>()
        fun close() {
            if (run.size >= 2 && run.size > best.size) {
                best = run.map { Choice(it.first, it.second.toString().trim()) }
                bestRows = runRows.toSet()
            }
            run = mutableListOf()
            runRows = mutableSetOf()
            pending = mutableListOf()
        }
        rows.forEachIndexed { i, row ->
            val m = choiceRow.find(row)
            val letter = m?.groupValues?.get(1)?.uppercase()
            val expected = ('A' + run.size).toString()
            when {
                letter != null && letter == expected -> {
                    // Rows between the previous choice and this one were that choice wrapping.
                    run.lastOrNull()?.second?.let { sb -> pending.forEach { j -> sb.append(' ').append(rows[j]) } }
                    runRows += pending
                    pending = mutableListOf()
                    run += letter to StringBuilder(m!!.groupValues[2].trim())
                    runRows += i
                }
                letter == "A" -> {
                    close()
                    run += "A" to StringBuilder(m!!.groupValues[2].trim())
                    runRows += i
                }
                run.isNotEmpty() && pending.size < 2 -> pending += i
                else -> close()
            }
        }
        close()
        val stem = rows.filterIndexed { i, _ -> i !in bestRows }.joinToString("\n")
        return best to stem
    }

    /** One amount in a piece of text: "$3,500" → 3500.0, "(1,200)" → -1200.0, "15%" → 15.0. Null if none or several. */
    fun amount(s: String): Double? {
        val found = Regex("""(\(?)-?\$?\s?(\d[\d,]*(?:\.\d+)?)\)?""").findAll(s).toList()
        val nums = found.filter { it.groupValues[2].replace(",", "").isNotEmpty() }
        if (nums.size != 1) return null
        val m = nums[0]
        val v = m.groupValues[2].replace(",", "").toDoubleOrNull() ?: return null
        val negative = m.value.trimStart().startsWith("-") || m.groupValues[1] == "(" && m.value.endsWith(")")
        return if (negative) -v else v
    }

    /**
     * Whether every choice is a single bare amount ("$3,500", "15%"; not "$1,200 loss" or "$500 and $300"):
     * then the question can be worked out without the choices and the result matched to them.
     */
    fun numeric(choices: List<Choice>): Boolean =
        choices.size >= 2 && choices.all { c -> amount(c.text) != null && c.text.none(Char::isLetter) }

    /** Letters of the choices equal to [result], allowing for rounding to the dollar (or 0.1%). */
    fun match(result: String, choices: List<Choice>): List<String> {
        val r = amount(result) ?: return emptyList()
        return choices.filter { c ->
            val v = amount(c.text) ?: return@filter false
            kotlin.math.abs(v - r) <= maxOf(0.51, kotlin.math.abs(v) * 0.0005)
        }.map { it.label }
    }

    private fun pageWords(s: String): Set<String> =
        s.lowercase().split(Regex("[^a-z0-9$%]+")).filter { it.length > 2 && !it.any(Char::isDigit) }.toSet()

    /**
     * Whether two readings are the same page. Compares words only (a running timer or a slightly different
     * OCR read changes numbers, not the question's wording).
     */
    fun samePage(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        val x = pageWords(a)
        val y = pageWords(b)
        if (x.size < 5 || y.size < 5) return false
        return x.intersect(y).size.toDouble() / x.union(y).size >= 0.8
    }

    /** Page text trimmed for the prompt: no single-character rows, at most [max] characters. */
    fun forPrompt(page: String, max: Int = 3500): String =
        page.lines().filter { row -> row.count { it.isLetterOrDigit() } >= 2 }.joinToString("\n").let {
            if (it.length <= max) it else it.take(max)
        }

    /** Letters of the choices the model listed that can't be found in the page text. */
    fun missingChoices(a: Answer, page: String): List<String> =
        if (page.isBlank()) emptyList() else a.choices.filterNot { onPage(it.text, page) }.map { it.label }
}
