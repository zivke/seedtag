// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag

import android.content.Context
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.TagLostException
import android.nfc.tech.NfcA
import rs.zivke.seedtag.core.NtagConfig
import rs.zivke.seedtag.core.NtagIdentity
import rs.zivke.seedtag.core.Protection
import rs.zivke.seedtag.core.Type2Memory
import java.io.IOException

/**
 * Debug builds only (the release source set has a stub): device test DT-11 of the fourth board. Does Android restart a
 * chip that isn't moved, when SeedTag lets go of it with [NfcAdapter.ignore]? A chip applies a new AUTH0 only once it
 * restarts, so if it does, Back up needs no third tap.
 *
 * **This writes to the tag**: a spare one, not protected. The factory password goes on first and is tried, and only then
 * AUTH0, so whatever the tap is cut short by, the next one switches it off again. No data page changes: page 2 gets its
 * own bytes.
 */
object RestartTest {
    const val AVAILABLE = true

    private val PWD = ByteArray(4) { -1 }

    /** Called on the NFC thread, once each time the tag is found. */
    fun run(context: Context, tag: Tag): String {
        val nfcA = NfcA.get(tag)?.takeIf { it.sak.toInt() == 0 } ?: return "not a Type 2 tag. Nothing was written."
        return try {
            val on = nfcA.use {
                it.connect()
                step(it)
            }
            if (on ==
                null
            ) {
                return "AUTH0 02h is on; page 2 without the password, same session: $last. Don't move the tag."
                    .also { NfcAdapter.getDefaultAdapter(context)?.ignore(tag, 0, null, null) }
            }
            on
        } catch (e: TagLostException) {
            "the tag left. Hold it again: if the test had switched its protection on, that switches it off."
        } catch (e: IOException) {
            "refused (${e.message}). Hold it again: if the test had switched its protection on, that switches it off."
        }
    }

    @Volatile
    private var last = ""

    /** Null if AUTH0 was switched on now, else what to show. */
    private fun step(nfcA: NfcA): String? {
        fun read(page: Int) =
            nfcA.transceive(Type2Memory.readCommand(page)).also { if (it.size < 16) throw IOException("READ $page") }
        fun write(page: Int, data: ByteArray) = nfcA.transceive(Type2Memory.writeCommand(page, data))
        fun reselect() {
            nfcA.close()
            nfcA.connect()
        }
        fun auth() = nfcA.transceive(byteArrayOf(0x1B) + PWD)
        val head = read(0)
        val id = NtagIdentity.byLayout(head, ::read) ?: return "not an NTAG21x or a chip like one. Nothing was written."
        val config = NtagConfig(id, read(id.chip.cfgPage))
        val page2 = head.copyOfRange(8, 12)
        if (config.settingsLocked) return "its settings are frozen. Nothing was written."
        if (config.protection != Protection.Off) {
            // The second time: is AUTH0 in force now? Then off again, with the factory password (nothing changes if it's another).
            val answer = tryWrite { write(2, page2) }
            reselect()
            auth()
            write(id.chip.cfgPage, config.cfg0With(NtagConfig.AUTH0_OFF))
            val off = NtagConfig(id, read(id.chip.cfgPage)).protection == Protection.Off
            return "found again; page 2 without the password: $answer. " +
                (if (off) "The protection is off again." else "The protection is STILL ON: hold the tag again.")
        }
        write(id.chip.pwdPage, PWD)
        write(id.chip.packPage, ByteArray(4))
        reselect()
        auth() // throws if the chip doesn't take it: AUTH0 stays off
        write(id.chip.cfgPage, config.cfg0With(NtagConfig.AUTH0_ON))
        reselect()
        last = tryWrite { write(2, page2) }
        return null
    }

    private fun tryWrite(write: () -> ByteArray): String = try {
        "answered " + write().joinToString(" ") { "%02X".format(it) }
    } catch (e: TagLostException) {
        throw e
    } catch (e: IOException) {
        "refused"
    }
}
