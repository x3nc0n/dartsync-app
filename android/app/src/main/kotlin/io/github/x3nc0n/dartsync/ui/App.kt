package io.github.x3nc0n.dartsync.ui

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.x3nc0n.dartsync.DartApp
import io.github.x3nc0n.dartsync.ble.BLUETOOTH_PERMISSIONS
import io.github.x3nc0n.dartsync.ble.LinkState
import kotlin.math.max
import kotlin.math.min

val LocalApp = staticCompositionLocalOf<DartApp> { error("No app") }
val LocalNav = staticCompositionLocalOf<(String) -> Unit> { error("No navigation") }

/** Connect to a board, asking for permission and Bluetooth first as needed. */
val LocalConnect = staticCompositionLocalOf<() -> Unit> { error("No board") }
val LocalDismissKeyboard = staticCompositionLocalOf<() -> Unit> { error("No keyboard") }

@Composable
fun DartSyncApp(app: DartApp, onFullscreen: (Boolean) -> Unit) {
    var route by rememberSaveable { mutableStateOf("home") }

    val enable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (app.board.enabled) app.board.connect()
    }
    val permit = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        when {
            !app.board.hasPermissions() -> app.board.permissionDenied()
            app.board.enabled -> app.board.connect()
            else -> enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        }
    }
    val connect = {
        when {
            !app.board.hasPermissions() -> permit.launch(BLUETOOTH_PERMISSIONS)
            !app.board.enabled -> enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            else -> app.board.connect()
        }
    }

    val connected = app.board.state == LinkState.CONNECTED
    LaunchedEffect(connected) { app.sync.reportBoard(connected) }

    // Fit the 960x600 design to tablets: larger for reading from a distance, smaller on dense
    // 8" screens such as the ThinkSmart View (788x492dp). Phones are left alone.
    val window = LocalWindowInfo.current.containerSize
    val base = LocalDensity.current
    val long = max(window.width, window.height) / base.density
    val short = min(window.width, window.height) / base.density
    val scale = if (short >= 480) min(long / 960f, short / 600f).coerceIn(0.8f, 1.5f) else 1f

    CompositionLocalProvider(
        LocalDensity provides Density(base.density * scale, base.fontScale),
        LocalApp provides app,
        LocalNav provides { route = it },
        LocalConnect provides connect,
    ) {
        val keyboard = LocalSoftwareKeyboardController.current
        // Android 8 hands focus straight back to the text field after clearFocus(), leaving the
        // keyboard up, so move focus to the root instead.
        val root = remember { FocusRequester() }
        val dismissKeyboard = remember(keyboard) {
            {
                root.requestFocus()
                keyboard?.hide()
                Unit
            }
        }
        // Tapping empty space closes the keyboard; buttons consume their own taps.
        val dismiss = Modifier.focusRequester(root).focusable()
            .pointerInput(dismissKeyboard) { detectTapGestures { dismissKeyboard() } }
        // Opening the keyboard brings the system bars back; restore full screen when it closes.
        val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        LaunchedEffect(typing) { if (!typing) onFullscreen(app.store.settings().fullscreen) }
        Box(Modifier.fillMaxSize().then(dismiss).safeDrawingPadding()) {
            CompositionLocalProvider(LocalDismissKeyboard provides dismissKeyboard) {
                val name = route.substringBefore(':')
                val argument = route.substringAfter(':', "")
                BackHandler(route != "home") {
                    route = if (name == "players" && argument.isNotEmpty()) "players" else "home"
                }
                when (name) {
                    "setup" -> SetupScreen(argument)
                    "play" -> PlayScreen()
                    "players" -> if (argument.isEmpty()) PlayersScreen() else PlayerScreen(argument)
                    "history" -> HistoryScreen()
                    "settings" -> SettingsScreen(onFullscreen)
                    else -> HomeScreen()
                }
            }
        }
    }
}

/** Lay out side by side when the window is wide, stacked when tall. */
@Composable
fun Adaptive(modifier: Modifier = Modifier, content: @Composable (wide: Boolean) -> Unit) {
    // Decided by the window, not the space left over: the keyboard shrinks that, and switching
    // layouts while typing rebuilds the text field, which closes the keyboard.
    val window = LocalWindowInfo.current.containerSize
    Box(modifier) { content(window.width > window.height) }
}

@Composable
fun BoardButton() {
    val board = LocalApp.current.board
    val nav = LocalNav.current
    val connect = LocalConnect.current
    val (label, dot) = when (board.state) {
        LinkState.UNSUPPORTED -> "No Bluetooth" to Muted
        LinkState.DISCONNECTED -> "Connect board" to Muted
        LinkState.SEARCHING -> "Searching…" to Gold
        LinkState.CONNECTING -> "Connecting…" to Gold
        LinkState.CONNECTED -> "Board ready" to Color(0xFF3DDC97)
        LinkState.RECONNECTING -> "Reconnecting…" to Gold
    }
    val busy = board.state == LinkState.SEARCHING || board.state == LinkState.CONNECTING ||
        board.state == LinkState.RECONNECTING
    DButton(onClick = { if (board.state == LinkState.DISCONNECTED) connect() else nav("settings") }) {
        Box(Modifier.size(10.dp).alpha(if (busy) blink() else 1f).clip(CircleShape).background(dot))
        Label(label, lines = 1)
    }
}

@Composable
private fun blink(): Float {
    val alpha by rememberInfiniteTransition(label = "blink").animateFloat(
        1f,
        0.25f,
        infiniteRepeatable(tween(500), RepeatMode.Reverse),
        label = "blink",
    )
    return alpha
}

@Composable
fun TopBar(title: String, back: String? = "home", actions: @Composable RowScope.() -> Unit = {}) {
    val nav = LocalNav.current
    Row(
        Modifier.fillMaxWidth().background(SurfaceColor).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (back != null) IconButton("‹", "Back", { nav(back) })
        Text(title, style = display(28.sp), maxLines = 1)
        Spacer(Modifier.weight(1f))
        actions()
        BoardButton()
    }
}
