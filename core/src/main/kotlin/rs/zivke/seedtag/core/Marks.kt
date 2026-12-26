// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

/**
 * The app's text marks what it names, as the README does: `**Scan tag**` for something to tap (a button, tab,
 * link, switch, key or a setting in another app) and `*Tag erased*` for something to read (a screen or dialog
 * title, a label, a message). The app shows the first bold and the second italic, without the stars.
 *
 * Only for the app's own text: never run a password, a word or anything read from a tag through it. Text from
 * elsewhere that goes into it (another app's name) goes through [escape] first.
 */
object Marks {
    enum class Style { Plain, Tap, Read }

    data class Span(val text: String, val style: Style)

    /**
     * [text] split into runs. A mark opens only where its closing stars follow on the same line, with text
     * between, and not right after another star; any other star is kept as it is, and `\*` is always a star.
     */
    fun spans(text: String): List<Span> {
        val out = mutableListOf<Span>()
        val plain = StringBuilder()
        var i = 0
        var afterStar = false // the last character was a star that opened nothing
        while (i < text.length) {
            if (text[i] == '\\' && i + 1 < text.length &&
                text[i + 1] == '*'
            ) {
                plain.append('*')
                i += 2
                afterStar = false
                continue
            }
            // A star right after another (the rest of an unmatched **) opens nothing.
            val stars = if (afterStar) {
                0
            } else if (text.startsWith("**", i)) {
                2
            } else if (text[i] == '*') {
                1
            } else {
                0
            }
            val close = if (stars > 0) closing(text, i + stars, stars) else -1
            if (close > i + stars) {
                if (plain.isNotEmpty()) {
                    out += Span(plain.toString(), Style.Plain)
                    plain.clear()
                }
                out += Span(text.substring(i + stars, close), if (stars == 2) Style.Tap else Style.Read)
                i = close + stars
                afterStar = false
            } else {
                afterStar = text[i] == '*'
                plain.append(text[i])
                i++
            }
        }
        if (plain.isNotEmpty()) out += Span(plain.toString(), Style.Plain)
        return out
    }

    /** [text] with every star shown as it is: for text from elsewhere put into the app's own. */
    fun escape(text: String): String = text.replace("*", "\\*")

    /** [text] without its marks: what a screen reader or an announcement gets. */
    fun strip(text: String): String = spans(text).joinToString("") { it.text }

    /** The names [text] marks, as (name, style): what `tools/check-marks.py` checks against the app's labels. */
    fun names(text: String): List<Span> = spans(text).filter { it.style != Style.Plain }

    private fun closing(text: String, from: Int, stars: Int): Int {
        var j = from
        while (j < text.length && text[j] != '\n') {
            if (text[j] == '\\' && j + 1 < text.length && text[j + 1] == '*') {
                j += 2
                continue
            }
            if (text[j] == '*') {
                val run = if (j + 1 < text.length && text[j + 1] == '*') 2 else 1
                return if (run == stars) j else -1
            }
            j++
        }
        return -1
    }
}
