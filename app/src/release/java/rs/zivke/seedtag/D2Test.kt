// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag

import android.nfc.Tag
import androidx.compose.runtime.Composable

/** The release build's stub of the debug-only device test D2: never shown, writes nothing. */
object D2Test {
    const val AVAILABLE = false
    fun run(tag: Tag, secret: ByteArray): String = ""
}

@Composable
internal fun D2Section(vm: SeedTagViewModel) = Unit
