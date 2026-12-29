package io.github.x3nc0n.dartsync.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/* Keeps this device in step with an optional venue server. Everything still works without one. */

enum class SyncStatus { OFF, SYNCING, OK, OFFLINE, UNAUTHORISED }

/** Keeps a long backlog from exceeding the server's request limit. */
private const val BATCH = 200
private const val TIMEOUT_MS = 15_000

data class Reply(val status: Int, val body: String)

fun interface Transport {
    @Throws(IOException::class)
    fun send(method: String, url: String, token: String?, body: String): Reply
}

val HttpTransport = Transport { method, url, token, body ->
    val connection = URL(url).openConnection() as? HttpURLConnection ?: throw IOException("Not a web address")
    try {
        connection.requestMethod = method
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Content-Type", "application/json")
        token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
        connection.doOutput = true
        connection.outputStream.use { it.write(body.toByteArray()) }
        val status = connection.responseCode
        val stream = if (status < 400) connection.inputStream else connection.errorStream
        Reply(status, stream?.use { it.readBytes().decodeToString() }.orEmpty())
    } finally {
        connection.disconnect()
    }
}

fun normaliseUrl(text: String): String {
    val value = text.trim().trimEnd('/')
    return if (value.isEmpty() || value.startsWith("http://", true) || value.startsWith("https://", true)) value else "http://$value"
}

/**
 * The store is only touched on the caller's thread: [background] runs network requests and [main]
 * brings their results back.
 */
class Sync(
    private val store: Store,
    private val background: (() -> Unit) -> Unit,
    private val main: (() -> Unit) -> Unit,
    private val transport: Transport = HttpTransport,
) {
    var status by mutableStateOf(SyncStatus.OFF)
        private set

    /** Goes up whenever the server's players and history replace the local ones. */
    var version by mutableIntStateOf(0)
        private set

    private var busy = false
    private var match: SavedMatch? = null
    private var boardConnected = false

    init {
        store.onQueued = ::now
    }

    private fun request(method: String, url: String, path: String, token: String?, body: JSONObject, done: (Reply?) -> Unit) {
        val text = body.toString()
        background {
            val reply = try {
                transport.send(method, "$url/api/v1/$path", token, text)
            } catch (_: IOException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: SecurityException) {
                null
            }
            main { done(reply) }
        }
    }

    /** Join a venue using the code shown on the server's dashboard. [done] gets an error message, or null. */
    fun pair(address: String, code: String, name: String, done: (String?) -> Unit) {
        val url = normaliseUrl(address)
        val body = JSONObject().put("code", code.trim()).put("name", name.trim()).put("platform", "android")
        request("POST", url, "pair", null, body) { reply ->
            if (reply == null) return@request done("Couldn't reach the server. Check the address.")
            val json = try {
                JSONObject(reply.body)
            } catch (_: JSONException) {
                JSONObject()
            }
            val token = json.optString("token")
            val venue = json.optString("venue")
            if (reply.status != 200 || token.isEmpty() || venue.isEmpty()) {
                return@request done(json.optString("error").ifEmpty { "That doesn't look like a DartSync server" })
            }
            store.link(ServerLink(url, token, json.optString("board", name.trim()), venue))
            now()
            done(null)
        }
    }

    fun unpair() {
        store.unlink()
        status = SyncStatus.OFF
    }

    /** Send queued changes and fetch the venue's players and history. */
    fun now() {
        if (busy) return
        busy = true
        push()
    }

    private fun finish(result: SyncStatus) {
        busy = false
        status = result
    }

    private fun push() {
        val server = store.server() ?: return finish(SyncStatus.OFF)
        val ops = store.outbox().take(BATCH)
        status = SyncStatus.SYNCING
        val body = JSONObject().put("ops", org.json.JSONArray(ops))
        request("POST", server.url, "sync", server.token, body) { reply ->
            when {
                // Unpaired or paired elsewhere while the request was in flight.
                store.server()?.token != server.token -> {
                    busy = false
                    if (store.server() != null) now() else status = SyncStatus.OFF
                }
                reply?.status == 401 -> finish(SyncStatus.UNAUTHORISED)
                reply?.status != 200 -> finish(SyncStatus.OFFLINE)
                else -> try {
                    val json = JSONObject(reply.body)
                    if (store.applySync(ops.size, json.getJSONArray("players"), json.getJSONArray("history"))) {
                        version++
                        finish(SyncStatus.OK)
                    } else {
                        push()
                    }
                } catch (_: JSONException) {
                    finish(SyncStatus.OFFLINE)
                } catch (_: IllegalArgumentException) {
                    finish(SyncStatus.OFFLINE)
                }
            }
        }
    }

    /** Tell the venue which match is on this board. */
    fun reportMatch(current: SavedMatch?) {
        match = current
        report()
    }

    fun reportBoard(connected: Boolean) {
        if (connected == boardConnected) return
        boardConnected = connected
        report()
    }

    /** A missed update is replaced by the next one, so failures are ignored. */
    fun report() {
        val server = store.server() ?: return
        val body = JSONObject()
            .put("boardConnected", boardConnected)
            .put("match", match?.toJson() ?: JSONObject.NULL)
        request("PUT", server.url, "live", server.token, body) {}
    }
}
