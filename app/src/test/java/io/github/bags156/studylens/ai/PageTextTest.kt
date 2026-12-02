package io.github.bags156.studylens.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageTextTest {
    // Roughly the Becker screen from the first real test: stem, facts, two visible choices, keyboard below.
    private val lines = listOf(
        OcrLine("The Rites are married, file a joint income tax return, and qualify to itemize their deductions.", 40, 100, 900, 120),
        OcrLine("Real estate taxes on personal residence = \$2,000", 60, 150, 500, 170),
        OcrLine("Ad valorem tax on personal automobile = \$500", 60, 180, 480, 200),
        OcrLine("Current year state and city income taxes withheld from paycheck = \$1,000", 60, 210, 700, 230),
        OcrLine("What total amount of the expense should the Rites claim as an itemized deduction?", 40, 260, 880, 280),
        OcrLine("\$2,500", 120, 320, 220, 342),
        OcrLine("A", 40, 322, 55, 340),
        OcrLine("\$3,000", 120, 380, 220, 402),
        OcrLine("B", 40, 382, 55, 400),
        OcrLine("Q W E R T Y U I O P", 40, 600, 700, 630),
    )

    @Test
    fun rowsKeepLettersBesideTheirAmounts() {
        val text = PageText.layout(lines)
        assertTrue(text, text.contains("A   \$2,500"))
        assertTrue(text, text.contains("B   \$3,000"))
        assertTrue(text.indexOf("Real estate") < text.indexOf("What total amount"))
    }

    @Test
    fun keyboardRowsAreDropped() {
        assertFalse(PageText.layout(lines).contains("Q W E R"))
        assertTrue(PageText.keyboardRow("Q  W  E  R  T"))
        assertFalse(PageText.keyboardRow("A   \$2,500"))
    }

    @Test
    fun inventedChoicesAreCaught() {
        val page = PageText.layout(lines)
        val a = Answer.parse(
            """
            QUESTION: What total amount of the expense should the Rites claim?
            A) ${'$'}1,00
            B) ${'$'}2,50
            C) ${'$'}5,00
            D) ${'$'}1,00000
            ANSWER: C
            """.trimIndent(),
        )
        assertEquals(listOf("A", "B", "C", "D"), PageText.missingChoices(a, page))
    }

    @Test
    fun realChoicesPass() {
        val page = PageText.layout(lines)
        val a = Answer.parse("QUESTION: Q?\nA) \$2,500\nB) \$3,000.00\nANSWER: B")
        assertEquals(emptyList<String>(), PageText.missingChoices(a, page))
    }

    @Test
    fun wordChoicesNeedMostWordsOnThePage() {
        val page = "Which form?\nA) Form W-2 Wage and Tax Statement\nB) Schedule C Profit or Loss"
        assertTrue(PageText.onPage("Form W-2, Wage and Tax Statement", page))
        assertFalse(PageText.onPage("Form 1099-K Payment Card Transactions", page))
    }

    @Test
    fun scoreIgnoresStrayCharacters() {
        assertEquals(0, PageText.score(listOf(OcrLine("Q", 0, 0, 1, 1), OcrLine("W", 0, 0, 1, 1))))
        assertTrue(PageText.score(lines) > 160)
    }
}
