package dev.konzumik.strawremote.ui

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The PC wallpaper, blurred, under a scrim in the theme background color. */
@Composable
fun Backdrop(wallpaper: Bitmap?) {
    val p = LocalPal.current
    Box(Modifier.fillMaxSize().background(p.bg)) {
        Crossfade(wallpaper, label = "wall") { bmp ->
            if (bmp != null) {
                Image(
                    bmp.asImageBitmap(), null,
                    Modifier.fillMaxSize().blur(28.dp),
                    contentScale = ContentScale.Crop,
                    alpha = if (p.dark) 0.55f else 0.65f,
                )
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(p.bg.copy(alpha = 0.35f), p.bg.copy(alpha = 0.6f), p.bg.copy(alpha = 0.92f)))
            )
        )
    }
}

/** Glass panel with a thin theme line. */
@Composable
fun Panel(modifier: Modifier = Modifier, corner: Dp = 14.dp, content: @Composable BoxScope.() -> Unit) {
    val p = LocalPal.current
    val shape = p.shape(corner)
    Box(
        modifier.clip(shape).background(p.panel).border(1.dp, p.line.copy(alpha = 0.8f), shape),
        content = content,
    )
}

@Composable
fun IconBtn(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    iconSize: Dp = 26.dp,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .clickable(remember { MutableInteractionSource() }, ripple(bounded = false, radius = size / 2)) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(iconSize), tint = tint) }
}

/**
 * Thin theme slider: gradient fill, a thumb that grows while dragging. [onChange] fires while dragging,
 * [onDone] once on release (seek sends only on release, volume on every change).
 */
@Composable
fun LineSlider(
    value: Float,
    modifier: Modifier = Modifier,
    onChange: (Float) -> Unit = {},
    onDone: (Float) -> Unit = {},
) {
    val p = LocalPal.current
    var dragging by remember { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val shown = if (dragging) drag else value.coerceIn(0f, 1f)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    val v = (o.x / size.width).coerceIn(0f, 1f)
                    change(v); done(v)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> dragging = true; drag = (o.x / size.width).coerceIn(0f, 1f); change(drag) },
                    onDragEnd = { dragging = false; done(drag) },
                    onDragCancel = { dragging = false },
                ) { c, _ ->
                    drag = (c.position.x / size.width).coerceIn(0f, 1f)
                    change(drag)
                }
            }
    ) {
        val h = 4.dp.toPx()
        val y = size.height / 2
        drawRoundRect(p.line, Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2))
        drawRoundRect(
            Brush.horizontalGradient(listOf(p.g1, p.g2, p.g3), 0f, size.width),
            Offset(0f, y - h / 2), Size(size.width * shown, h), CornerRadius(h / 2),
        )
        val r = (if (dragging) 9.dp else 6.dp).toPx()
        val x = size.width * shown
        if (p.cut) {
            // cyberpunk: a rhombus instead of a circle
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(x, y - r); lineTo(x + r, y); lineTo(x, y + r); lineTo(x - r, y); close()
            }
            drawPath(path, p.accent)
        } else {
            drawCircle(p.g3, r, Offset(x, y))
            drawCircle(p.bg, r * 0.4f, Offset(x, y))
        }
    }
}

/** Three bars bouncing next to the track that is playing now. */
@Composable
fun PlayingBars(color: Color, playing: Boolean, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "bars")
    val phases = listOf(0, 180, 360).map { delay ->
        t.animateFloat(
            0.25f, 1f,
            infiniteRepeatable(tween(520, delayMillis = delay), RepeatMode.Reverse),
            label = "bar$delay",
        )
    }
    Canvas(modifier.size(16.dp)) {
        val w = size.width / 5
        phases.forEachIndexed { i, a ->
            val h = size.height * (if (playing) a.value else 0.35f)
            drawRect(color, Offset(w * (i * 2), size.height - h), Size(w, h))
        }
    }
}

@Composable
fun Chip(text: String, icon: ImageVector?, color: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val p = LocalPal.current
    val shape = p.shape(8.dp)
    Row(
        modifier
            .clip(shape)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.5f), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(15.dp), tint = color)
            androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}
