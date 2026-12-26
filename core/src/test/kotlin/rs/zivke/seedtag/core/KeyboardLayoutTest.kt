// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardLayoutTest {
    /** keyboard-chars.tsv: what seedtag.py's copy of the rows is checked against too (board I4). */
    @Test
    fun typeableMatchesTheVectorFile() {
        val rows = javaClass.getResource("/keyboard-chars.tsv")!!.readText().lines().filter { it.isNotEmpty() }
        val fromFile = rows.map { line ->
            val (hex, c) = line.split("\t")
            assertEquals("row $hex", 1, c.length)
            assertEquals("row $hex", hex.toInt(16), c[0].code)
            c[0]
        }
        assertEquals(fromFile.size, fromFile.toSet().size)
        assertEquals(fromFile.toSet(), KeyboardLayout.typeable)
    }

    @Test
    fun shiftGivesOneCharacterUpperCase() {
        // ß has no one-character upper case, so Shift leaves it as it is; ÿ becomes Ÿ (U+0178), outside Latin-1.
        assertTrue('ß' in KeyboardLayout.typeable && 'ẞ' !in KeyboardLayout.typeable)
        assertTrue('Ÿ' in KeyboardLayout.typeable && 'Ž' in KeyboardLayout.typeable && 'Q' in KeyboardLayout.typeable)
        assertTrue(
            '€' in KeyboardLayout.typeable && '\t' !in KeyboardLayout.typeable && 'ж' !in KeyboardLayout.typeable,
        )
    }

    @Test
    fun maxLengthIsThePasswordBuffer() {
        assertEquals(SecretChars().capacity, KeyboardLayout.MAX_LENGTH)
    }
}
