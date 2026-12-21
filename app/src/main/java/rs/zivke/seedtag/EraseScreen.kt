// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import rs.zivke.seedtag.core.EraseCheck
import rs.zivke.seedtag.core.SeedBox
import rs.zivke.seedtag.core.TagContent

// ============================================================ erase tag ===

/**
 * The Erase tab: scan (nothing written), see what the tag holds, optionally check a backup's
 * password, then erase that very tag. Erasing fills the whole NDEF area with zeros before leaving
 * it empty.
 */
@Composable
internal fun EraseScreen(vm: SeedTagViewModel) {
    val c = vm.eraseCheck
    val verified = vm.eraseVerified
    val backup = c?.content == TagContent.Backup && c.target != null
    val typing = vm.typingErasePassword
    StepScreen(
        bottom = {
            when {
                c == null -> PrimaryButton("Scan tag", vm::scanToErase)
                c.target == null -> PrimaryButton("Scan another tag", vm::scanToErase)
                typing -> {
                    SecretField("Password", vm, PwField.Erase, revealDefault = false, active = true) {}
                    PasswordKeyboard(vm, PwField.Erase)
                    PrimaryButton("Check password", vm::checkErasePassword, enabled = vm.passwordLength(PwField.Erase) > 0)
                    // A protected tag can't be erased without it.
                    if (c.protected) {
                        TextButton(onClick = vm::scanToErase, modifier = Modifier.fillMaxWidth()) { Text("Scan another tag") }
                    } else {
                        TextButton(onClick = vm::skipErasePassword, modifier = Modifier.fillMaxWidth()) {
                            Text("Don't check the password")
                        }
                    }
                }
                backup && verified == null && c.protected -> {
                    PrimaryButton("Type its password", vm::checkErasePasswordFirst)
                    SecondaryButton("Scan another tag", vm::scanToErase)
                }
                backup && verified == null -> {
                    PrimaryButton("Check the password first", vm::checkErasePasswordFirst)
                    DangerButton("Erase without checking", vm::requestErase)
                    SecondaryButton("Scan another tag", vm::scanToErase)
                }
                else -> {
                    DangerButton("Erase this tag", vm::requestErase)
                    SecondaryButton("Scan another tag", vm::scanToErase)
                }
            }
        },
    ) {
        if (!typing) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Erase a tag", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Erasing removes everything on the tag for good. It can't be undone. It clears only this tag – if someone copied the backup from it " +
                        "earlier, their copy isn't touched. You don't have to erase an old backup to write a new one – " +
                        "Back up overwrites it, after asking you. A read-only tag can't be erased.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                NfcSpotLink(vm)
            }
        }
        when {
            c == null -> Steps(
                listOf(
                    "Scan the tag. Nothing is written – SeedTag only shows what it holds.",
                    "If it holds a SeedTag backup, you can check its password first, to be sure it's the backup you mean " +
                        "to erase. Without the password, SeedTag can only tell it's a backup, not whose.",
                    "Erase it – SeedTag asks first, then you hold the same tag to the phone again. Any other tag, or this one " +
                        "with different content, is refused.",
                ),
            )
            typing -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Check the password", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Type the backup's password. The tag isn't scanned again – SeedTag checks it against what it already " +
                        "read, and the words stay hidden.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> ScrollToResult { EraseCheckResult(vm, c, verified) }
        }
    }
}

/** Erase's password check is up, with its keyboard (board B46). */
internal val SeedTagViewModel.typingErasePassword: Boolean
    get() {
        val c = eraseCheck
        return c?.content == TagContent.Backup && c.target != null && eraseVerified == null && eraseWithPassword
    }

@Composable
private fun EraseCheckResult(vm: SeedTagViewModel, c: EraseCheck, verified: VerifyResult?) {
    val (tone, title, hint) = when {
        !c.supported -> Triple(Tone.Caution, "Nothing to erase", "SeedTag can't use this kind of tag – it holds no data SeedTag can read or write.")
        !c.ndef -> Triple(Tone.Info, "Nothing to erase", "This tag is blank – it has never been set up, so it holds no data.")
        !c.writable -> Triple(
            Tone.Caution, "Can't be erased",
            "This tag is read-only. If it was made read-only for good, nothing can rewrite or erase it. To get rid of " +
                "what it holds, destroy the tag (cut through its antenna and chip).",
        )
        c.protected && c.target == null -> Triple(
            Tone.Caution, "Can't be erased",
            "It's protected against changes with a password SeedTag can't work out, so it can't be erased.",
        )
        c.protected && verified != null -> Triple(
            Tone.Success, "Password checked",
            "Your password opens it, and the ${verified.wordCount}-word seed phrase on it is complete. Erasing removes the tag's " +
                "protection against changes first, then leaves it empty and unprotected, ready to use again. $AT_HOME",
        )
        c.protected -> Triple(
            Tone.Caution, "A protected SeedTag backup",
            "Nobody can change or erase it without its password. Type it, and SeedTag removes the protection as it " +
                "erases the tag. If the password is lost, SeedTag can't erase this tag – only destroying it gets rid of the " +
                "backup (cut through its antenna and chip).",
        )
        verified != null -> Triple(
            Tone.Success, "Password checked",
            "Your password opens it, and the ${verified.wordCount}-word seed phrase on it is complete.",
        )
        c.content == TagContent.Backup -> Triple(
            Tone.Caution, "A SeedTag backup",
            "Erasing destroys it for good. Make sure it isn't your only copy of the seed. To be sure it's the backup you " +
                "mean, check its password first.",
        )
        c.content == TagContent.NewerBackup -> Triple(
            Tone.Caution, "A backup from a newer SeedTag",
            "This version can't read it, so it can't check its password. Erasing destroys it for good – make sure it isn't " +
                "your only copy of the seed.",
        )
        c.malformed && c.target == null -> Triple(
            Tone.Caution, "Damaged data",
            "Its data can't be read, for example after a write or erase was cut short. This tag changes its ID every time it's scanned, so " +
                "SeedTag can't be sure it's the same tag when you erase it.",
        )
        c.malformed -> Triple(
            Tone.Caution, "Damaged data",
            "Its data can't be read, for example after a write or erase was cut short. Erasing removes it.",
        )
        c.content == TagContent.Other -> Triple(Tone.Info, "Other data", "Not a SeedTag backup. Erasing removes it.")
        else -> Triple(
            Tone.Info, "Empty",
            "It holds no data. Erasing it anyway clears anything left over from before.",
        )
    }
    // Below Careful, the codes are technical like everywhere else (board C10).
    val codes = !idsShown(vm)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Notice(tone, title, hint)
        if (c.ndef) {
            Facts(
                buildList {
                    c.capacity?.let { add(Fact("NDEF space", "$it bytes", technical = true)) }
                    add(
                        when {
                            !c.writable -> Fact("State", "Read-only", Tone.Caution)
                            c.protected && c.target != null ->
                                Fact("State", "Protected against changes (its backup's password removes this)", Tone.Caution)
                            c.protected -> Fact("State", "Protected against changes", Tone.Caution)
                            else -> Fact("State", "Can be erased")
                        },
                    )
                    // No password needed: a quick check that the tag still reads, unchanged (board B8, I13).
                    if (c.content == TagContent.Backup) {
                        c.text?.let(SeedBox::checkCodeOf)?.let { add(Fact("Tag check code", it, mono = true, technical = codes)) }
                    }
                    verified?.let { v ->
                        add(Fact("Seed ID", v.fingerprint, mono = true, technical = codes))
                        when (v.matchesBackup) {
                            true -> add(Fact("Backup from this session", "Same seed", Tone.Caution))
                            false -> add(Fact("Backup from this session", "A different seed", null))
                            null -> Unit
                        }
                    }
                },
            )
        }
        verified?.let { v -> passwordFixNote(v.passwordFix)?.let { Notice(Tone.Caution, "Check your written password", it) } }
    }
}
