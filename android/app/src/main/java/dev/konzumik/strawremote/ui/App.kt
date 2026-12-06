package dev.konzumik.strawremote.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.konzumik.strawremote.ColorMode
import dev.konzumik.strawremote.Link
import dev.konzumik.strawremote.Msg
import dev.konzumik.strawremote.R
import dev.konzumik.strawremote.RemoteViewModel
import dev.konzumik.strawremote.Screen
import kotlinx.coroutines.delay

private enum class Tab(@param:StringRes val title: Int, val icon: ImageVector) {
    Now(R.string.tab_now, Ic.Disc),
    Lists(R.string.tab_playlists, Ic.Library),
    Queue(R.string.tab_queue, Ic.Queue),
}

/** A [Msg] from the view model as text in the app language. */
@Composable
fun Msg.text(): String = stringResource(id, *args.toTypedArray())

@Composable
fun App(vm: RemoteViewModel) {
    val s by vm.state.collectAsState()
    val screen by vm.screen.collectAsState()
    val mode by vm.colorMode.collectAsState()
    val wall by vm.wallpaper.collectAsState()
    val cover by vm.cover.collectAsState()
    // Messages (errors, "access revoked") are shown as snackbars on every screen.
    val snackbar = remember { SnackbarHostState() }
    val res = LocalResources.current
    val toast by vm.toast.collectAsState()
    LaunchedEffect(toast) {
        val m = toast ?: return@LaunchedEffect
        snackbar.showSnackbar(res.getString(m.id, *m.args.toTypedArray()))
        vm.toast.value = null
    }
    RemoteTheme(mode, s.theme) {
        val desktop = LocalLook.current.desktop != null
        Box(Modifier.fillMaxSize()) {
            Backdrop(
                when {
                    desktop -> wall
                    screen == Screen.Remote -> cover
                    else -> null
                }
            )
            AnimatedContent(
                screen, transitionSpec = { fadeIn() togetherWith fadeOut() }, contentKey = { it::class }, label = "screen",
            ) { sc ->
                when (sc) {
                    Screen.Setup -> SetupScreen(vm)
                    is Screen.Pairing -> PairingScreen(vm, sc)
                    Screen.Remote -> RemoteScreen(vm, snackbar)
                }
            }
            if (screen != Screen.Remote) {
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
            }
            VolumeHud(vm)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RemoteScreen(vm: RemoteViewModel, snackbar: SnackbarHostState) {
    var tab by rememberSaveable { mutableStateOf(Tab.Now) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var askForget by rememberSaveable { mutableStateOf(false) }
    BackHandler(tab != Tab.Now) { tab = Tab.Now }

    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        topBar = { RemoteTopBar(vm) { settings = true } },
        bottomBar = {
            Column {
                AnimatedVisibility(tab != Tab.Now, enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
                    MiniPlayer(vm) { tab = Tab.Now }
                }
                ShortNavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f)) {
                    Tab.entries.forEach { t ->
                        ShortNavigationBarItem(
                            selected = t == tab,
                            onClick = { tab = t },
                            icon = { Icon(t.icon, null) },
                            label = { Text(stringResource(t.title)) },
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            AnimatedContent(tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "tab") { t ->
                when (t) {
                    Tab.Now -> PlayerScreen(vm) { tab = Tab.Queue }
                    Tab.Lists -> PlaylistsScreen(vm)
                    Tab.Queue -> QueueScreen(vm)
                }
            }
        }
    }

    if (settings) {
        SettingsSheet(vm, onDismiss = { settings = false }, onForget = { settings = false; askForget = true })
    }
    if (askForget) {
        AlertDialog(
            onDismissRequest = { askForget = false },
            icon = { Icon(Ic.Logout, null) },
            title = { Text(stringResource(R.string.forget_title)) },
            text = { Text(stringResource(R.string.forget_text)) },
            confirmButton = { TextButton({ askForget = false; vm.forget() }) { Text(stringResource(R.string.disconnect)) } },
            dismissButton = { TextButton({ askForget = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RemoteTopBar(vm: RemoteViewModel, onSettings: () -> Unit) {
    val link by vm.link.collectAsState()
    val name by vm.serverName.collectAsState()
    val cs = MaterialTheme.colorScheme
    TopAppBar(
        title = {
            Column {
                Text(
                    name.ifEmpty { stringResource(R.string.computer) },
                    style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val dot = when (link) {
                        Link.Online -> cs.primary
                        Link.Connecting -> cs.tertiary
                        Link.Offline -> cs.error
                    }
                    Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(
                            when (link) {
                                Link.Online -> R.string.link_online
                                Link.Connecting -> R.string.link_connecting
                                Link.Offline -> R.string.link_offline
                            }
                        ),
                        style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant,
                    )
                }
            }
        },
        actions = {
            IconButton(onSettings, shapes = IconButtonDefaults.shapes()) {
                Icon(Ic.Settings, stringResource(R.string.settings))
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
    )
}

/** Colors (System / Desktop theme) and disconnecting. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsSheet(vm: RemoteViewModel, onDismiss: () -> Unit, onForget: () -> Unit) {
    val mode by vm.colorMode.collectAsState()
    val s by vm.state.collectAsState()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            SectionHeader(stringResource(R.string.colors_title))
            Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                val options = listOf(
                    Triple(ColorMode.System, R.string.colors_system, Ic.Palette),
                    Triple(ColorMode.Desktop, R.string.colors_desktop, Ic.Computer),
                )
                options.forEachIndexed { i, (m, label, icon) ->
                    ToggleButton(
                        checked = mode == m,
                        onCheckedChange = { vm.setColorMode(m) },
                        modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                        shapes = if (i == 0) ButtonGroupDefaults.connectedLeadingButtonShapes()
                        else ButtonGroupDefaults.connectedTrailingButtonShapes(),
                    ) {
                        Icon(icon, null, Modifier.size(ToggleButtonDefaults.IconSize))
                        Spacer(Modifier.width(ToggleButtonDefaults.IconSpacing))
                        Text(stringResource(label), maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            val theme = s.theme
            Text(
                when {
                    mode == ColorMode.System -> stringResource(R.string.colors_system_hint)
                    theme != null -> stringResource(R.string.colors_desktop_hint, theme.title)
                    else -> stringResource(R.string.colors_desktop_none)
                },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            ListItem(
                onClick = onForget,
                supportingContent = { Text(stringResource(R.string.disconnect_hint)) },
                leadingContent = { Icon(Ic.Logout, null, tint = MaterialTheme.colorScheme.error) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shapes = ListItemDefaults.shapes(shape = MaterialTheme.shapes.large),
            ) { Text(stringResource(R.string.disconnect)) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MiniPlayer(vm: RemoteViewModel, onOpen: () -> Unit) {
    val s by vm.state.collectAsState()
    val cover by vm.cover.collectAsState()
    val t = s.track ?: return
    Surface(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                cover?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton({ vm.playPause() }, shapes = IconButtonDefaults.shapes()) {
                Icon(if (s.playing) Ic.Pause else Ic.Play, stringResource(if (s.playing) R.string.pause else R.string.play))
            }
            IconButton({ vm.next() }, shapes = IconButtonDefaults.shapes()) {
                Icon(Ic.Next, stringResource(R.string.next))
            }
        }
    }
}

/** Shows the PC volume for a moment after the phone's volume keys are pressed. */
@Composable
private fun VolumeHud(vm: RemoteViewModel) {
    val stamp by vm.volumeKeyAt.collectAsState()
    val s by vm.state.collectAsState()
    var visible by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(stamp) {
        if (stamp == 0L) return@LaunchedEffect
        visible = true
        delay(1300)
        visible = false
    }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 12.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(
            visible,
            enter = fadeIn() + scaleIn(initialScale = 0.8f) + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
        ) {
            Surface(
                Modifier.widthIn(max = 300.dp).fillMaxWidth(0.8f),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shadowElevation = 6.dp,
            ) {
                Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Ic.Volume, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    LinearProgressIndicator(
                        progress = { s.volume.toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.weight(1f).height(8.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text("${(s.volume * 100).toInt()}", style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.width(30.dp))
                }
            }
        }
    }
}
