// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.MessageDigest
import java.security.SecureRandom

class Bip39Test {

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }

    /** The wordlist is the official file, byte for byte (bitcoin/bips, bip-0039/english.txt). */
    @Test
    fun wordlistIsTheOfficialFile() {
        val bytes = javaClass.getResourceAsStream("/rs/zivke/seedtag/core/bip39-english.txt")!!.use { it.readBytes() }
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        assertEquals("2f5eed53a4727b4bf8880d8f3f199efc90e58503646d9ff8eff3a2ed3b24dbda", sha)
        assertEquals(2048, Bip39.wordlist.size)
    }

    /** Official Trezor reference vectors (python-mnemonic/vectors.json, English). */
    @Test
    fun trezorVectors() {
        val lines = javaClass.getResource("/bip39-vectors.tsv")!!.readText().lines().filter { it.isNotBlank() }
        assertEquals(24, lines.size)
        for (line in lines) {
            val (ent, words) = line.split("\t")
            assertEquals(words, Bip39.entropyToWords(hex(ent)).joinToString(" "))
            assertArrayEquals(hex(ent), Bip39.wordsToEntropy(words.split(" ")))
        }
    }

    @Test
    fun randomRoundTrip() {
        val rnd = SecureRandom()
        for (len in Bip39.validEntropyLengths) {
            repeat(200) {
                val e = ByteArray(len).also(rnd::nextBytes)
                assertArrayEquals(e, Bip39.wordsToEntropy(Bip39.entropyToWords(e)))
            }
        }
    }

    @Test
    fun badChecksum() {
        try {
            Bip39.wordsToEntropy(List(24) { "abandon" })
            fail()
        } catch (e: SeedTagException.BadChecksum) { }
    }

    @Test
    fun unknownWordReportsPosition() {
        val w = MutableList(12) { "abandon" }
        w[4] = "bitcoinz"
        try {
            Bip39.wordsToEntropy(w)
            fail()
        } catch (e: SeedTagException.UnknownWord) {
            assertEquals(5, e.position)
        }
    }

    @Test
    fun badCount() {
        try {
            Bip39.wordsToEntropy(List(13) { "abandon" })
            fail()
        } catch (e: SeedTagException.BadWordCount) { }
    }

    @Test
    fun typedOutOnlyWhenNothingLongerStartsWithIt() {
        fun typed(s: String) = Bip39.typedOut(s.toCharArray(), 0, s.length)
        assertEquals("abandon", typed("abandon"))
        assertEquals("zoo", typed("zoo"))
        assertTrue(Bip39.wordlist.single { it == "zoo" } === typed("zoo")) // the list's own String, not a copy
        assertEquals(null, typed("aband")) // a unique prefix still needs the rest, or a tap
        assertEquals(null, typed("act")) // "action" starts with it
        assertEquals("action", typed("action"))
        assertEquals(null, typed(""))
        assertEquals(null, typed("xyz"))
        val begins = Bip39.wordlist.filter { w -> Bip39.wordlist.any { it != w && it.startsWith(w) } }
        assertEquals(49, begins.size)
        Bip39.wordlist.forEach { assertEquals(if (it in begins) null else it, typed(it)) }
    }

    @Test
    fun suggestAndUniquePrefixes() {
        assertEquals(
            listOf("abandon", "ability", "able", "about", "above", "absent", "absorb", "abstract"),
            Bip39.suggest("ab"),
        )
        assertEquals(listOf("zoo"), Bip39.suggest("zoo"))
        assertTrue(Bip39.suggest("xyz").isEmpty())
        // BIP39 guarantees the first 4 letters identify a word
        assertEquals(2048, Bip39.wordlist.map { it.take(4) }.toSet().size)
        Bip39.wordlist.forEach { assertEquals(it, Bip39.suggest(it.take(4), 1).single()) }
    }

    @Test
    fun passwordSuggestionsPutShortWordsFirst() {
        fun sug(prefix: String) = Bip39.suggestShortestFirst(prefix.toCharArray(), 0, prefix.length, 6)
        assertEquals(listOf("draw", "draft", "drama", "dragon", "drastic"), sug("dra"))
        assertEquals(listOf("draw"), sug("draw"))
        assertEquals("act", sug("act").first())
        assertEquals(emptyList<String>(), sug("drx"))
        // Every word is the first suggestion once it's typed out in full (the keyboard row's first chip).
        for (w in Bip39.wordlist) assertEquals(w, sug(w).first())
    }
}
