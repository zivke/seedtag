// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag

import android.os.Build
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Slider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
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
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import rs.zivke.seedtag.core.Marks
import rs.zivke.seedtag.core.SafetyLevel
import rs.zivke.seedtag.core.SafetyStep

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
        Tone.Info -> ToneColors(c.surfaceContainer, c.onSurfaceVariant, c.onSurface)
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
 * A message that matters before a step. Caution (risky, permanent, or a security risk) is red with
 * a hairline red border and a warning icon, the only red cards in the app, so it's never mistaken
 * for explanation. [details] fold away behind "Learn more" so a screen stays short.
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
        border = if (tone == Tone.Caution) BorderStroke(1.dp, t.accent.copy(alpha = 0.45f)) else null,
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(iconOf(tone), null, tint = t.accent, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = t.content)
                text?.let { Text(marked(it), style = MaterialTheme.typography.bodyMedium, color = t.content.copy(alpha = 0.86f)) }
                details?.let { Expandable(it, t.content.copy(alpha = 0.86f), if (tone == Tone.Info) MaterialTheme.colorScheme.primary else t.accent) }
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
    for (span in Marks.spans(text)) when (span.style) {
        Marks.Style.Plain -> append(span.text)
        Marks.Style.Tap -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(span.text) }
        Marks.Style.Read -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(span.text) }
    }
}

/** The tag's message isn't exactly what SeedTag writes: what's different, when that's fine, and when it isn't. */
@Composable
internal fun TagDiffersNotice(differences: List<String>) {
    val list = if (differences.size == 1) differences[0] else differences.dropLast(1).joinToString(", ") + " and " + differences.last()
    Notice(
        Tone.Caution,
        "This tag isn't exactly as SeedTag writes it",
        "SeedTag writes one Text record with the backup's text and nothing else. This tag has $list. The backup " +
            "still opened.\n\nThat's expected if the tag was written or changed with another app: for example, " +
            "text from seedtag.py encrypt written with an NFC app. If nobody did that, whatever wrote this tag " +
            "wasn't a genuine SeedTag, and it may have hidden your seed on the tag for someone who reads it later. " +
            "Then treat the seed as exposed: move your funds to a new seed, and back that up with a SeedTag you trust.",
    )
}

/** What to check when a password doesn't open a tag, most likely cause first. */
internal fun wrongPasswordText(d: Dialog.WrongPassword): String {
    val words = d.nonWords
    val hint = when {
        words == null -> ""
        words.isEmpty() -> " Every word is a BIP39 word, so a mistyped word would be another real word: compare each one."
        else -> {
            val list = if (words.size == 1) "${words[0]}" else words.dropLast(1).joinToString(", ") + " and ${words.last()}"
            if (words.size == 1) {
                " Word $list isn't a BIP39 word. A generated passphrase uses only BIP39 words, so if yours is one, " +
                    "check that word first."
            } else {
                " Words $list aren't BIP39 words. A generated passphrase uses only BIP39 words, so if yours is one, " +
                    "check those first."
            }
        }
    }
    val intro = "Either it isn't the password this backup was written with, or the tag's data is damaged. SeedTag " +
        "already tried it without extra spaces and in lower case.\n\n" +
        "1. Tap **Show** and compare the password with your written copy, word by word and letter by letter.$hint\n\n"
    return intro + if (d.erase) {
        "2. Maybe this backup was written with another password. If you're sure it's the backup you mean to " +
            "erase, you can erase it without checking the password.\n\n" +
            "3. Not sure? Try the password with seedtag.py on a computer before you erase anything (README, " +
            "*Recovering on a computer*)."
    } else {
        "2. Check that this is the right tag: another tag may have another password.\n\n" +
            "3. Still no luck? Try seedtag.py on a computer (README, *Recovering on a computer*). If the right " +
            "password fails there too, this tag's data is damaged: restore from another backup of your seed."
    }
}

/** "Learn more" that reveals [text] in place. */
@Composable
private fun ColumnScope.Expandable(text: String, textColor: Color, linkColor: Color) {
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
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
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
        Icon(iconOf(item.tone), null, tint = t.accent, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                item.title,
                style = MaterialTheme.typography.titleSmall,
                color = if (caution) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            Text(marked(item.text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            item.details?.let { Expandable(it, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.primary) }
            item.action?.let { (label, onClick) -> Link(label, onClick = onClick) }
        }
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Step $step of $total",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(total) { i ->
                Box(
                    Modifier.weight(1f).height(3.dp).background(
                        if (i < step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        CircleShape,
                    ),
                )
            }
        }
        Text(title, style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall)
        subtitle?.let { Text(marked(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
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
    AnimatedVisibility(scroll.canScrollBackward, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxWidth().height(16.dp).background(Brush.verticalGradient(listOf(bg, bg.copy(alpha = 0f)))))
    }
    AnimatedVisibility(scroll.canScrollForward, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier.fillMaxWidth().height(48.dp).background(Brush.verticalGradient(listOf(bg.copy(alpha = 0f), bg))),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                Modifier
                    .padding(bottom = 6.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .clickable { scope.launch { scroll.animateScrollBy(scroll.viewportSize * 0.8f) } },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    ImageVector.vectorResource(R.drawable.ic_keyboard_arrow_down),
                    "More below: scroll down",
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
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
    ) { Text(text, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant) }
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
        Text(marked(subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** Label / value lines in one quiet card. [Fact.tone] colors the value (null: plain). */
internal class Fact(val label: String, val value: String, val tone: Tone? = null, val mono: Boolean = false)

@Composable
internal fun Facts(facts: List<Fact>) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column {
            facts.forEachIndexed { i, f ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(f.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        if (f.mono) AnnotatedString(f.value) else marked(f.value),
                        style = if (f.mono) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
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
                Box(Modifier.size(24.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", style = MaterialTheme.typography.labelMedium)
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
            // The whole range, red to green, with a dot at each stop.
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
                        drawCircle(ring.copy(alpha = 0.7f), radius = r * 0.45f, center = Offset(size.width * i / stops, r))
                    }
                }
            },
        )
        Text(
            if (level == null) {
                "No advice: this list keeps only what the steps are and the warnings about a problem right now, and " +
                    "there are no next steps after writing. "
            } else {
                level.summary + " Each level includes the advice of the ones before it. "
            } +
                "This only changes the advice SeedTag shows: it encrypts, writes and checks the backup the same way at " +
                "every level and never blocks anything" +
                (if (level != null && level >= SafetyLevel.Paranoid) ", though it rates a password of BIP39 words as made " +
                    "with coins or dice, as this level asks" else "") +
                ". Warnings about a problem right now always show.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val uri = LocalUriHandler.current
        Link("Each level in detail, on GitHub ↗") {
            // The browser is another app: going there stops SeedTag, which wipes what was entered. Ask first.
            if (vm.holdsSecrets) vm.dialog = Dialog.ConfirmLink(SAFETY_LEVELS_URL) else runCatching { uri.openUri(SAFETY_LEVELS_URL) }
        }
    }
}

/**
 * What to know before a procedure, as one checklist: going offline (live airplane-mode state),
 * having the tag ready, reading carefully, the procedure's own point, and the disclaimer. The fixed
 * advice follows the advice level, and goes with No advice; the live warnings (offline, debugging), what the steps
 * are and the disclaimer always show.
 */
@Composable
internal fun Preflight(vm: SeedTagViewModel, flow: Flow) {
    val level = vm.adviceLevel
    SafetyLevelPicker(vm)
    val restart = "tap **Close SeedTag** (**✕**, top right) and restart the phone before it goes back online. Some spyware " +
        "doesn't survive a restart and loses whatever it captured."
    val offline = if (LocalAirplaneMode.current) {
        Item(
            Tone.Info,
            "Airplane mode is on",
            "Check that Wi-Fi and Bluetooth are off too – they can be turned on even in airplane mode.",
            "When you're done, $restart",
        )
    } else {
        Item(
            Tone.Caution,
            "Go offline first",
            "SeedTag can't go online, but other apps on this phone can – and malware could send out whatever you type or see here.",
            "On a spare phone that's never online, nothing can be sent out anyway. On your everyday phone, the " +
                "following reduces the risk but can't remove it completely: restart the phone, turn on airplane mode and check that Wi-Fi " +
                "and Bluetooth are off (NFC normally stays on). When you're done, $restart That stops malware that " +
                "sends data out right away, but not malware that survives the restart and sends what it caught later: " +
                "only a phone that's never online protects against that.",
        )
    }
    val items = buildList {
        // Verify shows no words and asks before anything that can't be undone: a shorter list (board B31).
        if (flow != Flow.Verify && level != null) add(
            Item(
                Tone.Advice,
                "Read every screen carefully",
                "Each one says exactly what to do. Read all of it, including every **Learn more**, before you actually " +
                    "do anything – the details matter. Some steps, such as overwriting a tag or making it read-only, can't be " +
                    "undone.",
            ),
        )
        // Which SeedTag: where it came from, and from Careful on, checked (board: security levels).
        if (flow != Flow.Verify && level != null) add(
            Item(
                Tone.Advice,
                if (level >= SafetyLevel.Careful) "Only a SeedTag you've checked" else "Only the official SeedTag",
                when {
                    level.has(SafetyStep.ReproduceBuild) ->
                        "Build it yourself from the release tag, or compare the APK's SHA-256 with the one from the release's " +
                            "CI build, and check its signing certificate."
                    level.has(SafetyStep.CheckCertificate) ->
                        "Install it only from its official release page, and check its signing certificate on a computer."
                    else -> "Install it only from its official release page, never from a link someone sent you."
                },
                "A fake SeedTag can look exactly like this one and send your seed to someone, and nothing inside an app " +
                    "can tell you which one you have. On a computer, apksigner verify --print-certs seedtag.apk must show " +
                    "the certificate's SHA-256 given in the README (*Signing a release*); the README's *Build integrity* says how " +
                    "to rebuild the APK or compare it with the CI build. If you didn't, do it before a real backup.",
            ),
        )
        when {
            level == null -> {}
            level.has(SafetyStep.SparePhone) -> add(
                Item(
                    Tone.Advice,
                    "Use a spare phone",
                    "A factory-reset phone with nothing else installed, used only for this" +
                        (if (level.has(SafetyStep.NeverOnline)) ", that never goes online again." else "."),
                    SPARE_PHONE_DETAILS,
                ),
            )
            level >= SafetyLevel.Careful -> add(Item(Tone.Advice, SPARE_PHONE_TITLE, SPARE_PHONE_SUMMARY, SPARE_PHONE_DETAILS))
        }
        // In private: always where the words are shown (Restore); from Careful on where they're typed too,
        // with no app watching either.
        if (level != null && (flow == Flow.Restore || (flow == Flow.Backup && level.has(SafetyStep.Private)))) {
            add(
                Item(
                    Tone.Advice,
                    "Only do this in private",
                    (if (flow == Flow.Restore) "The words will be shown on screen. " else "You'll type the seed's words. ") +
                        "Make sure no one – and no camera – can see the screen" +
                        (if (level.has(SafetyStep.FewerApps)) ", and turn off accessibility apps, screen dimmers, blue-light " +
                            "filters and chat bubbles you don't need: they can see or cover SeedTag's screen." else "."),
                    "They're hidden again as soon as you leave the app. SeedTag warns about other apps with accessibility " +
                        "access and about an overlay over its screen at every level.",
                ),
            )
        }
        add(offline)
        if (LocalDebugging.current) {
            add(
                Item(
                    Tone.Caution,
                    "USB or wireless debugging is on",
                    "A computer this phone was ever allowed to debug can silently replace SeedTag with a look-alike or " +
                        "turn on an accessibility service" +
                        (if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.R) ", and on this Android version it can also " +
                            "mirror the screen, SeedTag's included" else "") +
                        ". Don't use this phone for a real seed while debugging is on.",
                    "In **Developer options**, turn off **USB debugging** and **Wireless debugging**, and tap " +
                        "**Revoke USB debugging authorizations**.",
                    "Open Developer options" to LocalOpenDeveloperSettings.current,
                ),
            )
        }
        add(
            Item(
                Tone.Info,
                "Hold the tag to the phone only when asked",
                (if (flow == Flow.Backup) "The app will ask for it twice – once now to check it and once at the end to write the backup. " else "The app will ask for it once, after you've typed the password. ") +
                    "You don't need to hold it while you read or type. When asked, hold it flat over the phone's NFC " +
                    "spot and keep it still until the app says it's done. The app only reads or writes the tag while " +
                    "it's held there.",
                "The spot is usually near the middle or the top of the back. A thick or metal case can block it. If " +
                    "the tag moves away too early, nothing is lost – just hold it there again. Small tags and rings have a " +
                    "small NFC symbol on them; put that side right against the spot.",
                "Find where to hold it" to { vm.page = Page.Antenna },
            ),
        )
        if (flow != Flow.Verify) add(
            Item(
                Tone.Info,
                "Nothing is kept",
                "Everything you type or decrypt is cleared as soon as you leave SeedTag, and nothing is ever saved on " +
                    "the phone. If you leave halfway through, you'll have to type it again.",
                CLOSE_DETAILS,
            ),
        )
        if (flow == Flow.Verify) {
            add(
                Item(
                    Tone.Info,
                    "What a check does",
                    "It checks that the tag can be read, that your written password opens it and that it holds a valid " +
                        "seed – without ever showing the words.",
                    "Type the password from your written copy, not from memory – that checks the copy too. You'll get ✓ " +
                        "and the seed ID, and right after a backup, it also tells you whether the tag holds the seed you " +
                        "just wrote. Verify after every backup, before you make the tag read-only and again every now and then (say, " +
                        "once a year) to make sure the tag still reads.",
                ),
            )
        }
        if (flow == Flow.Backup) {
            add(Item(Tone.Advice, "Use at your own risk", "There's no warranty, and it's up to you to make sure this phone is free of malware.", DISCLAIMER))
        }
    }
    Checklist("Before you start", items)
}

internal enum class Flow { Backup, Verify, Restore }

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
        val window = checkNotNull((view.parent as? DialogWindowProvider)?.window) { "GuardDialogWindow outside a dialog" }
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
