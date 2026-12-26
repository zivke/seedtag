// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PassphraseTest {

    // Trezor test vector, never a real seed.
    private val seed = "legal winner thank year wave sausage worth useful legal winner thank yellow".split(" ").toSet()

    private fun bits(s: String, avoid: Set<String> = emptySet(), random: Boolean = false) =
        Passphrase.estimateBits(s.toCharArray(), avoid, random)

    /** What the Paranoid and Maximum levels count as a coins-or-dice passphrase (SAFETY-LEVELS.md). */
    @Test
    fun wordPassphrases() {
        fun word(s: String) = Passphrase.isWordPassphrase(s.toCharArray())
        assertTrue(word("orbit copper lunar fiscal debate kitten mosquito"))
        assertTrue(word("Orbit COPPER lunar fiscal"))
        assertFalse(word("orbit copper lunar")) // three words: too few
        assertFalse(word("orbit copper lunar fiscal1"))
        assertFalse(word("orbit copper lunar fiscal!"))
        assertFalse(word("orbit copper lunar fiscals")) // not a BIP39 word
        assertFalse(word(""))
        // Counted as random, 11 bits a distinct word; as words picked by hand, below the minimum the app asks for.
        assertEquals(77, bits("orbit copper lunar fiscal debate kitten mosquito", random = true))
        assertTrue(bits("orbit copper lunar fiscal debate kitten mosquito") < Passphrase.MIN_BITS)
        assertEquals(66, bits("orbit copper lunar fiscal debate kitten orbit", random = true)) // a repeat counts once
    }

    @Test
    fun generatedIsDistinctAndAvoidsTheSeed() {
        repeat(200) {
            val words = String(Passphrase.generate(exclude = seed)).split(" ")
            assertEquals(7, words.size)
            assertEquals(7, words.toSet().size)
            assertTrue(words.none { it in seed })
            assertEquals(77, bits(words.joinToString(" "), seed, random = true))
        }
    }

    @Test
    fun repeatedWordsCountOnce() {
        assertEquals(6, bits("abandon abandon abandon abandon abandon abandon abandon"))
        assertEquals(12, bits("zoo abandon zoo abandon"))
        assertEquals(11, bits("abandon abandon abandon abandon", random = true))
    }

    @Test
    fun seedWordsCountForNothing() {
        assertEquals(0, bits("legal winner thank year wave sausage worth", seed))
        assertEquals(12, bits("legal winner zoo abandon", seed))
        assertEquals(0, bits("legal winner thank year wave sausage worth", seed, random = true))
    }

    @Test
    fun chosenWordsCountLessThanGeneratedOnes() {
        val phrase = "happy family garden summer morning coffee"
        assertEquals(36, bits(phrase))
        assertEquals(66, bits(phrase, random = true))
        // The list's own order: the first six words are next to each other.
        assertEquals(6 + 5, bits("abandon ability able about above absent"))
        assertTrue(bits("abandon ability able about above absent") < Passphrase.MIN_BITS)
        // Ten unrelated words of your own are needed to reach the threshold.
        assertTrue(bits("happy family garden summer morning coffee river lamp orbit wolf") >= Passphrase.MIN_BITS)
    }

    @Test
    fun patternedPasswordsAreWeak() {
        assertTrue(bits("hunter2") < 40)
        assertTrue(bits("aaaaaaaaaaaaaaaaaaaa") < 40)
        assertTrue(bits("Password1234567890!") < Passphrase.MIN_BITS)
        assertTrue(bits("abcdefghijklmnopqrstuvwxyz") < 40)
    }

    @Test
    fun wellKnownPhrasesAreWeak() {
        // From the 2026-11-10 expert review: all of these used to score 67-99 bits.
        for (pw in listOf(
            "correct horse battery staple",
            "Correct Horse Battery Staple",
            "password password password",
            "the quick brown fox jumps",
            "Abandon Abandon Abandon Abandon",
            "abandon abandon abandon abandon.",
            "Summer2026!Summer2026!",
            "a1a1a1a1a1a1a1a1a1a1a1a1a1",
            "iloveyouiloveyouiloveyou",
        )) {
            assertTrue("$pw: ${bits(pw)}", bits(pw) < Passphrase.MIN_BITS)
        }
    }

    @Test
    fun caseAndPunctuationDontHideWords() {
        assertEquals(bits("abandon zoo"), bits("Abandon ZOO"))
        assertTrue(bits("abandon.zoo") < bits("abandon zoo") + 5)
        assertEquals(6, bits("abandon Abandon ABANDON"))
        assertTrue(Passphrase.sharesWords("Legal1".toCharArray(), seed))
        assertTrue(Passphrase.sharesWords("my-winner!".toCharArray(), seed))
    }

    @Test
    fun repeatedPatternsCountOnce() {
        assertEquals(bits("iloveyou"), bits("iloveyouiloveyou"))
        assertEquals(bits("x7!q"), bits("x7!qx7!q"))
    }

    @Test
    fun randomLongPasswordIsStrong() {
        assertTrue(bits("q7#Lm!x2Vr9@kPz4&Wt8") >= Passphrase.MIN_BITS)
    }

    @Test
    fun lengthLimitsTheCheck() {
        // Only password[0 until length] counts: the rest of a buffer is ignored.
        val buf = "zoo abandon ability able legal winner".toCharArray()
        assertEquals(6 + 6 + 1 + 1, Passphrase.estimateBits(buf, 24))
        assertFalse(Passphrase.sharesWords(buf, 24, seed))
        assertTrue(Passphrase.sharesWords(buf, buf.size, seed))
    }

    @Test
    fun sharesWords() {
        assertTrue(Passphrase.sharesWords("my Legal password".toCharArray(), seed))
        assertFalse(Passphrase.sharesWords("zoo abandon ability able".toCharArray(), seed))
        assertFalse(Passphrase.sharesWords("legalese".toCharArray(), seed))
    }

    @Test
    fun straySpaces() {
        for (ok in listOf("", "x", "correct horse battery staple", "a b")) {
            assertFalse(ok, Passphrase.hasStraySpaces(ok.toCharArray()))
        }
        for (bad in listOf(" x", "x ", "a  b", "a\tb", " ", "a\u00a0b")) {
            assertTrue(bad, Passphrase.hasStraySpaces(bad.toCharArray()))
        }
        // Only password[0 until length] counts: a trailing space beyond it doesn't.
        assertFalse(Passphrase.hasStraySpaces("ab ".toCharArray(), 2))
        // Exactly the passwords that passwordVariants would offer a Spaces fix for.
        for (pw in listOf("a b", " a", "a  b", "a\tb", "Ab")) {
            val spaces =
                SeedBox.passwordVariants(pw.toCharArray()).any {
                    it.first == PasswordFix.Spaces || it.first == PasswordFix.SpacesAndCase
                }
            assertEquals(pw, spaces, Passphrase.hasStraySpaces(pw.toCharArray()))
        }
    }

    @Test
    fun nonWordPositionsPointAtTypos() {
        fun pos(pw: String) = Passphrase.nonWordPositions(pw.toCharArray())
        assertEquals(listOf(2), pos("abandon abandn ability able"))
        assertEquals(listOf(2, 4), pos("abandon abandn  ability  abel zoo"))
        assertEquals(emptyList<Int>(), pos("ABANDON Ability able"))
        // Not a word passphrase: fewer than 3 words, or mostly not BIP39 words.
        assertEquals(null, pos("abandon ability"))
        assertEquals(null, pos("my dog Rex 1999"))
        assertEquals(null, pos("Tr0ub4dor&3"))
        // Only the first [length] chars count, as in a SecretChars buffer.
        assertEquals(listOf(3), Passphrase.nonWordPositions("abandon ability ablx zzzz".toCharArray(), 20))
    }
}
