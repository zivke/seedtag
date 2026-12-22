// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag

import android.content.Context
import android.nfc.Tag

/** The release build's stub of the debug-only restart test: does nothing, never shown. */
object RestartTest {
    const val AVAILABLE = false
    fun run(context: Context, tag: Tag): String = ""
}
