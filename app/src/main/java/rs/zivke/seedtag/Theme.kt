// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ============================================================== theme ===
//
// One fixed palette, as Seedcoy's: navy ink and one warm orange accent. Red only for what is risky or permanent, green
// only for a result that's good, amber for advice that's always worth knowing. No dynamic (wallpaper) colors, so the
// app looks the same on every phone and its warnings always look like warnings.

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB25E),
    onPrimary = Color(0xFF2E1800),
    primaryContainer = Color(0xFF4A2E0B),
    onPrimaryContainer = Color(0xFFFFDDB8),
    secondary = Color(0xFFB4C3F2),
    onSecondary = Color(0xFF14204A),
    secondaryContainer = Color(0xFF26335E),
    onSecondaryContainer = Color(0xFFDCE3FF),
    tertiary = Color(0xFFB4C3F2),
    onTertiary = Color(0xFF14204A),
    background = Color(0xFF0E1220),
    onBackground = Color(0xFFE5E7EF),
    surface = Color(0xFF0E1220),
    onSurface = Color(0xFFE5E7EF),
    surfaceVariant = Color(0xFF22283A),
    onSurfaceVariant = Color(0xFFA2A9BC),
    surfaceContainerLowest = Color(0xFF0A0D18),
    surfaceContainerLow = Color(0xFF131829),
    surfaceContainer = Color(0xFF181D30),
    surfaceContainerHigh = Color(0xFF1F2538),
    surfaceContainerHighest = Color(0xFF282F44),
    outline = Color(0xFF454D66),
    outlineVariant = Color(0xFF2C3349),
    error = Color(0xFFFF8F86),
    onError = Color(0xFF3D0905),
    errorContainer = Color(0xFF41191A),
    onErrorContainer = Color(0xFFFFD6D1),
    inverseSurface = Color(0xFFE5E7EF),
    inverseOnSurface = Color(0xFF181D30),
    scrim = Color.Black,
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF9C4E00),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE4C7),
    onPrimaryContainer = Color(0xFF331A00),
    secondary = Color(0xFF1B2A5C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE3FA),
    onSecondaryContainer = Color(0xFF0F1A40),
    tertiary = Color(0xFF1B2A5C),
    onTertiary = Color.White,
    background = Color(0xFFF7F6F2),
    onBackground = Color(0xFF151A2C),
    surface = Color(0xFFF7F6F2),
    onSurface = Color(0xFF151A2C),
    surfaceVariant = Color(0xFFE9E8E3),
    onSurfaceVariant = Color(0xFF575E70),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F0EB),
    surfaceContainer = Color(0xFFEBEAE5),
    surfaceContainerHigh = Color(0xFFE5E4DE),
    surfaceContainerHighest = Color(0xFFDEDDD6),
    outline = Color(0xFFBDBCB4),
    outlineVariant = Color(0xFFDCDBD3),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFCE7E4),
    onErrorContainer = Color(0xFF410E0B),
    inverseSurface = Color(0xFF151A2C),
    inverseOnSurface = Color(0xFFF1F0EB),
    scrim = Color.Black,
)

/**
 * Colors Material has no slot for: a good result, "fair" in the strength meter, and advice (amber: what's always
 * worth knowing, as opposed to red for what's wrong right now, board B31). Light "fair" is over 5:1 on the
 * background, for its 12sp text (board B46; B06A00 was 4.0:1).
 */
internal class ExtraColors(
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val fair: Color,
    val adviceContainer: Color,
    val onAdviceContainer: Color,
    /**
     * The advice levels' colours: no advice red (the error colour), then Basic yellow, Careful light green, Paranoid
     * green and Maximum blue, so the default level doesn't look like a warning. Each is at least 4.5:1 on the background, and [onLevel] on each.
     */
    val levels: List<Color>,
    val onLevel: Color,
)

private val DarkExtra = ExtraColors(
    Color(0xFF7FD6A2),
    Color(0xFF15302A),
    Color(0xFFC8F0D7),
    Color(0xFFF2C46B),
    Color(0xFF332914),
    Color(0xFFF7E3BA),
    levels = listOf(Color(0xFFFF8F86), Color(0xFFE6D35C), Color(0xFFA8D97C), Color(0xFF7FD6A2), Color(0xFF8AB4F8)),
    onLevel = Color(0xFF0E1220),
)
private val LightExtra = ExtraColors(
    Color(0xFF1A7342),
    Color(0xFFE0F2E7),
    Color(0xFF0A2E18),
    Color(0xFF8A5A00),
    Color(0xFFFCEFD5),
    Color(0xFF2E1D00),
    levels = listOf(Color(0xFFB3261E), Color(0xFF7A6500), Color(0xFF3F7A12), Color(0xFF1A7342), Color(0xFF1A5FB4)),
    onLevel = Color.White,
)
internal val LocalExtra = staticCompositionLocalOf { DarkExtra }

private val AppTypography = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
        bodyLarge = t.bodyLarge.copy(lineHeight = 24.sp),
        bodyMedium = t.bodyMedium.copy(lineHeight = 21.sp),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
        labelMedium = t.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp),
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SeedTagTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    CompositionLocalProvider(LocalExtra provides if (dark) DarkExtra else LightExtra) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}

internal val Gutter = 20.dp

// ============================================================== icons ===
//
// A few line icons, as Seedcoy draws them: a 24-unit grid, 2-unit strokes with round ends, so no icon library is
// needed. Icon() tints them. The notices' icons are still the Material Symbols in res/drawable.

private fun lineIcon(name: String, build: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = build,
        )
    }.build()

private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
    moveTo(cx - r, cy)
    arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = cx + r, y1 = cy)
    arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = cx - r, y1 = cy)
    close()
}

/** A dot: a line too short to see, with round ends. */
private fun PathBuilder.dot(x: Float, y: Float) {
    moveTo(x, y)
    lineTo(x + 0.01f, y)
}

internal object LineIcons {
    /** › on a task card. */
    val Forward by lazy {
        lineIcon("forward") {
            moveTo(9f, 6f)
            lineTo(15f, 12f)
            lineTo(9f, 18f)
        }
    }

    /** Back up: a padlock closing. */
    val Lock by lazy {
        lineIcon("lock") {
            moveTo(6f, 11f)
            lineTo(18f, 11f)
            lineTo(18f, 20f)
            lineTo(6f, 20f)
            close()
            moveTo(8.5f, 11f)
            lineTo(8.5f, 8f)
            arcTo(3.5f, 3.5f, 0f, false, true, 15.5f, 8f)
            lineTo(15.5f, 11f)
            dot(12f, 15.5f)
        }
    }

    /** Check a tag: a tick in a circle. */
    val Check by lazy {
        lineIcon("check") {
            circle(12f, 12f, 9.5f)
            moveTo(8f, 12.5f)
            lineTo(11f, 15.5f)
            lineTo(16.5f, 9.5f)
        }
    }

    /** Show the seed phrase: an eye. */
    val Eye by lazy {
        lineIcon("eye") {
            moveTo(2.5f, 12f)
            curveTo(5f, 6.5f, 19f, 6.5f, 21.5f, 12f)
            curveTo(19f, 17.5f, 5f, 17.5f, 2.5f, 12f)
            close()
            circle(12f, 12f, 3f)
        }
    }

    /** Erase a tag: a bin. */
    val Bin by lazy {
        lineIcon("bin") {
            moveTo(4f, 7f)
            lineTo(20f, 7f)
            moveTo(6.5f, 7f)
            lineTo(7.5f, 20f)
            lineTo(16.5f, 20f)
            lineTo(17.5f, 7f)
            moveTo(9.5f, 7f)
            lineTo(9.5f, 4f)
            lineTo(14.5f, 4f)
            lineTo(14.5f, 7f)
            moveTo(10.5f, 11f)
            lineTo(10.5f, 16f)
            moveTo(13.5f, 11f)
            lineTo(13.5f, 16f)
        }
    }

    /** The phone-spot finder: a phone. */
    val Phone by lazy {
        lineIcon("phone") {
            moveTo(8f, 2.5f)
            lineTo(16f, 2.5f)
            arcTo(2f, 2f, 0f, false, true, 18f, 4.5f)
            lineTo(18f, 19.5f)
            arcTo(2f, 2f, 0f, false, true, 16f, 21.5f)
            lineTo(8f, 21.5f)
            arcTo(2f, 2f, 0f, false, true, 6f, 19.5f)
            lineTo(6f, 4.5f)
            arcTo(2f, 2f, 0f, false, true, 8f, 2.5f)
            close()
            moveTo(11f, 18.5f)
            lineTo(13f, 18.5f)
        }
    }
}
