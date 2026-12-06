package dev.konzumik.strawremote

import androidx.annotation.StringRes
import org.json.JSONArray
import org.json.JSONObject

/** How the app is colored: Material You from the phone wallpaper, or the PC's desktop theme (optional). */
enum class ColorMode(val key: String) {
    System("system"),
    Desktop("desktop");

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: System
    }
}

/** A user-facing message from the view model, resolved to text in the UI (so it follows the app language). */
data class Msg(@param:StringRes val id: Int, val args: List<Any> = emptyList())

/**
 * The PC desktop theme palette, sent by the server from server/themes.json for the theme active in Hyprland.
 * Only used with [ColorMode.Desktop]. Defaults are the haunted theme ("moss and blood").
 */
data class ThemePal(
    val name: String = "haunted",
    val title: String = "Haunted",
    val dark: Boolean = true,
    val bg: Long = 0xFF0A0B08,
    val surface: Long = 0xFF131510,
    val line: Long = 0xFF262A1E,
    val primary: Long = 0xFFA9BB62,
    val onPrimary: Long = 0xFF0A0B08,
    val secondary: Long = 0xFFEA4049,
    val accent: Long = 0xFFA8916C,
    val text: Long = 0xFFD6CDBF,
    val muted: Long = 0xFF7A786B,
    val gradient: List<Long> = listOf(0xFFA9BB62, 0xFFEA4049),
    val cut: Boolean = true,
) {
    companion object {
        private fun color(s: String?, def: Long): Long {
            if (s.isNullOrEmpty() || !s.startsWith("#") || s.length != 7) return def
            return s.substring(1).toLongOrNull(16)?.let { 0xFF000000 or it } ?: def
        }

        /** null when the server has no desktop theme to share. */
        fun from(o: JSONObject?): ThemePal? {
            if (o == null || !o.has("primary")) return null
            val d = ThemePal()
            val grad = o.optJSONArray("gradient")?.let { a -> (0 until a.length()).map { color(a.optString(it), d.primary) } }
            return ThemePal(
                name = o.optString("name", d.name),
                title = o.optString("title", d.title),
                dark = o.optBoolean("dark", true),
                bg = color(o.optString("bg"), d.bg),
                surface = color(o.optString("surface"), d.surface),
                line = color(o.optString("line"), d.line),
                primary = color(o.optString("primary"), d.primary),
                onPrimary = color(o.optString("on_primary"), d.onPrimary),
                secondary = color(o.optString("secondary"), d.secondary),
                accent = color(o.optString("accent"), d.accent),
                text = color(o.optString("text"), d.text),
                muted = color(o.optString("muted"), d.muted),
                gradient = grad?.takeIf { it.size >= 2 } ?: d.gradient,
                cut = o.optString("shape") == "cut",
            )
        }
    }
}

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val length: Double,
    val cover: String?,
)

data class PlaylistRef(val id: Long, val name: String)

data class PlayerState(
    val running: Boolean = false,
    val status: String = "Stopped",
    val position: Double = 0.0,
    val volume: Double = 1.0,
    val shuffle: Boolean = false,
    val loop: String = "None",
    val track: Track? = null,
    val playlist: PlaylistRef? = null,
    val index: Int? = null,
    val output: String? = null,
    /** The server has two outputs configured to switch between (older servers always did). */
    val outputs: Boolean = true,
    /** The PC desktop theme, if the server shares one. */
    val theme: ThemePal? = null,
    /** System.nanoTime() when this state arrived: the position is extrapolated from it while playing. */
    val receivedAt: Long = System.nanoTime(),
) {
    val playing get() = status == "Playing"

    fun positionNow(now: Long = System.nanoTime()): Double {
        val len = track?.length ?: 0.0
        val p = if (playing) position + (now - receivedAt) / 1e9 else position
        return if (len > 0) p.coerceIn(0.0, len) else p.coerceAtLeast(0.0)
    }

    companion object {
        fun from(o: JSONObject): PlayerState {
            val t = o.optJSONObject("track")
            val pl = o.optJSONObject("playlist")
            return PlayerState(
                running = o.optBoolean("running"),
                status = o.optString("status", "Stopped"),
                position = o.optDouble("position", 0.0),
                volume = o.optDouble("volume", 1.0),
                shuffle = o.optBoolean("shuffle"),
                loop = o.optString("loop", "None"),
                track = t?.let {
                    Track(
                        id = it.optString("id"),
                        title = it.optString("title"),
                        artist = it.optString("artist"),
                        album = it.optString("album"),
                        length = it.optDouble("length", 0.0),
                        cover = if (it.isNull("cover")) null else it.optString("cover"),
                    )
                },
                playlist = pl?.let { PlaylistRef(it.optLong("id"), it.optString("name")) },
                index = if (o.isNull("index") || !o.has("index")) null else o.optInt("index"),
                output = if (o.isNull("output")) null else o.optString("output"),
                outputs = o.optBoolean("outputs", true),
                theme = ThemePal.from(o.optJSONObject("theme")),
            )
        }
    }
}

data class Playlist(val id: Long, val name: String, val count: Int)

data class ListTrack(val index: Int, val title: String, val artist: String, val album: String, val length: Double)

fun parsePlaylists(a: JSONArray) = (0 until a.length()).map {
    val o = a.getJSONObject(it)
    Playlist(o.getLong("id"), o.getString("name"), o.optInt("count"))
}

fun parseTracks(a: JSONArray) = (0 until a.length()).map {
    val o = a.getJSONObject(it)
    ListTrack(it, o.optString("title"), o.optString("artist"), o.optString("album"), o.optDouble("length", 0.0))
}

/** A search hit: a track and where it lives. */
data class Found(val playlist: Long, val playlistName: String, val track: ListTrack)

fun parseFound(a: JSONArray) = (0 until a.length()).map {
    val o = a.getJSONObject(it)
    Found(
        o.getLong("playlist"), o.optString("playlist_name"),
        ListTrack(o.getInt("index"), o.optString("title"), o.optString("artist"), o.optString("album"),
            o.optDouble("length", 0.0)),
    )
}

fun fmtTime(sec: Double): String {
    val s = sec.toLong().coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
