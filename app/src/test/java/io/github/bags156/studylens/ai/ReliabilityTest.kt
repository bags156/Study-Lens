package io.github.bags156.studylens.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The checks that stop "every choice is correct" from reaching the card. */
class ReliabilityTest {
    private val good = """
        WORK: 2,000 + 500 + 1,000 = 3,500, under the cap; A too low; B leaves out the car tax; C correct; D too low
        ANSWER: C
        ANSWER_TEXT: ${'$'}3,500
        CONFIDENCE: high
        WHY: Real estate, ad valorem personal property and state income taxes are all deductible taxes.
        RULE: IRC section 164
        QUESTION: What total amount should the Rites claim as an itemized deduction?
    """.trimIndent()

    @Test
    fun severalLettersAreAmbiguous() {
        assertTrue(Answer.parse("ANSWER: A, B, C and D").ambiguous)
        assertTrue(Answer.parse("ANSWER: All of them are correct").ambiguous)
        assertTrue(Answer.parse("ANSWER: Both A and C").ambiguous)
    }

    @Test
    fun oneLetterIsNot() {
        assertFalse(Answer.parse(good).ambiguous)
        assertFalse(Answer.parse("ANSWER: D (all of the above)").ambiguous)
        assertFalse(Answer.parse("ANSWER: \$3,500").ambiguous)
    }

    @Test
    fun patternAcceptsAWellFormedReply() {
        val p = Regex(Prompts.quickPattern(listOf("A", "B", "C", "D")))
        assertTrue(p.matches(good))
        assertTrue(p.matches(good + "\n"))
        assertTrue(p.matches("NONE: Move closer, the text is too small."))
    }

    @Test
    fun patternRejectsSeveralOrMadeUpLetters() {
        val p = Regex(Prompts.quickPattern(listOf("A", "B", "C", "D")))
        assertFalse(p.matches(good.replace("ANSWER: C", "ANSWER: A, B, C and D")))
        assertFalse(p.matches(good.replace("ANSWER: C", "ANSWER: E")))
        assertFalse(p.matches(good.replace("ANSWER: C", "ANSWER: All of them")))
        // Only the letters actually on the page are allowed.
        assertFalse(Regex(Prompts.quickPattern(listOf("A", "B"))).matches(good))
    }
}
