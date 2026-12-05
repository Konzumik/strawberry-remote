package dev.konzumik.strawremote.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.konzumik.strawremote.R
import dev.konzumik.strawremote.ThemePal

/** Tektur, the PC interface font (variable font, OFL), so the remote looks like part of the desktop. */
@OptIn(ExperimentalTextApi::class)
private fun tektur(weight: Int) = Font(
    R.font.tektur,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val Tektur = FontFamily(tektur(400), tektur(500), tektur(600), tektur(700), tektur(900))

/** Colors of the current PC theme; every change animates over 450 ms, like the desktop calculator. */
@Immutable
data class Pal(
    val dark: Boolean,
    val cut: Boolean,
    val bg: Color,
    val surface: Color,
    val line: Color,
    val primary: Color,
    val onPrimary: Color,
    val secondary: Color,
    val accent: Color,
    val text: Color,
    val muted: Color,
    val g1: Color,
    val g2: Color,
    val g3: Color,
) {
    val gradient get() = Brush.linearGradient(listOf(g1, g2, g3))
    val hGradient get() = Brush.horizontalGradient(listOf(g1, g2, g3))

    /** Glassy panel over the wallpaper. */
    val panel get() = surface.copy(alpha = if (dark) 0.72f else 0.80f)

    fun shape(size: Dp): Shape =
        if (cut) CutCornerShape(topStart = 0.dp, topEnd = size, bottomEnd = 0.dp, bottomStart = size)
        else RoundedCornerShape(size)
}

val LocalPal = staticCompositionLocalOf<Pal> { error("no palette") }

@Composable
private fun anim(c: Long, label: String): Color {
    val v by animateColorAsState(Color(c), tween(450), label = label)
    return v
}

@Composable
fun RemoteTheme(t: ThemePal, content: @Composable () -> Unit) {
    val g = t.gradient
    val pal = Pal(
        dark = t.dark,
        cut = t.cut,
        bg = anim(t.bg, "bg"),
        surface = anim(t.surface, "surface"),
        line = anim(t.line, "line"),
        primary = anim(t.primary, "primary"),
        onPrimary = anim(t.onPrimary, "onPrimary"),
        secondary = anim(t.secondary, "secondary"),
        accent = anim(t.accent, "accent"),
        text = anim(t.text, "text"),
        muted = anim(t.muted, "muted"),
        g1 = anim(g.first(), "g1"),
        g2 = anim(g[g.size / 2], "g2"),
        g3 = anim(g.last(), "g3"),
    )
    val scheme = if (t.dark) darkColorScheme(
        primary = pal.primary, onPrimary = pal.onPrimary, secondary = pal.secondary,
        background = pal.bg, surface = pal.surface, onBackground = pal.text, onSurface = pal.text,
        onSurfaceVariant = pal.muted, outline = pal.line,
    ) else lightColorScheme(
        primary = pal.primary, onPrimary = pal.onPrimary, secondary = pal.secondary,
        background = pal.bg, surface = pal.surface, onBackground = pal.text, onSurface = pal.text,
        onSurfaceVariant = pal.muted, outline = pal.line,
    )
    val base = TextStyle(fontFamily = Tektur, color = pal.text)
    val typo = Typography(
        displaySmall = base.copy(fontSize = 34.sp, fontWeight = FontWeight(900), letterSpacing = 1.sp),
        headlineSmall = base.copy(fontSize = 24.sp, fontWeight = FontWeight(700)),
        titleLarge = base.copy(fontSize = 21.sp, fontWeight = FontWeight(700)),
        titleMedium = base.copy(fontSize = 16.sp, fontWeight = FontWeight(600)),
        bodyLarge = base.copy(fontSize = 16.sp),
        bodyMedium = base.copy(fontSize = 14.sp),
        bodySmall = base.copy(fontSize = 12.sp),
        labelLarge = base.copy(fontSize = 14.sp, fontWeight = FontWeight(600), letterSpacing = 0.5.sp),
        labelMedium = base.copy(fontSize = 12.sp, fontWeight = FontWeight(500), letterSpacing = 1.sp),
        labelSmall = base.copy(fontSize = 11.sp, fontWeight = FontWeight(500), letterSpacing = 1.sp),
    )
    CompositionLocalProvider(LocalPal provides pal) {
        MaterialTheme(colorScheme = scheme, typography = typo, content = content)
    }
}
