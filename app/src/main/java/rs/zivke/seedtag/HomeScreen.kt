// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag

import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

/**
 * The start page: what SeedTag is, what it promises (no internet, nothing saved) and whether the phone is offline, the
 * four tasks, *Before you start* (the safety advice level and its advice), and the NFC-spot finder, folded away. It holds no secrets: a task opens over it, and going back to it clears the task's.
 */
@Composable
internal fun HomeScreen(vm: SeedTagViewModel, nfcState: NfcState, openNfcSettings: () -> Unit) {
    StepScreen {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Logo()
            Text("SeedTag", style = MaterialTheme.typography.displaySmall, modifier = Modifier.semantics { heading() })
            Text("Keep your seed phrase safe", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(
                "SeedTag puts your seed phrase on an NFC tag, locked with a password only you know. Later, SeedTag on " +
                    "any phone can check the tag or show the words again.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Promises(LocalRadios.current)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("What do you want to do?")
            TaskCard(Screen.Backup, LineIcons.Lock, "Put your seed phrase on a tag, protected by a password.", main = true) {
                vm.openTask(Screen.Backup)
            }
            TaskCard(Screen.Verify, LineIcons.Check, "Make sure a tag works and your password opens it. The words stay hidden.") {
                vm.openTask(Screen.Verify)
            }
            TaskCard(Screen.Restore, LineIcons.Eye, "Type the password and see the words.") {
                vm.openTask(Screen.Restore)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("Done with a tag?")
            TaskCard(Screen.Erase, LineIcons.Bin, "Remove a backup from a tag for good.", danger = true) { vm.openTask(Screen.Erase) }
        }
        HomeChecklist(vm)
        FinderFold(vm, nfcState, openNfcSettings)
        TechnicalSwitch(vm)
        Link("About SeedTag") { vm.page = Page.About }
    }
}

/** What SeedTag promises, true on every phone, and whether this one is offline right now. */
@Composable
private fun Promises(radios: Radios) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            Promise(Tone.Success, "No internet", "SeedTag can't go online at all: Android doesn't even give it access.")
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            // Board C7: any app may open for a tag's text; SeedTag reads tags only while it's open and in front.
            Promise(
                Tone.Success,
                "Never opens by itself",
                "Open SeedTag first, then hold the tag to the phone. If an app opens by itself when a tag touches the " +
                    "phone, it isn't SeedTag: never type your password into it.",
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Promise(
                Tone.Success,
                "Nothing saved",
                "Nothing is ever saved on the phone. What you type or see is cleared when you leave SeedTag; if you leave " +
                    "halfway through, you'll have to type it again. $CLOSE_ADVICE",
                technical = CLOSE_DETAILS,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val restart = "When you're done, close SeedTag (**✕**) and restart the phone before turning airplane mode off. " +
                "Some malware doesn't survive a restart, so whatever it caught never gets out."
            if (radios.offline) {
                Promise(
                    Tone.Success,
                    "Airplane mode is on",
                    "Good: Wi-Fi and Bluetooth are off too, so the phone has no connection SeedTag can see, and other " +
                        "apps can't send out what you type or see here.",
                    restart,
                )
            } else if (radios.airplane) {
                Promise(
                    Tone.Caution,
                    "Airplane mode is on, but ${radios.stillOn} on",
                    "Airplane mode doesn't always switch them off, and the phone remembers if you turned them back on. " +
                        "Another app could send out what you type or see here through it. Turn it off in the quick " +
                        "settings; NFC keeps working.",
                    restart,
                )
            } else {
                Promise(
                    Tone.Caution,
                    "Airplane mode is off",
                    "SeedTag itself can't go online, but other apps on this phone can. If one of them is malware, it could " +
                        "send your seed phrase or password to someone the moment you type it. With airplane mode on, nothing " +
                        "on the phone can send anything out while you work. Turn it on before you start, and check that Wi-Fi " +
                        "and Bluetooth go off with it; NFC keeps working.",
                    "Malware can still keep what it saw and send it later, once the phone is back online. That's why you " +
                        "close SeedTag (**✕**) and restart the phone before it goes online again: some malware doesn't " +
                        "survive a restart and loses what it caught. Only a spare phone that never goes online rules this " +
                        "out completely.",
                )
            }
        }
    }
}

@Composable
private fun Promise(tone: Tone, title: String, text: String, details: String? = null, technical: String? = null) {
    val t = colorsOf(tone)
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(iconOf(tone), null, tint = t.accent, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (tone == Tone.Caution) c.error else Color.Unspecified)
            Text(marked(text), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            details?.let { Expandable(it, c.onSurfaceVariant, c.primary) }
            if (technical != null && LocalTechnical.current) TechNote(technical)
        }
    }
}

/**
 * One task on the start page, as Seedcoy draws them: its icon in a round badge, its name, one line on what it does, and
 * › . [main]: the one most people come for, filled with the accent. [danger]: red name and icon.
 */
@Composable
private fun TaskCard(
    task: Screen,
    icon: ImageVector,
    text: String,
    main: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val content = if (main) c.onPrimary else c.onSurface
    val sub = if (main) c.onPrimary.copy(alpha = 0.85f) else c.onSurfaceVariant
    val accent = when {
        main -> c.onPrimary
        danger -> c.error
        else -> c.primary
    }
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = if (main) c.primary else c.surfaceContainerHigh,
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 12.dp, top = 18.dp, bottom = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.size(44.dp).background(if (main) c.onPrimary.copy(alpha = 0.16f) else c.surfaceContainerHighest, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = accent, modifier = Modifier.size(22.dp)) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(task.label, style = MaterialTheme.typography.titleMedium, color = if (danger) c.error else content)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = sub)
            }
            Icon(LineIcons.Forward, null, tint = content, modifier = Modifier.size(22.dp))
        }
    }
}

/** The app's icon, large, on a soft glow of the accent: the top of the start page. */
@Composable
private fun Logo() {
    val glow = MaterialTheme.colorScheme.primary
    Box(
        Modifier.size(132.dp).background(Brush.radialGradient(listOf(glow.copy(alpha = 0.14f), glow.copy(alpha = 0f)))),
        contentAlignment = Alignment.Center,
    ) { AppIcon(76.dp) }
}

/** The NFC-spot finder, folded away until opened; while open, it counts every tag held to the phone. */
@Composable
private fun FinderFold(vm: SeedTagViewModel, nfcState: NfcState, openNfcSettings: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            onClick = { open = !open },
            modifier = Modifier.fillMaxWidth().semantics { stateDescription = if (open) "Open" else "Closed" },
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(LineIcons.Phone, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(FIND_SPOT, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Every phone reads tags at one small spot on its back. Try it with any tag or contactless card.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(if (open) "⌃" else "⌄", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (open) NfcFinder(vm, nfcState, openNfcSettings)
    }
}

/** The start page's finder, and what the tasks' first steps call it. */
internal const val FIND_SPOT = "Find where to hold the tag"

/** **Show technical details**: off at every start, at every level; only the user turns it on. Never stored. */
@Composable
private fun TechnicalSwitch(vm: SeedTagViewModel) {
    Surface(
        modifier = Modifier.fillMaxWidth()
            .toggleable(vm.showTechnical, role = Role.Switch, onValueChange = { vm.showTechnical = it }),
        shape = MaterialTheme.shapes.extraLarge,
        // A touch more prominent than the cards around it: the primary colour on its title and border.
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(SHOW_TECHNICAL, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Text(
                    "For experts: the chip, the data on the tag, the encryption and every check SeedTag runs.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = vm.showTechnical, onCheckedChange = null)
        }
    }
}

internal const val SHOW_TECHNICAL = "Show technical details"
