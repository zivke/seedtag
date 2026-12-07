// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag

import android.nfc.Tag
import android.nfc.TagLostException
import android.nfc.tech.NfcA
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import rs.zivke.seedtag.core.NtagConfig
import rs.zivke.seedtag.core.NtagIdentity
import rs.zivke.seedtag.core.Protection
import rs.zivke.seedtag.core.TagKey
import rs.zivke.seedtag.core.Type2Memory
import java.io.IOException

/**
 * Debug builds only (the release source set has a stub): device test D2 of the 2026-12-06 board (finding C17). On a
 * tag Check a tag just opened, protected the way SeedTag protects it, one tap sets AUTH0 to 02h with this backup's
 * password, then, in a new session without it, writes page 2 back exactly as it reads (its lock bytes unchanged, so
 * harmless even if the chip takes it) and reports whether the chip refused. Nothing else is written.
 */
object D2Test {
    const val AVAILABLE = true

    /** Called on the NFC thread with a copy of the backup's tag secret, which the caller zeroes. */
    fun run(tag: Tag, secret: ByteArray): String {
        val nfcA = NfcA.get(tag)?.takeIf { it.sak.toInt() == 0 } ?: return "Not a Type 2 tag (SAK isn't 00h). Nothing written."
        val pwd = TagKey.ntagPwd(secret)
        val pack = TagKey.ntagPack(secret)
        val out = StringBuilder("UID ${hex(tag.id ?: ByteArray(0))}\n")
        return try {
            nfcA.use { a ->
                a.connect()
                fun read(page: Int): ByteArray {
                    val r = a.transceive(Type2Memory.readCommand(page))
                    if (r.size < 16) throw IOException("READ $page: ${r.size} bytes")
                    return r.copyOf(16)
                }
                val head = read(0)
                val identity = NtagIdentity.byLayout(head, ::read)
                    ?: return "${out}Not an NTAG21x layout. Nothing written."
                val chip = identity.chip
                val config = NtagConfig(identity, read(chip.cfgPage))
                out.append("${chip.label}, settings page %02Xh: CFG0 %s, CFG1 %s, AUTH0 %02Xh\n".format(
                    chip.cfgPage, hex(config.cfg0), hex(config.cfg1), config.auth0))
                if (config.settingsLocked) return "${out}Settings frozen (CFGLCK). Nothing written."
                if (config.protection != Protection.Write || !config.writesOnly) {
                    return "${out}Protection isn't on for writes only: protect the tag with the app first. Nothing written."
                }
                val answer = try { a.transceive(byteArrayOf(0x1B) + pwd) } catch (e: IOException) { null }
                if (answer == null || !answer.copyOf(2).contentEquals(pack) || answer.size != 2) {
                    return "${out}PWD_AUTH refused or PACK differs: not this backup's tag. Nothing written."
                }
                val page2 = head.copyOfRange(8, 12)
                val cfg0 = config.cfg0With(0x02)
                a.transceive(Type2Memory.writeCommand(chip.cfgPage, cfg0))
                val after = config.reread(read(chip.cfgPage))
                out.append("Wrote CFG0 %s; reads back AUTH0 %02Xh\n".format(hex(cfg0), after.auth0))
                if (after.auth0 != 0x02) return "${out}AUTH0 isn't 02h: stopped."

                // A new session, no password: page 2 written back as it is.
                a.close()
                a.connect()
                val reply = try {
                    val r = a.transceive(Type2Memory.writeCommand(2, page2))
                    "reply ${hex(r)}" + when {
                        r.size == 1 && (r[0].toInt() and 0x0F) == 0x0A -> " (ACK: accepted)"
                        r.size == 1 -> " (NAK: refused)"
                        else -> " (UNCLEAR: no ACK or NAK in it)"
                    }
                } catch (e: TagLostException) {
                    throw e
                } catch (e: IOException) {
                    "refused (${e.javaClass.simpleName})"
                }
                a.close()
                a.connect()
                val now = read(0).copyOfRange(8, 12)
                out.append("Unauthenticated WRITE page 2 (${hex(page2)}): $reply\n")
                out.append("Page 2 now ${hex(now)}" + if (now.contentEquals(page2)) " (unchanged)\n" else " (CHANGED)\n")
                out.append(
                    if (reply.contains("UNCLEAR")) "D2: UNCLEAR, this phone doesn't pass on the chip's answer. Note the reply above."
                    else if (!reply.contains("ACK")) "D2 so far: PASS. Now check the tag again (it shows Only partly, expected), then try Erase and " +
                        "Make tag read-only. Test the protection puts AUTH0 back to 03h."
                    else "D2: FAIL, the chip took the write without the password. Test the protection puts AUTH0 back to 03h.",
                )
                out.toString()
            }
        } catch (e: TagLostException) {
            "${out}Tag lost mid-way (TagLostException): check the tag, the settings may or may not have changed."
        } catch (e: IOException) {
            "${out}I/O error (${e.javaClass.simpleName}: ${e.message}): check the tag."
        } finally {
            pwd.fill(0)
            pack.fill(0)
        }
    }

    private fun hex(b: ByteArray) = b.joinToString(" ") { "%02X".format(it) }
}

/** Debug builds only: the D2 button under Check a tag's protection section, and what each tap found. */
@Composable
internal fun D2Section(vm: SeedTagViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Device test D2 (debug build only)")
        Text(
            "Sets AUTH0 to 02h on this tag with this backup's password, then checks, without the password, that page 2 " +
                "refuses a write (its own bytes written back, so nothing changes even if it doesn't). Test the protection " +
                "puts AUTH0 back to 03h.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (vm.d2Armed) {
            Text("Hold the same tag to the phone.", style = MaterialTheme.typography.titleSmall)
            SecondaryButton("Cancel D2", vm::disarmD2)
        } else {
            SecondaryButton("D2: protect from page 2", vm::armD2)
        }
        vm.d2Lines.forEach { line ->
            Text(line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
    }
}
