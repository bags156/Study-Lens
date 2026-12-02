package io.github.bags156.studylens.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PromptsTest {
    private val sheet = File("src/main/assets/tax2025.txt").readText()

    @Test
    fun sheetHasEveryPartTheExamsAskFor() {
        val parts = Prompts.splitSheet(sheet)
        val wanted = Exam.entries.flatMap { it.sheet }.toSet()
        assertEquals(wanted, wanted.intersect(parts.keys))
        parts.values.forEach { assertTrue(it.isNotBlank()) }
    }

    @Test
    fun keyObbbaFiguresArePresent() {
        val p = Prompts.splitSheet(sheet)
        assertTrue(p.getValue("GENERAL").contains("\$31,500"))
        assertTrue(p.getValue("PART1").contains("\$40,000"))
        assertTrue(p.getValue("PART1").contains("\$2,200"))
        assertTrue(p.getValue("PART2").contains("\$2,500,000"))
    }

    @Test
    fun sheetStaysSmallEnoughForThePhone() {
        // Roughly 4 characters a token: keep each exam's slice well under ~2,500 tokens so prefill stays quick.
        val p = Prompts.splitSheet(sheet)
        Exam.entries.forEach { e ->
            val chars = e.sheet.sumOf { p.getValue(it).length }
            assertTrue("${e.label} sends $chars characters", chars < 10_000)
        }
    }
}
