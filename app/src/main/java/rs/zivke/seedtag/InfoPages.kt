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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

// ======================================================= find NFC spot ===

/** The NFC-spot finder as a page of its own, opened from the start page and from each task's first step ([NfcSpotLink]). */
@Composable
internal fun AntennaPage(vm: SeedTagViewModel, nfcState: NfcState, openNfcSettings: () -> Unit) {
    StepScreen {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Find your phone's NFC spot", style = MaterialTheme.typography.headlineSmall)
            Text(
                FINDER_INTRO,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        NfcFinder(vm, nfcState, openNfcSettings)
    }
}

internal const val FINDER_INTRO =
    "Every phone reads tags at one small spot on the back. Find that spot now so you know where to hold the tag when " +
        "SeedTag asks. This page only finds the spot: SeedTag doesn't read what's on the tag, and changes or deletes " +
        "nothing."

/**
 * The finder itself, on its page: while it's on screen, every tag held to the phone
 * is only counted and described from what Android reports when it finds it ([SeedTagViewModel.probe]).
 */
@Composable
internal fun NfcFinder(vm: SeedTagViewModel, nfcState: NfcState, openNfcSettings: () -> Unit) {
    DisposableEffect(vm) {
        vm.startProbe()
        onDispose { vm.stopProbe() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("1 · Check that NFC is on")
            when (nfcState) {
                NfcState.Ready -> Notice(Tone.Success, "NFC is on", "Go on to the next step.")

                NfcState.Disabled -> Notice(
                    Tone.Caution,
                    "NFC is off",
                    "Turn NFC on first – without NFC, no tag can be detected.",
                ) {
                    Link("Turn on NFC", onClick = openNfcSettings)
                }

                NfcState.Missing -> Notice(
                    Tone.Caution,
                    "This device has no NFC",
                    "SeedTag can't read or write tags on this phone.",
                )
            }
        }

        val p = vm.probe
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("2 · Slide the tag over the back of the phone")
            Text(
                marked(
                    "Use your tag or any contactless card. Move the tag slowly, flat against the phone, until the " +
                        "phone vibrates and *Tag detected* appears below.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // A tag found (again): its result scrolls into view, the way to see it with the phone turned over.
        ScrollToResult(key = p?.count, enabled = p != null) {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Detector(found = p != null)
                    if (p == null) {
                        Text(
                            "Waiting for a tag…",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            "Tag detected" + if (p.count > 1) " · ${p.count} times" else "",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "That's the spot. To try again, lift the tag away and bring the tag back.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                if (p != null) {
                    Facts(
                        listOf(
                            Fact(
                                "This tag",
                                when {
                                    p.ndef && p.writable == false ->
                                        "Read-only – SeedTag can read the tag but can't write " +
                                            "to the tag."

                                    p.ndef && p.ndefSize != null -> "Works with SeedTag. " + roomText(p.ndefSize) + "."

                                    p.ndef -> "Works with SeedTag."

                                    p.formatable ->
                                        "Blank. Back up checks the tag's size first and sets the tag up when " +
                                            "writing the backup."

                                    else ->
                                        "SeedTag can't use this kind of tag, but any tag is fine for finding the " +
                                            "spot."
                                },
                            ),
                        ),
                    )
                }
            }
        }
        if (ChipTest.AVAILABLE) ChipTestSection(vm)
        if (RestartTest.AVAILABLE) RestartTestSection(vm)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("Tips")
            Steps(
                listOf(
                    "The spot is usually in the upper half of the back, near the camera, or in the middle. On some " +
                        "phones, the spot is at the very top edge.",
                    "Hold the tag flat against the phone, not edge-on, and keep the tag still for a moment.",
                    "Small tags, stickers and rings have a small antenna and usually a small NFC symbol. Put the " +
                        "side with the symbol directly against the phone's NFC spot.",
                    "Thick or metal cases, magnetic mounts, ring holders and card wallets can block the signal – " +
                        "take such things off.",
                    "Later, you only need to hold the tag there when SeedTag asks for the tag, not the whole time.",
                ),
            )
        }
    }
}

/** Debug builds only ([ChipTest]): raw commands, one per tap, and what the chip answered. */
@Composable
private fun ChipTestSection(vm: SeedTagViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Chip test (debug build only)")
        Text(
            "Sends one command per tap and shows the chip's raw answer: ${ChipTest.labels.joinToString(", ")}. " +
                "Nothing is written. Take the tag away between taps.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val next = vm.chipTestNextLabel
        if (next == null) {
            SecondaryButton("Start chip test", vm::startChipTest)
        } else {
            Text("Next tap: $next", style = MaterialTheme.typography.titleSmall)
            vm.chipTestLines.forEach { line ->
                Text(line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
            SecondaryButton("Stop chip test", vm::stopChipTest)
        }
    }
}

/** Debug builds only ([RestartTest]). */
@Composable
private fun RestartTestSection(vm: SeedTagViewModel) {
    val context = LocalContext.current.applicationContext
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Restart test (debug build only)")
        Text(
            // technical: debug builds only
            "WRITES to the tag: use a spare one that isn't protected. Hold the tag and don't move it: the test " +
                "switches AUTH0 on, lets go of the tag, and tries page 2 again when Android finds it. \"refused\" " +
                "the second time: the chip restarted. If nothing more happens within 10 seconds, lift the tag and " +
                "hold it again. Stop only after \"off again\".",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val lines = vm.restartLines
        if (lines == null) {
            SecondaryButton(
                "Start restart test",
                onClick = { vm.startRestartTest { tag -> RestartTest.run(context, tag) } },
            )
        } else {
            lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
            SecondaryButton("Stop restart test", vm::stopRestartTest)
        }
    }
}

/** A slowly pulsing ring while waiting; a green check once a tag has been seen. */
@Composable
private fun Detector(found: Boolean) {
    val x = LocalExtra.current
    val c = MaterialTheme.colorScheme
    val pulse = rememberInfiniteTransition(label = "pulse")
    val k by pulse.animateFloat(
        0f,
        1f,
        infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart),
        label = "k",
    )
    Box(Modifier.size(150.dp), contentAlignment = Alignment.Center) {
        if (!found) {
            Box(Modifier.size(150.dp).scale(0.6f + 0.4f * k).alpha(1f - k).border(2.dp, c.primary, CircleShape))
        }
        Box(
            Modifier.size(96.dp).background(if (found) x.successContainer else c.surfaceContainerHigh, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (found) {
                Icon(iconOf(Tone.Success), null, tint = x.success, modifier = Modifier.size(44.dp))
            } else {
                Text("NFC", style = MaterialTheme.typography.titleMedium, color = c.onSurfaceVariant)
            }
        }
    }
}

// =============================================================== about ===

/** Where the source code lives, and where to donate. Opened in the browser, only when tapped. */
internal const val REPO_URL = "https://github.com/zivke/seedtag"

/** Seedcoy, by the same author: disguises the seed's own copy on paper or metal (README, "Hiding the seed's own copy"). */
private const val SEEDCOY_URL = "https://github.com/zivke/seedcoy"
internal const val SEEDCOY_TITLE = "Hiding your seed's own copy"

/** SAFETY-LEVELS.md on GitHub: each safety advice level in detail, linked from Before you start. */
internal const val SAFETY_LEVELS_URL = "$REPO_URL/blob/main/SAFETY-LEVELS.md"
private const val DONATE_URL = "https://github.com/zivke/.github/blob/main/DONATE.md"

@Composable
internal fun AboutPage(vm: SeedTagViewModel) {
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    // Leaving for the browser clears what's typed: asked first, as for the safety levels' link. No browser: nothing happens.
    val open: (
        String,
    ) -> Unit = { url ->
        if (vm.holdsSecrets) vm.dialog = Dialog.ConfirmLink(url) else runCatching { uri.openUri(url) }
    }
    val version =
        remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() }
    StepScreen {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("SeedTag", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Version ${version ?: "unknown"} · beta",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                marked(
                    "SeedTag is free, open-source software. SeedTag stores a password-encrypted seed phrase on an " +
                        "NFC tag and reads the seed phrase back. **Back up my seed phrase** writes the seed phrase, " +
                        "**Check a tag** checks the tag without showing the words, and " +
                        "**Show the seed phrase on a tag** shows the words.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column {
            AboutSection(SPARE_PHONE_TITLE, SPARE_PHONE_SUMMARY + "\n\n" + SPARE_PHONE_DETAILS)
            AboutSection(
                SEEDCOY_TITLE,
                "Always keep a copy of your seed phrase on paper or metal. Anyone who finds that copy has your seed, " +
                    "so you can disguise the copy with Seedcoy, another free, offline app by SeedTag's author, also " +
                    "in beta. With a password, Seedcoy turns your seed phrase into another valid seed phrase, and " +
                    "the same password turns the disguised phrase back. You keep the disguised words instead of the " +
                    "real ones.\n\nThe disguised copy then needs a password too. Use a different password than for " +
                    "your tags – if you lose a password used for both, you lose everything at once. Turn the " +
                    "disguised words back once, from your written copies, before you destroy the real words, and " +
                    "make sure your heirs know – to your heirs, the disguised words look like an almost empty wallet.",
                "github.com/zivke/seedcoy" to SEEDCOY_URL,
                open,
            )
            AboutSection(
                "Open source",
                "SeedTag's full source code, computer tool included, is public on GitHub, so anyone can check what " +
                    "SeedTag does and build SeedTag from the source.",
                "github.com/zivke/seedtag" to REPO_URL,
                open,
            )
            AboutSection(
                "Privacy",
                "SeedTag works entirely offline. Your phone doesn't allow SeedTag to use the internet, so SeedTag " +
                    "can't send anything anywhere, and SeedTag has no analytics or crash reporting. SeedTag may only " +
                    "use NFC, hide other apps' overlays and vibrate. SeedTag stores nothing on the phone – " +
                    "everything typed or shown is wiped when you leave SeedTag.",
            )
            AboutSection("Closing SeedTag", CLOSE_ADVICE)
            if (LocalTechnical.current) TechNote(CLOSE_DETAILS)
            AboutSection(
                "Protection on the phone",
                "Seed words and passwords are typed on SeedTag's own keyboards, never the system keyboard. " +
                    "Screenshots and screen recording are blocked. $SCREEN_GUARD",
            )
            if (LocalTechnical.current) {
                TechNote(
                    "FLAG_SECURE; other apps' overlays are hidden (Android 12+) and touches flagged as obscured by " +
                        "another window are dropped; on Android 14+ only accessibility tools see the window; a " +
                        "banner names non-system apps with accessibility access.",
                )
            }
            AboutSection(
                "Encryption",
                "Your password is turned into a key in a way that makes every guess slow and costly, and that key " +
                    "encrypts the seed. The format is documented and versioned, and SeedTag's computer tool opens a " +
                    "backup on any computer, so your backup doesn't depend on this app.",
            )
            TechNote(
                "Argon2id (64 MiB, 3 passes) turns the password into a key, and AES-256-GCM encrypts the seed's raw " +
                    "entropy (FORMAT.md). The computer tool is seedtag.py, a single Python file.",
            )
            AboutSection(
                "License",
                "Free and open source under the GNU General Public License, version 3 or later. You may use, share " +
                    "and modify SeedTag, but anything you distribute that's based on SeedTag must be released under " +
                    "the same license, together with the source code. The computer tool is under the BSD Zero Clause " +
                    "license, so anyone can always use the tool to recover a tag. © 2026 zivke.",
            )
            OpenSourceLicenses()
            AboutSection(
                "Support SeedTag",
                "SeedTag is free and has no ads. If you find SeedTag useful, you can support the development with a " +
                    "donation.",
                "Donate" to DONATE_URL,
                open,
            )
            Text(
                "Links open in your browser. Leaving SeedTag clears what you've typed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Notice(Tone.Caution, "Use at your own risk", DISCLAIMER)
    }
}

/**
 * Board B19: what SeedTag includes from others, with each licence's full text, since Apache-2.0 and MIT ask for it
 * with every copy (and GPL §0 for the GPL's own "Appropriate Legal Notices"). The texts are in res/raw, the same
 * files as LICENSE and LICENSES/ (`make check` compares them), and read only when shown.
 */
@Composable
private fun OpenSourceLicenses() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Open-source licences", style = MaterialTheme.typography.titleSmall)
        // technical: the works' own names, as their licences have them.
        Text(
            "SeedTag includes software and data by others, each under its own licence:\n\n• AndroidX and Jetpack " +
                "Compose, and five Material Symbols icons (Google); Kotlin, kotlinx.coroutines and " +
                "kotlinx.serialization (JetBrains); JetBrains annotations; JSpecify: Apache License 2.0.\n• Bouncy " +
                "Castle, for Argon2id: MIT License, © 2000-2026 The Legion of the Bouncy Castle Inc.\n• The BIP39 " +
                "English wordlist, from BIP-0039: MIT License.\n\nSeedTag itself is under the GNU GPL, version 3 or " +
                "later.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LicenseText("GNU General Public License, version 3", R.raw.license_gpl_3_0)
        LicenseText("Apache License 2.0", R.raw.license_apache_2_0)
        LicenseText("MIT License: Bouncy Castle", R.raw.license_mit_bouncycastle)
        LicenseText("MIT License: the BIP39 wordlist", R.raw.license_mit_bip39) // technical: the work's own name
    }
}

/** A licence's full text, folded away; read from [res] only once it's opened. */
@Composable
private fun LicenseText(title: String, res: Int) {
    var open by remember { mutableStateOf(false) }
    val resources = LocalResources.current
    Link(if (open) "Hide: $title" else "Show: $title") { open = !open }
    if (open) {
        // Hard-wrapped plain text: one Text per paragraph, its lines joined, so it fits any width.
        val paragraphs = remember(res) {
            resources.openRawResource(res).bufferedReader(Charsets.UTF_8).use { it.readText() }
                .split(Regex("\n\\s*\n"))
                .map { para -> para.lines().joinToString(" ") { it.trim() }.trim() }
                .filter { it.isNotEmpty() }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            paragraphs.forEach {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AboutSection(title: String, text: String, link: Pair<String, String>? = null, open: (String) -> Unit = {}) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(
            marked(text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        link?.let { (label, url) ->
            Link("$label ↗") { open(url) }
        }
    }
}
