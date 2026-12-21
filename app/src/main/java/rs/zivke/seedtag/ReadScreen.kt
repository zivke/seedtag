// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import rs.zivke.seedtag.core.PasswordFix
import rs.zivke.seedtag.core.Protection
import rs.zivke.seedtag.core.SafetyStep
import rs.zivke.seedtag.core.SeedBox
import rs.zivke.seedtag.core.TagInfo

// ===================================================== verify / restore ===

/**
 * Verify and Restore are two steps, like Back up: 1 · type the password and scan, 2 · the result.
 * The password field and keyboard are gone once the password has done its job.
 */
@Composable
internal fun ReadScreen(vm: SeedTagViewModel, reveal: Boolean) {
    val result = vm.verifyResult?.takeIf { it.restored == reveal }
    if (result == null) ReadPasswordStep(vm, reveal) else ReadResultStep(vm, reveal, result)
}

@Composable
private fun ReadPasswordStep(vm: SeedTagViewModel, reveal: Boolean) {
    // Only the guidance scrolls; the password, keyboard and Scan button stay fixed at the bottom.
    StepScreen(
        bottom = {
            SecretField("Password", vm, PwField.Read, revealDefault = false, active = true) {}
            PasswordKeyboard(vm, PwField.Read)
            PrimaryButton("Scan tag", if (reveal) vm::scanForRestore else vm::scanForVerify, enabled = vm.passwordLength(PwField.Read) > 0)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StepHeader(
                1, 2,
                if (reveal) "Show the seed phrase" else "Check the tag",
                if (reveal) "Type the password, then scan the tag. The words will be shown on screen." else
                    "Type the password from your written copy, then scan the tag. The words stay hidden.",
            )
            NfcSpotLink(vm)
        }
        if (reveal) {
            Notice(
                Tone.Advice,
                "Only do this in private",
                "The words will be shown on screen. Make sure no one – and no camera – can see it.",
            )
        } else {
            Notice(
                Tone.Info,
                "What a check does",
                "It checks that the tag can be read, that your written password opens it and that it holds a valid " +
                    "seed – without ever showing the words.",
                "Type the password from your written copy, not from memory – that checks the copy too. You'll get ✓" +
                    (if (idsShown(vm)) " and the seed ID" else "") + ", and right after a backup, it also tells you " +
                    "whether the tag holds the seed you " +
                    "just wrote. Check every tag again every now and then (say, once a year) to make sure it still reads, " +
                    "and before you make it read-only.",
            )
        }
    }
}

@Composable
private fun ReadResultStep(vm: SeedTagViewModel, reveal: Boolean, result: VerifyResult) {
    val differs = result.matchesBackup == false
    // The result is at the top already. What's done further down (a copy, read-only, a write password) answers in a
    // dialog and changes its own section: the screen stays there rather than jumping back to the top.
    StepScreen(
        scrollToTop = false,
        bottom = { SecondaryButton(
                when {
                    reveal -> "Read another tag"
                    // The chip couldn't be read: the screen asks for this one again (board F34).
                    result.tagInfo?.checked == false -> "Check this tag again"
                    else -> "Check another tag"
                },
                vm::readAnother,
            ) },
    ) {
        Hero(
            if (differs) Tone.Caution else Tone.Success,
            when {
                differs -> "Not the backup you just wrote"
                reveal -> "Restored"
                else -> "Verified"
            },
            if (differs) {
                "Your password opens it, and the ${result.wordCount}-word seed phrase on it is complete, but it's a " +
                    "different seed from the backup written in this session."
            } else {
                "Your password opens it, and the ${result.wordCount}-word seed phrase on it is complete."
            },
        )
        val ids = idsShown(vm)
        val codes = !ids
        Facts(
            buildList {
                add(Fact("Seed ID", result.fingerprint, mono = true, technical = codes))
                result.tagText?.let(SeedBox::checkCodeOf)?.let { add(Fact("Tag check code", it, mono = true, technical = codes)) }
                add(
                    if (result.tagDifferences.isEmpty() && !result.memoryCompared) {
                        Fact("The tag's message", "Reads as SeedTag writes it – its memory couldn't be compared", technical = true)
                    } else if (result.tagDifferences.isEmpty()) Fact("The tag's message", "Exactly as SeedTag writes it", Tone.Success, technical = true)
                    else Fact("The tag's message", "Not as SeedTag writes it – see below", Tone.Caution),
                )
                result.tagInfo?.let { addAll(chipFacts(it)) }
                when (result.matchesBackup) {
                    true -> add(Fact("Backup from this session", "Same seed", Tone.Success))
                    false -> add(
                        Fact(
                            "Backup from this session",
                            "A different seed" + (if (ids) " (seed ID ${result.backupFingerprint})" else "") +
                                ". Check that you scanned the right tag.",
                            Tone.Caution,
                        ),
                    )
                    null -> Unit
                }
            },
        )
        passwordFixNote(result.passwordFix)?.let { Notice(Tone.Caution, "Check your written password", it) }
        if (result.tagDifferences.isNotEmpty()) TagDiffersNotice(result.tagDifferences)
        if (reveal) {
            val words = vm.restoredWords
            if (words != null) {
                WordGrid(words)
                DangerButton("Hide words", vm::hideRestored)
                Notice(
                    Tone.Caution,
                    "If your wallet shows no funds",
                    "These are only the seed's words. If your wallet also used a passphrase of its own (a \"25th word\", " +
                        "set in the wallet, not SeedTag's password), it isn't on the tag, and without it the wallet opens " +
                        "empty. A wallet can also look empty when the funds are under another account or address type – " +
                        "check its settings before you assume anything is lost.",
                )
            } else {
                Text(
                    "The words are hidden. To see them again, scan the tag once more.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Notice(
                Tone.Info,
                "What this means",
                "The tag reads correctly, and your password opens it – the ${result.wordCount}-word seed phrase on it is complete.",
                if (!ids) null else "The seed ID is the same for the same seed on any tag, with any password. It " +
                    "isn't secret and doesn't reveal the words. Compare it with the one shown after the backup – if they " +
                    "match, this tag holds that seed. It's SeedTag's own, not the fingerprint a wallet shows.",
            )
            val info = result.tagInfo
            val protection = info?.identity?.let { info.protection }
            if (info?.identity != null) WritePasswordSection(vm, info)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("A second tag")
                Text(
                    "Write this backup to another tag too, to keep somewhere else – the same text, so the same password " +
                        "opens it. No words or password needed. An identical copy gives away nothing more than one tag does. " +
                        "SeedTag scans the copy again, checks it and protects it against changes, as after a backup; it " +
                        "isn't made read-only.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SecondaryButton(COPY_BUTTON, vm::copyBackup)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel(if (info?.readOnly == true) "Read-only" else "Make it read-only")
                if (info?.readOnly == true) {
                    Text(
                        marked("This tag is read-only already – its data can never be rewritten or erased." + if (info.identity != null) {
                                " If making it read-only was cut short, part of it may still be missing (its settings, say). " +
                                    "**Make tag read-only** checks every part and finishes what's missing."
                            } else {
                                ""
                            }),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (info.identity != null && info.protection != Protection.ReadWrite) LockButton(vm)
                } else if (info?.unreadable == true) {
                    Text(
                        "Part of this tag can't be read, so SeedTag can't make it read-only. If you didn't put a password on it " +
                            "with another app, someone else may have – write a new backup to another tag.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (info?.checked == false) {
                    Text(
                        "Check the tag again, holding it still, to see what making it read-only would do on this tag.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        "Once you're sure, you can make the tag read-only. That's permanent – its data can never be rewritten or " +
                            "erased, and destroying the tag is then the only way to get rid of the backup. " +
                            if (info?.identity != null) {
                                "On this tag SeedTag also freezes its settings, so nobody can put a password on it either, and " +
                                    "it reads all of it back. Keep other backups."
                            } else {
                                "It doesn't stop someone who gets hold of the tag from locking it against reading with a " +
                                    "password of their own, so keep it where strangers can't reach it, and keep other backups."
                            },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (protection != Protection.ReadWrite) LockButton(vm)
                    else Text(
                        "Another app set a password on this tag for reading too, so SeedTag can't make it read-only.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        CloseSection(vm)
    }
}

/** Check a tag's button for a tag that isn't protected against changes (written before that was the default, say). */
internal const val PROTECT_BUTTON = "Protect it against changes"

/** Check a tag's button for a protected tag (board C2): proves it's this backup's password, puts a half-on one right. */
internal const val TEST_PROTECTION = "Test the protection"

/** A chip that refuses to show part of its memory ([TagInfo.unreadable]). */
internal const val UNREADABLE = "Part of this tag can't be read – another app may have put a password on it"

internal const val NOT_PROTECTABLE = // technical: the Chip fact
    "Not possible – SeedTag can give one only to an NTAG213, NTAG215 or NTAG216, or an NTAG21x lookalike that works like one"

/**
 * Verify's lines about the chip: whether it's read-only and protected against changes, in plain words; which chip it
 * is, its write password and its settings, technical.
 */
private fun chipFacts(info: TagInfo): List<Fact> {
    val readOnly = Fact("Read-only", "Yes – no phone can change or erase it", Tone.Success)
    // The tag moved away while its chip was read: not known, which is not the same as not possible.
    if (!info.checked) {
        return listOfNotNull(
            readOnly.takeIf { info.readOnly },
            Fact(PROTECTION, "Couldn't be checked – the tag moved too soon. Check it again, holding it still.", Tone.Caution),
            Fact("Chip", "Not identified on this tap (the tag left the field)", technical = true),
        )
    }
    if (info.unreadable) {
        return listOfNotNull(
            readOnly.takeIf { info.readOnly },
            Fact(PROTECTION, UNREADABLE, Tone.Caution),
            Fact("Chip", "Says it's an NTAG21x's size, and refuses READs of its last pages (PROT 1, most likely)", Tone.Caution, technical = true),
        )
    }
    val id = info.identity ?: return listOfNotNull(
        readOnly.takeIf { info.readOnly } ?: Fact(PROTECTION, "Not possible on this tag. The backup still works; keep the tag somewhere safe."),
        Fact("Chip", NOT_PROTECTABLE, technical = true),
    )
    return buildList {
        if (info.readOnly) add(readOnly)
        add(
            when (info.protection) {
                Protection.Off ->
                    if (info.readOnly) Fact(PROTECTION, "Not needed – the tag is read-only")
                    else Fact(PROTECTION, "No – any phone can change or erase the backup", Tone.Caution)
                Protection.Write -> when {
                    // Board C2: anything but SeedTag's own settings may leave part of the tag open to anyone.
                    !info.asSeedTagSets -> Fact(PROTECTION, "Only partly – part of the tag may be changed without a password", Tone.Caution)
                    info.proven -> Fact(PROTECTION, "Yes – changes need your password, reading doesn't", Tone.Success)
                    info.settingsLocked -> Fact(PROTECTION, "On, but not tested – changes need a password")
                    // Neutral (board E15): it says nothing yet about whose password it is.
                    else -> Fact(PROTECTION, "On, but not tested – changes need a password. **$TEST_PROTECTION**, below, checks that it's yours.")
                }
                Protection.ReadWrite -> Fact(PROTECTION, "Another app put a password on it, for reading too", Tone.Caution)
            },
        )
        add(
            when {
                id.genuine -> Fact("Chip", id.chip.label, technical = true)
                else -> Fact("Chip", "NTAG21x lookalike, not made by NXP – not officially supported", Tone.Caution, technical = true)
            },
        )
        add(
            when (info.protection) {
                Protection.Off -> Fact("Write password", "Off (AUTH0 past the last page)", technical = true)
                Protection.Write -> Fact(
                    "Write password",
                    "On for writes from page ${info.auth0} (PROT 0, AUTH0 %02Xh".format(info.auth0) +
                        (if (info.writesOnly) "" else ", AUTHLIM set") + (if (info.mirrorOn) ", mirror on" else "") + ")" +
                        (if (info.proven) ", this backup's PWD, tested" else ", whose PWD isn't tested yet"),
                    if (info.asSeedTagSets) null else Tone.Caution,
                    technical = true,
                )
                Protection.ReadWrite -> Fact("Write password", "On for reads and writes (PROT 1)", Tone.Caution, technical = true)
            },
        )
        if (info.settingsLocked) {
            add(
                if (info.protection == Protection.Off) Fact("Settings", "Frozen for good (CFGLCK) – nobody can put a password on it", technical = true)
                else Fact("Settings", "Frozen for good (CFGLCK) – its write password can't be changed", Tone.Caution, technical = true),
            )
        }
    }
}

/**
 * Verify's protection against changes: protect a tag that isn't (one written before protection by default, or left
 * unprotected), or, with technical details, remove it again.
 */
@Composable
private fun WritePasswordSection(vm: SeedTagViewModel, info: TagInfo) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel(PROTECTION)
        when (info.protection) {
            Protection.Off -> if (info.readOnly) {
                Text(
                    "The tag is read-only, so it doesn't need one – no phone can rewrite or erase it, with or without a " +
                        "password.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    "This tag isn't protected against changes – anyone who holds a phone to it could change or erase it. " +
                        "SeedTag can protect it with your password, as Back up does – then nobody can change or erase it " +
                        "without that password, and reading stays open to any phone. Unlike making it read-only, this can " +
                        "be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!info.settingsLocked) SecondaryButton(PROTECT_BUTTON, vm::requestProtect)
            }
            Protection.Write -> {
                Text(
                    marked(
                        when {
                            !info.asSeedTagSets ->
                                "The protection isn't on the way SeedTag switches it on, so part of the tag may be changed " +
                                    "without a password – a protection cut short leaves it like that, and so can another app. " +
                                    "**$TEST_PROTECTION** puts it right if it's your password; if it isn't, SeedTag can't " +
                                    "change it."
                            info.proven ->
                                "Nobody can change or erase the tag without your password. SeedTag removes the protection " +
                                    "by itself when you erase the tag, write a new backup over it or make it read-only."
                            else ->
                                "The tag has a password against changes. **$TEST_PROTECTION** checks, with one more scan, that " +
                                    "it's your password and that the tag refuses changes without it. $AT_HOME"
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!info.proven && !info.settingsLocked) {
                    SecondaryButton(TEST_PROTECTION, vm::testProtection)
                    TechNote(
                        "Without the password: a spare page, page 2 (lock bytes) and CFG0 must refuse a write of their own bytes; " +
                            "after PWD_AUTH with this backup's PWD (sent unencrypted), the spare page must take it. If CFG0 or " +
                            "CFG1 aren't as SeedTag sets them (AUTH0 02h, writes only, mirror off), the scan rewrites them " +
                            "first, and one more scan tests it.",
                    )
                }
                if (!info.settingsLocked && LocalTechnical.current) {
                    SecondaryButton("Remove write password", vm::unprotect)
                    TechNote(
                        "Switches the write password off (AUTH0 past the last page); PWD and PACK stay on the chip, unused. " +
                            "The password goes to the tag unencrypted, so do this where nobody could listen in with a " +
                            "radio receiver. Without it, anyone can change or erase the tag, or put their own password on it.",
                    )
                }
            }
            Protection.ReadWrite -> Text(
                "Another app set a password on this tag. SeedTag doesn't change it.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Says what had to be ignored in the typed password, so the user can fix their written copy. */
internal fun passwordFixNote(fix: PasswordFix): String? {
    val ignored = when (fix) {
        PasswordFix.None -> return null
        PasswordFix.Spaces -> "extra spaces"
        PasswordFix.Case -> "capital letters"
        PasswordFix.SpacesAndCase -> "extra spaces and capital letters"
    }
    return "The password only matched once $ignored were ignored. Make sure your written copy shows it exactly as it was set."
}
