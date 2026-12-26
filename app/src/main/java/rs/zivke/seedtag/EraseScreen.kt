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
                    PrimaryButton(
                        "Check password",
                        vm::checkErasePassword,
                        enabled = vm.passwordLength(PwField.Erase) > 0,
                    )
                    // A protected tag can't be erased without it.
                    if (c.protected) {
                        TextButton(onClick = vm::scanToErase, modifier = Modifier.fillMaxWidth()) {
                            Text("Scan another tag")
                        }
                    } else {
                        TextButton(onClick = vm::skipErasePassword, modifier = Modifier.fillMaxWidth()) {
                            Text("Don't check the password")
                        }
                    }
                }

                backup && verified == null && c.protected -> {
                    PrimaryButton("Type the backup's password", vm::checkErasePasswordFirst)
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
                    "Erasing removes everything on the tag for good and can't be undone. Erasing clears only this " +
                        "tag – if someone copied the backup earlier, that copy isn't touched. You don't have to " +
                        "erase an old backup to write a new backup – Back up overwrites the old backup, after asking " +
                        "you. A read-only tag can't be erased.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                NfcSpotLink(vm)
            }
        }
        when {
            c == null -> Steps(
                listOf(
                    "Scan the tag. This step only looks: SeedTag shows what's on the tag, and changes or deletes " +
                        "nothing.",
                    "If the tag holds a SeedTag backup, you can check the backup's password first, to be sure you " +
                        "erase the right backup. Without the password, SeedTag can tell that the tag holds a backup, " +
                        "but not which backup.",
                    "Erase the tag – SeedTag asks first, then you hold the same tag to the phone again. SeedTag " +
                        "refuses any other tag, and the same tag if the content has changed.",
                ),
            )

            typing -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Check the password", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Type the backup's password. The tag isn't scanned again – SeedTag checks the password against " +
                        "the backup from the first scan, and the words stay hidden.",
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
        !c.supported -> Triple(
            Tone.Caution,
            "Nothing to erase",
            "SeedTag can't use this kind of tag – there's no data on " +
                "the tag that SeedTag can read or write.",
        )

        !c.ndef -> Triple(
            Tone.Info,
            "Nothing to erase",
            "This tag is blank – the tag has never been set up, so there's no " +
                "data on the tag.",
        )

        !c.writable -> Triple(
            Tone.Caution,
            "Can't be erased",
            "This tag is read-only. If the tag was made read-only for good, nothing can rewrite or erase the tag. To " +
                "get rid of the data, destroy the tag (cut through the antenna and chip).",
        )

        c.protected && c.target == null -> Triple(
            Tone.Caution,
            "Can't be erased",
            "This tag is protected against changes with a password SeedTag can't work out, so the tag can't be erased.",
        )

        c.protected && verified != null -> Triple(
            Tone.Success,
            "Password checked",
            "Your password opens the backup, and the ${verified.wordCount}-word seed phrase is complete. Erasing " +
                "removes the tag's protection against changes first, then leaves the tag empty and unprotected, " +
                "ready to use again.${vm.radioAdvice}",
        )

        c.protected -> Triple(
            Tone.Caution,
            "A protected SeedTag backup",
            "Nobody can change or erase this backup without the backup's password. Type the password, and SeedTag " +
                "removes the protection while erasing the tag. If the password is lost, SeedTag can't erase this tag " +
                "– only destroying the tag gets rid of the backup (cut through the antenna and chip).",
        )

        verified != null -> Triple(
            Tone.Success,
            "Password checked",
            "Your password opens the backup, and the ${verified.wordCount}-word seed phrase is complete.",
        )

        c.content == TagContent.Backup -> Triple(
            Tone.Caution,
            "A SeedTag backup",
            "Erasing destroys the backup for good. Make sure the backup isn't your only copy of the seed. To be sure " +
                "you erase the right backup, check the password first.",
        )

        c.content == TagContent.NewerBackup -> Triple(
            Tone.Caution,
            "A backup from a newer SeedTag",
            "This version of SeedTag can't read the backup, so SeedTag can't check the password. Erasing destroys " +
                "the backup for good – make sure the backup isn't your only copy of the seed.",
        )

        c.malformed && c.target == null -> Triple(
            Tone.Caution,
            "Damaged data",
            "The tag's data can't be read, for example after a write or erase was cut short. This tag shows a new ID " +
                "at every scan, so SeedTag can't be sure of erasing the same tag.",
        )

        c.malformed -> Triple(
            Tone.Caution,
            "Damaged data",
            "The tag's data can't be read, for example after a write or erase was cut short. Erasing removes the " +
                "damaged data.",
        )

        c.content == TagContent.Other -> Triple(
            Tone.Info,
            "Other data",
            "Not a SeedTag backup. Erasing removes the data.",
        )

        else -> Triple(
            Tone.Info,
            "Empty",
            "There's no data on the tag. Erasing the tag anyway clears anything left over from before.",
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
                                Fact(
                                    "State",
                                    "Protected against changes (the backup's password removes the protection)",
                                    Tone.Caution,
                                )

                            c.protected -> Fact("State", "Protected against changes", Tone.Caution)

                            else -> Fact("State", "Can be erased")
                        },
                    )
                    // No password needed: a quick check that the tag still reads, unchanged (board B8, I13).
                    if (c.content == TagContent.Backup) {
                        c.text?.let(SeedBox::checkCodeOf)?.let {
                            add(Fact("Tag check code", it, mono = true, technical = codes))
                        }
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
        verified?.let { v ->
            passwordFixNote(v.passwordFix)?.let { Notice(Tone.Caution, "Check your written password", it) }
        }
    }
}
