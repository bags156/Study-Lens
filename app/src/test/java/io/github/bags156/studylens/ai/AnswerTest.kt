package io.github.bags156.studylens.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerTest {
    private val clean = """
        QUESTION: Ann, age 66, files single with MAGI of ${'$'}60,000. What is her 2025 senior deduction?
        A) ${'$'}0
        B) ${'$'}2,000
        C) ${'$'}6,000
        D) ${'$'}12,000
        WORK: MAGI is under ${'$'}75,000 so there is no phase-out. One qualifying person gets ${'$'}6,000.
        ANSWER: C
        ANSWER_TEXT: ${'$'}6,000
        CONFIDENCE: High
        WHY: The OBBBA adds a ${'$'}6,000 deduction for each person 65 or older.
        It phases out above ${'$'}75,000 of MAGI for single filers.
        NOT_A: She qualifies by age.
        NOT_B: ${'$'}2,000 is the additional standard deduction, a different item.
        NOT_D: ${'$'}12,000 needs two qualifying spouses on a joint return.
        RULE: IRC section 151(d)(5)
        TAKEAWAY: Senior deduction: ${'$'}6,000 per person, phase-out from ${'$'}75k / ${'$'}150k MAGI.
    """.trimIndent()

    @Test
    fun readsTheWholeFormat() {
        val a = Answer.parse(clean)
        assertTrue(a.readable)
        assertEquals(4, a.choices.size)
        assertEquals("C", a.answer)
        assertEquals("$6,000", a.answerText)
        assertEquals("high", a.confidence)
        assertTrue(a.why.contains("phases out"))
        assertEquals(listOf("A", "B", "D"), a.wrong.map { it.label })
        assertEquals("IRC section 151(d)(5)", a.rule)
        assertTrue(a.takeaway.startsWith("Senior deduction"))
    }

    @Test
    fun forgivesMarkdownAndBullets() {
        val md = """
            **QUESTION:** Which form reports qualified tips?
            - (A) Form W-2
            - (B) Form 1099-K
            **ANSWER:** (A)
            **CONFIDENCE:** medium
            **WHY:** Employers report tips on the W-2.
        """.trimIndent()
        val a = Answer.parse(md)
        assertEquals(2, a.choices.size)
        assertEquals("A", a.answer)
        assertEquals("medium", a.confidence)
        assertEquals("Form W-2", a.headline)
    }

    @Test
    fun answerWithoutChoices() {
        val a = Answer.parse("QUESTION: Compute the 2025 standard deduction for HoH.\nANSWER: \$23,625\nCONFIDENCE: low")
        assertEquals("", a.answer)
        assertEquals("\$23,625", a.answerText)
        assertTrue(a.isLow)
    }

    @Test
    fun noneMeansUnreadable() {
        val a = Answer.parse("NONE: Move closer, the text is blurry.")
        assertFalse(a.readable)
        assertEquals("Move closer, the text is blurry.", a.none)
    }

    @Test
    fun letterMustBeAChoice() {
        val a = Answer.parse("QUESTION: Q?\nA) one\nB) two\nANSWER: E\nANSWER_TEXT: something else")
        assertEquals("", a.answer)
        assertEquals("something else", a.answerText)
    }

    @Test
    fun sameQuestionToleratesSmallReadingDifferences() {
        val x = "Ann, age 66, files single with MAGI of 60,000. What is her 2025 senior deduction?"
        val y = "Ann age 66 files single with MAGI of 60,000. What is her 2025 senior deduction"
        assertTrue(Answer.sameQuestion(x, y))
        assertFalse(Answer.sameQuestion(x, "Which form reports qualified tips paid to an employee?"))
    }
}
