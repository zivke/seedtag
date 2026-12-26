// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordEntryTest {
    private val entry = WordEntry(mutableListOf())
    private fun type(s: String) = s.map { entry.type(it) }

    /** Twelve words typed in full: "abandon" eleven times, then "about", a Trezor test vector. */
    private fun fill() {
        entry.choose(12)
        repeat(11) { type("abandon") }
        type("about")
    }

    @Test
    fun wordsTypedInFullNeedNoTap() {
        fill()
        assertEquals(List(11) { "abandon" } + "about", entry.words)
        assertTrue(entry.complete)
        assertFalse(entry.type('a')) // full
        assertEquals(0, entry.length)
    }

    @Test
    fun aLetterThatLeadsNowhereIsIgnored() {
        assertEquals(listOf(true, false, true), type("aqb"))
        assertEquals("ab", entry.reveal())
    }

    /** Board F19: "car" then "daughter" takes "card". The count of words is what catches it; the screen warns before. */
    @Test
    fun aWordThatBeginsALongerOneTakesATap() {
        type("car")
        assertTrue(entry.needsTap)
        assertTrue(entry.words.isEmpty())
        assertEquals("car", entry.suggestions.first())
        assertTrue(entry.pick("car"))
        assertFalse(entry.needsTap)
        type("card")
        assertEquals(listOf("car", "card"), entry.words)
        // All of them say so, and no other word does.
        val marked =
            Bip39.wordlist.count { w ->
                WordEntry(mutableListOf()).let { e ->
                    w.dropLast(1).forEach(e::type)
                    e.type(w.last())
                    e.needsTap
                }
            }
        assertEquals(49, marked)
    }

    @Test
    fun onlyASuggestionCanBePicked() {
        assertFalse(entry.pick("abandon")) // nothing typed: a tap left over from the word before
        type("ab")
        assertFalse(entry.pick("zoo"))
        assertFalse(entry.pick("abxyz"))
        assertTrue(entry.pick("ability"))
        assertFalse(entry.pick("ability"))
        assertEquals(listOf("ability"), entry.words)
    }

    @Test
    fun oneWordTypedAgain() {
        fill()
        entry.tap(4)
        assertFalse(entry.complete)
        type("zoo")
        assertEquals("zoo", entry.words[4])
        assertEquals(12, entry.words.size)
        assertNull(entry.retyping)
        assertTrue(entry.complete)
        entry.tap(4)
        entry.tap(4) // the same again: kept
        assertNull(entry.retyping)
        entry.tap(99)
        assertNull(entry.retyping)
    }

    /** Board F20: ⌫ while a word is typed again never touches another word. */
    @Test
    fun deletingWhileAWordIsTypedAgain() {
        fill()
        entry.tap(2)
        type("zo")
        assertEquals(listOf(true, true, false, false), List(4) { entry.backspace() })
        assertEquals(12, entry.words.size)
        assertEquals(2, entry.retyping)
        entry.stop()
        assertTrue(entry.backspace())
        assertEquals(11, entry.words.size)
    }

    @Test
    fun holdingDeleteStopsAtTheWordsStart() {
        type("abandonzo")
        assertEquals(listOf(true, true, false), List(3) { entry.backspaceHeld() })
        assertEquals(listOf("abandon"), entry.words)
    }

    @Test
    fun countAndWipe() {
        type("abandon".repeat(13))
        assertFalse(entry.choose(12))
        assertFalse(entry.choose(13))
        assertTrue(entry.choose(15))
        type("ab")
        entry.wipe()
        assertEquals(24, entry.count)
        assertEquals(0, entry.length)
        assertTrue(entry.words.isEmpty())
    }
}
