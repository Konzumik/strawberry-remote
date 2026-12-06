package dev.konzumik.strawremote.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import dev.konzumik.strawremote.ColorMode
import dev.konzumik.strawremote.R
import dev.konzumik.strawremote.ThemePal

/** Tektur (variable font, OFL): used only with the desktop theme, so the remote looks like part of that desktop. */
@OptIn(ExperimentalTextApi::class)
private fun tektur(weight: Int) = Font(
    R.font.tektur,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

private val Tektur = FontFamily(tektur(400), tektur(500), tektur(600), tektur(700), tektur(900))

/**
 * What the Material color scheme cannot say: whether the desktop theme is on (then the PC wallpaper is the
 * backdrop and its gradient paints the hero elements) and whether its corners are cut (cyberpunk).
 */
@Immutable
data class Look(val desktop: ThemePal? = null, val dark: Boolean = true) {
    val cut get() = desktop?.cut == true
}

val LocalLook = staticCompositionLocalOf { Look() }

/** The accent brush: the desktop theme's gradient, or plain primary with Material You. */
@Composable
fun accentBrush(): Brush {
    val look = LocalLook.current
    val primary = androidx.compose.material3.MaterialTheme.colorScheme.primary
    val g = look.desktop?.gradient
    return if (g != null && g.size >= 2) Brush.linearGradient(g.map { Color(it) }) else Brush.linearGradient(listOf(primary, primary))
}

/**
 * Material 3 Expressive theme. [ColorMode.System]: dynamic colors from the phone wallpaper, light/dark from the
 * system. [ColorMode.Desktop]: the palette the PC sends (its Hyprland theme), mapped onto Material color roles;
 * without one it falls back to the system colors. Every color change animates.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RemoteTheme(mode: ColorMode, desktop: ThemePal?, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val pal = desktop.takeIf { mode == ColorMode.Desktop }
    val systemDark = isSystemInDarkTheme()
    val dark = pal?.dark ?: systemDark
    val target = when {
        pal != null -> remember(pal) { pal.toColorScheme() }
        systemDark -> dynamicDarkColorScheme(ctx)
        else -> dynamicLightColorScheme(ctx)
    }
    val scheme = target.animated()
    val typography = remember(pal != null) { if (pal != null) tekturTypography() else Typography() }
    val shapes = remember(pal?.cut) { if (pal?.cut == true) cutShapes() else Shapes() }

    // Status and navigation bar icons follow the scheme, not the system setting.
    val window = LocalActivity.current?.window
    SideEffect {
        if (window != null) {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    CompositionLocalProvider(LocalLook provides Look(pal, dark)) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = MotionScheme.expressive(),
            shapes = shapes,
            typography = typography,
            content = content,
        )
    }
}

// ─────────────────────────── desktop palette → Material roles

private fun c(v: Long) = Color(v)

/** Map the PC palette (bg, surface, line, primary, secondary, accent, text, muted) onto a full M3 scheme. */
private fun ThemePal.toColorScheme(): ColorScheme {
    val bg = c(bg)
    val surface = c(surface)
    val text = c(text)
    val primary = c(primary)
    val secondary = c(secondary)
    val tertiary = c(accent)
    val line = c(line)
    val muted = c(muted)
    // Containers: the role color sunk into the surface; their content: the role color lifted towards the text.
    fun container(x: Color) = lerp(surface, x, if (dark) 0.30f else 0.22f)
    fun onContainer(x: Color) = lerp(x, text, if (dark) 0.55f else 0.65f)
    // Surface ladder from the background up to (and past) the theme surface.
    fun tone(f: Float) = lerp(bg, surface, f)
    val toward = if (dark) text else Color.Black
    return if (dark) darkColorScheme(
        primary = primary, onPrimary = c(onPrimary),
        primaryContainer = container(primary), onPrimaryContainer = onContainer(primary),
        inversePrimary = lerp(primary, Color.Black, 0.3f),
        secondary = secondary, onSecondary = bg,
        secondaryContainer = container(secondary), onSecondaryContainer = onContainer(secondary),
        tertiary = tertiary, onTertiary = bg,
        tertiaryContainer = container(tertiary), onTertiaryContainer = onContainer(tertiary),
        background = bg, onBackground = text,
        surface = bg, onSurface = text,
        surfaceVariant = lerp(surface, line, 0.5f), onSurfaceVariant = lerp(muted, text, 0.35f),
        surfaceTint = primary,
        inverseSurface = text, inverseOnSurface = bg,
        outline = lerp(line, muted, 0.6f), outlineVariant = line,
        surfaceDim = bg, surfaceBright = lerp(surface, toward, 0.10f),
        surfaceContainerLowest = lerp(bg, Color.Black, 0.3f),
        surfaceContainerLow = tone(0.55f),
        surfaceContainer = surface,
        surfaceContainerHigh = lerp(surface, toward, 0.05f),
        surfaceContainerHighest = lerp(surface, toward, 0.09f),
    ) else lightColorScheme(
        primary = primary, onPrimary = c(onPrimary),
        primaryContainer = container(primary), onPrimaryContainer = onContainer(primary),
        inversePrimary = lerp(primary, Color.White, 0.4f),
        secondary = secondary, onSecondary = Color.White,
        secondaryContainer = container(secondary), onSecondaryContainer = onContainer(secondary),
        tertiary = tertiary, onTertiary = Color.White,
        tertiaryContainer = container(tertiary), onTertiaryContainer = onContainer(tertiary),
        background = bg, onBackground = text,
        surface = bg, onSurface = text,
        surfaceVariant = lerp(bg, line, 0.6f), onSurfaceVariant = lerp(muted, text, 0.3f),
        surfaceTint = primary,
        inverseSurface = text, inverseOnSurface = bg,
        outline = lerp(line, muted, 0.6f), outlineVariant = line,
        surfaceDim = lerp(bg, line, 0.5f), surfaceBright = surface,
        surfaceContainerLowest = surface,
        surfaceContainerLow = lerp(surface, bg, 0.5f),
        surfaceContainer = lerp(bg, line, 0.18f),
        surfaceContainerHigh = lerp(bg, line, 0.30f),
        surfaceContainerHighest = lerp(bg, line, 0.42f),
    )
}

@Composable
private fun animate(c: Color): Color {
    val v by animateColorAsState(c, tween(450), label = "color")
    return v
}

/** The scheme with every role animated: switching themes (or the color mode) fades instead of jumping. */
@Composable
private fun ColorScheme.animated() = copy(
    primary = animate(primary), onPrimary = animate(onPrimary),
    primaryContainer = animate(primaryContainer), onPrimaryContainer = animate(onPrimaryContainer),
    inversePrimary = animate(inversePrimary),
    secondary = animate(secondary), onSecondary = animate(onSecondary),
    secondaryContainer = animate(secondaryContainer), onSecondaryContainer = animate(onSecondaryContainer),
    tertiary = animate(tertiary), onTertiary = animate(onTertiary),
    tertiaryContainer = animate(tertiaryContainer), onTertiaryContainer = animate(onTertiaryContainer),
    background = animate(background), onBackground = animate(onBackground),
    surface = animate(surface), onSurface = animate(onSurface),
    surfaceVariant = animate(surfaceVariant), onSurfaceVariant = animate(onSurfaceVariant),
    surfaceTint = animate(surfaceTint),
    inverseSurface = animate(inverseSurface), inverseOnSurface = animate(inverseOnSurface),
    outline = animate(outline), outlineVariant = animate(outlineVariant),
    surfaceBright = animate(surfaceBright), surfaceDim = animate(surfaceDim),
    surfaceContainer = animate(surfaceContainer),
    surfaceContainerHigh = animate(surfaceContainerHigh),
    surfaceContainerHighest = animate(surfaceContainerHighest),
    surfaceContainerLow = animate(surfaceContainerLow),
    surfaceContainerLowest = animate(surfaceContainerLowest),
)

/** The default M3 type scale (all 30 styles, emphasized included) set in Tektur. */
private fun tekturTypography(): Typography {
    val t = Typography()
    fun TextStyle.k() = copy(fontFamily = Tektur)
    return t.copy(
        displayLarge = t.displayLarge.k(), displayMedium = t.displayMedium.k(), displaySmall = t.displaySmall.k(),
        headlineLarge = t.headlineLarge.k(), headlineMedium = t.headlineMedium.k(), headlineSmall = t.headlineSmall.k(),
        titleLarge = t.titleLarge.k(), titleMedium = t.titleMedium.k(), titleSmall = t.titleSmall.k(),
        bodyLarge = t.bodyLarge.k(), bodyMedium = t.bodyMedium.k(), bodySmall = t.bodySmall.k(),
        labelLarge = t.labelLarge.k(), labelMedium = t.labelMedium.k(), labelSmall = t.labelSmall.k(),
        displayLargeEmphasized = t.displayLargeEmphasized.k(), displayMediumEmphasized = t.displayMediumEmphasized.k(),
        displaySmallEmphasized = t.displaySmallEmphasized.k(), headlineLargeEmphasized = t.headlineLargeEmphasized.k(),
        headlineMediumEmphasized = t.headlineMediumEmphasized.k(), headlineSmallEmphasized = t.headlineSmallEmphasized.k(),
        titleLargeEmphasized = t.titleLargeEmphasized.k(), titleMediumEmphasized = t.titleMediumEmphasized.k(),
        titleSmallEmphasized = t.titleSmallEmphasized.k(), bodyLargeEmphasized = t.bodyLargeEmphasized.k(),
        bodyMediumEmphasized = t.bodyMediumEmphasized.k(), bodySmallEmphasized = t.bodySmallEmphasized.k(),
        labelLargeEmphasized = t.labelLargeEmphasized.k(), labelMediumEmphasized = t.labelMediumEmphasized.k(),
        labelSmallEmphasized = t.labelSmallEmphasized.k(),
    )
}

/** Cyberpunk corners: two opposite corners cut, like the PC theme. */
fun cutShape(size: Dp): CornerBasedShape = CutCornerShape(topStart = 0.dp, topEnd = size, bottomEnd = 0.dp, bottomStart = size)

private fun cutShapes() = Shapes(
    extraSmall = cutShape(4.dp),
    small = cutShape(8.dp),
    medium = cutShape(12.dp),
    large = cutShape(16.dp),
    extraLarge = cutShape(24.dp),
)
