package dev.konzumik.strawremote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL

/** A Strawberry Remote server found on the network (see server/strawberry_remote.py). */
data class Server(val id: String, val name: String, val host: String, val port: Int)

class HttpError(val code: Int, message: String) : IOException(message)

/** Thin client for the PC server: JSON over plain HTTP, events over SSE. All calls block; call them on IO. */
class Api(val host: String, val port: Int, var token: String?) {
    private fun url(path: String) = URL("http://$host:$port$path")

    private fun open(path: String, method: String = "GET", timeout: Int = 5000): HttpURLConnection {
        val c = url(path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 4000
        c.readTimeout = timeout
        token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
        return c
    }

    private fun read(c: HttpURLConnection): String {
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        if (code !in 200..299) {
            val msg = runCatching { JSONObject(text).optString("error") }.getOrNull().orEmpty()
            throw HttpError(code, msg.ifEmpty { "HTTP $code" })
        }
        return text
    }

    fun get(path: String, timeout: Int = 5000): String = read(open(path, timeout = timeout))

    fun post(path: String, body: JSONObject, timeout: Int = 5000): JSONObject {
        val c = open(path, "POST", timeout)
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        return JSONObject(read(c))
    }

    fun hello(): JSONObject = JSONObject(get("/api/hello", 4000))

    fun playlists(): JSONArray = JSONArray(get("/api/playlists"))

    fun tracks(id: Long): JSONArray = JSONArray(get("/api/playlist/$id", 10000))

    fun search(q: String): JSONArray = JSONArray(get("/api/search?q=" + java.net.URLEncoder.encode(q, "UTF-8"), 10000))

    fun cmd(action: String, vararg args: Pair<String, Any?>): JSONObject {
        val o = JSONObject().put("action", action)
        args.forEach { (k, v) -> o.put(k, v) }
        return post("/api/cmd", o)
    }

    fun image(path: String): Bitmap? {
        val c = open(path, timeout = 8000)
        return try {
            if (c.responseCode != 200) null else c.inputStream.use { BitmapFactory.decodeStream(it) }
        } finally {
            c.disconnect()
        }
    }

    /** Reads the SSE stream until it breaks; calls [onState] for each `state` event. */
    fun events(onState: (JSONObject) -> Unit) {
        // The server pings every 15 s, so 40 s of silence means the connection is dead.
        val c = open("/api/events", timeout = 40000)
        c.setRequestProperty("Accept", "text/event-stream")
        val code = c.responseCode
        if (code != 200) {
            c.disconnect()
            throw HttpError(code, "HTTP $code")
        }
        BufferedReader(InputStreamReader(c.inputStream, Charsets.UTF_8)).use { r ->
            var event = ""
            val data = StringBuilder()
            while (true) {
                val line = r.readLine() ?: break
                when {
                    line.isEmpty() -> {
                        if (event == "state" && data.isNotEmpty()) onState(JSONObject(data.toString()))
                        event = ""; data.setLength(0)
                    }
                    line.startsWith("event:") -> event = line.substring(6).trim()
                    line.startsWith("data:") -> data.append(line.substring(5).trimStart())
                }
            }
        }
        c.disconnect()
    }

    companion object {
        const val PORT = 8790
        private const val DISCOVERY_PORT = 8791
        private val ASK = "STRAWBERRY-REMOTE-DISCOVER".toByteArray()

        /** Broadcasts a discovery packet and collects replies for [windowMs]. */
        suspend fun discover(context: Context, windowMs: Long = 1500): List<Server> = withContext(Dispatchers.IO) {
            val found = LinkedHashMap<String, Server>()
            DatagramSocket().use { s ->
                s.broadcast = true
                s.soTimeout = 300
                val targets = mutableSetOf<InetAddress>(InetAddress.getByName("255.255.255.255"))
                subnetBroadcast(context)?.let { targets += it }
                repeat(2) {
                    targets.forEach { runCatching { s.send(DatagramPacket(ASK, ASK.size, it, DISCOVERY_PORT)) } }
                    val end = System.currentTimeMillis() + windowMs / 2
                    val buf = ByteArray(1024)
                    while (System.currentTimeMillis() < end) {
                        val p = DatagramPacket(buf, buf.size)
                        try {
                            s.receive(p)
                        } catch (_: SocketTimeoutException) {
                            continue
                        }
                        runCatching {
                            val o = JSONObject(String(p.data, 0, p.length, Charsets.UTF_8))
                            if (o.optString("app") == "strawberry-remote") {
                                val host = p.address.hostAddress ?: return@runCatching
                                found[o.getString("id")] = Server(o.getString("id"), o.optString("name", host),
                                    host, o.optInt("port", PORT))
                            }
                        }
                    }
                }
            }
            found.values.toList()
        }

        private fun subnetBroadcast(context: Context): InetAddress? {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
            val lp = cm.getLinkProperties(cm.activeNetwork) ?: return null
            val la = lp.linkAddresses.firstOrNull { it.address is Inet4Address } ?: return null
            val ip = la.address.address
            val prefix = la.prefixLength
            val mask = if (prefix == 0) 0 else -1 shl (32 - prefix)
            val n = ((ip[0].toInt() and 0xff) shl 24) or ((ip[1].toInt() and 0xff) shl 16) or
                ((ip[2].toInt() and 0xff) shl 8) or (ip[3].toInt() and 0xff)
            val b = n or mask.inv()
            return InetAddress.getByAddress(byteArrayOf((b ushr 24).toByte(), (b ushr 16).toByte(),
                (b ushr 8).toByte(), b.toByte()))
        }
    }
}
