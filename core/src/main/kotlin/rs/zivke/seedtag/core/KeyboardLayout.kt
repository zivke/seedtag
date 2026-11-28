// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

/**
 * The app's password keyboard: the rows of each layer, and every character it can type ([typeable]).
 * Characters outside it can't be typed in the app, so a password that needs one opens a backup only on a
 * computer. `seedtag.py encrypt` has the same rows and warns about such a password (board I4); both are
 * checked against `keyboard-chars.tsv`.
 */
object KeyboardLayout {
    val LETTER_ROWS = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm,.")
    val SYMBOL_ROWS = listOf("1234567890", "@#$%&-+()/", "*\"':;!?,.")
    val MORE_ROWS = listOf("1234567890", "[]{}<>^_=~", "`|\\€£¥§°")
    val ACCENT_ROWS = listOf("áàâäãåąæçč", "ćđéèêëěęíî", "ïłñńňóôöõø", "œřśšßťúùûü", "ìòůýÿźżž")

    /** The longest password the app's buffer holds ([SecretChars]' default capacity). */
    const val MAX_LENGTH = 128

    /**
     * Every character the keyboard types: each key, Shift's upper case ([Char.uppercaseChar]) of the
     * letters on the letter and accent layers, and the space bar.
     */
    val typeable: Set<Char> = buildSet {
        for (row in LETTER_ROWS + SYMBOL_ROWS + MORE_ROWS + ACCENT_ROWS) row.forEach { add(it) }
        for (row in LETTER_ROWS + ACCENT_ROWS) row.filter { it.isLetter() }.forEach { add(it.uppercaseChar()) }
        add(' ')
    }
}
