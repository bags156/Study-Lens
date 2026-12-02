package io.github.bags156.studylens.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

/** A graded answer sheet: white paper, graphite ink, one red pen; green only for "Gemini agrees". */
data class Ink(
    val bg: Color,
    val ink: Color,
    val mute: Color,
    val card: Color,
    val rule: Color,
    val red: Color,
    val ok: Color,
)

val LightInk = Ink(
    bg = Color(0xFFFFFFFF),
    ink = Color(0xFF15171B),
    mute = Color(0xFF5B616B),
    card = Color(0xFFF5F5F3),
    rule = Color(0xFFE2E3E7),
    red = Color(0xFFC8102E),
    ok = Color(0xFF1D6B3A),
)

val DarkInk = Ink(
    bg = Color(0xFF111317),
    ink = Color(0xFFECEBE7),
    mute = Color(0xFFA3A7AE),
    card = Color(0xFF1B1E23),
    rule = Color(0xFF2B2E35),
    red = Color(0xFFFF6B6B),
    ok = Color(0xFF6FD39A),
)

val LocalInk = staticCompositionLocalOf { LightInk }

/** Questions are set in a serif so they read like the page you're holding. */
val Serif = FontFamily.Serif

@Composable
fun StudyTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val c = if (dark) DarkInk else LightInk
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.ink, onPrimary = c.bg, secondary = c.red, onSecondary = c.bg,
            background = c.bg, onBackground = c.ink, surface = c.bg, onSurface = c.ink,
            surfaceVariant = c.card, onSurfaceVariant = c.mute, surfaceContainer = c.card,
            outline = c.ink, outlineVariant = c.rule, error = c.red,
        )
    } else {
        lightColorScheme(
            primary = c.ink, onPrimary = c.bg, secondary = c.red, onSecondary = c.bg,
            background = c.bg, onBackground = c.ink, surface = c.bg, onSurface = c.ink,
            surfaceVariant = c.card, onSurfaceVariant = c.mute, surfaceContainer = c.card,
            outline = c.ink, outlineVariant = c.rule, error = c.red,
        )
    }
    CompositionLocalProvider(LocalInk provides c) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
