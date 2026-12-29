package io.github.x3nc0n.dartsync

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.x3nc0n.dartsync.ble.BoardLink
import io.github.x3nc0n.dartsync.data.FileKeyValue
import io.github.x3nc0n.dartsync.data.Store
import io.github.x3nc0n.dartsync.data.Sync
import io.github.x3nc0n.dartsync.sound.Sounds
import io.github.x3nc0n.dartsync.ui.DartSyncApp
import io.github.x3nc0n.dartsync.ui.DartTheme
import java.io.File
import java.util.concurrent.Executors

private const val SYNC_INTERVAL_MS = 30_000L

class DartApp : Application() {
    lateinit var store: Store
        private set
    lateinit var sounds: Sounds
        private set
    lateinit var board: BoardLink
        private set
    lateinit var sync: Sync
        private set

    override fun onCreate() {
        super.onCreate()
        store = Store(FileKeyValue(File(filesDir, "data")))
        val network = Executors.newSingleThreadExecutor()
        val main = Handler(Looper.getMainLooper())
        sync = Sync(store, background = { network.execute(it) }, main = { main.post(it) })
        sync.reportMatch(store.current())
        object : Runnable {
            override fun run() {
                sync.now()
                sync.report()
                main.postDelayed(this, SYNC_INTERVAL_MS)
            }
        }.run()
        sounds = Sounds(this, store.settings())
        board = BoardLink(this) { address ->
            val settings = store.settings()
            if (settings.boardAddress != address) store.saveSettings(settings.copy(boardAddress = address))
        }
    }
}

class MainActivity : ComponentActivity() {
    private val app get() = application as DartApp

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is always dark. The default light navigation bar loses its dark icons once
        // setFullscreen replaces the system UI flags, hiding the back and close-keyboard buttons.
        val bars = SystemBarStyle.dark(0xFF0B0E14.toInt())
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        super.onCreate(savedInstanceState)
        setContent { DartTheme { DartSyncApp(app, ::applyFullscreen) } }
    }

    override fun onStart() {
        super.onStart()
        app.store.settings().boardAddress?.let(app.board::autoConnect)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyFullscreen(app.store.settings().fullscreen)
    }

    private fun applyFullscreen(on: Boolean) = setFullscreen(on)
}

@Suppress("DEPRECATION")
private fun Activity.setFullscreen(on: Boolean) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        window.insetsController?.apply {
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (on) hide(WindowInsets.Type.systemBars()) else show(WindowInsets.Type.systemBars())
        }
    } else {
        // LAYOUT_STABLE would keep reporting insets for the hidden bars, leaving empty strips.
        val edgeToEdge = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        window.decorView.systemUiVisibility = if (on) {
            edgeToEdge or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        } else {
            edgeToEdge or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }
}
