package dev.konzumik.strawremote.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.konzumik.strawremote.ListTrack
import dev.konzumik.strawremote.RemoteViewModel
import dev.konzumik.strawremote.fmtTime

/** Playlists tab: the list, and inside it the tracks of the opened playlist. */
@Composable
fun PlaylistsScreen(vm: RemoteViewModel) {
    val p = LocalPal.current
    val lists by vm.playlists.collectAsState()
    val s by vm.state.collectAsState()
    var open by rememberSaveable { mutableStateOf<Long?>(null) }

    val opened = open?.let { id -> lists.firstOrNull { it.id == id } }
    if (opened != null) {
        BackHandler { open = null }
        TrackList(vm, opened.id, opened.name, onBack = { open = null })
        return
    }

    LaunchedEffect(Unit) { vm.refreshLists() }
    val query by vm.searchQuery.collectAsState()
    val found by vm.searchResults.collectAsState()
    BackHandler(query.isNotEmpty()) { vm.search("") }

    Column(Modifier.fillMaxSize()) {
        SearchBox(query, "Поиск во всех плейлистах", Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { vm.search(it) }
        if (query.isNotBlank()) {
            SearchResults(vm, found)
            return@Column
        }
        PlaylistList(vm, lists) { open = it }
    }
}

@Composable
private fun SearchResults(vm: RemoteViewModel, found: List<dev.konzumik.strawremote.Found>?) {
    val p = LocalPal.current
    val s by vm.state.collectAsState()
    when {
        found == null -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = p.primary)
        }
        found.isEmpty() -> Text("Ничего не нашлось", style = MaterialTheme.typography.bodyMedium, color = p.muted,
            modifier = Modifier.padding(24.dp))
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

@Composable
private fun PlaylistList(vm: RemoteViewModel, lists: List<dev.konzumik.strawremote.Playlist>, onOpen: (Long) -> Unit) {
    val p = LocalPal.current
    val s by vm.state.collectAsState()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        item {
            Text("ПЛЕЙЛИСТЫ", style = MaterialTheme.typography.labelMedium, color = p.muted,
                modifier = Modifier.padding(start = 6.dp, bottom = 8.dp))
        }
        items(lists, key = { it.id }) { pl ->
            val active = s.playlist?.id == pl.id
            Panel(Modifier.fillMaxWidth().padding(vertical = 4.dp), corner = 10.dp) {
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(pl.id) }.padding(end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(4.dp).height(58.dp).background(if (active) p.primary else p.line))
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text(pl.name, style = MaterialTheme.typography.titleMedium,
                            color = if (active) p.primary else p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            tracksWord(pl.count) + if (active) "  ·  играет" else "",
                            style = MaterialTheme.typography.bodySmall, color = p.muted,
                        )
                    }
                    if (active) PlayingBars(p.primary, s.playing, Modifier.padding(end = 10.dp))
                    else IconBtn(Ic.Play, p.secondary, size = 44.dp, iconSize = 24.dp) { vm.playPlaylist(pl.id) }
                }
            }
        }
        if (lists.isEmpty()) item {
            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = p.primary)
            }
        }
    }
}

/** Queue tab: tracks of the playlist that plays now, scrolled to the current track. */
@Composable
fun QueueScreen(vm: RemoteViewModel) {
    val p = LocalPal.current
    val s by vm.state.collectAsState()
    val pl = s.playlist
    if (pl == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Ничего не играет", style = MaterialTheme.typography.titleMedium, color = p.muted)
        }
        return
    }
    TrackList(vm, pl.id, pl.name, onBack = null)
}

@Composable
private fun TrackList(vm: RemoteViewModel, id: Long, name: String, onBack: (() -> Unit)?) {
    val p = LocalPal.current
    val all by vm.tracks.collectAsState()
    val s by vm.state.collectAsState()
    var query by rememberSaveable(id) { mutableStateOf("") }
    LaunchedEffect(id) { vm.loadTracks(id) }
    val tracks = all[id]
    val active = s.playlist?.id == id
    val shown = remember(tracks, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) tracks.orEmpty()
        else tracks.orEmpty().filter { q in it.title.lowercase() || q in it.artist.lowercase() || q in it.album.lowercase() }
    }
    val listState = rememberLazyListState()
    // Open at the current track (the header is item 0).
    LaunchedEffect(id, tracks != null) {
        val i = s.index
        if (active && i != null && tracks != null && query.isEmpty()) listState.scrollToItem((i - 2).coerceAtLeast(0))
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconBtn(Ic.Back, p.text, size = 44.dp, iconSize = 24.dp, onClick = onBack)
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(name, style = MaterialTheme.typography.titleLarge, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tracksWord(tracks?.size ?: 0), style = MaterialTheme.typography.bodySmall, color = p.muted)
            }
            if (!active) Chip("ВКЛЮЧИТЬ", Ic.Play, p.primary, Modifier.padding(end = 8.dp)) { vm.playPlaylist(id) }
        }
        SearchBox(query, "Поиск в плейлисте", Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { query = it }
        if (tracks == null) {
            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = p.primary)
            }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
            items(shown, key = { it.index }) { t ->
                TrackRow(t, current = active && s.index == t.index, playing = s.playing) { vm.playTrack(id, t.index) }
            }
        }
    }
}

@Composable
private fun SearchBox(query: String, hint: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    val p = LocalPal.current
    val shape = p.shape(10.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(p.panel).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Ic.Search, null, Modifier.size(20.dp), tint = p.muted)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = p.muted)
            BasicTextField(query, onChange, Modifier.fillMaxWidth(), singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = p.text), cursorBrush = SolidColor(p.primary))
        }
        if (query.isNotEmpty()) IconBtn(Ic.Close, p.muted, size = 28.dp, iconSize = 18.dp) { onChange("") }
    }
}

@Composable
private fun TrackRow(t: ListTrack, current: Boolean, playing: Boolean, where: String? = null, onClick: () -> Unit) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .background(if (current) p.primary.copy(alpha = 0.14f) else p.bg.copy(alpha = 0f))
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(36.dp).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
            if (current) PlayingBars(p.primary, playing)
            else Text("${t.index + 1}", style = MaterialTheme.typography.labelSmall, color = p.muted)
        }
        Column(Modifier.weight(1f)) {
            Text(t.title, style = MaterialTheme.typography.bodyLarge, color = if (current) p.primary else p.text,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                t.artist.ifEmpty { "—" } + (where?.let { "  ·  $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (t.length > 0) Text(fmtTime(t.length), style = MaterialTheme.typography.labelSmall, color = p.muted,
            modifier = Modifier.padding(start = 8.dp))
    }
}

fun tracksWord(n: Int): String {
    val m10 = n % 10
    val m100 = n % 100
    val w = when {
        m10 == 1 && m100 != 11 -> "трек"
        m10 in 2..4 && m100 !in 12..14 -> "трека"
        else -> "треков"
    }
    return "$n $w"
}
