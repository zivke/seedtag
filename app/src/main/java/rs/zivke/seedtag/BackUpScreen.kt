// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rs.zivke.seedtag.core.Bip39
import rs.zivke.seedtag.core.Guarded
import rs.zivke.seedtag.core.Rest
import rs.zivke.seedtag.core.SafetyLevel
import rs.zivke.seedtag.core.SafetyStep
import rs.zivke.seedtag.core.SeedBox
import rs.zivke.seedtag.core.TagCheck
import rs.zivke.seedtag.core.TagContent
import rs.zivke.seedtag.core.TagStep

// ============================================================= back up ===

private const val BACKUP_STEPS = 5

/** Board B7: the same backup to a second tag, from Done and from a Verify result. */
internal const val COPY_BUTTON = "Write a copy to another tag"

@Composable
internal fun BackupScreen(vm: SeedTagViewModel) {
    when (vm.step) {
        BackupStep.Tag -> TagStep(vm)
        BackupStep.Length -> LengthStep(vm)
        BackupStep.Words -> WordsStep(vm)
        BackupStep.Review -> ReviewStep(vm)
        BackupStep.Password -> PasswordStep(vm)
        BackupStep.Done -> DoneStep(vm)
    }
}

/** How to make a passphrase with coins or dice, as SAFETY-LEVELS.md has it: Paranoid's password step. */
internal const val DICE_PASSPHRASE =
    "For each of the 7 words: toss a coin 11 times (or roll a die – even counts as heads). Add up the heads' values: " +
        "the first toss is worth 1024, then 512, 256, 128, 64, 32, 16, 8, 4, 2, and the last 1. Add 1 to the total " +
        "and take that line of the English word list wallets make seed phrases from (english.txt in the bitcoin/bips " +
        "repository, or bip39-english.txt in SeedTag's source; a text editor shows line numbers). If a word comes up " +
        "twice, toss again for the second word. Type the words in lower case with one space between them – the " +
        "keyboard's suggestions complete each word. As strong as the generated passphrase."

/** The checklist item that comes right after "Read every screen carefully", and the About section. */
internal const val SPARE_PHONE_TITLE = "Safest on a spare phone"
internal const val SPARE_PHONE_SUMMARY =
    "Use SeedTag on a spare phone that's never online, not on the phone you use every day."
internal const val SPARE_PHONE_DETAILS =
    "SeedTag itself can't go online, but other apps on the same phone can. Malware among those apps could capture " +
        "the words you type for a backup, see the words SeedTag shows, or catch the password you type to check a tag " +
        "– and the password plus the tag is the seed. An everyday phone has many apps and accounts and is online " +
        "almost all the time, so malware can't be ruled out there.\n\nA spare phone that's never online removes that " +
        "risk – malware on a phone that's never online has no way to send anything out. Any old Android phone will " +
        "do; one with Android 14 or later guards the screen best. To prepare the spare phone, install all system " +
        "updates while the phone can still go online, then do a factory reset. In setup, skip Wi-Fi and don't add an " +
        "account, and take the SIM out. Copy SeedTag over by USB or an SD card instead of downloading it on the " +
        "phone, and leave **Developer options** off. From then on the spare phone never goes online. Keep the spare " +
        "phone in a drawer for the yearly check, and do a factory reset before the phone ever goes online again or " +
        "is given away.\n\nIf you don't have a spare phone, you can use your everyday phone after making sure the " +
        "phone is offline, but an everyday phone is less safe. The start page's airplane-mode line says how, under " +
        "**Learn more**."

internal const val CLOSE_SEEDTAG = "Close SeedTag"

/** What to do when done, for everyone: the start page's Nothing saved, About, the end of each task. */
internal const val CLOSE_ADVICE =
    "When you're done, tap **Close SeedTag** (**✕**, top right), then restart the phone before going back online."

/** Why Close SeedTag exists (board B4), for the technical layer only. */
internal const val CLOSE_DETAILS =
    "Leaving SeedTag clears what you typed or decrypted, but a few copies can't be cleared by an app – the password " +
        "as text while **Show** is on, text already drawn on the screen, the memory used to turn the password into a " +
        "key, and copies of the key inside Android's encryption. Those copies stay in SeedTag's memory until Android " +
        "ends SeedTag, which can take hours or days.\n\n**Close SeedTag** (**✕** at the top right, and at the end of " +
        "each task) ends SeedTag at once, and those copies go too. Even then, copies outside SeedTag, such as the " +
        "screen's graphics memory, and freed memory that hasn't been reused yet, can't be cleared by any app – " +
        "restart the phone before going back online."

internal const val DISCLAIMER =
    "SeedTag comes without any warranty, and SeedTag's developer is not responsible for any loss or damage resulting " +
        "from using SeedTag, including a lost seed or lost funds. You use SeedTag at your own risk.\n\nSeedTag is " +
        "beta software, still in development. SeedTag has only been tested with NXP's NTAG213 and NTAG215 tags – " +
        "other tag brands and types may not work as described. Before relying on a tag, back up to the tag, then " +
        "check the tag and show the words once, and always keep another copy of your seed phrase.\n\nBefore you " +
        "enter a seed, make sure this phone is free of malware – nobody but you can do that. SeedTag defends against " +
        "some attacks by other apps, but SeedTag can't stop every possible attack. If the phone is compromised, your " +
        "seed may be too."

@Composable
internal fun TagStep(vm: SeedTagViewModel) {
    val check = vm.tagCheck
    StepScreen(
        bottom = {
            when {
                check == null -> PrimaryButton("Scan tag", vm::scanToCheck)

                vm.typingOldPassword -> {
                    SecretField("The old backup's password", vm, PwField.Old, revealDefault = false, active = true) {}
                    PasswordKeyboard(vm, PwField.Old)
                    PrimaryButton("Check password", vm::checkOldPassword, enabled = vm.passwordLength(PwField.Old) > 0)
                    TextButton(onClick = vm::cancelOldPassword, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
                }

                check.replaceable && !vm.oldBackupUnlocked -> {
                    PrimaryButton(TYPE_OLD_PASSWORD, vm::typeOldPassword)
                    SecondaryButton("Check another tag", vm::scanToCheck)
                }

                check.replaceable -> {
                    PrimaryButton("Continue with this tag", vm::continueAfterCheck)
                    SecondaryButton("Check another tag", vm::scanToCheck)
                }

                check.usable && check.classic -> {
                    PrimaryButton("Check another tag", vm::scanToCheck)
                    SecondaryButton("Use this tag anyway", vm::continueAfterCheck)
                }

                check.usable -> {
                    PrimaryButton("Continue with this tag", vm::continueAfterCheck)
                    SecondaryButton("Check another tag", vm::scanToCheck)
                }

                else -> PrimaryButton("Check another tag", vm::scanToCheck)
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StepHeader(
                1,
                BACKUP_STEPS,
                "Check your tag",
                "First, SeedTag scans your tag to check whether the tag works, whether there's already data on the " +
                    "tag, and how many words fit. This step only looks: nothing on the tag is changed or deleted. " +
                    "Tap **Scan tag**, then hold the tag to the phone.${vm.radioAdvice}",
            )
            NfcSpotLink(vm)
        }
        if (check != null && !vm.typingOldPassword) {
            ScrollToResult { TagCheckResult(check, vm.otherMakerAnswer, vm.oldBackupUnlocked) }
        }
    }
}

/** The way to the NFC-spot finder, under the first step's heading of each task. */
@Composable
internal fun NfcSpotLink(vm: SeedTagViewModel) {
    Link("Not sure where to hold the tag? Find your NFC spot") { vm.page = Page.Antenna }
}

/** The result of the first Back up step: can this tag take a backup, and how many words. */
@Composable
private fun TagCheckResult(c: TagCheck, otherMakerAnswer: Boolean?, unlocked: Boolean) {
    val (title, hint) = when {
        !c.supported ->
            "This tag can't be used" to
                "This tag can't store data the way SeedTag needs. Use another tag (an NTAG215, for example)."

        !c.writable ->
            "This tag can't be used" to
                "This tag is read-only, so the tag can't take a backup. Use another tag."

        c.replaceable && unlocked ->
            "Password checked" to
                "The new backup will replace the old backup on this tag (SeedTag asks once more first), and the tag " +
                "is protected again with the new password."

        c.replaceable ->
            "This tag holds a protected backup" to
                "Nobody can change this tag without the backup's password. To write a new backup over the old " +
                "backup, tap **$TYPE_OLD_PASSWORD** and type the old backup's password – SeedTag then removes the " +
                "protection while writing. If you don't know the old backup's password, use another tag."

        c.protected ->
            "This tag can't be used" to
                "This tag is protected against changes with a password SeedTag can't work out, so the tag can't take " +
                "a backup. Use another tag."

        c.tooSmall -> "This tag is too small" to "Use a bigger tag (an NTAG215, for example)."

        c.classic ->
            "Another tag would be better" to
                "This is a MIFARE Classic tag. Many phones can't read MIFARE Classic at all, so when you need the " +
                "backup, your phone may not be able to read this tag. Use another tag (an NTAG213 or NTAG215, the " +
                "chips SeedTag has been tested with, for example), or use this tag only to practise."

        else -> "This tag works" to null
    }
    val good = (c.usable && !c.classic) || (c.replaceable && unlocked)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val t = colorsOf(if (good) Tone.Success else Tone.Caution)
            Box(Modifier.size(40.dp).background(t.container, CircleShape), contentAlignment = Alignment.Center) {
                Icon(
                    iconOf(if (good) Tone.Success else Tone.Caution),
                    null,
                    tint = t.accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        hint?.let {
            Text(
                marked(it),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (c.supported && c.writable) {
            Facts(
                buildList {
                    add(
                        Fact(
                            "Room",
                            c.capacity?.let { roomText(it) }
                                ?: "Not known yet – SeedTag checks again when writing the backup",
                            if (c.tooSmall) Tone.Caution else null,
                        ),
                    )
                    add(protectionFact(c, otherMakerAnswer))
                    c.capacity?.let { add(Fact("NDEF space", capacityText(it, c.estimated), technical = true)) }
                    add(
                        Fact(
                            "State",
                            if (c.ndef) {
                                "NDEF-formatted, read without problems"
                            } else {
                                "Blank – formatted when the backup is written"
                            },
                            technical = true,
                        ),
                    )
                    add(readOnlyFact(c))
                    when (c.content) {
                        TagContent.Backup -> add(
                            Fact(
                                "Holds",
                                "A SeedTag backup. A new backup would replace the old backup " +
                                    "(SeedTag asks first).",
                                Tone.Caution,
                            ),
                        )

                        TagContent.NewerBackup -> add(
                            Fact(
                                "Holds",
                                "A backup from a newer version of SeedTag, which this version can't read. A new " +
                                    "backup would replace the backup on the tag (SeedTag asks first). To read the " +
                                    "newer backup, update SeedTag.",
                                Tone.Caution,
                            ),
                        )

                        TagContent.Other -> add(
                            Fact(
                                "Holds",
                                "Other data, which the backup would replace (SeedTag asks first).",
                                Tone.Caution,
                            ),
                        )

                        TagContent.Empty -> add(Fact("Holds", "Nothing yet"))
                    }
                },
            )
        }
    }
}

/** Back up's tag check: whether the tag can be made read-only for good (in Check a tag). Technical. */
private fun readOnlyFact(c: TagCheck): Fact = when (c.canMakeReadOnly) {
    true -> Fact(
        "Read-only",
        "Can be made read-only for good, in **Check a tag** once the backup is written",
        technical = true,
    )

    false -> Fact("Read-only", "Can't be made read-only from this phone", technical = true)

    null -> Fact("Read-only", "Not known yet – the tag is blank", technical = true)
}

/**
 * Back up's tag check: whether SeedTag will protect the tag against changes as it writes the backup. [otherMakerAnswer]:
 * the user's answer for a chip that isn't NXP's ([Dialog.ConfirmUnprotected]).
 */
private fun protectionFact(c: TagCheck, otherMakerAnswer: Boolean?): Fact {
    val chip = c.chip
    val id = chip?.identity
    return when {
        chip == null && !c.ndef -> Fact(PROTECTION, "Known once the backup is written – the tag is blank")

        chip == null -> Fact(PROTECTION, "Not known")

        chip.unreadable -> Fact(PROTECTION, "$UNREADABLE. Use another tag.", Tone.Caution)

        id == null -> Fact(PROTECTION, "Not possible on this tag. The backup still works; keep the tag somewhere safe.")

        c.protected -> Fact(PROTECTION, "Already on", Tone.Caution)

        chip.settingsLocked -> Fact(PROTECTION, "Not possible – this tag's settings are frozen for good", Tone.Caution)

        !id.genuine -> when (otherMakerAnswer) {
            true -> Fact(PROTECTION, "Yes, as you chose, though the chip isn't original", Tone.Caution)
            false -> Fact(PROTECTION, "No, as you chose – anyone could change or erase the backup", Tone.Caution)
            null -> Fact(PROTECTION, "Not an original chip – SeedTag asks before protecting the tag", Tone.Caution)
        }

        else -> Fact(PROTECTION, "Yes – SeedTag protects the tag right after writing")
    }
}

/** The fact and the switch about [TagRequest.Finish]'s protection. */
internal const val PROTECTION = "Protection against changes"

/** How long a backup a tag of [bytes] takes, in plain words. */
internal fun roomText(bytes: Int): String = when (val max = SeedBox.maxWordsFor(bytes)) {
    null -> "Too small for any backup"
    24 -> "Enough for a backup of any length"
    else -> "Enough for a backup of up to $max words"
}

/** How much a tag holds, in words of backup. [estimated]: a blank tag's size, from its chip. */
internal fun capacityText(bytes: Int, estimated: Boolean): String {
    val size = (if (estimated) "about " else "") + "$bytes bytes"
    val max = SeedBox.maxWordsFor(bytes)
    return when (max) {
        null -> "$size – too small for any backup (12 words need ${SeedBox.ndefBytesFor(12)} bytes)."
        24 -> "$size – room for a backup of any length (24 words need ${SeedBox.ndefBytesFor(24)} bytes)."
        else -> "$size – room for a backup of up to $max words (24 words need ${SeedBox.ndefBytesFor(24)} bytes)."
    }
}

@Composable
private fun LengthStep(vm: SeedTagViewModel) {
    StepScreen(bottom = { SecondaryButton("Use another tag", vm::checkAnotherTag) }) {
        StepHeader(
            2,
            BACKUP_STEPS,
            "How many words?",
            "Choose the number of words in your seed phrase. The keypad stops once that many are entered.",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Bip39.validWordCounts.sorted().forEach { n ->
                // Can't pick fewer words than are already entered (after Back from the keypad), nor
                // more than the checked tag holds.
                LengthTile(n, enabled = n >= vm.words.size && vm.fitsTag(n), Modifier.weight(1f)) { vm.chooseLength(n) }
            }
        }
        vm.tagCheck?.let { c ->
            val max = c.maxWords
            Text(
                when {
                    max != null && max < 24 ->
                        "This tag has room for up to $max words. Longer phrases need a bigger tag."

                    c.capacity == null -> "This tag's size is checked again when the backup is written."

                    else -> "This tag has room for a phrase of any length."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Notice(
            Tone.Caution,
            "Only the words are stored",
            "If your wallet also uses a passphrase of its own (a \"25th word\", set in the wallet), SeedTag doesn't " +
                "store that wallet passphrase – back up the wallet passphrase separately, or the words alone won't " +
                "restore your funds. SeedTag's own password, set later, is something else. Only the usual English " +
                "seed phrases of 12 to 24 words work, not Electrum, Shamir (SLIP-39) or Monero phrases.",
        )
    }
}

@Composable
private fun LengthTile(n: Int, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(84.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            Modifier.alpha(if (enabled) 1f else 0.35f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("$n", style = MaterialTheme.typography.headlineSmall)
            Text(
                "words",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WordsStep(vm: SeedTagViewModel) {
    val scroll = rememberScrollState()
    // Keep the word being typed in view as the grid grows (not while an earlier word is typed again).
    LaunchedEffect(scroll.maxValue) { if (vm.retyping == null) scroll.scrollTo(scroll.maxValue) }
    StepScreen(
        scroll = scroll,
        scrollToTop = false,
        bottom = {
            WordStatus(vm)
            // Fixed height, so the keypad doesn't jump when the suggestions appear or disappear.
            Suggestions(vm.suggestions, vm::pickWord)
            Keypad(onLetter = vm::typeLetter, onBackspace = vm::backspace, onBackspaceHeld = vm::backspaceLetter)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = vm::backToLength) { Text("Back") }
                TextButton(onClick = vm::requestClearWords, enabled = vm.words.isNotEmpty()) { Text("Clear") }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = vm::toReviewStep,
                    enabled = vm.retyping == null && vm.mnemonicStatus is MnemonicStatus.Valid,
                    modifier = Modifier.height(48.dp),
                ) {
                    Text("Next")
                }
            }
        },
    ) {
        StepHeader(
            3,
            BACKUP_STEPS,
            "Enter your ${vm.wordCount} words",
            "Type on the keypad and tap the matching word, or type the word out in full. The system keyboard and " +
                "clipboard are never used.",
            compact = true,
        ) {
            Link(if (vm.hideWords) "Show words" else "Hide words") { vm.hideWords = !vm.hideWords }
        }
        // While the words are hidden, so are the letters being typed (the suggestions show the candidates).
        val current = if (vm.hideWords) "•".repeat(vm.prefixLength) else vm.revealPrefix()
        WordGrid(
            vm.words,
            current = current,
            hidden = vm.hideWords,
            max = vm.wordCount,
            retyping = vm.retyping,
            onTap = vm::retypeWord,
        )
        if (vm.words.isNotEmpty() && vm.retyping == null) {
            Text(
                "A wrong word? Tap the wrong word to type that word again.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        (vm.mnemonicStatus as? MnemonicStatus.Invalid)?.detail?.let { TechNote(it) }
    }
}

/**
 * Where the typing is, right above the keypad, so it's in view whatever the words above are scrolled to (board F21).
 * Announced as it changes (board B28), and never naming a word: one is given by its number.
 */
@Composable
private fun WordStatus(vm: SeedTagViewModel) {
    val again = vm.retyping
    val status = vm.mnemonicStatus
    val colors = MaterialTheme.colorScheme
    val (text, color) = when {
        vm.wordNeedsTap ->
            "That's already a word. If that's your word, tap the word below; if not, go on typing." to
                colors.primary

        again != null -> "Typing word ${again + 1} again" to colors.primary

        status is MnemonicStatus.Invalid -> status.reason to colors.error

        status is MnemonicStatus.Valid -> "Valid ${status.count}-word phrase" to LocalExtra.current.success

        else -> "${vm.words.size} of ${vm.wordCount} words" to colors.onSurfaceVariant
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = color,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (again != null) Link("Keep the word", onClick = vm::keepWord)
    }
}

/**
 * Check your words (board B6): the whole phrase, to compare with the written seed before it's encrypted. The
 * checksum can't catch a wrong word that's another BIP39 word, and nothing after this step can either: Verify
 * and Restore check the tag against what was entered here. *They match* needs the words shown.
 */
@Composable
private fun ReviewStep(vm: SeedTagViewModel) {
    StepScreen(
        bottom = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = vm::backToWords) { Text("Fix a word") }
                Spacer(Modifier.weight(1f))
                Button(onClick = vm::toPasswordStep, enabled = !vm.hideWords, modifier = Modifier.height(48.dp)) {
                    Text("All words match")
                }
            }
        },
    ) {
        StepHeader(
            4,
            BACKUP_STEPS,
            "Check your words",
            "Compare every word with your written seed, one by one and in order, before SeedTag encrypts the phrase.",
            compact = true,
        ) {
            Link(if (vm.hideWords) "Show words" else "Hide words") { vm.hideWords = !vm.hideWords }
        }
        WordGrid(vm.words, hidden = vm.hideWords, max = vm.wordCount, onTap = vm::fixWord)
        if (vm.hideWords) {
            Text(
                marked(
                    "Tap **Show words** to compare the words – **All words match** works only while the words are " +
                        "shown. Make sure nobody can see the screen.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Notice(
            Tone.Info,
            "Why check the words?",
            "SeedTag notices most typos, but not all – a wrong word that's also on the word list gets through about " +
                "once in 16 times with 12 words, once in 256 with 24.",
            "If a wrong word gets through, the backup holds a different seed. Every check after this would still " +
                "pass, because **Check a tag** and **Show the seed phrase on a tag** compare the tag with what you " +
                "entered here, so you'd only find out when you need the seed. Tap a wrong word to type just that " +
                "word again, or **Fix a word** to go back to the keypad with every word kept.",
        )
    }
}

/** Completions above a keyboard; fixed height, so the keys don't jump. */
@Composable
internal fun Suggestions(words: List<String>, onPick: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(40.dp).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        words.forEach { w ->
            SuggestionChip(
                onClick = { onPick(w) },
                label = { Text(w, style = MaterialTheme.typography.bodyLarge) },
                shape = MaterialTheme.shapes.small,
                colors = SuggestionChipDefaults.suggestionChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
                border = null,
            )
        }
    }
}

/** What a screen reader says for one cell of [WordGrid]: a hidden word or hidden letters only by count. */
private fun wordCellSpoken(
    n: Int,
    shown: String,
    typing: Boolean,
    hidden: Boolean,
    current: String?,
    again: Boolean = false,
): String = when {
    typing && again && hidden ->
        "Word $n, typing the word again, " +
            hiddenLength(current.orEmpty().length).replace("character", "letter")

    typing && again -> if (current.isNullOrEmpty()) {
        "Word $n, typing the word again, nothing typed yet"
    } else {
        "Word $n, typing the " +
            "word again: $current"
    }

    typing && hidden -> "Word $n, " + hiddenLength(current.orEmpty().length).replace("character", "letter")

    typing -> if (current.isNullOrEmpty()) "Word $n, nothing typed yet" else "Word $n, typed so far: $current"

    hidden -> "Word $n, hidden"

    else -> "Word $n, $shown"
}

/**
 * The seed words, numbered. Three to a row, or fewer when the longest BIP39 word (8 letters, with the typing
 * cursor) wouldn't fit at the user's font size (board B26): a seed word is never clipped. Cells grow with the font.
 * With [onTap], each entered word can be tapped (to type it again); [retyping] is the one being typed again, which
 * shows [current] in its place instead of a new cell at the end.
 */
@Composable
internal fun WordGrid(
    words: List<String>,
    current: String? = null,
    hidden: Boolean = false,
    max: Int = 24,
    retyping: Int? = null,
    onTap: ((Int) -> Unit)? = null,
) {
    // Same mask for every word, so it doesn't give away word lengths.
    val cells = words.mapIndexed { i, w ->
        if (i == retyping && current != null) {
            Triple(i + 1, "$current▏", true)
        } else {
            Triple(i + 1, if (hidden) "••••••" else w, false)
        }
    } +
        if (current != null && retyping == null && words.size < max) {
            listOf(Triple(words.size + 1, "$current▏", true))
        } else {
            emptyList()
        }
    val wordStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp)
    val numberStyle = MaterialTheme.typography.labelSmall
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // Monospace: every 8-letter word is as wide as this one.
    val wordWidth = with(density) { measurer.measure("abcdefgh▏", wordStyle).size.width.toDp() }
    val numberWidth = with(density) { maxOf(20.dp, measurer.measure("24", numberStyle).size.width.toDp() + 6.dp) }
    val gap = 6.dp
    BoxWithConstraints {
        val cell = numberWidth + wordWidth + 20.dp // + the horizontal padding
        val perRow = ((maxWidth + gap) / (cell + gap)).toInt().coerceIn(1, 3)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            cells.chunked(perRow).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { (n, w, typing) ->
                        val tap = onTap?.takeIf { n <= words.size }
                        val again = typing && n - 1 == retyping
                        val inView = remember { BringIntoViewRequester() }
                        // A phrase of 24 words doesn't all fit (board F21).
                        if (again) LaunchedEffect(n) { inView.bringIntoView() }
                        Row(
                            Modifier.weight(1f)
                                .bringIntoViewRequester(inView)
                                .heightIn(min = 44.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .then(
                                    if (typing) {
                                        Modifier.border(
                                            1.5.dp,
                                            MaterialTheme.colorScheme.primary,
                                            MaterialTheme.shapes.small,
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .then(if (tap != null) Modifier.clickable { tap(n - 1) } else Modifier)
                                // Read as one, and only what's shown: a hidden word isn't spelled out by its dots (board B28).
                                .clearAndSetSemantics {
                                    contentDescription = wordCellSpoken(n, w, typing, hidden, current, again)
                                    if (tap != null) {
                                        role = Role.Button
                                        onClick(if (again) "keep word $n" else "type word $n again") {
                                            tap(n - 1)
                                            true
                                        }
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "$n",
                                style = numberStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(numberWidth),
                                maxLines = 1,
                            )
                            Text(w, style = wordStyle, maxLines = 1, softWrap = false)
                        }
                    }
                    repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun PasswordStep(vm: SeedTagViewModel) {
    // A generated passphrase can't be edited (board B30): while it's shown, there's nothing to type into.
    val typing = !(vm.generatedPassphrase && vm.passwordField == PwField.Password)
    StepScreen(
        bottom = {
            if (typing) PasswordKeyboard(vm, vm.passwordField)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = vm::requestBackToReview) { Text("Back") }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = vm::encryptAndWrite,
                    enabled = vm.passwordLength(PwField.Password) > 0 && vm.passwordsMatch,
                    modifier = Modifier.height(48.dp),
                ) { Text("Encrypt & write tag") }
            }
        },
    ) {
        StepHeader(5, BACKUP_STEPS, "Set a password", compact = true)
        Notice(
            Tone.Caution,
            "This password is the only key",
            "Anyone who finds the tag can try passwords offline, without limit. And if you lose the password, " +
                "nothing can open the tag – not SeedTag, not the developer, nobody. SeedTag couldn't change or erase " +
                "the tag any more either – the tag's protection comes from this password.",
            (
                if (vm.adviceLevel?.has(SafetyStep.OwnPassphrase) == true) {
                    "A 7-word passphrase is strongly recommended – at " +
                        "this level, a passphrase you made yourself with coins or dice. "
                } else {
                    "A generated 7-word passphrase is " +
                        "strongly recommended. "
                }
                ) +
                "Write the password down twice, label both copies \"SeedTag password\" and keep the copies and the " +
                "tag in different places" +
                (
                    if (vm.adviceLevel?.has(SafetyStep.CopiesApart) == true) {
                        " (at this level, each copy in a separate place)"
                    } else {
                        ""
                    }
                    ) +
                ". There's no reset and no recovery – keep the copies safe, and keep another backup of the seed " +
                "itself. If the copies go missing, assume that someone found the copies – move the funds to a new " +
                "seed, and destroy the old tags, which nothing can erase without the password.",
        )
        // Paranoid and Maximum (SAFETY-LEVELS.md): a passphrase no app had a hand in.
        if (vm.adviceLevel?.has(SafetyStep.OwnPassphrase) == true && !vm.generatedPassphrase) {
            Notice(
                Tone.Advice,
                "At this level: your own passphrase",
                "A passphrase SeedTag generates is only as trustworthy as this build of SeedTag. Make 7 words with " +
                    "coins or dice instead, and type your own words here; SeedTag rates a password of words from the " +
                    "list as made that way. If your passphrase isn't ready, close SeedTag, make the passphrase first " +
                    "and start again – SeedTag clears what you typed after a few idle minutes anyway.",
                DICE_PASSPHRASE,
            )
        }
        FilledTonalButton(
            onClick = vm::generatePassphrase,
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Text(if (vm.generatedPassphrase) "Generate a different passphrase" else "Generate a 7-word passphrase")
        }
        // While Repeat is typed, the passphrase is hidden: it's typed back from the written copy, which
        // checks that copy.
        val copying = vm.generatedPassphrase && vm.passwordField == PwField.Repeat
        if (vm.generatedPassphrase) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val on = MaterialTheme.colorScheme.onPrimaryContainer
                    if (copying) {
                        Text(
                            "Now type the passphrase from your written copy",
                            style = MaterialTheme.typography.labelLarge,
                            color = on,
                        )
                        Text(
                            marked(
                                "The passphrase is hidden, so that **Repeat password** checks what you wrote down, " +
                                    "not the screen. If the two don't match, your written copy has a mistake – " +
                                    "correct the copy before writing the tag. **Show the passphrase again** clears " +
                                    "what you've typed here, so you type the passphrase from your copy once more.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = on.copy(alpha = 0.8f),
                        )
                        Link("Show the passphrase again") { vm.showPassphraseAgain() }
                    } else {
                        Text(
                            "Write this passphrase down now and label the paper \"SeedTag password\"",
                            style = MaterialTheme.typography.labelLarge,
                            color = on,
                        )
                        Text(
                            vm.revealPassword(PwField.Password),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = on,
                        )
                        Text(
                            "This passphrase is made of the same kind of words as a seed phrase, but isn't a seed " +
                                "phrase. Label the passphrase so that nobody – neither you nor your heirs – mistakes " +
                                "the passphrase for the seed, and keep the passphrase in a different place from the " +
                                "tag and the seed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = on.copy(alpha = 0.8f),
                        )
                        Button(onClick = { vm.passwordField = PwField.Repeat }, modifier = Modifier.fillMaxWidth()) {
                            Text("I've written the passphrase down")
                        }
                    }
                    Link("Type my own password instead", color = on, onClick = vm::requestOwnPassword)
                }
            }
        }
        // A generated passphrase: no Show (during Repeat it would put it on screen to copy from), and the
        // field can't be selected for typing.
        SecretField(
            "Password",
            vm,
            PwField.Password,
            revealDefault = vm.generatedPassphrase && !copying,
            active = vm.passwordField == PwField.Password && !vm.generatedPassphrase,
            canReveal = !vm.generatedPassphrase,
        ) {
            if (!vm.generatedPassphrase) vm.passwordField = PwField.Password
        }
        if (vm.passwordLength(PwField.Password) > 0) {
            StrengthMeter(vm.passwordBits, vm.generatedPassphrase, vm.passwordCountsAsDice, vm.passwordIsWords)
        }
        if (vm.passwordHasStraySpaces) {
            Text(STRAY_SPACES, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        SecretField(
            if (vm.generatedPassphrase) "Repeat password (from your written copy)" else "Repeat password",
            vm,
            PwField.Repeat,
            revealDefault = vm.generatedPassphrase,
            active = vm.passwordField == PwField.Repeat,
        ) {
            vm.passwordField = PwField.Repeat
        }
        if (vm.passwordLength(PwField.Repeat) > 0 && !vm.passwordsMatch) {
            Text(
                "The passwords don't match",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (vm.passwordLength(PwField.Password) > 0 && vm.passwordSharesSeedWords) {
            Notice(
                Tone.Caution,
                "The password uses words from your seed",
                "Anyone who sees the password learns part of the seed. Choose different words.",
            )
        }
        if (vm.showTechnical) ProtectSwitch(vm)
    }
}

/** Technical details only: Back up's protection against changes, on by default; off asks first. */
@Composable
private fun ProtectSwitch(vm: SeedTagViewModel) {
    Row(
        Modifier.fillMaxWidth().toggleable(
            vm.protectBackup,
            role = Role.Switch,
            onValueChange = vm::switchProtectBackup,
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(PROTECT_SWITCH, style = MaterialTheme.typography.titleSmall)
            Text(
                // technical: the switch shows only with technical details on.
                "A write password (NTAG21x PWD and PACK, AUTH0 from page 2, writes only) from the backup's key, " +
                    "switched on after the write and tested on the last tap. Reading stays open.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = vm.protectBackup, onCheckedChange = null)
    }
}

internal const val PROTECT_SWITCH = "Protect the tag against changes"

/**
 * Three bars and a line. Only the generated passphrase ([generated]) is called strong: for a typed
 * password the estimate is an upper bound, since it can't recognise a well-known phrase.
 */
@Composable
private fun StrengthMeter(bits: Int, generated: Boolean, dice: Boolean, words: Boolean = false) {
    val x = LocalExtra.current
    val (level, msg, color) = when {
        generated -> Triple(3, "Strong · ≈$bits bits · generated at random", x.success)

        // Board B7: a generated passphrase retyped for another tag is as strong as it was.
        bits < 50 && words -> Triple(
            1,
            "Weak if you chose these words yourself · ≈$bits bits. If SeedTag generated this passphrase earlier (for " +
                "another tag of the same seed, say), the passphrase is as strong as before.",
            MaterialTheme.colorScheme.error,
        )

        bits < 50 -> Triple(
            1,
            "Weak · ≈$bits bits · can be cracked offline. Use a passphrase.",
            MaterialTheme.colorScheme.error,
        )

        // Paranoid and Maximum: BIP39 words only, rated as chosen with coins or dice (SAFETY-LEVELS.md).
        dice -> Triple(
            2,
            "≈$bits bits if you chose the words with coins or dice, as this level asks. SeedTag can't check how the " +
                "words were chosen – words you picked yourself are far weaker.",
            x.fair,
        )

        else -> Triple(
            2,
            "≈$bits bits at most · SeedTag can't rate a password you chose – well-known phrases, quotes, names and " +
                "dates are much weaker than people think. The generated passphrase is safer.",
            x.fair,
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(3) { i ->
                Box(
                    Modifier.weight(1f).height(4.dp).background(
                        if (i < level) color else MaterialTheme.colorScheme.outlineVariant,
                        CircleShape,
                    ),
                )
            }
        }
        Text(msg, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

@Composable
private fun DoneStep(vm: SeedTagViewModel) {
    val guarded = vm.backupGuarded
    StepScreen(
        bottom = {
            // Not tested: the same button goes on where the scans ended, as long as the password is still there.
            if (guarded == null || (guarded == Guarded.Untested && vm.canProtect)) {
                PrimaryButton(CHECK_BACKUP, vm::checkBackup)
            }
            SecondaryButton(COPY_BUTTON, vm::copyBackup, enabled = vm.writtenText != null)
            SecondaryButton("Back up another seed", vm::startOver)
        },
    ) {
        when (guarded) {
            null -> Hero(
                Tone.Caution,
                "Backup written, not checked yet",
                "The backup is on the tag and was read back, but the scans that check the backup again and protect " +
                    "the tag didn't happen. Tap **$CHECK_BACKUP** and hold the same tag to the phone, as often as " +
                    "SeedTag asks.",
            )

            Guarded.Protected -> Hero(
                Tone.Success,
                "Backup done",
                "Written, scanned again and checked, and protected against changes – nobody can change or erase the " +
                    "backup without your password. Any phone with SeedTag can read the tag.",
            )

            else -> Hero(
                Tone.Success,
                "Backup done",
                "Written, scanned again and checked – your password opens the backup.",
            )
        }
        guarded?.let { GuardedNotice(it) }
        when (vm.backupRest) {
            Rest.Interrupted -> {
                Notice(
                    Tone.Caution,
                    "Old data may still be on the tag",
                    "The backup is written and checked, but the tag moved away while SeedTag was clearing older " +
                        "data, so some old data may still be on the tag. Tap **Clear old data** and hold the same " +
                        "tag still.",
                )
                SecondaryButton("Clear old data", vm::clearRest)
            }

            Rest.NotPossible -> {
                Notice(
                    Tone.Info,
                    "Old data may still be on the tag",
                    "Older data may still be in this tag's memory – SeedTag can clear old data only on some kinds of " +
                        "tag, and not on this kind. If this tag ever held something nobody should read (a seed in " +
                        "plain text, say), use a new tag instead.",
                )
                TechNote(
                    "SeedTag zeroes the data area after the terminator TLV only on NFC Forum Type 2 tags (NTAG, " +
                        "MIFARE Ultralight and compatible chips) whose memory layout SeedTag can be sure of.",
                )
            }

            Rest.Cleared, null -> Unit
        }
        val codes = idsShown(vm)
        vm.backupFingerprint?.takeIf { codes }?.let {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Facts(
                    listOfNotNull(
                        Fact("Seed ID", it, mono = true),
                        vm.writtenText?.let(SeedBox::checkCodeOf)?.let { code ->
                            Fact("Tag check code", code, mono = true)
                        },
                    ),
                )
                val computer = vm.adviceLevel?.let { l -> l >= SafetyLevel.Paranoid } == true
                Text(
                    marked(
                        "Neither is secret. If the backup is intact, **Check a tag** shows the same seed ID. The " +
                            "seed ID is SeedTag's own, not the fingerprint a wallet shows. Write the tag check code " +
                            "on the tag's label or with your written password" +
                            (
                                if (computer) {
                                    " – if someone ever types the tag's text into SeedTag's computer tool, the tool " +
                                        "shows the code before asking for the password, and a different code means a " +
                                        "typo, not a wrong password."
                                } else {
                                    "."
                                }
                                ),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        TechNote(
            "The tag holds one NDEF Text record (language \"en\") – the Base64 of 0x01 | salt | nonce | AES-256-GCM " +
                "of the seed's entropy, the key from Argon2id (t=3, 64 MiB) of your password; salt and nonce are " +
                "worked out from the seed and password. The write read the record back and compared every byte, also " +
                "raw page by page; the next tap compared every byte again on a fresh read" +
                (
                    if (guarded == Guarded.Protected) {
                        " and set the write password: PWD and PACK from an HMAC of the AES key, PROT 0, AUTHLIM 0, " +
                            "AUTH0 02h. The last tap, after the chip had restarted, checked that a spare page, the " +
                            "lock bytes' page and CFG0 refuse a write (of their own bytes) without the password, and " +
                            "accept the write with the password. The password goes to the tag unencrypted whenever " +
                            "it's set, tested or removed."
                    } else {
                        "."
                    }
                    ) +
                " FORMAT.md has the details; python3 -I -S seedtag.py verify checks the text on a computer.",
        )
        // No advice: no next steps.
        vm.adviceLevel?.let { level ->
            SectionLabel("Next steps · ${level.title}")
            Steps(nextSteps(level))
            if (level.has(SafetyStep.SeedtagPyVerify)) {
                TechNote(
                    "The computer tool is tools/seedtag.py: python3 -I -S seedtag.py verify <text> (seed ID, the " +
                        "text exactly as SeedTag writes it, salt and nonce worked out from the seed and password), " +
                        "python3 -I -S seedtag.py check <dump.nfc> (every page of an NTAG213/215/216 or lookalike), " +
                        "python3 -I -S seedtag.py decrypt --builtin <text> (standard library only).",
                )
            }
        }
        CloseSection(vm)
    }
}

/** Done's next steps for [level], in the order to do them (SAFETY-LEVELS.md has the same, to tick off). */
private fun nextSteps(level: SafetyLevel): List<String> = buildList {
    fun has(step: SafetyStep) = level.has(step)
    if (has(SafetyStep.RestoreAndCompare)) {
        add(
            "Once, in **Show the seed phrase on a tag**, show the words and compare the words with your written seed " +
                "again – a match proves that the tag gives back exactly your seed.",
        )
    }
    if (has(SafetyStep.GenuineNxp)) {
        add(
            "Use an original NXP tag – this level asks for an original. SeedTag says so when a tag isn't original " +
                "(*$NOT_ORIGINAL*).",
        )
    }
    if (has(SafetyStep.SeedtagPyVerify)) {
        add(
            "On an offline computer, check the tag's text with SeedTag's computer tool (README, " +
                "*Recovering on a computer*) – the tool must show the same seed ID and say that nothing could be " +
                "hidden in the text.",
        )
    }
    if (has(SafetyStep.DumpCheck)) {
        add(
            "Read the tag's whole memory with NFC Tools on any other phone, not the spare one " +
                "(**OTHER › Read memory**, then **Export .nfc**), in airplane mode, and check the export with " +
                "SeedTag's computer tool – nothing else may be on the tag. Delete the export from the phone before " +
                "going back online.",
        )
    }
    if (has(SafetyStep.NoteCodes)) {
        add(
            "Write the tag check code on the tag's label, and the tag check code and the seed ID on the heir sheet " +
                "(HEIR-SHEET.md).",
        )
    }
    if (has(SafetyStep.MakeReadOnly)) {
        add(
            "Only after all that, tap **Make tag read-only** in **Check a tag**. Read-only is permanent, and a " +
                "read-only tag needs no password that a radio receiver nearby could pick up.",
        )
    }
    when {
        has(SafetyStep.ThreeTags) -> add(
            "Make two more tags with **$COPY_BUTTON**, and keep the three in three different places.",
        )

        has(SafetyStep.SecondTag) -> add(
            "For a second tag kept somewhere else, tap **$COPY_BUTTON** – the same backup, the same password.",
        )
    }
    add(
        "Keep the tags and the two written copies of the password in different places" +
            (if (has(SafetyStep.CopiesApart)) " (at this level, each copy in a separate place)," else ",") +
            " and a copy of the seed itself on metal or paper somewhere else again – NFC chips can fail. Anyone who " +
            "finds that copy has your seed; the app Seedcoy can disguise that copy (see *$SEEDCOY_TITLE* in About).",
    )
    if (has(SafetyStep.Shielded)) {
        add(
            "Keep the tags in a metal box or shielding sleeve, and don't carry the tags around.",
        )
    }
    if (has(SafetyStep.HeirSheet)) {
        add(
            "Fill in the heir sheet, so whoever has to recover the seed knows what the tag is and " +
                "where the pieces are.",
        )
    }
    if (has(SafetyStep.ToolOnTwoMedia)) {
        add(
            "Keep SeedTag's computer tool on two media (printed, and on a USB stick), with its SHA-256 on the heir " +
                "sheet – with Python, that tool is all anyone needs to recover the tag, even if the SeedTag app and " +
                "website are gone.",
        )
    }
    if (has(SafetyStep.YearlyVerify)) add("Check every tag again once a year, in **Check a tag**.")
    if (has(SafetyStep.NeverOnline)) {
        add(
            "Keep this phone offline in a drawer, with SeedTag on it, for the yearly check.",
        )
    }
    if (has(SafetyStep.RecoveryDrill)) {
        add(
            "Rehearse the recovery once. On an offline computer, open a tag's text with SeedTag's computer tool and " +
                "your written password, and check that the tool gives the words of your written seed. Then close the " +
                "terminal window.",
        )
    }
}

/** What Back up's last tap found, when the tag isn't protected: why, and what that means. */
@Composable
private fun GuardedNotice(g: Guarded) {
    when (g) {
        Guarded.Protected -> Unit

        Guarded.NotPossible -> Notice(Tone.Info, "Not protected against changes", NOT_PROTECTABLE_PLAIN)

        Guarded.Declined -> Notice(
            Tone.Caution,
            "Not protected against changes",
            "As you chose. $UNPROTECTED_MEANS $READ_ONLY_WAY_OUT",
        )

        Guarded.Untested -> Notice(Tone.Info, "Protection on, not tested yet", UNTESTED)

        Guarded.Partly -> Notice(Tone.Caution, PARTLY_PROTECTED, PARTLY)

        Guarded.NotEnforced -> Notice(Tone.Caution, PROTECTION_FAILED, NOT_ENFORCED)

        Guarded.NotEnforcedOn -> Notice(Tone.Caution, PROTECTION_FAILED, NOT_ENFORCED_ON)

        Guarded.NotYet -> Notice(Tone.Caution, "Not protected against changes yet", NOT_YET)
    }
}

internal const val CHECK_BACKUP = "Check the tag"

/** Back up's first step, for a protected backup on the tag: its password lets the new backup replace it. */
internal const val TYPE_OLD_PASSWORD = "Type the old backup's password"

/** What a tag left unprotected means. Said only where the user chose that ([Guarded.Declined], the two questions). */
internal const val UNPROTECTED_MEANS =
    "Anyone who holds a phone to the tag can change or erase your backup, or put another password on the tag so that " +
        "you can't change the tag any more. Reading the tag still works."

internal const val READ_ONLY_WAY_OUT = "To rule that out for good, make the tag read-only: in **Check a tag**, tap " +
    "**Make tag read-only**."

internal const val NOT_PROTECTABLE_PLAIN = "This tag can't be protected against changes. The backup still works; " +
    "keep the tag somewhere safe."

internal const val PROTECTION_FAILED = "The protection didn't work on this tag"

internal const val NOT_ENFORCED =
    "The tag accepted a change without your password, so SeedTag switched the protection off again. The backup is " +
        "fine. This can also happen when the tag wasn't far enough from the phone between scans. To try again, open " +
        "**Check a tag**, type your password and tap **$PROTECT_BUTTON**, and take the tag a hand's width away each " +
        "time. If SeedTag says this again, this tag can't be protected – keep the tag somewhere safe, or use another " +
        "tag."

internal const val NOT_ENFORCED_ON =
    "The tag accepted a change without the password, and SeedTag couldn't switch the protection off again. The " +
        "backup is fine. Turn on **$SHOW_TECHNICAL** on the start page, then check this tag in **Check a tag** and " +
        "tap **Remove write password**."

internal const val PARTLY_PROTECTED = "Only partly protected"

internal const val PARTLY =
    "Nobody can change or erase the backup without your password, but the tag lets anyone change some of the tag's " +
        "settings. So someone holding a phone to the tag could make the tag read-only, or switch the protection off. " +
        "The backup is fine. Keep the tag somewhere safe, or use another tag."

/** The scans ended before the test ([Guarded.Untested]). */
internal const val UNTESTED =
    "The protection against changes is on, but SeedTag hasn't tested yet that the tag refuses changes. You can test " +
        "the protection any time – open **Check a tag**, type your password and tap **$TEST_PROTECTION**."

/** The test itself couldn't tell. */
internal const val CANT_TEST =
    "The protection is on, with your password, but SeedTag can't tell on this phone and tag whether the tag refuses " +
        "changes without your password. The backup is fine. Keep the tag somewhere safe."

internal const val NOT_YET =
    "SeedTag cleared the password before the tag was scanned again (you left SeedTag or Back up, or didn't touch the " +
        "phone for a while). Open **Check a tag**, type your password and tap **$PROTECT_BUTTON**."

/** Close SeedTag where a procedure ends: Done, and the Verify and Restore results. */
@Composable
internal fun CloseSection(vm: SeedTagViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("When you're done")
        Text(
            marked(
                "**Close SeedTag** clears everything and ends SeedTag. Then restart the phone before going back " +
                    "online.",
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SecondaryButton(CLOSE_SEEDTAG, vm::requestClose, enabled = !vm.tagWorking)
    }
}

/** Permanent and irreversible, so it looks it: outlined in red, unlike every other button. */
@Composable
internal fun LockButton(vm: SeedTagViewModel) {
    DangerButton("Make tag read-only", vm::requestLock)
}
