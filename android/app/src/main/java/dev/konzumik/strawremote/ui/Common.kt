package dev.konzumik.strawremote.ui

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp

/**
 * Ambient backdrop behind everything. Desktop theme: the PC wallpaper, blurred. Material You: the album cover,
 * blurred into a soft glow. Both fade into the surface color so text stays readable.
 */
@Composable
fun Backdrop(image: Bitmap?) {
    val look = LocalLook.current
    val surface = MaterialTheme.colorScheme.surface
    val glow = MaterialTheme.colorScheme.primaryContainer
    Box(Modifier.fillMaxSize().background(surface)) {
        Crossfade(image, label = "backdrop") { bmp ->
            if (bmp != null) {
                Image(
                    bmp.asImageBitmap(), null,
                    Modifier.fillMaxSize().blur(if (look.desktop != null) 28.dp else 64.dp),
                    contentScale = ContentScale.Crop,
                    alpha = when {
                        look.desktop != null -> if (look.dark) 0.55f else 0.65f
                        look.dark -> 0.40f
                        else -> 0.30f
                    },
                )
            } else if (look.desktop == null) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(glow.copy(alpha = 0.55f), surface.copy(alpha = 0f)))))
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(surface.copy(alpha = 0.30f), surface.copy(alpha = 0.62f), surface.copy(alpha = 0.94f)))
            )
        )
    }
}

/**
 * Seek bar in the style of the Android media controls: a wavy line that waves while the music plays and
 * flattens on pause or while dragging, with a tall handle. [onChange] fires while dragging, [onDone] once on release.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WavySeekBar(
    value: Float,
    playing: Boolean,
    description: String,
    modifier: Modifier = Modifier,
    onChange: (Float) -> Unit = {},
    onDone: (Float) -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    var dragging by remember { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val shown = if (dragging) drag else value.coerceIn(0f, 1f)
    val handleH by animateDpAsState(if (dragging) 28.dp else 20.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "handle")
    val color = MaterialTheme.colorScheme.primary
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
                setProgress { v -> done(v.coerceIn(0f, 1f)); true }
            }
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    val v = (o.x / size.width).coerceIn(0f, 1f)
                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    change(v); done(v)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o ->
                        dragging = true
                        drag = (o.x / size.width).coerceIn(0f, 1f)
                        haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        change(drag)
                    },
                    onDragEnd = { dragging = false; done(drag) },
                    onDragCancel = { dragging = false },
                ) { c, _ ->
                    drag = (c.position.x / size.width).coerceIn(0f, 1f)
                    change(drag)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val waving = playing && !dragging
        LinearWavyProgressIndicator(
            progress = { shown },
            modifier = Modifier.fillMaxWidth(),
            color = color,
            trackColor = MaterialTheme.colorScheme.secondaryContainer,
            amplitude = { if (waving) 1f else 0f },
        )
        val handleW = 4.dp
        Box(
            Modifier
                .offset(x = (maxWidth - handleW) * shown)
                .width(handleW)
                .height(handleH)
                .clip(RoundedCornerShape(50))
                .background(color)
        )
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
    Canvas(modifier.size(18.dp)) {
        val w = size.width / 5
        phases.forEachIndexed { i, a ->
            val h = size.height * (if (playing) a.value else 0.35f)
            drawRoundRect(
                color, Offset(w * (i * 2), size.height - h), Size(w, h),
                androidx.compose.ui.geometry.CornerRadius(w / 2),
            )
        }
    }
}

/** Section label above a group, in the M3 style (title small, primary). */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 4.dp, bottom = 8.dp),
    )
}
