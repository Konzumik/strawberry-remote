package dev.konzumik.strawremote.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.konzumik.strawremote.Link
import dev.konzumik.strawremote.RemoteViewModel
import dev.konzumik.strawremote.Screen
import kotlinx.coroutines.delay

private enum class Tab(val title: String, val icon: ImageVector) {
    Now("Сейчас", Ic.Disc),
    Lists("Плейлисты", Ic.Library),
    Queue("Очередь", Ic.Queue),
}

@Composable
fun App(vm: RemoteViewModel) {
    val s by vm.state.collectAsState()
    val screen by vm.screen.collectAsState()
    val wall by vm.wallpaper.collectAsState()
    RemoteTheme(s.theme) {
        Box(Modifier.fillMaxSize()) {
            Backdrop(wall)
            AnimatedContent(
                screen, transitionSpec = { fadeIn() togetherWith fadeOut() }, contentKey = { it::class }, label = "screen",
            ) { sc ->
                when (sc) {
                    Screen.Setup -> SetupScreen(vm)
                    is Screen.Pairing -> PairingScreen(vm, sc)
                    Screen.Remote -> RemoteScreen(vm)
                }
            }
            Toast(vm)
            VolumeHud(vm)
        }
    }
}

@Composable
private fun RemoteScreen(vm: RemoteViewModel) {
    val p = LocalPal.current
    var tab by rememberSaveable { mutableStateOf(Tab.Now) }
    var askForget by rememberSaveable { mutableStateOf(false) }
    BackHandler(tab != Tab.Now) { tab = Tab.Now }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopBar(vm) { askForget = true }
        Box(Modifier.weight(1f)) {
            AnimatedContent(tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "tab") { t ->
                when (t) {
                    Tab.Now -> PlayerScreen(vm) { tab = Tab.Queue }
                    Tab.Lists -> PlaylistsScreen(vm)
                    Tab.Queue -> QueueScreen(vm)
                }
            }
        }
        if (tab != Tab.Now) MiniPlayer(vm) { tab = Tab.Now }
        BottomBar(tab) { tab = it }
    }
    if (askForget) {
        AlertDialog(
            onDismissRequest = { askForget = false },
            title = { Text("Отключиться от компьютера?") },
            text = { Text("Телефон забудет этот ПК. Чтобы подключиться снова, нужно будет подтвердить на компьютере.") },
            confirmButton = { TextButton({ askForget = false; vm.forget() }) { Text("Отключиться", color = p.primary) } },
            dismissButton = { TextButton({ askForget = false }) { Text("Отмена", color = p.muted) } },
            containerColor = p.surface,
        )
    }
}

@Composable
private fun TopBar(vm: RemoteViewModel, onForget: () -> Unit) {
    val p = LocalPal.current
    val link by vm.link.collectAsState()
    val name by vm.serverName.collectAsState()
    val s by vm.state.collectAsState()
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        val dot = when (link) {
            Link.Online -> p.secondary
            Link.Connecting -> p.accent
            Link.Offline -> p.primary
        }
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                when (link) {
                    Link.Online -> name.ifEmpty { "Компьютер" }
                    Link.Connecting -> "Подключаюсь…"
                    Link.Offline -> "Компьютер недоступен"
                },
                style = MaterialTheme.typography.labelLarge, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text("ТЕМА ${s.theme.title.uppercase()}", style = MaterialTheme.typography.labelSmall, color = p.muted)
        }
        IconBtn(Ic.Logout, p.muted, size = 42.dp, iconSize = 22.dp, onClick = onForget)
    }
}

@Composable
private fun MiniPlayer(vm: RemoteViewModel, onOpen: () -> Unit) {
    val p = LocalPal.current
    val s by vm.state.collectAsState()
    val cover by vm.cover.collectAsState()
    val t = s.track ?: return
    Panel(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), corner = 10.dp) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(p.shape(8.dp)).background(p.surface)) {
                cover?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, style = MaterialTheme.typography.bodyLarge, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artist, style = MaterialTheme.typography.bodySmall, color = p.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconBtn(if (s.playing) Ic.Pause else Ic.Play, p.text, size = 44.dp) { vm.playPause() }
            IconBtn(Ic.Next, p.text, size = 44.dp) { vm.next() }
        }
    }
}

@Composable
private fun BottomBar(tab: Tab, onTab: (Tab) -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Tab.entries.forEach { t ->
            val on = t == tab
            Column(
                Modifier.weight(1f).clip(p.shape(10.dp)).clickable { onTab(t) }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(t.icon, null, Modifier.size(24.dp), tint = if (on) p.primary else p.muted)
                Spacer(Modifier.height(3.dp))
                Text(t.title.uppercase(), style = MaterialTheme.typography.labelSmall, color = if (on) p.text else p.muted)
                Spacer(Modifier.height(4.dp))
                Box(Modifier.width(if (on) 22.dp else 0.dp).height(2.dp).background(p.hGradient))
            }
        }
    }
}

@Composable
private fun Toast(vm: RemoteViewModel) {
    val p = LocalPal.current
    val msg by vm.toast.collectAsState()
    LaunchedEffect(msg) {
        if (msg != null) { delay(2600); vm.toast.value = null }
    }
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 90.dp), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(msg != null, enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
            val shape = p.shape(10.dp)
            Text(
                msg ?: "", style = MaterialTheme.typography.bodyMedium, color = p.text,
                modifier = Modifier.clip(shape).background(p.surface).border(1.dp, p.primary, shape)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

/** Shows the PC volume for a moment after the phone's volume keys are pressed. */
@Composable
private fun VolumeHud(vm: RemoteViewModel) {
    val p = LocalPal.current
    val stamp by vm.volumeKeyAt.collectAsState()
    val s by vm.state.collectAsState()
    var visible by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(stamp) {
        if (stamp == 0L) return@LaunchedEffect
        visible = true
        delay(1300)
        visible = false
    }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 56.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(visible, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it }) {
            Panel(Modifier.width(260.dp)) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Ic.Volume, null, Modifier.size(20.dp), tint = p.primary)
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(p.line)) {
                        Box(Modifier.fillMaxWidth(s.volume.toFloat().coerceIn(0f, 1f)).height(4.dp).background(p.hGradient))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text("${(s.volume * 100).toInt()}", style = MaterialTheme.typography.labelMedium, color = p.text)
                }
            }
        }
    }
}
