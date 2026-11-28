// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SafetyLevelTest {
    /** Each level has everything the one below has, except the two steps it does differently. */
    @Test
    fun eachLevelIncludesTheOneBelow() {
        for ((lower, higher) in SafetyLevel.entries.zipWithNext()) {
            val dropped = lower.steps - higher.steps.toSet()
            for (step in dropped) {
                assertTrue("$higher drops $step", step in SafetyStep.REPLACED)
                assertTrue("$higher replaces $step", higher.has(SafetyStep.REPLACED.getValue(step)))
            }
            assertTrue("$higher adds something", (higher.steps - lower.steps.toSet()).isNotEmpty())
        }
        // Every step is on some level, and the replaced ones and their replacements never meet.
        assertEquals(SafetyStep.entries.toSet(), SafetyLevel.entries.flatMap { it.steps }.toSet())
        for (level in SafetyLevel.entries) {
            for ((old, new) in SafetyStep.REPLACED) assertTrue(!(level.has(old) && level.has(new)))
        }
        assertEquals(SafetyLevel.Careful, SafetyLevel.DEFAULT)
    }

    /** SAFETY-LEVELS.md's table says the same, row for row: the app and the printed sheet never disagree. */
    @Test
    fun theSheetsTableMatches() {
        val sheet = File("../SAFETY-LEVELS.md").readLines()
        val table = sheet.dropWhile { it != "## At a glance" }.drop(1).dropWhile { !it.startsWith("|") }
            .takeWhile { it.startsWith("|") }
            .drop(2) // header and separator
            .map { row -> row.trim('|').split("|").map { it.trim() } }
            .filter { cells -> cells.drop(1).any { it.isNotEmpty() } } // not a section heading
        assertEquals(SafetyStep.entries.size, table.size)
        for ((step, cells) in SafetyStep.entries.zip(table)) {
            val ticks = cells.drop(1).map { it == "✓" }
            assertEquals("${cells[0]} ($step)", SafetyLevel.entries.map { it.has(step) }, ticks)
        }
    }
}
