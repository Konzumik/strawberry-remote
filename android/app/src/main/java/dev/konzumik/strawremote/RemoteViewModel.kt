package dev.konzumik.strawremote

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

sealed interface Screen {
    /** No trusted PC yet: search the network or type an address. */
    data object Setup : Screen

    /** Waiting for "Allow" on the PC; [code] is shown on both sides. */
    data class Pairing(val server: Server, val code: String) : Screen

    data object Remote : Screen
}

enum class Link { Connecting, Online, Offline }

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("conn", Context.MODE_PRIVATE)

    private val deviceId: String = prefs.getString("device_id", null) ?: UUID.randomUUID().toString().also {
        prefs.edit { putString("device_id", it) }
    }
    private val deviceName: String = runCatching {
        Settings.Global.getString(app.contentResolver, Settings.Global.DEVICE_NAME)
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: Build.MODEL

    private var api: Api? = prefs.getString("token", null)?.let { token ->
        Api(prefs.getString("host", "")!!, prefs.getInt("port", Api.PORT), token)
    }

    private val _screen = MutableStateFlow<Screen>(if (api != null) Screen.Remote else Screen.Setup)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    val serverName = MutableStateFlow(prefs.getString("server_name", "") ?: "")

    // ── setup
    val servers = MutableStateFlow<List<Server>>(emptyList())
    val scanning = MutableStateFlow(false)
    val setupError = MutableStateFlow<Msg?>(null)
    private var pairJob: Job? = null

    // ── remote
    val link = MutableStateFlow(Link.Connecting)
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()
    val cover = MutableStateFlow<Bitmap?>(null)
    val wallpaper = MutableStateFlow<Bitmap?>(null)
    val playlists = MutableStateFlow<List<Playlist>>(emptyList())
    /** Tracks per playlist id, loaded on demand. */
    val tracks = MutableStateFlow<Map<Long, List<ListTrack>>>(emptyMap())
    val toast = MutableStateFlow<Msg?>(null)

    /** Colors: Material You (default) or the PC desktop theme. */
    val colorMode = MutableStateFlow(ColorMode.from(prefs.getString("colors", null)))

    private var coverKey: String? = null
    private var wallKey: String? = null
    private var eventsJob: Job? = null
    private var foreground = false

    // ─────────────────────────── setup & pairing

    fun scan() {
        if (scanning.value) return
        scanning.value = true
        setupError.value = null
        viewModelScope.launch {
            val found = runCatching { Api.discover(getApplication()) }.getOrDefault(emptyList())
            servers.value = found
            scanning.value = false
            if (found.isEmpty()) setupError.value = Msg(R.string.err_not_found)
        }
    }

    fun connectManual(address: String) {
        val a = address.trim()
        if (a.isEmpty()) return
        val host = a.substringBefore(':')
        val port = a.substringAfter(':', "").toIntOrNull() ?: Api.PORT
        viewModelScope.launch {
            setupError.value = null
            val hello = withContext(Dispatchers.IO) { runCatching { Api(host, port, null).hello() } }.getOrNull()
            if (hello == null || hello.optString("app") != "strawberry-remote") {
                setupError.value = Msg(R.string.err_no_server, listOf("$host:$port"))
                return@launch
            }
            pair(Server(hello.getString("id"), hello.optString("name", host), host, port))
        }
    }

    fun pair(server: Server) {
        pairJob?.cancel()
        setupError.value = null
        pairJob = viewModelScope.launch {
            val client = Api(server.host, server.port, null)
            val start = withContext(Dispatchers.IO) {
                runCatching {
                    client.post("/api/pair", org.json.JSONObject().put("device_id", deviceId).put("name", deviceName))
                }
            }
            val req = start.getOrElse {
                setupError.value = if (it is HttpError && it.code == 409) Msg(R.string.err_busy)
                else Msg(R.string.err_unreachable)
                return@launch
            }
            _screen.value = Screen.Pairing(server, req.getString("code"))
            val rid = req.getString("request")
            while (isActive) {
                val r = withContext(Dispatchers.IO) { runCatching { client.get("/api/pair/$rid", 30000) } }
                val status = r.getOrNull()?.let { org.json.JSONObject(it) }
                when (status?.optString("status")) {
                    "pending" -> continue
                    "allowed" -> {
                        prefs.edit {
                            putString("host", server.host); putInt("port", server.port)
                            putString("token", status.getString("token")); putString("server_name", server.name)
                            putString("server_id", server.id)
                        }
                        serverName.value = server.name
                        api = Api(server.host, server.port, status.getString("token"))
                        _screen.value = Screen.Remote
                        if (foreground) startEvents()
                        return@launch
                    }
                    "denied" -> { fail(Msg(R.string.err_denied)); return@launch }
                    null -> { if (r.isFailure) delay(1500) else { fail(Msg(R.string.err_expired)); return@launch } }
                    else -> { fail(Msg(R.string.err_expired)); return@launch }
                }
            }
        }
    }

    private fun fail(msg: Msg) {
        setupError.value = msg
        _screen.value = Screen.Setup
    }

    fun cancelPairing() {
        pairJob?.cancel()
        _screen.value = Screen.Setup
    }

    /** Forget this PC (and tell it to forget us, if it is reachable). */
    fun forget() {
        val a = api
        viewModelScope.launch(Dispatchers.IO) { runCatching { a?.post("/api/forget", org.json.JSONObject()) } }
        dropToken()
    }

    private fun dropToken() {
        eventsJob?.cancel()
        api = null
        prefs.edit { remove("token") }
        _state.value = PlayerState()
        playlists.value = emptyList()
        tracks.value = emptyMap()
        cover.value = null
        coverKey = null
        wallpaper.value = null
        wallKey = null
        _screen.value = Screen.Setup
        scan()
    }

    // ─────────────────────────── live connection

    fun onForeground(fg: Boolean) {
        foreground = fg
        if (fg) {
            if (_screen.value == Screen.Remote) startEvents()
            if (_screen.value == Screen.Setup && servers.value.isEmpty()) scan()
        } else {
            eventsJob?.cancel()
            eventsJob = null
        }
    }

    private fun startEvents() {
        if (eventsJob?.isActive == true) return
        val a = api ?: return
        eventsJob = viewModelScope.launch(Dispatchers.IO) {
            var backoff = 1000L
            while (isActive) {
                link.value = Link.Connecting
                try {
                    if (playlists.value.isEmpty()) loadPlaylists()
                    a.events { o ->
                        link.value = Link.Online
                        backoff = 1000L
                        onState(PlayerState.from(o))
                    }
                } catch (e: HttpError) {
                    if (e.code == 401) {
                        withContext(Dispatchers.Main) {
                            toast.value = Msg(R.string.err_revoked)
                            dropToken()
                        }
                        return@launch
                    }
                } catch (_: Exception) {
                }
                if (!isActive) break
                link.value = Link.Offline
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(8000L)
            }
        }
    }

    private fun onState(s: PlayerState) {
        val old = _state.value
        _state.value = s
        val a = api ?: return
        val key = s.track?.cover
        if (key != coverKey) {
            coverKey = key
            if (key == null) cover.value = null
            else viewModelScope.launch(Dispatchers.IO) {
                val bmp = runCatching { a.image("/api/cover?k=$key") }.getOrNull()
                if (coverKey == key) cover.value = bmp
            }
        }
        loadWallpaper()
        // A playlist changed on the PC (renamed, tracks added): refresh the lists we already have.
        if (old.playlist != s.playlist && s.playlist != null && playlists.value.none { it.id == s.playlist.id }) {
            viewModelScope.launch(Dispatchers.IO) { loadPlaylists() }
        }
    }

    /** The PC wallpaper is the backdrop of the desktop theme: fetched only in that mode, once per theme. */
    private fun loadWallpaper() {
        val a = api ?: return
        val theme = _state.value.theme
        if (colorMode.value != ColorMode.Desktop || theme == null || theme.name == wallKey) return
        wallKey = theme.name
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { a.image("/api/wallpaper?t=${theme.name}") }.getOrNull()?.let { wallpaper.value = it }
        }
    }

    fun setColorMode(mode: ColorMode) {
        colorMode.value = mode
        prefs.edit { putString("colors", mode.key) }
        loadWallpaper()
    }

    private fun loadPlaylists() {
        val a = api ?: return
        runCatching { playlists.value = parsePlaylists(a.playlists()) }
    }

    fun refreshLists() {
        viewModelScope.launch(Dispatchers.IO) {
            loadPlaylists()
            tracks.value = emptyMap()
        }
    }

    fun loadTracks(id: Long, force: Boolean = false) {
        if (!force && tracks.value.containsKey(id)) return
        val a = api ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { parseTracks(a.tracks(id)) }.onSuccess { list -> tracks.update { it + (id to list) } }
        }
    }

    // ─────────────────────────── search across all playlists

    val searchQuery = MutableStateFlow("")
    /** null — searching (or nothing typed yet). */
    val searchResults = MutableStateFlow<List<Found>?>(emptyList())
    private var searchJob: Job? = null

    fun search(q: String) {
        searchQuery.value = q
        searchJob?.cancel()
        if (q.isBlank()) {
            searchResults.value = emptyList()
            return
        }
        val a = api ?: return
        searchResults.value = null
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            delay(250) // typing
            runCatching { parseFound(a.search(q.trim())) }
                .onSuccess { if (isActive) searchResults.value = it }
                .onFailure { if (isActive) searchResults.value = emptyList() }
        }
    }

    // ─────────────────────────── commands

    private fun send(action: String, vararg args: Pair<String, Any?>) {
        val a = api ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { a.cmd(action, *args) }.onFailure {
                toast.value = when {
                    it is HttpError && it.code == 503 -> Msg(R.string.not_running)
                    it is HttpError && it.code == 401 -> Msg(R.string.err_no_access)
                    else -> Msg(R.string.err_no_response)
                }
            }
        }
    }

    fun playPause() {
        _state.update {
            val pos = it.positionNow()
            it.copy(status = if (it.playing) "Paused" else "Playing", position = pos, receivedAt = System.nanoTime())
        }
        send("play_pause")
    }

    fun next() = send("next")
    fun prev() = send("prev")

    fun seek(sec: Double) {
        _state.update { it.copy(position = sec, receivedAt = System.nanoTime()) }
        send("seek", "position" to sec)
    }

    private var volumeJob: Job? = null

    /** Volume is sent at most every 80 ms while dragging, and once more at the end. */
    fun setVolume(v: Double) {
        val value = v.coerceIn(0.0, 1.0)
        _state.update { it.copy(volume = value) }
        if (volumeJob?.isActive == true) return
        volumeJob = viewModelScope.launch {
            send("volume", "value" to value)
            delay(80)
            val last = _state.value.volume
            if (last != value) send("volume", "value" to last)
        }
    }

    /** Time of the last phone volume key press: the UI shows a volume HUD for a moment. */
    val volumeKeyAt = MutableStateFlow(0L)

    fun volumeKey(delta: Double) {
        setVolume(_state.value.volume + delta)
        volumeKeyAt.value = System.nanoTime()
    }

    fun toggleShuffle() {
        val v = !_state.value.shuffle
        _state.update { it.copy(shuffle = v) }
        send("shuffle", "value" to v)
    }

    fun cycleLoop() {
        val v = when (_state.value.loop) {
            "None" -> "Playlist"
            "Playlist" -> "Track"
            else -> "None"
        }
        _state.update { it.copy(loop = v) }
        send("loop", "value" to v)
    }

    fun toggleOutput() {
        _state.update { it.copy(output = if (it.output == "speaker") "phones" else "speaker") }
        send("output", "target" to "toggle")
    }

    fun playPlaylist(id: Long) = send("playlist", "id" to id)

    fun playTrack(playlist: Long, index: Int) = send("track", "playlist" to playlist, "index" to index)
}
