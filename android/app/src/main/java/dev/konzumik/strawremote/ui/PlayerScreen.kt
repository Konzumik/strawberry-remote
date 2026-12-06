package dev.konzumik.strawremote.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.konzumik.strawremote.R
import dev.konzumik.strawremote.RemoteViewModel
import dev.konzumik.strawremote.fmtTime
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlayerScreen(vm: RemoteViewModel, openQueue: () -> Unit) {
    val s by vm.state.collectAsState()
    val cover by vm.cover.collectAsState()
    val cs = MaterialTheme.colorScheme

    if (!s.running) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier.size(140.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(cs.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Image(painterResource(R.drawable.strawberry_big), null, Modifier.size(72.dp).graphicsLayer { alpha = 0.7f })
            }
            Spacer(Modifier.height(20.dp))
            Text(
                stringResource(R.string.not_running), style = MaterialTheme.typography.titleMedium,
                color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
            )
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
        val coverMax = (maxHeight - 380.dp).coerceIn(140.dp, 420.dp)
        Column(
            Modifier.fillMaxSize().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            s.playlist?.let { pl ->
                val label = s.index?.let { stringResource(R.string.playlist_position, pl.name, it + 1) } ?: pl.name
                AssistChip(
                    onClick = openQueue,
                    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Ic.Queue, null, Modifier.size(AssistChipDefaults.IconSize)) },
                    modifier = Modifier.widthIn(max = 320.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                )
            }
            Spacer(Modifier.weight(0.4f))

            Cover(vm, cover, s.playing, coverMax)
            Spacer(Modifier.weight(0.5f))

            // Title / artist / album
            AnimatedContent(
                s.track, transitionSpec = { fadeIn() togetherWith fadeOut() }, contentKey = { it?.id }, label = "title",
            ) { track ->
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        track?.title ?: "—",
                        style = MaterialTheme.typography.headlineSmallEmphasized, maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 2000),
                    )
                    Text(
                        track?.artist.orEmpty().ifEmpty { stringResource(R.string.unknown_artist) },
                        style = MaterialTheme.typography.titleMedium, color = cs.primary, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!track?.album.isNullOrEmpty()) {
                        Text(track.album, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            // Seek
            val frac = if (length > 0) (pos / length).toFloat() else 0f
            WavySeekBar(
                value = seekPreview ?: frac,
                playing = s.playing,
                description = stringResource(R.string.position),
                onChange = { seekPreview = it },
                onDone = { seekPreview = null; if (length > 0) vm.seek(it * length) },
            )
            Row(Modifier.fillMaxWidth()) {
                val shown = seekPreview?.let { it * length } ?: pos
                Text(fmtTime(shown), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text(fmtTime(length), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))

            Transport(vm, s.playing, s.shuffle, s.loop)
            Spacer(Modifier.height(18.dp))

            // Volume + output
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Ic.VolumeDown, null, Modifier.size(22.dp), tint = cs.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                val volume = stringResource(R.string.volume)
                val vol = s.volume.toFloat().coerceIn(0f, 1f)
                val slider = remember { SliderState(vol) }
                SideEffect { if (slider.value != vol) slider.value = vol }
                Slider(
                    state = slider,
                    onValueChange = { vm.setVolume(it.toDouble()) },
                    modifier = Modifier.weight(1f).semantics { contentDescription = volume },
                )
                Spacer(Modifier.width(8.dp))
                Text("${(s.volume * 100).toInt()}", style = MaterialTheme.typography.labelLarge,
                    color = cs.onSurfaceVariant, modifier = Modifier.width(32.dp), textAlign = TextAlign.End)
            }
            if (s.outputs) {
                Spacer(Modifier.height(10.dp))
                OutputSwitch(s.output) { vm.toggleOutput() }
            }
            Spacer(Modifier.weight(0.3f))
        }
    }
}

/**
 * The cover: corners round off and it sinks a little on pause, springs back on play. Swipe it left/right for
 * the next/previous track. With the cyberpunk desktop theme the corners are cut instead.
 */
@Composable
private fun Cover(vm: RemoteViewModel, cover: android.graphics.Bitmap?, playing: Boolean, max: androidx.compose.ui.unit.Dp) {
    val look = LocalLook.current
    val cs = MaterialTheme.colorScheme
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.Dp>()
    val corner by animateDpAsState(if (playing) 32.dp else 56.dp, spatial, label = "corner")
    val scale by animateFloatAsState(if (playing) 1f else 0.9f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "scale")
    val shape = if (look.cut) cutShape(28.dp) else RoundedCornerShape(corner)

    var swipe by remember { mutableFloatStateOf(0f) }
    val shift by animateFloatAsState(swipe, MaterialTheme.motionScheme.fastSpatialSpec(), label = "swipe")
    Box(
        Modifier
            .widthIn(max = max)
            .fillMaxWidth()
            .aspectRatio(1f)
            .graphicsLayer {
                translationX = shift
                rotationZ = shift / 60f
                scaleX = scale
                scaleY = scale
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
            .shadow(24.dp, shape, ambientColor = cs.primary, spotColor = cs.primary)
            .clip(shape)
            .background(cs.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(cover, label = "cover") { bmp ->
            if (bmp != null) {
                Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Box(Modifier.fillMaxSize().background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.strawberry_big), null, Modifier.fillMaxSize(0.42f))
                }
            }
        }
    }
}

/** Shuffle · previous · play/pause · next · repeat. The play button morphs between round (paused) and square (playing). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Transport(vm: RemoteViewModel, playing: Boolean, shuffle: Boolean, loop: String) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconToggleButton(
            checked = shuffle,
            onCheckedChange = { vm.toggleShuffle() },
            shapes = IconButtonDefaults.toggleableShapes(),
            colors = IconButtonDefaults.iconToggleButtonColors(checkedContentColor = cs.primary),
        ) { Icon(Ic.Shuffle, stringResource(R.string.shuffle)) }
        Spacer(Modifier.weight(1f))
        FilledTonalIconButton(
            onClick = { vm.prev() },
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(IconButtonDefaults.mediumContainerSize()),
        ) { Icon(Ic.Prev, stringResource(R.string.previous), Modifier.size(IconButtonDefaults.mediumIconSize)) }
        Spacer(Modifier.width(8.dp))
        FilledIconToggleButton(
            checked = playing,
            onCheckedChange = { vm.playPause() },
            shapes = IconButtonDefaults.toggleableShapes(
                shape = IconButtonDefaults.largeRoundShape,
                pressedShape = IconButtonDefaults.largePressedShape,
                checkedShape = IconButtonDefaults.largeSquareShape,
            ),
            colors = IconButtonDefaults.filledIconToggleButtonColors(
                containerColor = cs.primary, contentColor = cs.onPrimary,
                checkedContainerColor = cs.primary, checkedContentColor = cs.onPrimary,
            ),
            modifier = Modifier.size(IconButtonDefaults.largeContainerSize(IconButtonDefaults.IconButtonWidthOption.Wide)),
        ) {
            AnimatedContent(
                playing,
                transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.6f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.6f)) },
                label = "pp",
            ) { p ->
                Icon(
                    if (p) Ic.Pause else Ic.Play,
                    stringResource(if (p) R.string.pause else R.string.play),
                    Modifier.size(IconButtonDefaults.largeIconSize),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        FilledTonalIconButton(
            onClick = { vm.next() },
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(IconButtonDefaults.mediumContainerSize()),
        ) { Icon(Ic.Next, stringResource(R.string.next), Modifier.size(IconButtonDefaults.mediumIconSize)) }
        Spacer(Modifier.weight(1f))
        IconToggleButton(
            checked = loop != "None",
            onCheckedChange = { vm.cycleLoop() },
            shapes = IconButtonDefaults.toggleableShapes(),
            colors = IconButtonDefaults.iconToggleButtonColors(checkedContentColor = cs.primary),
        ) { Icon(if (loop == "Track") Ic.RepeatOne else Ic.Repeat, stringResource(R.string.repeat)) }
    }
}

/** Headphones ↔ Speaker: moves Strawberry's streams on the PC between the two outputs from the server's config.json. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OutputSwitch(output: String?, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        val options = listOf(
            Triple("phones", R.string.output_phones, Ic.Headphones),
            Triple("speaker", R.string.output_speaker, Ic.Speaker),
        )
        options.forEachIndexed { i, (key, label, icon) ->
            ToggleButton(
                checked = output == key,
                onCheckedChange = { if (output != key) onToggle() },
                modifier = Modifier.weight(1f),
                shapes = if (i == 0) ButtonGroupDefaults.connectedLeadingButtonShapes()
                else ButtonGroupDefaults.connectedTrailingButtonShapes(),
            ) {
                Icon(icon, null, Modifier.size(ToggleButtonDefaults.IconSize))
                Spacer(Modifier.width(ToggleButtonDefaults.IconSpacing))
                Text(stringResource(label), maxLines = 1)
            }
        }
    }
}
