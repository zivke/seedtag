// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag

import android.os.Build
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch
import rs.zivke.seedtag.core.Marks
import rs.zivke.seedtag.core.NdefText
import rs.zivke.seedtag.core.SafetyLevel
import rs.zivke.seedtag.core.SafetyStep
import kotlin.math.roundToInt

// ========================================================= components ===

/**
 * [Caution] (red) is for what's wrong or dangerous right now, or can't be undone; [Advice] (amber) for advice that's
 * always true, so the red keeps meaning something (board B31).
 */
internal enum class Tone { Info, Advice, Caution, Success }

internal class ToneColors(val container: Color, val accent: Color, val content: Color)

@Composable
internal fun colorsOf(tone: Tone): ToneColors {
    val c = MaterialTheme.colorScheme
    val x = LocalExtra.current
    return when (tone) {
        Tone.Info -> ToneColors(c.surfaceContainerHigh, c.secondary, c.onSurface)
        Tone.Advice -> ToneColors(x.adviceContainer, x.fair, x.onAdviceContainer)
        Tone.Caution -> ToneColors(c.errorContainer, c.error, c.onErrorContainer)
        Tone.Success -> ToneColors(x.successContainer, x.success, x.onSuccessContainer)
    }
}

/** The icons are Material Symbols, copied into res/drawable (Apache-2.0; source in each file). */
@Composable
internal fun iconOf(tone: Tone): ImageVector = ImageVector.vectorResource(
    when (tone) {
        Tone.Info, Tone.Advice -> R.drawable.ic_info
        Tone.Caution -> R.drawable.ic_warning
        Tone.Success -> R.drawable.ic_check_circle
    },
)

/**
 * A message that matters before a step: a tinted card, no border. Caution (risky, permanent, or a security risk) is
 * red with a warning icon, the only red cards in the app, so it's never mistaken for explanation. [details] fold away behind "Learn more" so a screen stays short.
 */
@Composable
internal fun Notice(
    tone: Tone,
    title: String,
    text: String? = null,
    details: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val t = colorsOf(tone)
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = t.container,
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(iconOf(tone), null, tint = t.accent, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = t.content)
                text?.let {
                    Text(marked(it), style = MaterialTheme.typography.bodyMedium, color = t.content.copy(alpha = 0.86f))
                }
                details?.let {
                    Expandable(
                        it,
                        t.content.copy(alpha = 0.86f),
                        if (tone == Tone.Info) MaterialTheme.colorScheme.primary else t.accent,
                    )
                }
                action?.invoke()
            }
        }
    }
}

/**
 * The app's own text with what it names set off ([Marks]): something to tap (`**Scan tag**`) in semi-bold, something
 * to read (`*Tag erased*`) in italics. A screen reader gets the words without the stars. Never for a password, a word
 * or anything read from a tag.
 */
internal fun marked(text: String): AnnotatedString = buildAnnotatedString {
    for (span in Marks.spans(text)) {
        when (span.style) {
            Marks.Style.Plain -> append(span.text)
            Marks.Style.Tap -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(span.text) }
            Marks.Style.Read -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(span.text) }
        }
    }
}

/** The tag's message isn't exactly what SeedTag writes: what's different, when that's fine, and when it isn't. */
@Composable
internal fun TagDiffersNotice(differences: List<String>) {
    val list = NdefText.listed(differences)
    // Board C6: a link or an app on the tag isn't something another app does by accident.
    if (NdefText.OPENS_SOMETHING in differences) {
        return Notice(
            Tone.Caution,
            "Someone changed this tag",
            "Besides the backup, this tag has $list. SeedTag never writes such a record. Don't follow anything the " +
                "tag opens, and don't use this tag any more – write the backup to a new tag with a SeedTag you " +
                "trust, then destroy this tag. If you didn't add the record yourself, whoever did may also have read " +
                "the tag.",
        )
    }
    Notice(
        Tone.Caution,
        "This tag isn't exactly as SeedTag writes a tag",
        "SeedTag writes one Text record with the backup's text and nothing else. This tag has $list. The backup " +
            "opens anyway.\n\nThat's expected if the tag was written or changed with another app. If nobody did " +
            "that, whatever wrote this tag wasn't a genuine SeedTag, and may have hidden your seed on the tag for " +
            "someone to read later. Then treat the seed as exposed – move your funds to a new seed, and back up the " +
            "new seed with a SeedTag you trust.",
    )
}

/**
 * For a dialog about a tag that didn't open (wrong password, newer format, damaged): how it differs from what SeedTag
 * writes, so a tampered tag isn't only seen after a successful decrypt (board C6). Empty if it doesn't differ.
 */
internal fun differsLine(differences: List<String>): String = when {
    differences.isEmpty() -> ""

    NdefText.OPENS_SOMETHING in differences -> "\n\nThis tag also has ${NdefText.listed(differences)}. SeedTag never " +
        "writes such a record – someone changed this tag. Don't follow anything the tag opens, and don't trust this " +
        "tag."

    else -> "\n\nThis tag also isn't exactly as SeedTag writes a tag – there's ${NdefText.listed(differences)}. If " +
        "nobody changed the tag with another app, don't trust this tag."
}

/** What to check when a password doesn't open a tag, most likely cause first. */
internal fun wrongPasswordText(d: Dialog.WrongPassword, level: SafetyLevel?): String {
    // The computer tool is advice from Paranoid on (SAFETY-LEVELS.md); below that it isn't mentioned.
    val computer = level != null && level >= SafetyLevel.Paranoid
    val words = d.nonWords
    val hint = when {
        words == null -> ""

        words.isEmpty() ->
            " Every word is on the word list passphrases are made from, so a mistyped word could be another " +
                "real word – compare each word."

        else -> {
            val list = if (words.size == 1) {
                "${words[0]}"
            } else {
                words.dropLast(1).joinToString(", ") + " and ${words.last()}"
            }
            if (words.size == 1) {
                " Word $list isn't on the word list. A generated passphrase uses only words from the list, so if you " +
                    "use a generated passphrase, check that word first."
            } else {
                " Words $list aren't on the word list. A generated passphrase uses only words from the list, so if " +
                    "you use a generated passphrase, check those words first."
            }
        }
    }
    val intro =
        "Either this backup was written with another password, or the tag's data is damaged. SeedTag already tried " +
            "the password without extra spaces and in lower case.\n\n1. Tap **Show** and compare the password with " +
            "your written copy, word by word and letter by letter.$hint\n\n"
    return intro + if (d.erase) {
        "2. Maybe this backup was written with another password. If you're sure this is the backup you mean to " +
            "erase, you can erase the backup without checking the password." +
            (
                if (computer) {
                    "\n\n3. Not sure? Try the password with SeedTag on a computer before you erase anything " +
                        "(README, *Recovering on a computer*)."
                } else {
                    " If you're not sure, don't erase the backup."
                }
                )
    } else {
        "2. Check that this is the right tag – another tag may have another password." +
            (
                if (computer) {
                    "\n\n3. Still no luck? Try SeedTag on a computer (README, *Recovering on a computer*). If the " +
                        "right password fails there too, this tag's data is damaged – restore from another backup of " +
                        "your seed."
                } else {
                    "\n\n3. Still no luck? Then this tag's data may be damaged – use another backup of your seed."
                }
                )
    }
}

/** "Learn more" that reveals [text] in place. */
@Composable
internal fun ColumnScope.Expandable(text: String, textColor: Color, linkColor: Color) {
    var open by remember { mutableStateOf(false) }
    AnimatedVisibility(open) { Text(marked(text), style = MaterialTheme.typography.bodyMedium, color = textColor) }
    Link(if (open) "Show less" else "Learn more", color = linkColor) { open = !open }
}

@Composable
internal fun Link(text: String, color: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = color,
        modifier = Modifier.clip(MaterialTheme.shapes.extraSmall).clickable(onClick = onClick).padding(vertical = 6.dp),
    )
}

/** One line of a checklist: like a [Notice], without its own card. */
private class Item(
    val tone: Tone,
    val title: String,
    val text: String,
    val details: String? = null,
    val action: Pair<String, () -> Unit>? = null,
)

/** A titled group of [Item]s in one quiet card, divided by hairlines. */
@Composable
private fun Checklist(title: String, items: List<Item>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel(title)
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column {
                items.forEachIndexed { i, item ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ChecklistRow(item)
                }
            }
        }
    }
}

@Composable
private fun ChecklistRow(item: Item) {
    val t = colorsOf(item.tone)
    val caution = item.tone == Tone.Caution
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(iconOf(item.tone), null, tint = t.accent, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                item.title,
                style = MaterialTheme.typography.titleSmall,
                color = if (caution) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                marked(item.text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            item.details?.let {
                Expandable(it, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.primary)
            }
            item.action?.let { (label, onClick) -> Link(label, onClick = onClick) }
        }
    }
}

/** A small-caps label above a group: *What do you want to do?* in capitals. A screen reader hears it as written. */
@Composable
internal fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics {
            contentDescription = text
            heading()
        },
    )
}

/** "Step 2 of 4", a segmented progress bar, the title and a one-line explanation. */
@Composable
internal fun StepHeader(
    step: Int,
    total: Int,
    title: String,
    subtitle: String? = null,
    compact: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(total) { i ->
                Box(
                    Modifier.weight(1f).height(4.dp).background(
                        if (i < step) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        CircleShape,
                    ),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Step $step of $total".uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).semantics { contentDescription = "Step $step of $total" },
            )
            trailing?.invoke()
        }
        Text(
            title,
            style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
        )
        subtitle?.let {
            Text(
                marked(it),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Every screen: content that scrolls, and an optional [bottom] area that stays put (the main
 * button, or a keyboard and its buttons), under a hairline.
 */
@Composable
internal fun StepScreen(
    scroll: ScrollState = rememberScrollState(),
    scrollToTop: Boolean = true,
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val actionsDone = LocalActionsDone.current
    val anchor = remember { ResultAnchor() }
    val margin = with(LocalDensity.current) { 16.dp.roundToPx() }
    LaunchedEffect(actionsDone, anchor.arrived) {
        if (!scrollToTop) return@LaunchedEffect
        withFrameNanos {} // the result that came with the closed prompt is laid out by now
        scroll.animateScrollTo(anchor.scrollTarget(scroll.viewportSize, margin) ?: 0)
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            CompositionLocalProvider(LocalResultAnchor provides anchor) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(scroll).onGloballyPositioned { anchor.content = it }
                        .padding(horizontal = Gutter, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    content = content,
                )
            }
            ScrollHints(scroll)
        }
        if (bottom != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = bottom,
            )
        }
    }
}

/** Where a [StepScreen]'s result is ([ScrollToResult]), relative to its scrolling content. */
private class ResultAnchor {
    var content: LayoutCoordinates? = null
    var result: LayoutCoordinates? = null

    /** Counts results that came without a prompt closing (the NFC-spot page's), to scroll to them too. */
    var arrived by mutableIntStateOf(0)

    /**
     * How far to scroll so the result is in view: no further than needed to show all of it (what's above stays
     * when it fits), but never past its top. Null without a result on screen.
     */
    fun scrollTarget(viewport: Int, margin: Int): Int? {
        val c = content?.takeIf { it.isAttached } ?: return null
        val r = result?.takeIf { it.isAttached } ?: return null
        val top = c.localPositionOf(r, Offset.Zero).y.toInt()
        val bottom = top + r.size.height
        return (bottom + margin - viewport).coerceIn(0, maxOf(0, top - margin))
    }
}

private val LocalResultAnchor = staticCompositionLocalOf<ResultAnchor?> { null }

/**
 * A screen's result (a tag's scan, a checked password): when a prompt or dialog closes, [StepScreen] scrolls to it
 * rather than to the top, so with a large font it isn't left below the explanations that came before it. A result
 * that comes without a prompt scrolls into view when its [key] changes. Not [enabled]: what it wraps isn't a result
 * yet (a page that waits for a tag), and the screen scrolls as before.
 */
@Composable
internal fun ScrollToResult(key: Any? = null, enabled: Boolean = true, content: @Composable () -> Unit) {
    val anchor = LocalResultAnchor.current
    DisposableEffect(anchor, enabled) { onDispose { anchor?.result = null } }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(key, enabled) {
        if (!first && enabled) anchor?.let { it.arrived++ }
        first = false
    }
    Box(Modifier.onGloballyPositioned { if (enabled) anchor?.result = it }) { content() }
}

/**
 * Shows that a screen (or a dialog's text, on [bg]) goes on beyond what's visible, e.g. above a keyboard: a fade at
 * the edge with more content, and at the bottom a ↓ button that scrolls most of a screen further.
 */
@Composable
internal fun BoxScope.ScrollHints(scroll: ScrollState, bg: Color = MaterialTheme.colorScheme.background) {
    val scope = rememberCoroutineScope()
    AnimatedVisibility(
        scroll.canScrollBackward,
        Modifier.align(Alignment.TopCenter),
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Box(Modifier.fillMaxWidth().height(16.dp).background(Brush.verticalGradient(listOf(bg, bg.copy(alpha = 0f)))))
    }
    AnimatedVisibility(
        scroll.canScrollForward,
        Modifier.align(Alignment.BottomCenter),
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Box(
            Modifier.fillMaxWidth().height(48.dp).background(Brush.verticalGradient(listOf(bg.copy(alpha = 0f), bg))),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                Modifier
                    .padding(bottom = 6.dp)
                    .size(40.dp)
                    .shadow(4.dp, CircleShape)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .clickable { scope.launch { scroll.animateScrollBy(scroll.viewportSize * 0.8f) } },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    ImageVector.vectorResource(R.drawable.ic_keyboard_arrow_down),
                    "More below – scroll down",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
internal fun PrimaryButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().height(52.dp), enabled = enabled) { Text(text) }
}

@Composable
internal fun SecondaryButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        enabled = enabled,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Text(
            text,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Permanent or destructive: outlined in red, unlike every other button. */
@Composable
internal fun DangerButton(text: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
    ) { Text(text) }
}

/** Big status mark, title and one line under it: the top of a result screen. */
@Composable
internal fun Hero(tone: Tone, title: String, subtitle: String) {
    val t = colorsOf(tone)
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp)
            // A result: a screen reader announces it when it appears (board B28). Never put a secret in
            // [title] or [subtitle]; announcements go to every accessibility service.
            .semantics(mergeDescendants = true) {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(72.dp).background(t.container, CircleShape), contentAlignment = Alignment.Center) {
            Icon(iconOf(tone), null, tint = t.accent, modifier = Modifier.size(36.dp))
        }
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(
            marked(subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Whether the seed ID and the tag check code are shown (board C10): from Careful on, where the level has you write
 * them down, or with technical details. At Basic they're left out, and so is any text that refers to them.
 */
@Composable
internal fun idsShown(vm: SeedTagViewModel): Boolean =
    vm.adviceLevel?.has(SafetyStep.NoteCodes) == true || LocalTechnical.current

/**
 * What SeedTag does about other apps on its screen, true to this Android version (board C26): before Android 12 it can't
 * hide other apps' windows, and notices one only when a touch lands under it.
 */
internal val SCREEN_GUARD: String =
    "SeedTag warns about apps that can read SeedTag's screen" +
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ", and hides windows other apps draw over SeedTag."
        } else {
            ". On this Android version SeedTag can't hide windows other apps draw over SeedTag, and notices such a " +
                "window only when the window covers the spot you tap – turn off screen dimmers, blue-light filters " +
                "and chat bubbles first."
        }

internal class Fact(
    val label: String,
    val value: String,
    val tone: Tone? = null,
    val mono: Boolean = false,
    val technical: Boolean = false,
)

/**
 * Label / value lines in one quiet card. [Fact.tone] colors the value (null: plain). [Fact.technical]: shown only with
 * **Show technical details** on ([LocalTechnical]).
 */
@Composable
internal fun Facts(facts: List<Fact>) {
    val technical = LocalTechnical.current
    val shown = facts.filter { technical || !it.technical }
    if (shown.isEmpty()) return
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            shown.forEachIndexed { i, f ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        f.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        if (f.mono) AnnotatedString(f.value) else marked(f.value),
                        style = if (f.mono) {
                            MaterialTheme.typography.titleMedium
                        } else {
                            MaterialTheme.typography.bodyLarge
                        },
                        fontFamily = if (f.mono) FontFamily.Monospace else null,
                        color = when (f.tone) {
                            Tone.Caution -> MaterialTheme.colorScheme.error
                            Tone.Success -> LocalExtra.current.success
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
            }
        }
    }
}

/** A numbered list of short steps. */
@Composable
internal fun Steps(steps: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        steps.forEachIndexed { i, s ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(24.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "${i + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Text(marked(s), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * The safety advice level (SAFETY-LEVELS.md), as a slider from no advice (red) through Basic, Careful and Paranoid to
 * Maximum (green): what the checklist below, the password step and Done's next steps follow. Advice only: SeedTag
 * works the same at every level and blocks nothing. Shared by Back up, Verify and Restore; a new run starts at
 * [SafetyLevel.DEFAULT]. The link opens SAFETY-LEVELS.md on GitHub, asking first if that would clear anything.
 */
@OptIn(ExperimentalMaterial3Api::class) // the Slider with its own thumb and track
@Composable
private fun SafetyLevelPicker(vm: SeedTagViewModel) {
    val x = LocalExtra.current
    val level = vm.adviceLevel
    val position = level?.let { it.ordinal + 1 } ?: 0
    val color = x.levels[position]
    val name = level?.title ?: "No advice"
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionLabel("Safety advice level")
        Text(name, style = MaterialTheme.typography.titleMedium, color = color)
        val ring = MaterialTheme.colorScheme.surface
        Slider(
            value = position.toFloat(),
            onValueChange = { v ->
                val p = v.roundToInt().coerceIn(0, SafetyLevel.entries.size)
                vm.adviceOff = p == 0
                if (p > 0) vm.safetyLevel = SafetyLevel.entries[p - 1]
            },
            valueRange = 0f..SafetyLevel.entries.size.toFloat(),
            steps = SafetyLevel.entries.size - 1,
            modifier = Modifier.semantics {
                contentDescription = "Safety advice level"
                stateDescription = name
            },
            // A round knob in the level's colour, ringed so it stands out on the track.
            thumb = {
                Box(
                    Modifier
                        .size(26.dp)
                        .shadow(3.dp, CircleShape)
                        .background(ring, CircleShape)
                        .padding(4.dp)
                        .background(color, CircleShape),
                )
            },
            // The whole range, red to blue, with a dot at each stop.
            track = {
                Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                    // The knob's centre runs from one end of this track to the other, so the stops are at the
                    // ends too; the bar reaches its half-height past them, so the end dots sit inside it.
                    val r = size.height / 2
                    drawRoundRect(
                        Brush.horizontalGradient(x.levels, startX = -r, endX = size.width + r),
                        topLeft = Offset(-r, 0f),
                        size = Size(size.width + 2 * r, size.height),
                        cornerRadius = CornerRadius(r, r),
                    )
                    val stops = SafetyLevel.entries.size
                    for (i in 0..stops) {
                        drawCircle(
                            ring.copy(alpha = 0.7f),
                            radius = r * 0.45f,
                            center = Offset(size.width * i / stops, r),
                        )
                    }
                }
            },
        )
        Text(
            if (level == null) {
                "No advice – this list only explains the steps, and there are no next steps after writing. "
            } else {
                level.summary + " Each level includes the advice of every lower level. "
            } +
                "The level only changes the advice – SeedTag backs up and checks tags the same way at every level " +
                "and never blocks anything. " +
                (
                    if (level != null && level >= SafetyLevel.Paranoid) {
                        "At ${level.title}, SeedTag treats a password of words " +
                            "from the list as made with coins or dice. "
                    } else {
                        ""
                    }
                    ) +
                "Whatever the level, SeedTag always warns you when something is wrong.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val uri = LocalUriHandler.current
        Link("Each level in detail, on GitHub ↗") {
            // The browser is another app: going there stops SeedTag, which wipes what was entered. Ask first.
            if (vm.holdsSecrets) {
                vm.dialog = Dialog.ConfirmLink(SAFETY_LEVELS_URL)
            } else {
                runCatching {
                    uri.openUri(SAFETY_LEVELS_URL)
                }
            }
        }
    }
}

/**
 * The start page's *Before you start*: the level picker and the advice for that level, the same for every task. The
 * fixed advice follows the level and goes with No advice; how to hold the tag and the disclaimer always show. The live
 * problems (offline, debugging, overlays, accessibility apps, NFC) are the start page's promises and every screen's
 * banners, not items here.
 */
@Composable
internal fun HomeChecklist(vm: SeedTagViewModel) {
    val level = vm.adviceLevel
    SafetyLevelPicker(vm)
    val items = buildList {
        if (level != null) {
            add(
                Item(
                    Tone.Advice,
                    "Read every screen carefully",
                    "Each screen says exactly what to do. Read the whole screen, including every **Learn more**, " +
                        "before you do anything – the details matter. Some steps, such as overwriting a tag or " +
                        "making a tag read-only, can't be undone.",
                ),
            )
        }
        // Which SeedTag: where it came from, and from Careful on, checked (board: security levels).
        if (level != null) {
            add(
                Item(
                    Tone.Advice,
                    if (level >= SafetyLevel.Careful) {
                        "Make sure your SeedTag is genuine"
                    } else {
                        "Install SeedTag from the official page"
                    },
                    when {
                        level.has(SafetyStep.ReproduceBuild) ->
                            "Build SeedTag yourself from the release tag, or compare the app file's SHA-256 with the " +
                                "SHA-256 from the release's official build, and check the app's signing certificate."

                        level.has(SafetyStep.CheckCertificate) ->
                            "Install SeedTag only from the official release page, and check the app's signing " +
                                "certificate."

                        else ->
                            "Install SeedTag only from the official release page, never from a link someone sent you."
                    },
                    "A fake SeedTag can look exactly like the genuine SeedTag and send your seed to someone, and " +
                        "nothing inside an app can tell you which SeedTag you have." +
                        (
                            if (level >= SafetyLevel.Careful) {
                                " Android's apksigner tool must show the certificate's SHA-256 given in the README " +
                                    "(*Signing a release*); the README's *Build integrity* says how to rebuild the " +
                                    "app or compare the app with the official build. If you haven't done that yet, " +
                                    "do so before a real backup."
                            } else {
                                ""
                            }
                            ),
                ),
            )
        }
        when {
            level == null -> {}

            level.has(SafetyStep.SparePhone) -> add(
                Item(
                    Tone.Advice,
                    "Use a spare phone",
                    "A factory-reset phone with nothing else installed, used only for this" +
                        (if (level.has(SafetyStep.NeverOnline)) " – a phone that never goes online again." else "."),
                    SPARE_PHONE_DETAILS,
                ),
            )

            level >= SafetyLevel.Careful -> add(
                Item(Tone.Advice, SPARE_PHONE_TITLE, SPARE_PHONE_SUMMARY, SPARE_PHONE_DETAILS),
            )
        }
        // Paranoid and up (board C13): the passphrase is asked for at step 5, with the seed typed and the idle wipe
        // running, so it's made before the start.
        if (level != null && level.has(SafetyStep.OwnPassphrase)) {
            add(
                Item(
                    Tone.Advice,
                    "Make your passphrase first",
                    "Before a backup, make your 7-word passphrase with coins or dice and write the passphrase down " +
                        "twice. Making a passphrase takes a while, and SeedTag asks for the passphrase only after " +
                        "the seed, clearing everything if left untouched for a few minutes. Print the word list " +
                        "beforehand, so you don't need a computer.",
                    DICE_PASSPHRASE,
                ),
            )
        }
        // In private wherever the words are typed or shown; from Careful on, with no app watching either.
        if (level != null) {
            add(
                Item(
                    Tone.Advice,
                    "Only do this in private",
                    "When you type or show your seed phrase, make sure nobody – and no camera – can see the screen" +
                        (
                            if (level.has(SafetyStep.FewerApps)) {
                                ", and turn off accessibility apps, screen dimmers, blue-light filters and chat " +
                                    "bubbles you don't need – such apps can see or cover SeedTag's screen."
                            } else {
                                "."
                            }
                            ),
                    "The words are hidden again as soon as you leave SeedTag. $SCREEN_GUARD",
                ),
            )
        }
        add(
            Item(
                Tone.Info,
                "Hold the tag to the phone only when asked",
                "You don't need to hold the tag while you read or type. When asked, hold the tag flat over the " +
                    "phone's NFC spot and keep the tag still until SeedTag says the scan is done. SeedTag can only " +
                    "read or write the tag while the tag is held there.",
                "The spot is usually near the middle or the top of the back. A thick or metal case can block the " +
                    "signal. If the tag moves away too early, nothing is lost – just hold the tag there again. Small " +
                    "tags and rings usually have an NFC symbol; put the side with the symbol right against the spot. " +
                    "**$FIND_SPOT**, below, shows where the spot is.",
            ),
        )
        add(
            Item(
                Tone.Advice,
                "Use at your own risk",
                "There's no warranty, and making sure this phone is free of malware is " +
                    "up to you.",
                DISCLAIMER,
            ),
        )
    }
    Checklist("Before you start", items)
}

/**
 * Dialogs are windows of their own, so the activity's guards don't cover them: drop touches that
 * come through another app's overlay (or, on Android 10–11, come while one covers part of the
 * dialog), hide overlays on Android 12+, and on Android 14+ keep
 * accessibility services that aren't accessibility tools out, as MainActivity does.
 */
@Composable
internal fun GuardDialogWindow() {
    val view = LocalView.current
    // In composition, not in an effect: done before the dialog's first frame is drawn (board B43).
    remember(view) {
        // Loud, not silent: without its window, none of this would hide anything.
        val window =
            checkNotNull((view.parent as? DialogWindowProvider)?.window) { "GuardDialogWindow outside a dialog" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) window.setHideOverlayWindows(true)
        // Android 10–11 can't hide overlays: also drop touches while one covers part of the dialog.
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.Q..Build.VERSION_CODES.R) {
            val callback = window.callback
            if (callback != null && callback !is ObscuredTouchFilter) window.callback = ObscuredTouchFilter(callback)
        }
        // The dialog's own view as well as its root, in case a child doesn't inherit it.
        for (v in setOf(view, view.rootView)) {
            v.filterTouchesWhenObscured = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                v.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)
            }
            v.excludeFromCaptureAndAutofill()
        }
        true
    }
}

/**
 * The text's third layer: what an expert wants to know (chips, data formats, encryption, the checks SeedTag runs, the
 * commands of seedtag.py), in a quiet *Technical* box, only with **Show technical details** on.
 */
@Composable
internal fun TechNote(text: String) {
    if (!LocalTechnical.current) return
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                TECHNICAL.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                marked(text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal const val TECHNICAL = "Technical"

/** **Show technical details** is on: [Fact.technical] facts and [TechNote]s show. */
internal val LocalTechnical = compositionLocalOf { false }
