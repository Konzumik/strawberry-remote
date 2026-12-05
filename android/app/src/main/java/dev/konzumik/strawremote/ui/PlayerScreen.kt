package dev.konzumik.strawremote.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.konzumik.strawremote.R
import dev.konzumik.strawremote.RemoteViewModel
import dev.konzumik.strawremote.fmtTime
import kotlinx.coroutines.delay

@Composable
fun PlayerScreen(vm: RemoteViewModel, openQueue: () -> Unit) {
    val p = LocalPal.current
    val s by vm.state.collectAsState()
    val cover by vm.cover.collectAsState()

    if (!s.running) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(painterResource(R.drawable.strawberry_big), null, Modifier.size(96.dp).graphicsLayer { alpha = 0.5f })
            Spacer(Modifier.height(16.dp))
            Text("Strawberry на компьютере не запущен", style = MaterialTheme.typography.titleMedium, color = p.muted)
        }
        return
    }

    // Position ticks locally between server updates.
    var now by remember { mutableLongStateOf(System.nanoTime()) }
    LaunchedEffect(s.playing) {
        while (s.playing) {
            now = System.nanoTime()
            delay(200)
        }
        now = System.nanoTime()
    }
    val length = s.track?.length ?: 0.0
    val pos = s.positionNow(now)
    var seekPreview by remember { mutableStateOf<Float?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Short screens (landscape, split screen): smaller cover.
        val coverMax = (maxHeight - 360.dp).coerceIn(140.dp, 420.dp)
        Column(
            Modifier.fillMaxSize().padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(6.dp))
            s.playlist?.let { pl ->
                val idx = s.index?.let { "  ·  ${it + 1}" } ?: ""
                Chip(pl.name + idx, Ic.Queue, p.secondary, Modifier.widthIn(max = 320.dp), onClick = openQueue)
            }
            Spacer(Modifier.weight(0.4f))

            // Cover; swipe it left/right for next/previous track.
            var swipe by remember { mutableFloatStateOf(0f) }
            val shift by animateFloatAsState(swipe, spring(), label = "swipe")
            val shape = p.shape(22.dp)
            Box(
                Modifier
                    .widthIn(max = coverMax)
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .graphicsLayer {
                        translationX = shift
                        rotationZ = shift / 60f
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                if (swipe < -120f) vm.next() else if (swipe > 120f) vm.prev()
                                swipe = 0f
                            },
                            onDragCancel = { swipe = 0f },
                        ) { _, d -> swipe = (swipe + d).coerceIn(-300f, 300f) }
                    }
                    .clip(shape)
                    .background(p.surface)
                    .border(2.dp, p.gradient, shape),
                contentAlignment = Alignment.Center,
            ) {
                Crossfade(cover, label = "cover") { bmp ->
                    if (bmp != null) {
                        Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Image(painterResource(R.drawable.strawberry_big), null,
                                Modifier.fillMaxSize(0.42f).graphicsLayer { alpha = 0.6f })
                        }
                    }
                }
            }
            Spacer(Modifier.weight(0.5f))

            // Title / artist / album
            AnimatedContent(
                s.track, transitionSpec = { fadeIn() togetherWith fadeOut() }, contentKey = { it?.id }, label = "title",
            ) { track ->
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        track?.title ?: "—",
                        style = MaterialTheme.typography.headlineSmall, color = p.text, maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 2000),
                    )
                    Text(
                        track?.artist.orEmpty().ifEmpty { "Неизвестный исполнитель" },
                        style = MaterialTheme.typography.titleMedium, color = p.primary, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!track?.album.isNullOrEmpty()) {
                        Text(track.album, style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))

            // Seek
            val frac = if (length > 0) (pos / length).toFloat() else 0f
            LineSlider(
                value = seekPreview ?: frac,
                onChange = { seekPreview = it },
                onDone = { seekPreview = null; if (length > 0) vm.seek(it * length) },
            )
            Row(Modifier.fillMaxWidth()) {
                val shown = seekPreview?.let { it * length } ?: pos
                Text(fmtTime(shown), style = MaterialTheme.typography.labelSmall, color = p.muted)
                Spacer(Modifier.weight(1f))
                Text(fmtTime(length), style = MaterialTheme.typography.labelSmall, color = p.muted)
            }
            Spacer(Modifier.height(8.dp))

            // Transport
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Ic.Shuffle, if (s.shuffle) p.secondary else p.muted, iconSize = 24.dp) { vm.toggleShuffle() }
                Spacer(Modifier.weight(1f))
                IconBtn(Ic.Prev, p.text, size = 56.dp, iconSize = 34.dp) { vm.prev() }
                Spacer(Modifier.width(10.dp))
                PlayButton(s.playing) { vm.playPause() }
                Spacer(Modifier.width(10.dp))
                IconBtn(Ic.Next, p.text, size = 56.dp, iconSize = 34.dp) { vm.next() }
                Spacer(Modifier.weight(1f))
                IconBtn(
                    if (s.loop == "Track") Ic.RepeatOne else Ic.Repeat,
                    if (s.loop == "None") p.muted else p.secondary, iconSize = 24.dp,
                ) { vm.cycleLoop() }
            }
            Spacer(Modifier.height(14.dp))

            // Volume + output
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Ic.VolumeLow, null, Modifier.size(20.dp), tint = p.muted)
                Spacer(Modifier.width(6.dp))
                LineSlider(s.volume.toFloat(), Modifier.weight(1f), onChange = { vm.setVolume(it.toDouble()) })
                Spacer(Modifier.width(6.dp))
                Text("${(s.volume * 100).toInt()}", style = MaterialTheme.typography.labelMedium, color = p.text,
                    modifier = Modifier.width(30.dp))
            }
            if (s.outputs) {
                Spacer(Modifier.height(10.dp))
                OutputSwitch(s.output) { vm.toggleOutput() }
            }
            Spacer(Modifier.weight(0.3f))
        }
    }
}

@Composable
private fun PlayButton(playing: Boolean, onClick: () -> Unit) {
    val p = LocalPal.current
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, spring(), label = "press")
    LaunchedEffect(pressed) { if (pressed) { delay(120); pressed = false } }
    Box(
        Modifier
            .size(76.dp)
            .scale(scale)
            .clip(p.shape(22.dp))
            .background(p.gradient)
            .clickable { pressed = true; onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(playing, label = "pp") {
            Icon(if (it) Ic.Pause else Ic.Play, null, Modifier.size(40.dp), tint = p.onPrimary)
        }
    }
}

/** Наушники ↔ Колонка: moves Strawberry's streams on the PC between the two outputs from the server's config.json. */
@Composable
private fun OutputSwitch(output: String?, onToggle: () -> Unit) {
    val p = LocalPal.current
    val shape = p.shape(10.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(p.panel).border(1.dp, p.line, shape).clickable(onClick = onToggle)
            .padding(4.dp),
    ) {
        listOf("phones" to ("Наушники" to Ic.Headphones), "speaker" to ("Колонка" to Ic.Speaker)).forEach { (key, v) ->
            val on = output == key
            Row(
                Modifier.weight(1f).clip(p.shape(8.dp)).background(if (on) p.primary.copy(alpha = 0.22f) else p.panel.copy(alpha = 0f))
                    .padding(vertical = 9.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(v.second, null, Modifier.size(18.dp), tint = if (on) p.primary else p.muted)
                Spacer(Modifier.width(8.dp))
                Text(v.first.uppercase(), style = MaterialTheme.typography.labelMedium, color = if (on) p.text else p.muted)
            }
        }
    }
}
