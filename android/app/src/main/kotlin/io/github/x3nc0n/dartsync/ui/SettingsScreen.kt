package io.github.x3nc0n.dartsync.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.x3nc0n.dartsync.ble.LinkState
import io.github.x3nc0n.dartsync.data.BackupException
import io.github.x3nc0n.dartsync.data.HISTORY_LIMIT
import io.github.x3nc0n.dartsync.data.ServerLink
import io.github.x3nc0n.dartsync.data.Settings
import io.github.x3nc0n.dartsync.data.SyncStatus
import io.github.x3nc0n.dartsync.sound.Effect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Backups are a few hundred KB at most; anything larger is the wrong file. */
private const val MAX_BACKUP_BYTES = 5_000_000

private suspend fun readText(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("Couldn't open the file")
    stream.use {
        val bytes = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = it.read(buffer)
            if (read < 0) break
            bytes.write(buffer, 0, read)
            if (bytes.size() > MAX_BACKUP_BYTES) throw IOException("Not a DartSync backup file")
        }
        bytes.toString("UTF-8")
    }
}

private val ON_OFF = listOf(true to "On", false to "Off")

private val SyncStatus.label
    get() = when (this) {
        SyncStatus.OFF -> "Starting…"
        SyncStatus.SYNCING -> "Syncing…"
        SyncStatus.OK -> "Up to date"
        SyncStatus.OFFLINE -> "Can't reach the server; changes will be sent later"
        SyncStatus.UNAUTHORISED -> "The server no longer accepts this board. Pair it again."
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VenuePanel(link: ServerLink?, onUnpair: () -> Unit, onChange: () -> Unit) {
    val app = LocalApp.current
    val sync = app.sync
    val dismissKeyboard = LocalDismissKeyboard.current
    var address by rememberSaveable { mutableStateOf(link?.url.orEmpty()) }
    var code by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf(link?.board.orEmpty()) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val ready = !busy && address.isNotBlank() && code.length == 6

    fun pair() {
        if (!ready) return
        dismissKeyboard()
        busy = true
        error = ""
        sync.pair(address, code, name.ifBlank { "Dartboard" }) { failure ->
            busy = false
            if (failure == null) code = "" else error = failure
            onChange()
        }
    }

    Panel(Modifier.fillMaxWidth()) {
        Heading("Venue server")
        if (link != null && sync.status != SyncStatus.UNAUTHORISED) {
            val pending = app.store.outbox().size
            Label(
                "${link.board} is paired with ${link.url}. ${sync.status.label}" +
                    if (pending > 0) ". $pending waiting to send." else ".",
                color = Muted,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton("Sync now", sync::now)
                TextButton("Unpair", onUnpair, kind = ButtonKind.Danger)
            }
        } else {
            Label(
                if (link != null) SyncStatus.UNAUTHORISED.label
                else "Optional. Share players and stats between boards. Get a code from the server's dashboard.",
                color = Muted,
            )
            NameField(address, { address = it }, {}, Modifier.fillMaxWidth(), "Server address", 200, KeyboardType.Uri)
            NameField(code, { code = it.filter(Char::isDigit) }, ::pair, Modifier.fillMaxWidth(), "6-digit code", 6, KeyboardType.Number)
            NameField(name, { name = it }, {}, Modifier.fillMaxWidth(), "Board name, e.g. Lane 1", 32)
            TextButton(if (busy) "Pairing…" else "Pair", ::pair, kind = ButtonKind.Primary, enabled = ready)
            if (error.isNotEmpty()) Label(error, color = Gold)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(onFullscreen: (Boolean) -> Unit) {
    val app = LocalApp.current
    val connect = LocalConnect.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf(app.store.settings()) }
    var message by remember { mutableStateOf("") }
    var version by remember { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf<Uri?>(null) }
    var resetting by remember { mutableStateOf(false) }
    var unpairing by remember { mutableStateOf(false) }
    var linked by remember { mutableIntStateOf(0) }
    // Read again after pairing or unpairing, and when a sync replaces the data.
    val server = remember(linked, app.sync.status) { app.store.server() }

    fun change(transform: (Settings) -> Settings) {
        // Start from the stored copy, which may hold a newly paired board.
        settings = transform(app.store.settings())
        app.store.saveSettings(settings)
        app.sounds.settings = settings
    }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = app.store.backup()
        scope.launch {
            message = try {
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()
                    stream.use { it.write(text.toByteArray()) }
                }
                "Backup saved."
            } catch (_: IOException) {
                "Couldn't save the backup."
            } catch (_: SecurityException) {
                "Couldn't save the backup."
            }
        }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { importing = it }

    val dartboard: @Composable () -> Unit = {
        Panel(Modifier.fillMaxWidth()) {
            Heading("Dartboard")
            val board = app.board
            if (board.state == LinkState.UNSUPPORTED) {
                Label("This device has no Bluetooth LE. You can still score by tapping the on-screen board.", color = Muted)
            } else {
                val status = when (board.state) {
                    LinkState.DISCONNECTED -> "Not connected"
                    LinkState.SEARCHING -> "Searching for a board…"
                    LinkState.CONNECTING -> "Connecting…"
                    LinkState.CONNECTED -> "Connected"
                    else -> "Reconnecting…"
                }
                Label(listOf(status, board.error).filter { it.isNotEmpty() }.joinToString(". "), color = Muted)
                if (board.state == LinkState.DISCONNECTED) {
                    TextButton("Connect Granboard", connect, kind = ButtonKind.Primary)
                } else {
                    TextButton("Disconnect", board::disconnect)
                }
            }
        }
    }

    val sound: @Composable () -> Unit = {
        Panel(Modifier.fillMaxWidth()) {
            Heading("Sound")
            Label("Effects", color = Muted)
            Segmented(settings.sound, ON_OFF, { on -> change { it.copy(sound = on) } })
            Label("Caller voice", color = Muted)
            Segmented(settings.voice, ON_OFF, { on -> change { it.copy(voice = on) } })
            Label("Volume ${(settings.volume * 100).roundToInt()}%", color = Muted)
            Slider(
                value = settings.volume.toFloat(),
                onValueChange = { v -> change { it.copy(volume = (v * 10).roundToInt() / 10.0) } },
                steps = 9,
            )
            TextButton("Test sound", {
                app.sounds.play(Effect.BULL)
                app.sounds.say("One hundred and eighty")
            })
        }
    }

    val data: @Composable () -> Unit = {
        Panel(Modifier.fillMaxWidth()) {
            Heading("Your data")
            val summary = remember(version, server, app.sync.version) {
                val players = app.store.profiles().size
                val where = if (server != null) "on this device and the venue server" else "only on this device"
                "Stored $where: ${decimals(app.store.usage() / 1024.0, 1)} KB for " +
                    "$players ${if (players == 1) "player" else "players"} and  ${app.store.history().size} of $HISTORY_LIMIT saved games. " +
                    "Lifetime stats are kept even after old games drop off."
            }
            Label(summary, color = Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton("Export backup", {
                    val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                    export.launch("dartsync-backup-$day.json")
                })
                if (server == null) {
                    TextButton("Import backup", { pickFile.launch(arrayOf("application/json", "text/*", "application/octet-stream")) })
                    TextButton("Reset stats", { resetting = true }, kind = ButtonKind.Danger)
                }
            }
            if (server != null) Label("Import and reset are done on the venue server while paired.", color = Muted)
            if (message.isNotEmpty()) Label(message, color = Gold)
        }
    }

    val screen: @Composable () -> Unit = {
        Panel(Modifier.fillMaxWidth()) {
            Heading("Screen")
            Label("Full screen", color = Muted)
            Segmented(settings.fullscreen, ON_OFF, { on ->
                change { it.copy(fullscreen = on) }
                onFullscreen(on)
            })
        }
    }

    val venue: @Composable () -> Unit = {
        VenuePanel(server, { unpairing = true }, { linked++ })
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Settings")
        Adaptive(Modifier.fillMaxSize()) { wide ->
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            dartboard()
                            data()
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            sound()
                            venue()
                            screen()
                        }
                    }
                } else {
                    dartboard()
                    sound()
                    data()
                    venue()
                    screen()
                }
            }
        }
    }

    importing?.let { uri ->
        Confirm("Replace all players and history with this backup?", "Restore", {
            importing = null
            scope.launch {
                message = try {
                    app.store.restore(readText(context, uri))
                    "Backup restored."
                } catch (e: BackupException) {
                    "Couldn't restore: ${e.message}"
                } catch (e: IOException) {
                    "Couldn't restore: ${e.message}"
                } catch (_: SecurityException) {
                    "Couldn't restore: the file can't be read"
                }
                version++
            }
        }, { importing = null })
    }
    if (unpairing) {
        Confirm("Stop syncing with the venue? Players and history stay on this device.", "Unpair", {
            unpairing = false
            app.sync.unpair()
            linked++
        }, { unpairing = false })
    }
    if (resetting) {
        Confirm("Clear game history and reset every player's stats?", "Reset", {
            app.store.resetStats()
            resetting = false
            version++
        }, { resetting = false })
    }
}
