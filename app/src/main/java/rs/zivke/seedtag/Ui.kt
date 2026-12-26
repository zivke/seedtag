// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import rs.zivke.seedtag.core.AppLabel
import rs.zivke.seedtag.core.Haptic
import rs.zivke.seedtag.core.Marks

// ================================================================ app ===

/** CONFIRM and REJECT are Android 11+; older versions get a plain long-press buzz. */
private val Haptic.constant: Int
    get() = when (this) {
        Haptic.Tick -> HapticFeedbackConstants.KEYBOARD_TAP

        Haptic.Success ->
            if (Build.VERSION.SDK_INT >=
                Build.VERSION_CODES.R
            ) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.LONG_PRESS
            }

        Haptic.Failure ->
            if (Build.VERSION.SDK_INT >=
                Build.VERSION_CODES.R
            ) {
                HapticFeedbackConstants.REJECT
            } else {
                HapticFeedbackConstants.LONG_PRESS
            }

        Haptic.Found -> HapticFeedbackConstants.LONG_PRESS

        Haptic.Detected -> HapticFeedbackConstants.KEYBOARD_TAP
    }

/** Plays [h]: [Haptic.Found] and [Haptic.Detected] as a real vibration, the rest as the system's own touch feedback. */
private fun View.play(h: Haptic) {
    if (h == Haptic.Found && buzz(context, longArrayOf(0, 150, 90, 250))) return
    if (h == Haptic.Detected && buzz(context, longArrayOf(0, 70))) return
    performHapticFeedback(h.constant)
}

/**
 * Firm pulses at full strength (where the motor can vary it): [timings] alternate off and on, in ms,
 * starting with off. Found: 150 and 250 ms, so a found tag is felt through the hand holding the phone;
 * Detected: one short 70 ms pulse. Played as touch feedback, so it follows the phone's
 * touch-vibration setting. False if the phone has no vibrator.
 */
private fun buzz(context: Context, timings: LongArray): Boolean {
    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        context.getSystemService(Vibrator::class.java)
    }
    if (vibrator == null || !vibrator.hasVibrator()) return false
    val effect = if (vibrator.hasAmplitudeControl()) {
        VibrationEffect.createWaveform(timings, IntArray(timings.size) { if (it % 2 == 1) 255 else 0 }, -1)
    } else {
        VibrationEffect.createWaveform(timings, -1)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
    } else {
        vibrator.vibrate(effect)
    }
    return true
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeedTagApp(
    vm: SeedTagViewModel,
    nfcState: NfcState,
    radios: Radios,
    overlayDetected: Boolean,
    openSettings: (SettingsPage) -> Unit,
    debugging: Boolean = false,
    accessibilityApps: List<AccessApp> = emptyList(),
    accessibilityOn: Boolean = false,
    paused: Boolean = false,
    splitScreen: Boolean = false,
    hideAccessibilityBanner: () -> Unit = {},
    accessibilityNoticeHidden: Boolean = false,
    hideAccessibilityNotice: () -> Unit = {},
    offlineHidden: Boolean = false,
    hideOffline: () -> Unit = {},
    leave: () -> Unit = {},
    close: () -> Unit = {},
) {
    // Settings is another app: going there stops SeedTag, which wipes what was entered. Ask first.
    val settings: (
        SettingsPage,
    ) -> Unit = { p -> if (vm.holdsSecrets) vm.dialog = Dialog.ConfirmSettings(p) else openSettings(p) }
    val openNfcSettings = { settings(SettingsPage.Nfc) }
    val view = LocalView.current
    LaunchedEffect(vm) { vm.haptics.collect { view.play(it) } }
    val page = vm.page
    // Otherwise Back is the system's: it leaves the app, which has nothing to lose then.
    val backStaysInApp by remember(vm) { derivedStateOf { vm.backStaysInApp } } // not every keystroke
    BackHandler(enabled = backStaysInApp) { vm.back() }
    IdleWatch(vm)
    // Each time the last prompt or dialog closes, the screen behind it scrolls back to the top, so
    // what changed (a tag check result, an error's context) is in view.
    val prompting = vm.busy != null || vm.scanPrompt != null || vm.dialog != null
    var actionsDone by remember { mutableIntStateOf(0) }
    LaunchedEffect(prompting) { if (!prompting) actionsDone++ }
    // What's behind some prompts (words, a password) is blurred while they're up: "Still there?" (nobody
    // is watching the screen, which is kept on), the two Back questions, the Settings, tab-switch and
    // clear-words questions, the progress dialog and "Ready to scan" (the phone is held to a tag, often in view of
    // others). Blur needs Android 12; before that, it's covered.
    // And while SeedTag is paused but may still be seen, with words or a password in it (board B25).
    val pausedVeil = paused && vm.holdsSecrets
    val veiled = pausedVeil || vm.busy != null || vm.scanPrompt != null ||
        vm.dialog.let {
            it == Dialog.StillThere || it is Dialog.ConfirmBack || it is Dialog.ConfirmSettings ||
                it is Dialog.ConfirmLink ||
                it is Dialog.ConfirmLeaveTask ||
                it is Dialog.ConfirmClearWords
        }
    val blurs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    // Veiled, it's out of a screen reader's reach as well: only the question in front of it is read (board B28).
    Box(if (veiled) Modifier.clearAndSetSemantics {}.then(if (blurs) Modifier.blur(20.dp) else Modifier) else Modifier) {
        CompositionLocalProvider(
            LocalRadios provides radios,
            LocalActionsDone provides actionsDone,
            LocalTechnical provides vm.showTechnical,
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    Header(
                        page = page,
                        task = vm.tab,
                        onBack = { if (page != null) vm.page = null else vm.goHome() },
                        onAbout = { vm.page = Page.About },
                        onClose = vm::requestClose,
                        closeEnabled = !vm.tagWorking,
                    )
                },
            ) { pad ->
                Column(Modifier.padding(pad).fillMaxSize()) {
                    // The NFC spot page says it itself, as its first step.
                    // Where the words are on screen: entered, checked, or restored (board B23).
                    val wordsOnScreen = page == null && (
                        vm.tab == Screen.Restore ||
                            (vm.tab == Screen.Backup && (vm.step == BackupStep.Words || vm.step == BackupStep.Review))
                        )
                    // Where words or a password are typed or shown (board C5). A backup's password counts wherever it's
                    // typed, Erase's and an old backup's too (board F15): with a tag's text, or a copy's, it is the seed.
                    val secretsOnScreen = wordsOnScreen || (
                        page == null && when (vm.tab) {
                            Screen.Verify -> true

                            Screen.Backup ->
                                vm.step == BackupStep.Password ||
                                    (vm.step == BackupStep.Tag && vm.typingOldPassword)

                            Screen.Erase -> vm.typingErasePassword

                            else -> false
                        }
                        )
                    Banners(
                        if (page ==
                            Page.Antenna
                        ) {
                            NfcState.Ready
                        } else {
                            nfcState
                        },
                        openNfcSettings, overlayDetected, accessibilityApps,
                        { settings(SettingsPage.Accessibility) }, hideAccessibilityBanner,
                        // Password screens too: a screen reader speaks every key (board C24).
                        speaking =
                        accessibilityOn && !accessibilityNoticeHidden && accessibilityApps.isEmpty() &&
                            secretsOnScreen,
                        hideSpeaking = hideAccessibilityNotice,
                        debugging = debugging,
                        openDeveloperSettings = { settings(SettingsPage.Developer) },
                        online = radios.takeIf { secretsOnScreen && !it.offline && !offlineHidden },
                        hideOnline = hideOffline,
                        splitScreen = splitScreen,
                    )
                    when (page) {
                        Page.Antenna -> AntennaPage(vm, nfcState, openNfcSettings)

                        Page.About -> AboutPage(vm)

                        null -> when (vm.tab) {
                            null -> HomeScreen(vm)
                            Screen.Backup -> BackupScreen(vm)
                            Screen.Verify -> ReadScreen(vm, reveal = false)
                            Screen.Restore -> ReadScreen(vm, reveal = true)
                            Screen.Erase -> EraseScreen(vm)
                        }
                    }
                }
            }
        }
        if (veiled && !blurs) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
    }
    if (pausedVeil) {
        Box(Modifier.fillMaxSize().padding(Gutter), contentAlignment = Alignment.Center) {
            Notice(
                Tone.Info,
                "SeedTag is in the background",
                "Another window is in front of SeedTag, so SeedTag hides the screen and doesn't read tags. Go back to " +
                    "SeedTag to continue. If nothing is touched, what you entered is cleared after a few minutes.",
            )
        }
    }
    CompositionLocalProvider(LocalTechnical provides vm.showTechnical) { Dialogs(vm, leave, openSettings, close) }
}

/**
 * While secrets are in memory: the screen stays on (a screen timeout would stop the app and wipe them
 * mid-entry), and the app's own idle timeout runs instead, paused while Argon2 works. Its own
 * composable, so a touch only recomposes this.
 */
@Composable
private fun IdleWatch(vm: SeedTagViewModel) {
    val view = LocalView.current
    val holding by remember(vm) { derivedStateOf { vm.holdsSecrets } }
    DisposableEffect(holding) {
        view.keepScreenOn = holding
        onDispose { view.keepScreenOn = false }
    }
    // Not idle while Argon2 runs or a tag is being read or written.
    val working = vm.busy != null || vm.scanPrompt?.working != null
    LaunchedEffect(holding, vm.touches, working) {
        if (!holding || working) return@LaunchedEffect
        delay(IDLE_WARN_MS)
        vm.idleWarning()
        delay(IDLE_GRACE_MS)
        vm.idleTimeout()
    }
}

/**
 * Airplane mode, Wi-Fi and Bluetooth as the phone's settings have them (readable without a permission, board C5).
 * Mobile data can't be read, but airplane mode switches it off.
 */
data class Radios(val airplane: Boolean = false, val wifi: Boolean = false, val bluetooth: Boolean = false) {
    /** No connection SeedTag can see. */
    val offline: Boolean get() = airplane && !wifi && !bluetooth

    /** What's on although airplane mode is on, for the text ("Wi-Fi", "Wi-Fi and Bluetooth"); empty if nothing. */
    val names: String get() = listOfNotNull("Wi-Fi".takeIf { wifi }, "Bluetooth".takeIf { bluetooth }).joinToString(
        " and ",
    )

    /** [names] with its verb: "Wi-Fi is", "Wi-Fi and Bluetooth are". */
    val stillOn: String get() = names + if (wifi && bluetooth) " are" else " is"
}

/** [Radios], for the start page. */
internal val LocalRadios = compositionLocalOf { Radios() }

/** Counts closed prompts and dialogs; [StepScreen] scrolls to the top when it changes. */
internal val LocalActionsDone = compositionLocalOf { 0 }

/** A text style whose line box is just the font's height, centered, so the letters sit on a row's center line. */
private fun TextStyle.centered() =
    copy(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both))

/**
 * The top bar: one row, so the icon, the title, ⓘ and ✕ Close SeedTag (or the back arrow, a task's or page's title
 * and ✕) all share the same vertical center. ← goes from a page to what's under it, and from a task to the start page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Header(
    page: Page?,
    task: Screen?,
    onBack: () -> Unit,
    onAbout: () -> Unit,
    onClose: () -> Unit,
    closeEnabled: Boolean,
) {
    Row(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(TopAppBarDefaults.windowInsets)
            .height(64.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (page != null || task != null) {
            IconButton(onClick = onBack) { Icon(ImageVector.vectorResource(R.drawable.ic_arrow_back), "Back") }
            Spacer(Modifier.width(4.dp))
        } else {
            // The start page shows the icon and the name large, as Seedcoy does: the bar has only ⓘ and ✕.
            Spacer(Modifier.width(12.dp))
        }
        Text(
            page?.title ?: task?.title ?: "",
            style = MaterialTheme.typography.titleLarge.centered(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (page == null && task == null) {
            IconButton(onClick = onAbout) { Icon(iconOf(Tone.Info), Page.About.title) }
        }
        if (page != Page.About) {
            IconButton(onClick = onClose, enabled = closeEnabled) {
                Icon(ImageVector.vectorResource(R.drawable.ic_close), CLOSE_SEEDTAG)
            }
        }
    }
}

/** The launcher icon at [size]: its foreground on the icon's own background, cropped like a launcher does. */
@Composable
internal fun AppIcon(size: Dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.27f)).background(Color(0xFF121418)),
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(size).scale(1.45f))
    }
}

/**
 * Device-level problems, above whatever is on screen, each as short as it can be: what's wrong and what to do, with
 * the why behind **Learn more** ([Banner]), so that with a large font and a keyboard open some of the screen still shows.
 */
@Composable
private fun Banners(
    nfcState: NfcState,
    openNfcSettings: () -> Unit,
    overlayDetected: Boolean,
    accessibilityApps: List<AccessApp>,
    openAccessibilitySettings: () -> Unit,
    hideAccessibilityBanner: () -> Unit,
    speaking: Boolean = false,
    hideSpeaking: () -> Unit = {},
    debugging: Boolean = false,
    openDeveloperSettings: () -> Unit = {},
    online: Radios? = null,
    hideOnline: () -> Unit = {},
    splitScreen: Boolean = false,
) {
    val any =
        nfcState != NfcState.Ready || overlayDetected || accessibilityApps.isNotEmpty() || speaking || debugging ||
            online != null || splitScreen
    if (!any) return
    Column(Modifier.padding(horizontal = Gutter, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (nfcState != NfcState.Ready) {
            Banner(
                Tone.Caution,
                if (nfcState == NfcState.Missing) "This device has no NFC" else "NFC is turned off",
                if (nfcState ==
                    NfcState.Missing
                ) {
                    "SeedTag can't read or write tags on this phone."
                } else {
                    "SeedTag needs NFC to read " +
                        "and write tags."
                },
                links = if (nfcState == NfcState.Disabled) listOf("Turn on NFC" to openNfcSettings) else emptyList(),
            )
        }
        if (overlayDetected) {
            Banner(
                Tone.Caution,
                "Another app is covering SeedTag",
                // All of it always visible: a tap on Learn more would be ignored too (board F7).
                "Close that app before you go on. If you don't know which app that is, don't enter your seed.",
                "SeedTag ignores your taps while another app covers SeedTag. Screen dimmers, blue-light filters and chat " +
                    "bubbles cover SeedTag too – turn off all of those.",
            )
        }
        // Board C27: the other app may get a tag held to the phone; SeedTag writes nothing until it has the screen.
        if (splitScreen) {
            Banner(
                Tone.Caution,
                "SeedTag shares the screen",
                "Make SeedTag fill the screen. Until then SeedTag only checks tags.",
                "Another app on screen could also get a tag you hold to the phone, so SeedTag doesn't write, erase or " +
                    "protect tags here.",
            )
        }
        if (debugging) {
            Banner(
                Tone.Caution,
                "USB or wireless debugging is on",
                "Don't use this phone for a real seed while debugging is on.",
                "A computer this phone was ever allowed to debug can silently replace SeedTag with a look-alike, " +
                    "read everything on the screen as text (the words included), tap for you, or turn on an accessibility " +
                    "service" +
                    (
                        if (Build.VERSION.SDK_INT <=
                            Build.VERSION_CODES.R
                        ) {
                            ", and on this Android version that computer can " +
                                "also mirror the screen, SeedTag's included"
                        } else {
                            ""
                        }
                        ) +
                    ".\n\nIn **Developer options**, turn off **USB debugging** and **Wireless debugging**, and tap " +
                    "**Revoke USB debugging authorizations**.",
                links = listOf("Open Developer options" to openDeveloperSettings),
            )
        }
        // Where words or a password are typed or shown, and the phone isn't offline (board C5).
        if (online != null) {
            Banner(
                Tone.Caution,
                if (!online.airplane) "Airplane mode is off" else "${online.stillOn} still on",
                (if (!online.airplane) "Turn airplane mode on" else "Turn off ${online.names}") +
                    " before you go on. NFC keeps working.",
                "Another app on this phone could send out what you type or see here.",
                links = listOf("Hide" to hideOnline),
            )
        }
        if (accessibilityApps.isNotEmpty()) {
            AccessibilityBanner(
                accessibilityApps,
                openAccessibilitySettings,
                hideAccessibilityBanner,
            )
        }
        // Preinstalled services the banner above leaves out: neutral, since they're the phone's own (board B23).
        if (speaking) {
            Banner(
                Tone.Info,
                "Accessibility is on",
                "If you don't need the accessibility feature now, turn the feature off before you enter or restore a seed.",
                "A screen reader or another accessibility feature of this phone is on (TalkBack or Select to Speak, say). A " +
                    "screen reader may read aloud the words, or each key of a password, and passes everything on to a " +
                    "text-to-speech app.",
                links = listOf("Open settings" to openAccessibilitySettings, "Hide" to hideSpeaking),
            )
        }
    }
}

/**
 * One warning above the screen, kept short: [title], one line on what to do ([text]), and [details] (and [extra])
 * only behind **Learn more**. [links] sit next to it on one line, wrapping only when the font is too large for that.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Banner(
    tone: Tone,
    title: String,
    text: String,
    details: String? = null,
    links: List<Pair<String, () -> Unit>> = emptyList(),
    extra: (@Composable () -> Unit)? = null,
) {
    val t = colorsOf(tone)
    var open by remember { mutableStateOf(false) }
    val link = if (tone == Tone.Info) MaterialTheme.colorScheme.primary else t.accent
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = t.container) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(iconOf(tone), null, tint = t.accent, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = t.content)
                Text(marked(text), style = MaterialTheme.typography.bodyMedium, color = t.content.copy(alpha = 0.86f))
                if (open) {
                    details?.let {
                        Text(
                            marked(it),
                            style = MaterialTheme.typography.bodyMedium,
                            color = t.content.copy(alpha = 0.86f),
                        )
                    }
                    extra?.invoke()
                }
                if (details != null || extra != null || links.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        if (details != null ||
                            extra != null
                        ) {
                            Link(if (open) "Show less" else "Learn more", color = link) { open = !open }
                        }
                        for ((label, onClick) in links) Link(label, color = link, onClick = onClick)
                    }
                }
            }
        }
    }
}

/** An app with an accessibility service switched on: its own name ([name], chosen by whoever made it, through [AppLabel.clean]) and package. */
data class AccessApp(val name: String, val pkg: String)

/**
 * Apps with accessibility access can read the screen and see every tap, seed words included. The name is the app's own
 * choice, so the banner doesn't ask the user to judge it (board C8): none of them is part of Android.
 */
@Composable
private fun AccessibilityBanner(apps: List<AccessApp>, openSettings: () -> Unit, hide: () -> Unit) {
    val one = apps.size == 1
    // "Calling itself": the name is all a beginner sees of it, and malware picks a trustworthy one (board F8).
    val text =
        (if (one) "An app calling itself " else "Apps calling themselves ") +
            Marks.escape(AppLabel.quoted(apps.map { it.name })) +
            " can read this screen. Turn " + (if (one) "that app" else "all of those apps") +
            " off in **Settings › Accessibility** before you type or show anything secret."
    val details = "Accessibility access lets an app read the screen and see what you tap. " +
        (
            if (one) {
                "That app isn't part of Android, whatever the name says – the app was"
            } else {
                "None of those apps is " +
                    "part of Android, whatever the names say – the apps were"
            }
            ) +
        " installed on this phone, and malware often names itself after " +
        "TalkBack or Google." +
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            " SeedTag hides the screen from apps that aren't accessibility tools, but a malicious app can pretend to be an " +
                "accessibility tool."
        } else {
            " On this Android version, SeedTag can't hide the screen from such apps."
        }
    Banner(
        Tone.Caution,
        "Apps that can read your screen",
        text,
        details,
        links = listOf("Open settings" to openSettings, "Hide" to hide),
        extra = if (LocalTechnical.current) {
            {
                TechNote(
                    "Enabled accessibility services without FLAG_SYSTEM: " +
                        Marks.escape(apps.joinToString(", ") { "${it.name} (${it.pkg})" }),
                )
            } // technical
        } else {
            null
        },
    )
}
