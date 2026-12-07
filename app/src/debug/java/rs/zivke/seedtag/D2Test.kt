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
 * tag Check a tag just opened, protected the way SeedTag protects it, the first tap writes page 2 back exactly as it
 * reads without the password (its lock bytes unchanged, so harmless when the chip takes it: the control), then sets
 * AUTH0 to 02h with this backup's password. The second tap, after the tag left the field (a lookalike applied the new
 * AUTH0 to page 2 only after restarting), writes page 2 the same way and reports whether the chip refused it. The
 * password is checked before anything is written; nothing else is.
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
                fun authenticated(): Boolean {
                    val answer = try { a.transceive(byteArrayOf(0x1B) + pwd) } catch (e: IOException) { null }
                    return answer != null && answer.size == 2 && answer.contentEquals(pack)
                }
                // This backup's tag first: nothing is written to any other.
                if (!authenticated()) return "${out}PWD_AUTH refused or PACK differs: not this backup's tag. Nothing written."
                val page2 = head.copyOfRange(8, 12)

                /** An unauthenticated WRITE of page 2's own bytes in a new session: what the chip answered. */
                fun tryPage2(): Pair<Reply, String> {
                    a.close()
                    a.connect()
                    val result = try {
                        val r = a.transceive(Type2Memory.writeCommand(2, page2))
                        when {
                            r.size == 1 && (r[0].toInt() and 0x0F) == 0x0A -> Reply.Accepted to "reply ${hex(r)} (ACK: accepted)"
                            r.size == 1 -> Reply.Refused to "reply ${hex(r)} (NAK: refused)"
                            else -> Reply.Unclear to "reply ${hex(r)} (UNCLEAR: no ACK or NAK in it)"
                        }
                    } catch (e: TagLostException) {
                        throw e
                    } catch (e: IOException) {
                        Reply.Refused to "refused (${e.javaClass.simpleName})"
                    }
                    a.close()
                    a.connect()
                    val now = read(0).copyOfRange(8, 12)
                    return result.first to result.second + "; page 2 now ${hex(now)}" +
                        if (now.contentEquals(page2)) " (unchanged)" else " (CHANGED)"
                }

                val uid = hex(tag.id ?: ByteArray(0))
                if (config.auth0 > 0x02) {
                    // First tap. Control: while AUTH0 is past page 2, the same write must be taken. Then a refusal at
                    // 02h, on the next tap, is the chip enforcing AUTH0, not this phone or a radio error.
                    val (control, controlLine) = tryPage2()
                    controls[uid] = control
                    out.append("Control at AUTH0 %02Xh, WRITE page 2 (%s): %s\n".format(config.auth0, hex(page2), controlLine))
                    // The control's session was unauthenticated: the password again.
                    if (!authenticated()) return "${out}PWD_AUTH refused this time: stopped, AUTH0 unchanged."
                    val cfg0 = config.cfg0With(0x02)
                    a.transceive(Type2Memory.writeCommand(chip.cfgPage, cfg0))
                    val after = config.reread(read(chip.cfgPage))
                    out.append("Wrote CFG0 %s; reads back AUTH0 %02Xh\n".format(hex(cfg0), after.auth0))
                    if (after.auth0 != 0x02) return "${out}AUTH0 isn't 02h: stopped."
                    // Some chips apply a new AUTH0 to page 2 only once they restart (the tag leaves the field): this
                    // tap's answer is only noted. The test is the next tap's.
                    val (_, sameTap) = tryPage2()
                    out.append("Same tap, WRITE page 2 without the password (for information): $sameTap\n")
                    out.append("Now take the tag away, then tap D2 again and hold it: that tap is the test.")
                } else {
                    // Second tap: AUTH0 was 02h when the chip started.
                    val (test, line) = tryPage2()
                    val control = controls[uid]
                    out.append("At AUTH0 02h from the start, WRITE page 2 without the password: $line\n")
                    out.append(
                        when {
                            test == Reply.Accepted -> "D2: FAIL, the chip took the write without the password."
                            test == Reply.Unclear || control == Reply.Unclear ->
                                "D2: UNCLEAR, this phone doesn't pass on the chip's answer. Note the replies above."
                            control == Reply.Refused -> "D2: INCONCLUSIVE, page 2 was refused at 03h too."
                            control == null -> "D2: PASS without a control (Test the protection, then D2 twice, to have one)."
                            else -> "D2: PASS, taken at 03h and refused at 02h."
                        } + " Then check the tag again (Only partly is expected), try Erase and Make tag read-only. " +
                            "Test the protection puts AUTH0 back to 03h.",
                    )
                }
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

    private enum class Reply { Accepted, Refused, Unclear }

    /** The control's answer per UID (not secret), for the tap after it; debug builds only, until the app ends. */
    private val controls = java.util.concurrent.ConcurrentHashMap<String, Reply>()

    private fun hex(b: ByteArray) = b.joinToString(" ") { "%02X".format(it) }
}

/** Debug builds only: the D2 button under Check a tag's protection section, and what each tap found. */
@Composable
internal fun D2Section(vm: SeedTagViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Device test D2 (debug build only)")
        Text(
            "Two taps, the tag taken away in between. First: page 2 written without the password while AUTH0 is 03h " +
                "(it should be taken), then AUTH0 set to 02h with this backup's password. Second: page 2 written without " +
                "the password again (it should be refused). Page 2 gets its own bytes each time, so nothing changes. " +
                "Test the protection puts AUTH0 back to 03h.",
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
