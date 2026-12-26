// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLabelTest {
    private fun clean(s: String) = AppLabel.clean(s, "com.example.app")

    @Test fun `ordinary names stay as they are`() {
        for (n in listOf("TalkBack", "Приступачност", "話しかけ", "نقر", "Password Manager 2", "A*B")) {
            assertEquals(
                n,
                clean(n),
            )
        }
    }

    @Test fun `one line, no direction marks`() {
        assertEquals("Your phone is safe. TalkBack", clean("Your phone\nis safe.\r\n\n\n\t  TalkBack "))
        assertEquals("abc", clean("\u202Eabc\u202C"))
        assertEquals("a b", clean("a\u2028\u2029\u00A0\u3000b"))
        assertEquals("a b", clean("a\u200B\u2066\uFEFFb"))
    }

    @Test fun `nothing to see gives the package name`() {
        for (n in listOf("", "   ", "\n\n", "\u200B\u202E", "\u3164\u2800", "\uD800")) {
            assertEquals(
                "com.example.app",
                clean(n),
            )
        }
    }

    @Test fun `long names are cut, never in the middle of a character`() {
        assertEquals("x".repeat(AppLabel.MAX) + "…", clean("x".repeat(5000)))
        assertEquals("x".repeat(AppLabel.MAX), clean("x".repeat(AppLabel.MAX)))
        val face = "\uD83D\uDE00"
        assertEquals(face.repeat(AppLabel.MAX) + "…", clean(face.repeat(AppLabel.MAX + 1)))
    }

    @Test fun `at most two names, each in quotes and isolated`() {
        fun plain(vararg n: String) = AppLabel.quoted(n.toList()).replace("\u2068", "").replace("\u2069", "")
        assertEquals("“A”", plain("A"))
        assertEquals("“A”", plain("A", "A"))
        assertEquals("“A” and “B”", plain("A", "B"))
        assertEquals("“A”, “B” and 1 more", plain("A", "B", "C"))
        assertTrue(
            AppLabel.quoted(listOf("نقر")).startsWith("“\u2068") && AppLabel.quoted(listOf("نقر")).endsWith("\u2069”"),
        )
    }
}
