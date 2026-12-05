package io.github.bags156.studylens.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The fast path: choices taken from the page, a short answer, and the breakdown added on demand. */
class QuickTest {
    @Test
    fun choicesComeStraightFromThePage() {
        val page = listOf(
            "Question: 1   Section: 1   Question Time Elapsed 00:00:41",
            "The Rites are married, file a joint income tax return, and qualify to itemize.",
            "A taxpayer note that starts with the letter A is not a choice.",
            "What total amount of the expense should the Rites claim as an itemized deduction?",
            "A   \$2,500",
            "B   \$3,000",
            "C   \$3,500",
            "D   \$1,000",
            "< Back   Next >",
        ).joinToString("\n")
        val cs = PageText.choices(page)
        assertEquals(listOf("A", "B", "C", "D"), cs.map { it.label })
        assertEquals("\$3,500", cs[2].text)
        assertEquals("\$1,000", cs[3].text)
    }

    @Test
    fun wrappedChoicesAndOtherStyles() {
        val cs = PageText.choices("Which form?\n(a) Form W-2\nissued by the employer\n(b) Schedule C\nc. Form 1099-K")
        assertEquals(listOf("A", "B", "C"), cs.map { it.label })
        assertEquals("Form W-2 issued by the employer", cs[0].text)
        assertEquals("Form 1099-K", cs[2].text)
    }

    @Test
    fun noChoicesWhenThereIsOnlyOne() {
        assertTrue(PageText.choices("A   \$2,500\nsomething else").isEmpty())
    }

    @Test
    fun samePageIgnoresTimersButNotANewQuestion() {
        val q1 = "Question Time Elapsed 00:00:41\nThe Rites are married and itemize. Real estate taxes 2,000. What total amount should they deduct?\nA \$2,500\nB \$3,000"
        val q1later = q1.replace("00:00:41", "00:01:07")
        val q2 = "Question Time Elapsed 00:00:03\nJohn sold his home after living in it for two years. How much gain can he exclude under section 121?\nA \$250,000\nB \$500,000"
        assertTrue(PageText.samePage(q1, q1later))
        assertFalse(PageText.samePage(q1, q2))
        assertFalse(PageText.samePage(q1, ""))
    }

    @Test
    fun quickFormatParses() {
        val a = Answer.parse(
            """
            WORK: 2,000 + 500 + 1,000 = 3,500, under the SALT cap
            ANSWER: C
            ANSWER_TEXT: ${'$'}3,500
            CONFIDENCE: high
            WHY: Real estate, ad valorem personal property and state income taxes are all deductible taxes.
            RULE: IRC section 164
            QUESTION: What total amount should the Rites claim as an itemized deduction?
            """.trimIndent(),
        )
        assertEquals("C", a.answer)
        assertEquals("\$3,500", a.answerText)
        assertTrue(a.question.startsWith("What total amount"))
        assertTrue(a.work.contains("3,500"))
        assertFalse(a.explained)
    }

    @Test
    fun quickFormatWithChoicesAfterTheQuestion() {
        val a = Answer.parse("ANSWER: B\nCONFIDENCE: medium\nQUESTION: Which form?\nA) Form W-2\nB) Schedule C\nWHY: Self-employment.")
        assertEquals(listOf("A", "B"), a.choices.map { it.label })
        assertEquals("B", a.answer)
        assertEquals("Self-employment.", a.why)
    }

    @Test
    fun breakdownMergesIntoTheQuickAnswer() {
        val quick = Answer.parse("ANSWER: C\nANSWER_TEXT: \$3,500\nWORK: one line\nQUESTION: How much?")
            .copy(choices = listOf(Choice("A", "\$2,500"), Choice("B", "\$3,000"), Choice("C", "\$3,500")))
        val e = Answer.parse("WORK: Step 1. Add the three taxes.\nNOT_A: Leaves out the income tax.\nNOT_B: Leaves out the car tax.\nNOT_C: should be dropped\nTAKEAWAY: All three are deductible taxes.")
        val full = quick.withExplanation(e)
        assertTrue(full.explained)
        assertEquals(listOf("A", "B"), full.wrong.map { it.label })
        assertEquals("Step 1. Add the three taxes.", full.work)
        assertEquals("C", full.answer)
    }
}
