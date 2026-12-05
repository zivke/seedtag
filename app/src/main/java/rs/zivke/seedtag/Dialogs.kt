// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import rs.zivke.seedtag.core.Guarded
import rs.zivke.seedtag.core.Passphrase
import rs.zivke.seedtag.core.Rest
import rs.zivke.seedtag.core.Stage
import rs.zivke.seedtag.core.TagContent
import rs.zivke.seedtag.core.TagStep

// ============================================================= dialogs ===

/** Icon for dialogs that confirm something risky or permanent. */
@Composable
private fun WarningIcon() {
    Icon(iconOf(Tone.Caution), null, tint = MaterialTheme.colorScheme.error)
}

@Composable
private fun DangerText(text: String) {
    Text(text, color = MaterialTheme.colorScheme.error)
}

/** A slowly pulsing dot: waiting for the tag. */
@Composable
private fun ScanPulse() {
    val c = MaterialTheme.colorScheme
    val pulse = rememberInfiniteTransition(label = "scan")
    val k by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "k")
    Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(88.dp).scale(0.5f + 0.5f * k).alpha(1f - k).border(2.dp, c.primary, CircleShape))
        Box(Modifier.size(40.dp).background(c.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(12.dp).background(c.primary, CircleShape))
        }
    }
}

/** A tag step taking this long has hung: Cancel comes back. Real steps take well under a second. */
private const val STUCK_MS = 15_000L

/** The scan prompt once the tag is found: what's being done, the step, and to keep the tag still. */
@Composable
private fun TagWorking(step: TagStep, inStages: Boolean = false) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(64.dp), strokeWidth = 4.dp)
    }
    Text(step.label + "…", textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
    // Within a job of several taps, the stepper above says where it is: no second step count for this tap.
    if (step.of > 1 && !inStages) {
        LinearProgressIndicator(progress = { step.step.toFloat() / step.of }, modifier = Modifier.fillMaxWidth())
        Text("Step ${step.step} of ${step.of}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
    }
    Text(
        if (step.writes) {
            "Don't move the tag until this window closes: taking it away now could leave the job half-done."
        } else {
            "Keep the tag still until this window closes."
        },
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = if (step.writes) c.error else c.onSurface,
    )
}

/**
 * The parts of a job of several taps (Protect from writes: Store, Switch on, Check), one segment each: done ones
 * filled and ticked, the current one filled and named in bold, the rest empty. Read as "Step 2 of 3: Switch on".
 */
@Composable
private fun StageBar(stage: Stage) {
    val c = MaterialTheme.colorScheme
    val n = stage.labels.size
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            contentDescription = "Step ${stage.current + 1} of $n: ${stage.labels[stage.current]}"
        },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        stage.labels.forEachIndexed { i, label ->
            val done = i < stage.current
            val now = i == stage.current
            Column(Modifier.weight(1f).clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                        .background(if (done || now) c.primary else c.surfaceVariant),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    (if (done) "✓ " else "${i + 1} · ") + label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (now) FontWeight.Bold else FontWeight.Normal,
                    color = if (now) c.onSurface else c.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Every dialog: Material's AlertDialog, with a [text] that scrolls. Material's only shrinks it, so with a large font
 * the end of it was cut off (board H1). The fade and ↓ of a screen that goes on show that there's more.
 */
@Composable
private fun SeedTagDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text?.let { body ->
            {
                val scroll = rememberScrollState()
                Box {
                    Column(Modifier.verticalScroll(scroll)) { body() }
                    ScrollHints(scroll, AlertDialogDefaults.containerColor)
                }
            }
        },
        properties = properties,
    )
}

@Composable
internal fun Dialogs(vm: SeedTagViewModel, leave: () -> Unit, openSettings: (SettingsPage) -> Unit, close: () -> Unit) {
    vm.busy?.let { msg ->
        SeedTagDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            confirmButton = {},
            text = {
                GuardDialogWindow()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                    Spacer(Modifier.width(16.dp))
                    Text(msg)
                }
            },
        )
        return
    }

    vm.scanPrompt?.let { p ->
        val working = p.working
        // While the tag is being written, Cancel couldn't stop it anyway (the I/O runs to its end),
        // and moving the tag away is what would leave the job half-done: no Cancel, no Back. Unless a
        // step takes far longer than any tag needs (a hung NFC service), so the user isn't stuck.
        var stuck by remember { mutableStateOf(false) }
        LaunchedEffect(working) {
            stuck = false
            if (working?.writes == true) { delay(STUCK_MS); stuck = true }
        }
        val writing = working?.writes == true && !stuck
        SeedTagDialog(
            onDismissRequest = { if (!writing) vm.cancelScan() },
            properties = DialogProperties(dismissOnClickOutside = false),
            title = {
                Text(if (working != null) "Tag found" else "Ready to scan", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            },
            text = {
                GuardDialogWindow()
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    p.stage?.let { StageBar(it) }
                    if (working == null) {
                        ScanPulse()
                        Text(p.title, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Hold it flat over the phone's NFC spot and keep it still until this window closes. The app " +
                                "only reads or writes the tag while it's held there. When the phone finds the tag, it " +
                                "buzzes once and this window says so.",
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        p.error?.let {
                            Text(marked(it), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                        }
                        p.detail?.let { TechNote(it) }
                    } else {
                        TagWorking(working, inStages = p.stage != null)
                    }
                }
            },
            confirmButton = {},
            dismissButton = { if (!writing) TextButton(onClick = vm::cancelScan) { Text("Cancel") } },
        )
        return
    }

    when (val d = vm.dialog) {
        null -> Unit
        is Dialog.Error -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            icon = { WarningIcon() },
            title = { Text("Something went wrong") },
            text = {
                GuardDialogWindow()
                Text(marked(d.message))
            },
            confirmButton = { TextButton(onClick = { vm.dialog = null }) { Text("OK") } },
        )
        is Dialog.WrongPassword -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            icon = { WarningIcon() },
            title = { Text("This password doesn't open the tag") },
            text = {
                GuardDialogWindow()
                Text(marked(wrongPasswordText(d)))
            },
            confirmButton = { TextButton(onClick = { vm.dialog = null }) { Text("OK") } },
        )
        is Dialog.Info -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            title = { Text(d.title) },
            text = {
                GuardDialogWindow()
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(marked(d.message))
                    d.detail?.let { TechNote(it) }
                }
            },
            confirmButton = { TextButton(onClick = { vm.dialog = null }) { Text("OK") } },
        )
        is Dialog.ConfirmOverwrite -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            icon = { WarningIcon() },
            title = { Text("Tag is not empty") },
            text = {
                GuardDialogWindow()
                Text(
                    if (d.looksLikeSeedTag) "This tag already holds a SeedTag backup. Overwriting it destroys that backup. Continue?"
                    else "This tag already contains data. Overwriting replaces it. Continue?",
                )
            },
            confirmButton = { TextButton(onClick = vm::confirmOverwrite) { DangerText("Overwrite") } },
            dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text("Cancel") } },
        )
        Dialog.ConfirmPrepare -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            title = { Text("Prepare this tag?") },
            text = {
                GuardDialogWindow()
                Text(
                    "This tag is set up for NFC data but holds no NDEF message, not even an empty one, so Android can't " +
                        "read or write it. That happens when another app or a write cut short left it that way. No " +
                        "app can read a backup from it as it is.\n\nSeedTag can write an empty message to it (three bytes where its data " +
                        "ends; nothing else changes), then you scan it again. Hold the same tag to the phone.",
                )
            },
            confirmButton = { TextButton(onClick = vm::confirmPrepare) { Text("Prepare it") } },
            dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text("Cancel") } },
        )
        is Dialog.ConfirmWeakPassword -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            icon = { WarningIcon() },
            title = { Text(if (d.weak) "Weak password" else "Use your own password?") },
            text = {
                GuardDialogWindow()
                val parts = buildList {
                    if (d.sharesSeedWords) {
                        add("The password uses words from the seed phrase itself. Anyone who sees the password learns part of your seed.")
                    }
                    if (d.bits < Passphrase.MIN_BITS) {
                        add(
                            "This password's strength is estimated at only about ${d.bits} bits. Anyone who gets hold of the " +
                                "tag can try passwords offline without limit, and a password this weak could be guessed.",
                        )
                    } else {
                        add(
                            "SeedTag can't tell how guessable a password you chose is: its estimate (≈${d.bits} bits at most) " +
                                "only looks at length and characters. Well-known phrases, quotes, lyrics, names and dates are in " +
                                "every cracking list, however long they are. Use your own password only if it's truly random, " +
                                "for example from a password manager or dice.",
                        )
                    }
                    add(
                        if (d.dice) {
                            // Paranoid and Maximum (SAFETY-LEVELS.md): BIP39 words only, rated as chosen with coins or dice.
                            "At this level SeedTag counts a password of BIP39 words as chosen with coins or dice, 11 bits " +
                                "a word, as the level asks. If you picked the words yourself, it's far weaker: about 6 bits " +
                                "a word, because people pick common words and phrases."
                        } else {
                            "A generated 7-word passphrase has about 77 bits. Words you choose yourself count only about 6 " +
                                "bits each, because people pick common words and phrases."
                        },
                    )
                }
                Text(marked(parts.joinToString("\n\n")))
            },
            confirmButton = { TextButton(onClick = vm::confirmWeakPassword) { DangerText("Write anyway") } },
            dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text("Change password") } },
        )
        is Dialog.ConfirmNewPassphrase -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            icon = { WarningIcon() },
            title = { Text("Replace the password?") },
            text = {
                GuardDialogWindow()
                Text(
                    if (d.generated) {
                        "This replaces the passphrase shown with a new one. If you've already written the old one down, " +
                            "cross that copy out so it can't be mistaken for the new one."
                    } else {
                        "This replaces the password you typed with a generated passphrase."
                    },
                )
            },
            confirmButton = { TextButton(onClick = vm::confirmNewPassphrase) { DangerText("Replace") } },
            dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text("Keep it") } },
        )
        is Dialog.CopyWritten -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            title = { Text("Copy written") },
            text = {
                GuardDialogWindow()
                Text(
                    marked("The copy was written and read back. Both tags now hold the same backup, and the same password opens " +
                        "both. Keep the tags in different places.\n\n" +
                        when (d.guarded) {
                            Guarded.Protected -> "It was checked on a fresh tap and is protected against changes, like the first."
                            Guarded.NotPossible -> NOT_PROTECTABLE_PLAIN
                            Guarded.Declined -> "As you chose, it isn't protected against changes. $UNPROTECTED_MEANS $READ_ONLY_WAY_OUT"
                            Guarded.NotEnforced -> "This chip can't be protected. $NOT_ENFORCED"
                            Guarded.NotEnforcedOn -> "This chip can't be protected. $NOT_ENFORCED_ON"
                            Guarded.NotYet -> "It isn't protected against changes yet. $NOT_YET"
                            null -> "The scan ended before SeedTag could check the copy on a fresh tap and protect it. Open " +
                                "**Check a tag**, check the copy with your password and tap **Protect from writes**."
                        } +
                        when (d.rest) {
                            Rest.Cleared -> ""
                            Rest.Interrupted -> "\n\nWhat the copy held before may still be in its memory after the backup: " +
                                "it was being cleared when the tag moved away. Tap **Clear old data** and hold the copy still."
                            Rest.NotPossible -> "\n\nOn this tag SeedTag can't clear what it held before, after the backup. " +
                                "If it ever held something nobody should read, use a new tag instead."
                        }),
                )
            },
            confirmButton = { TextButton(onClick = { vm.dialog = null }) { Text("OK") } },
            dismissButton = if (d.rest == Rest.Interrupted) {
                { TextButton(onClick = { vm.clearCopyRest(d.text) }) { Text("Clear old data") } }
            } else null,
        )
        Dialog.ConfirmOwnPassword -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            icon = { WarningIcon() },
            title = { Text("Type your own password?") },
            text = {
                GuardDialogWindow()
                Text(
                    "This clears the generated passphrase. If you've already written it down, cross that copy out: it " +
                        "won't open this backup. A password you choose yourself is usually much weaker than a generated one, " +
                        "and SeedTag can't tell how strong it really is.",
                )
            },
            confirmButton = { TextButton(onClick = vm::confirmOwnPassword) { DangerText("Clear it") } },
            dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text("Keep the passphrase") } },
        )
        is Dialog.ConfirmBack -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            icon = { WarningIcon() },
            title = { Text(if (d.toReview) "Clear the password?" else "Leave SeedTag?") },
            text = {
                GuardDialogWindow()
                Text(
                    if (d.toReview) {
                        "Going back to the words clears the password. If you've written a generated passphrase down, " +
                            "cross that copy out: the next one will be different."
                    } else {
                        "Leaving SeedTag clears everything you entered or restored: none of it is kept anywhere."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.dialog = null; if (d.toReview) vm.backToReview() else leave() }) {
                    DangerText(if (d.toReview) "Clear and go back" else "Leave")
                }
            },
            dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text("Stay") } },
        )
        Dialog.ConfirmClose -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            title = { Text("Close SeedTag?") },
            text = {
                GuardDialogWindow()
                val lost = buildList {
                    vm.backupFingerprint?.let {
                        add("the seed ID of the backup you just wrote ($it: note it first if you need it), and **Check a tag** " +
                            "won't be able to say whether a tag holds that backup")
                    }
                    vm.verifyResult?.let { add(if (it.restored) "the words shown" else "the check's result") }
                    if (vm.restoredWords != null) add("the restored words")
                }
                Text(
                    marked("Everything you typed or decrypted is cleared, and SeedTag ends, so the copies that clearing " +
                        "can't reach go with it: the password as text while **Show** was on, text already drawn on the " +
                        "screen, the memory used to turn the password into a key, and copies of the key." +
                        (if (lost.isEmpty()) "" else "\n\nWhat's on screen goes too: " + lost.joinToString("; ") + ".") +
                        "\n\nCopies outside SeedTag, such as the screen's graphics memory, and freed memory until " +
                        "it's used again, can't be cleared by any app: restart the phone before it goes back online."),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.dialog = null
                        if (vm.tagWorking) {
                            vm.dialog = Dialog.Info("Wait for the tag", "A tag is being read or written. Close SeedTag once it's done.")
                        } else {
                            close()
                        }
                    },
                ) { Text(CLOSE_SEEDTAG) }
            },
            dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text("Stay") } },
        )
        is Dialog.ConfirmLink -> {
            val uri = LocalUriHandler.current
            SeedTagDialog(
                onDismissRequest = { vm.dialog = null },
                icon = { WarningIcon() },
                title = { Text("Leave SeedTag?") },
                text = {
                    GuardDialogWindow()
                    Text(
                        "The page opens in your browser, a separate app, so opening it leaves SeedTag, and leaving clears " +
                            "everything you entered or restored: none of it is kept anywhere. The page needs the internet: on " +
                            "a phone you keep offline, open ${d.url.removePrefix("https://")} on another device instead.",
                    )
                },
                confirmButton = {
                    // No browser installed: nothing happens.
                    TextButton(onClick = { vm.dialog = null; runCatching { uri.openUri(d.url) } }) { DangerText("Clear and open the page") }
                },
                dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text("Stay") } },
            )
        }
        is Dialog.ConfirmSettings -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            icon = { WarningIcon() },
            title = { Text("Leave SeedTag?") },
            text = {
                GuardDialogWindow()
                Text(
                    "Settings is a separate app, so opening it leaves SeedTag, and leaving clears everything you " +
                        "entered or restored: none of it is kept anywhere." +
                        if (d.page == SettingsPage.Nfc) {
                            " To turn NFC on without leaving, use the NFC button in quick settings instead, if your " +
                                "phone has one: swipe down from the top of the screen (twice, if the first swipe only " +
                                "shows the status bar)."
                        } else {
                            ""
                        },
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.dialog = null; openSettings(d.page) }) { DangerText("Clear and open Settings") }
            },
            dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text("Stay") } },
        )
        is Dialog.ConfirmClearWords -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            icon = { WarningIcon() },
            title = { Text(if (d.count == 1) "Clear the word?" else "Clear all ${d.count} words?") },
            text = {
                GuardDialogWindow()
                Text(
                    (if (d.count == 1) "This removes the word entered so far." else "This removes all ${d.count} words entered so far.") +
                        " They aren't kept anywhere: you'll have to type them again from the start.",
                )
            },
            confirmButton = { TextButton(onClick = vm::confirmClearWords) { DangerText("Clear words") } },
            dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text(if (d.count == 1) "Keep it" else "Keep them") } },
        )
        is Dialog.ConfirmLeaveTask -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            icon = { WarningIcon() },
            title = {
                Text(
                    when {
                        d.backup && d.words -> "Clear the words?"
                        d.words -> "Hide the words?"
                        else -> "Clear the password?"
                    },
                )
            },
            text = {
                GuardDialogWindow()
                val leaving = d.to?.let { "Opening ${it.label}" } ?: "Going back to the start"
                Text(
                    when {
                        d.backup && d.words ->
                            "$leaving clears the words you typed for the backup" +
                                (if (d.password) " and its password" else "") + ". They aren't kept anywhere: to back " +
                                "up, you'll have to type them again."
                        d.words && d.password ->
                            "$leaving hides the words and clears the password you typed. Neither is kept anywhere: " +
                                "to see the words again, scan the tag once more."
                        d.words ->
                            "$leaving hides the words. They aren't kept anywhere: to see them again, scan the tag once more."
                        else ->
                            "$leaving clears the password you typed. It isn't kept anywhere: you'll have to type it again."
                    },
                )
            },
            confirmButton = { TextButton(onClick = { vm.confirmLeaveTask(d.to) }) { DangerText("Clear and leave") } },
            dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text("Stay") } },
        )
        Dialog.StillThere -> SeedTagDialog(
            onDismissRequest = vm::stillThere,
            title = { Text("Still there?") },
            text = {
                GuardDialogWindow()
                Text(
                    marked("Nothing was touched for ${IDLE_WARN_MS / 60_000} minutes. While words or a password are on " +
                        "the phone, the screen stays on, so SeedTag clears them itself in a minute unless you tap **Keep**."),
                )
            },
            confirmButton = { TextButton(onClick = vm::stillThere) { Text("Keep") } },
            dismissButton = { TextButton(onClick = vm::wipeAll) { Text("Clear now") } },
        )
        is Dialog.ConfirmErase -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            icon = { WarningIcon() },
            title = { Text(if (d.content == TagContent.Backup || d.content == TagContent.NewerBackup) "Erase this backup?" else "Erase this tag?") },
            text = {
                GuardDialogWindow()
                Text(
                    when {
                        d.checked -> "This destroys the backup you just checked (seed ID ${d.fingerprint}) for good. " +
                            "Make sure you have the seed saved somewhere else. If someone copied the backup from the tag earlier, " +
                            "their copy isn't touched."
                        d.content == TagContent.Backup || d.content == TagContent.NewerBackup ->
                            "This tag holds a SeedTag backup, and its password wasn't checked, so it may not be the one you " +
                                "think. Erasing destroys it for good. Make sure you have the seed saved somewhere else. If someone " +
                                "copied the backup from the tag earlier, their copy isn't touched."
                        d.content == TagContent.Other -> "Everything the tag holds is overwritten and can't be recovered."
                        else -> "Any leftovers of earlier data in the tag's memory are overwritten."
                    },
                )
            },
            confirmButton = { TextButton(onClick = vm::confirmErase) { DangerText("Erase") } },
            dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text("Cancel") } },
        )
        is Dialog.ConfirmLock -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            icon = { WarningIcon() },
            title = { Text(if (d.lookalike) "Not officially supported" else "Make tag read-only?") },
            text = {
                GuardDialogWindow()
                Text(
                    (if (d.lookalike) {
                        "This tag is an NTAG21x lookalike: it works like NXP's NTAG21x chips, but NXP didn't make it, and " +
                            "SeedTag doesn't officially support it. SeedTag writes its lock bits where an NTAG213 has them " +
                            "and reads them back, so it says if any part didn't take, but it can't foresee how every " +
                            "lookalike behaves: one could stay partly writable, or stop working. Go on only if losing this " +
                            "tag wouldn't matter: you have other backups of the seed.\n\n"
                    } else "") +
                        (if (d.ntag) {
                            (if (d.protected) "SeedTag first removes the tag's protection against changes, with your password: " +
                                "being read-only takes its place. " else "") +
                            "This is permanent: the tag's data becomes read-only and its settings are frozen for good. Nobody can ever " +
                                "rewrite or erase it, or put a password on it, so it can't get a write password either. " +
                                "Reading stays open to any phone. "
                        } else {
                            "This is permanent: the tag's data can never be rewritten or erased. On many chips it doesn't " +
                                "stop someone who gets hold of the tag from making it unreadable, so keep the tag out of " +
                                "strangers' reach and keep other backups. "
                        }) +
                        "Only do this after you've successfully verified the backup with your written password.",
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.confirmLock(d.lookalike) }) {
                    DangerText(if (d.lookalike) "Make read-only anyway" else "Make read-only")
                }
            },
            dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text("Cancel") } },
        )
        Dialog.ConfirmUnprotected -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            icon = { WarningIcon() },
            title = { Text("This isn't an original chip") },
            text = {
                GuardDialogWindow()
                Text(
                    "This tag works like an original NXP chip, but someone else made it. SeedTag protects every tag it " +
                        "can against changes, so nobody can change or erase your backup. On a chip like this, it can't be " +
                        "sure how that goes: protecting it may ruin the tag. Protect it only if you have another copy of " +
                        "your seed phrase, or use an original tag.\n\nIf you leave it unprotected: $UNPROTECTED_MEANS",
                )
            },
            confirmButton = { TextButton(onClick = vm::protectAnyway) { Text("Protect it") } },
            dismissButton = { TextButton(onClick = vm::leaveUnprotected) { Text(LEAVE_UNPROTECTED) } },
        )
        Dialog.ConfirmNoProtection -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            icon = { WarningIcon() },
            title = { Text("Leave the tag unprotected?") },
            text = {
                GuardDialogWindow()
                Text(
                    "SeedTag protects every tag it can against changes as it writes the backup. Without it: " +
                        "$UNPROTECTED_MEANS\n\nTurn it off only if you know why you need to.",
                )
            },
            confirmButton = { TextButton(onClick = { vm.dialog = null }) { Text("Keep it protected") } },
            dismissButton = { TextButton(onClick = vm::confirmNoProtection) { DangerText(LEAVE_UNPROTECTED) } },
        )
        is Dialog.ConfirmProtect -> SeedTagDialog(
            onDismissRequest = { vm.dialog = null },
            icon = { if (d.otherMaker) WarningIcon() },
            title = {
                Text(
                    if (d.otherMaker) "Not officially supported" else "Give the tag a write password?",
                )
            },
            text = {
                GuardDialogWindow()
                Text(
                    marked((if (d.otherMaker) {
                        "This tag is an NTAG21x lookalike: it works like NXP's NTAG21x chips, but NXP didn't make it, and " +
                            "SeedTag doesn't officially support it. Setting a write password may destroy the tag. It does " +
                            "seem to support one: SeedTag found the password settings where an NTAG21x has them. At the " +
                            "end, SeedTag checks that the tag refuses writes without the password, and switches it off " +
                            "again if it doesn't, but it can't foresee how every lookalike behaves: one could, for " +
                            "example, never accept a write again. Go on only if losing this tag wouldn't matter: you " +
                            "have other backups of the seed.\n\n"
                    } else "") +
                        "The tag will refuse every write (rewriting, erasing, making it read-only) without the password. " +
                        "Reading stays open to any phone, as now. The password is made from your backup's password, so " +
                        "whoever can decrypt the tag can remove it: SeedTag (**Check a tag**, then **Remove write password**) or " +
                        "seedtag.py tag-key.\n\nIt takes three taps: hold the tag to the phone, take it away and hold " +
                        "it again when asked. The write password goes to the tag unencrypted, now and whenever it's " +
                        "removed, so do this where nobody could be listening in with a radio receiver nearby."),
                )
            },
            confirmButton = { TextButton(onClick = vm::confirmProtect) { Text(if (d.otherMaker) "Protect anyway" else "Protect") } },
            dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text("Cancel") } },
        )
    }
}

/** The answer that leaves a tag without protection against changes: only once what that means was said. */
internal const val LEAVE_UNPROTECTED = "I understand, leave it unprotected"
