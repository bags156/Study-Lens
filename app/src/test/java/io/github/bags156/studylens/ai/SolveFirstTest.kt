package io.github.bags156.studylens.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Working numeric questions out with the choices hidden, then matching the figure to a choice. */
class SolveFirstTest {
    private val page = listOf(
        "Question: 1   Question Time Elapsed 00:00:41",
        "The Rites are married, file a joint income tax return, and qualify to itemize.",
        "Real estate taxes on personal residence = \$2,000",
        "Ad valorem tax on personal automobile = \$500",
        "Current year state and city income taxes withheld from paycheck = \$1,000",
        "What total amount should the Rites claim as an itemized deduction?",
        "A   \$2,500",
        "B   \$3,000",
        "C   \$3,500",
        "D   \$1,000",
        "< Back   Next >",
    ).joinToString("\n")

    @Test
    fun stemKeepsTheFactsAndDropsTheChoices() {
        val (choices, stem) = PageText.split(page)
        assertEquals(4, choices.size)
        assertTrue(stem.contains("Ad valorem tax on personal automobile = \$500"))
        assertTrue(stem.contains("What total amount"))
        assertFalse(stem.contains("\$3,500"))
        assertFalse(stem.contains("A   \$2,500"))
    }

    @Test
    fun amountsReadTheWayExamsWriteThem() {
        assertEquals(3500.0, PageText.amount("\$3,500")!!, 0.0)
        assertEquals(3500.0, PageText.amount("3500")!!, 0.0)
        assertEquals(15.0, PageText.amount("15%")!!, 0.0)
        assertEquals(-1200.0, PageText.amount("(\$1,200)")!!, 0.0)
        assertEquals(2500.5, PageText.amount("\$2,500.50")!!, 0.0)
        assertNull(PageText.amount("\$500 and \$300"))
        assertNull(PageText.amount("Form W-2 and 1099"))
    }

    @Test
    fun onlyBareAmountsCountAsNumericChoices() {
        assertTrue(PageText.numeric(PageText.choices(page)))
        assertFalse(PageText.numeric(listOf(Choice("A", "\$1,200 gain"), Choice("B", "\$1,200 loss"))))
        assertFalse(PageText.numeric(listOf(Choice("A", "Form W-2"), Choice("B", "Schedule C"))))
        assertFalse(PageText.numeric(listOf(Choice("A", "\$3,500"))))
    }

    @Test
    fun resultMatchesOneChoiceAllowingForRounding() {
        val choices = PageText.choices(page)
        assertEquals(listOf("C"), PageText.match("\$3,500", choices))
        assertEquals(listOf("C"), PageText.match("3500", choices))
        assertEquals(listOf("C"), PageText.match("\$3,500.40", choices))
        assertEquals(emptyList<String>(), PageText.match("\$4,000", choices))
        assertEquals(emptyList<String>(), PageText.match("none", choices))
    }

    @Test
    fun blindReplyParsesAndFitsThePattern() {
        val reply = """
            WORK: 2,000 real estate + 500 ad valorem + 1,000 state income tax = 3,500; under the 40,000 SALT cap
            RESULT: ${'$'}3,500
            CONFIDENCE: high
            WHY: All three are deductible state and local taxes, and the total is under the cap.
            RULE: IRC section 164
            QUESTION: What total amount should the Rites claim as an itemized deduction?
        """.trimIndent()
        assertTrue(Regex(Prompts.blindPattern()).matches(reply))
        val a = Answer.parse(reply)
        assertEquals("\$3,500", a.result)
        assertEquals("", a.answer)
        assertTrue(a.why.startsWith("All three"))
        assertEquals("", Answer.parse("RESULT: none").result)
    }
}
