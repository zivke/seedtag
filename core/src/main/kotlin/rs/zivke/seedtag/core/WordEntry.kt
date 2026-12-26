// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

/**
 * The seed words being typed on Back up's word keypad: the [words] entered so far (the wordlist's own Strings, in the
 * caller's list) and the letters of the one being typed. Those are in a zeroable buffer rather than a String: four letters
 * identify any BIP39 word, so String copies of them would add up to the seed.
 */
class WordEntry(val words: MutableList<String>) {
    private val letters = SecretChars(8)

    /** How many words the phrase has; one of [Bip39.validWordCounts]. */
    var count = DEFAULT_COUNT
        private set

    /** The entered word being typed again (its index), or null. The old word stays until another replaces it. */
    var retyping: Int? = null
        private set

    val length: Int get() = letters.length

    /** The letters as text, only to show them while the words are shown. */
    fun reveal(): String = letters.reveal()

    val suggestions: List<String> get() = letters.use { c, n -> Bip39.suggest(c, 0, n, 6) }

    /**
     * The letters are a word already, and the start of a longer one ("car", "card"): it takes a tap, and someone who types
     * in full and goes on with the next word would get the longer one instead (board F19), so the screen says so.
     */
    val needsTap: Boolean
        get() = letters.use { c, n -> n > 0 && Bip39.indexOf(c, 0, n) >= 0 && Bip39.typedOut(c, 0, n) == null }

    /** All the words are there and none is being typed again. */
    val complete: Boolean get() = words.size == count && retyping == null

    /** False if [n] isn't a phrase's length, or fewer words than are entered already. */
    fun choose(n: Int): Boolean {
        if (n !in Bip39.validWordCounts || n < words.size) return false
        count = n
        return true
    }

    /**
     * A letter key. False, and nothing changed, if no word goes on with it. A word typed out in full, and the start of no
     * other word, needs no tap: it's taken, and the next one begins.
     */
    fun type(c: Char): Boolean {
        if ((retyping == null && words.size >= count) || !letters.append(c.lowercaseChar())) return false
        if (letters.use { b, n -> Bip39.suggest(b, 0, n, 1) }.isEmpty()) {
            letters.removeLast()
            return false
        }
        letters.use { b, n -> Bip39.typedOut(b, 0, n) }?.let(::pick)
        return true
    }

    /** A tap on a suggestion. Only a word the letters begin: a second tap on one that's gone does nothing. */
    fun pick(word: String): Boolean {
        val i = retyping
        if (!Bip39.isWord(word) ||
            !letters.use { b, n -> n in 1..word.length && (0 until n).all { b[it] == word[it] } }
        ) {
            return false
        }
        when {
            i != null && i in words.indices -> words[i] = word
            i == null && words.size < count -> words += word
            else -> return false
        }
        stop()
        return true
    }

    /**
     * ⌫. With no letters typed it removes the last word, but does nothing while a word is typed again (board F20): there
     * the next ⌫ would remove the phrase's last word instead. [keep] ends that.
     */
    fun backspace(): Boolean = when {
        !letters.isEmpty() -> {
            letters.removeLast()
            true
        }

        retyping != null || words.isEmpty() -> false

        else -> {
            words.removeAt(words.lastIndex)
            true
        }
    }

    /** One repeat of a held ⌫: letters only, so holding it can't wipe the whole phrase. */
    fun backspaceHeld(): Boolean {
        if (letters.isEmpty()) return false
        letters.removeLast()
        return true
    }

    /** A tap on entered word [i]: type it again. Another tap on the same one keeps it. Letters typed at the end are dropped. */
    fun tap(i: Int) {
        if (i !in words.indices) return
        val again = retyping == i
        stop()
        if (!again) retyping = i
    }

    /** Stop typing: the letters cleared, and a word being typed again left as it was. */
    fun stop() {
        retyping = null
        letters.clear()
    }

    fun clear() {
        words.clear()
        stop()
    }

    /** As new. */
    fun wipe() {
        clear()
        count = DEFAULT_COUNT
    }

    private companion object {
        const val DEFAULT_COUNT = 24
    }
}
