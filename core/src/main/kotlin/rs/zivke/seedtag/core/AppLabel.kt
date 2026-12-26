// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

/**
 * Another app's name, as SeedTag shows it in a warning (board F8). Whoever made the app chose it, so it may be made to
 * be read as SeedTag's own text: whole sentences, line breaks that push the warning off the screen, or marks that
 * reverse the text after it. Shown only cleaned ([clean]) and in quotes ([quoted]).
 */
object AppLabel {
    /** Long enough for real names; Android itself allows a label a thousand characters. */
    const val MAX = 30

    /**
     * [label] on one line: control, format (direction marks included) and separator characters and runs of spaces are one
     * space, at most [MAX] characters. [fallback] (the package name, which Android restricts) if nothing is left.
     */
    fun clean(label: String, fallback: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < label.length) {
            val code = label.codePointAt(i)
            i += Character.charCount(code)
            if (visible(code)) {
                out.appendCodePoint(code)
            } else if (out.isNotEmpty() && out.last() != ' ') {
                out.append(' ')
            }
        }
        val name = out.trim().toString()
        if (name.isEmpty()) return fallback
        if (name.codePointCount(0, name.length) <= MAX) return name
        return name.substring(0, name.offsetByCodePoints(0, MAX)).trimEnd() + "…"
    }

    private fun visible(code: Int): Boolean = when (Character.getType(code).toByte()) {
        Character.CONTROL, Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED,
        Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR, Character.SPACE_SEPARATOR,
        -> false

        // Letters that draw nothing (Hangul fillers, the Braille blank): a name of these alone would look like none.
        else -> code !in BLANK
    }

    private val BLANK = setOf(0x115F, 0x1160, 0x3164, 0xFFA0, 0x2800)

    /**
     * [names] (cleaned) for a sentence: “A”, “A” and “B”, or “A”, “B” and 3 more. Each is isolated (U+2068, U+2069), so
     * a right-to-left name can't reorder the words around it.
     */
    fun quoted(names: List<String>): String {
        val all = names.distinct().map { "“\u2068$it\u2069”" }
        return when {
            all.size <= 1 -> all.joinToString("")
            all.size == 2 -> "${all[0]} and ${all[1]}"
            else -> "${all[0]}, ${all[1]} and ${all.size - 2} more"
        }
    }
}
