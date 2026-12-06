package dev.konzumik.strawremote.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.konzumik.strawremote.Found
import dev.konzumik.strawremote.ListTrack
import dev.konzumik.strawremote.Playlist
import dev.konzumik.strawremote.R
import dev.konzumik.strawremote.RemoteViewModel
import dev.konzumik.strawremote.fmtTime

/** Playlists tab: the list, and inside it the tracks of the opened playlist. */
@Composable
fun PlaylistsScreen(vm: RemoteViewModel) {
    val lists by vm.playlists.collectAsState()
    var open by rememberSaveable { mutableStateOf<Long?>(null) }

    val opened = open?.let { id -> lists.firstOrNull { it.id == id } }
    if (opened != null) {
        BackHandler { open = null }
        TrackList(vm, opened.id, opened.name, onBack = { open = null })
        return
    }

    LaunchedEffect(Unit) { vm.refreshLists() }
    val query by vm.searchQuery.collectAsState()
    // The search survives switching tabs: the field starts from the query kept in the view model.
    val search = rememberTextFieldState(query)
    LaunchedEffect(search) {
        snapshotFlow { search.text.toString() }.collect { if (it != vm.searchQuery.value) vm.search(it) }
    }
    val found by vm.searchResults.collectAsState()
    BackHandler(query.isNotEmpty()) { search.clearText() }

    Column(Modifier.fillMaxSize()) {
        SearchBox(search, stringResource(R.string.search_all), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        if (query.isNotBlank()) {
            SearchResults(vm, found)
            return@Column
        }
        PlaylistList(vm, lists) { open = it }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Loading() {
    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
}

@Composable
private fun SearchResults(vm: RemoteViewModel, found: List<Found>?) {
    val s by vm.state.collectAsState()
    when {
        found == null -> Loading()
        found.isEmpty() -> Text(
            stringResource(R.string.nothing_found), style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp),
        )
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(found, key = { "${it.playlist}/${it.track.index}" }) { f ->
                TrackRow(
                    f.track,
                    current = s.playlist?.id == f.playlist && s.index == f.track.index,
                    playing = s.playing,
                    where = f.playlistName,
                ) { vm.playTrack(f.playlist, f.track.index) }
            }
        }
    }
}

/** The playlists as one segmented group: rounded ends, small gaps, the playing one highlighted. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlaylistList(vm: RemoteViewModel, lists: List<Playlist>, onOpen: (Long) -> Unit) {
    val s by vm.state.collectAsState()
    val cs = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        item { SectionHeader(stringResource(R.string.tab_playlists)) }
        itemsIndexed(lists, key = { _, it -> it.id }) { i, pl ->
            val active = s.playlist?.id == pl.id
            SegmentedListItem(
                onClick = { onOpen(pl.id) },
                shapes = ListItemDefaults.segmentedShapes(index = i, count = lists.size),
                colors = if (active) ListItemDefaults.segmentedColors(
                    containerColor = cs.secondaryContainer,
                    contentColor = cs.onSecondaryContainer,
                    supportingContentColor = cs.onSecondaryContainer,
                ) else ListItemDefaults.segmentedColors(),
                leadingContent = {
                    Box(
                        Modifier.size(40.dp).clip(MaterialTheme.shapes.medium)
                            .background(if (active) cs.primary else cs.surfaceContainerHighest),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (active) PlayingBars(cs.onPrimary, s.playing)
                        else Icon(Ic.Queue, null, Modifier.size(22.dp), tint = cs.onSurfaceVariant)
                    }
                },
                supportingContent = {
                    val n = pluralStringResource(R.plurals.tracks, pl.count, pl.count)
                    Text(if (active) "$n · ${stringResource(R.string.playing_now)}" else n)
                },
                trailingContent = if (active) null else {
                    {
                        FilledTonalIconButton(
                            onClick = { vm.playPlaylist(pl.id) },
                            shapes = IconButtonDefaults.shapes(),
                        ) { Icon(Ic.Play, stringResource(R.string.play_playlist)) }
                    }
                },
            ) {
                Text(pl.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (lists.isEmpty()) item { Loading() }
    }
}

/** Queue tab: tracks of the playlist that plays now, scrolled to the current track. */
@Composable
fun QueueScreen(vm: RemoteViewModel) {
    val s by vm.state.collectAsState()
    val pl = s.playlist
    if (pl == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.nothing_playing), style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    TrackList(vm, pl.id, pl.name, onBack = null)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TrackList(vm: RemoteViewModel, id: Long, name: String, onBack: (() -> Unit)?) {
    val all by vm.tracks.collectAsState()
    val s by vm.state.collectAsState()
    val search = rememberSaveable(id, saver = TextFieldState.Saver) { TextFieldState() }
    val query = search.text.toString()
    LaunchedEffect(id) { vm.loadTracks(id) }
    val tracks = all[id]
    val active = s.playlist?.id == id
    val shown = remember(tracks, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) tracks.orEmpty()
        else tracks.orEmpty().filter { q in it.title.lowercase() || q in it.artist.lowercase() || q in it.album.lowercase() }
    }
    val listState = rememberLazyListState()
    // Open at the current track.
    LaunchedEffect(id, tracks != null) {
        val i = s.index
        if (active && i != null && tracks != null && query.isEmpty()) listState.scrollToItem((i - 2).coerceAtLeast(0))
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = if (onBack != null) 4.dp else 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(onBack, shapes = IconButtonDefaults.shapes()) { Icon(Ic.Back, stringResource(R.string.back)) }
                Spacer(Modifier.width(4.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    pluralStringResource(R.plurals.tracks, tracks?.size ?: 0, tracks?.size ?: 0),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!active) {
                FilledTonalButton(
                    onClick = { vm.playPlaylist(id) },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.SmallContentPadding,
                ) {
                    Icon(Ic.Play, null, Modifier.size(ButtonDefaults.SmallIconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.play_playlist))
                }
            }
        }
        SearchBox(search, stringResource(R.string.search_playlist), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        if (tracks == null) {
            Loading()
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
            items(shown, key = { it.index }) { t ->
                TrackRow(t, current = active && s.index == t.index, playing = s.playing) { vm.playTrack(id, t.index) }
            }
        }
    }
}

/** A search field shaped like the M3 search bar: a full pill on surface-container-high. */
@Composable
private fun SearchBox(state: TextFieldState, hint: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth().height(56.dp), shape = CircleShape, color = cs.surfaceContainerHigh) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ic.Search, null, Modifier.size(24.dp), tint = cs.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            Box(Modifier.weight(1f)) {
                if (state.text.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant, maxLines = 1)
                BasicTextField(
                    state, Modifier.fillMaxWidth(), lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface), cursorBrush = SolidColor(cs.primary),
                )
            }
            if (state.text.isNotEmpty()) {
                IconButton({ state.clearText() }) { Icon(Ic.Close, stringResource(R.string.clear)) }
            }
        }
    }
}

@Composable
private fun TrackRow(t: ListTrack, current: Boolean, playing: Boolean, where: String? = null, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    ListItem(
        onClick = onClick,
        supportingContent = {
            Text(t.artist.ifEmpty { "—" } + (where?.let { "  ·  $it" } ?: ""), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        leadingContent = {
            Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
                if (current) PlayingBars(cs.primary, playing)
                else Text("${t.index + 1}", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            }
        },
        trailingContent = if (t.length > 0) {
            { Text(fmtTime(t.length), style = MaterialTheme.typography.labelMedium) }
        } else null,
        colors = ListItemDefaults.colors(
            containerColor = if (current) cs.primaryContainer.copy(alpha = 0.55f) else Color.Transparent,
        ),
        shapes = ListItemDefaults.shapes(shape = MaterialTheme.shapes.large),
        modifier = Modifier.padding(horizontal = 8.dp),
    ) {
        Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (current) cs.primary else Color.Unspecified)
    }
}
