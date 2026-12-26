// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

import org.junit.Assert.assertEquals
import org.junit.Test
import rs.zivke.seedtag.core.Marks.Span
import rs.zivke.seedtag.core.Marks.Style

class MarksTest {
    @Test
    fun tapAndRead() {
        assertEquals(
            listOf(
                Span("Tap ", Style.Plain),
                Span("Scan tag", Style.Tap),
                Span(", then wait for ", Style.Plain),
                Span("Tag found", Style.Read),
                Span(".", Style.Plain),
            ),
            Marks.spans("Tap **Scan tag**, then wait for *Tag found*."),
        )
        assertEquals(
            "Tap Scan tag, then wait for Tag found.",
            Marks.strip("Tap **Scan tag**, then wait for *Tag found*."),
        )
        assertEquals(listOf(Span("Verify", Style.Tap)), Marks.names("on the **Verify** tab"))
    }

    @Test
    fun unmatchedStarsStayAsTheyAre() {
        val unmatched =
            listOf("", "plain", "a * b", "2 ** 3", "**open", "*open", "**", "****", "*", "a *\nb*", "**a*", "*a**")
        for (s in unmatched) {
            assertEquals(s, Marks.strip(s))
            assertEquals(emptyList<Span>(), Marks.names(s))
        }
    }

    @Test
    fun marksEndOnTheirLine() {
        assertEquals("**a\nb**", Marks.strip("**a\nb**"))
        assertEquals(listOf(Span("x", Style.Read)), Marks.names("**a\nb *x*"))
    }

    /** Another app's name in the accessibility banner: whatever stars it has stay as they are. */
    @Test
    fun escapedTextKeepsItsStars() {
        for (name in listOf("**Hide**", "*x*", "a*b", "\\*", "*")) {
            val text = Marks.escape(name) + " has access: tap **Settings**"
            assertEquals("$name has access: tap Settings", Marks.strip(text))
            assertEquals(listOf(Span("Settings", Style.Tap)), Marks.names(text))
        }
        assertEquals(listOf(Span("*", Style.Plain), Span("a", Style.Read)), Marks.spans("\\**a*"))
    }
}
