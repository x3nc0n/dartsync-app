package io.github.x3nc0n.dartsync.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.UUID

enum class LinkState { UNSUPPORTED, DISCONNECTED, SEARCHING, CONNECTING, CONNECTED, RECONNECTING }

val BLUETOOTH_PERMISSIONS: Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    }

private val SERVICE = UUID.fromString(GRANBOARD_SERVICE)
private val CLIENT_CONFIG = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
private const val SCAN_MS = 12_000L
private const val CONNECT_MS = 12_000L
private const val WARMUP_MS = 1500L

/** The same segment reported twice this quickly is one dart bouncing on the contacts. */
private const val DEBOUNCE_MS = 250L
private val RETRY_MS = longArrayOf(1000, 2000, 4000, 8000, 15000, 30000)

/** The Bluetooth connection to the board. All methods and callbacks run on the main thread. */
@SuppressLint("MissingPermission")
class BoardLink(private val context: Context, private val onAddress: (String) -> Unit) {
    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val handler = Handler(Looper.getMainLooper())

    private val supported =
        adapter != null && context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    var state by mutableStateOf(if (supported) LinkState.DISCONNECTED else LinkState.UNSUPPORTED)
        private set
    var error by mutableStateOf("")
        private set

    private var gatt: BluetoothGatt? = null
    private var device: BluetoothDevice? = null
    private var scan: ScanCallback? = null
    private var readyAt = 0L
    private var lastHit = -1
    private var lastHitAt = 0L
    private var retry = 0
    private var reconnecting = false
    private val listeners = mutableListOf<(Int) -> Unit>()

    private val scanTimeout = Runnable {
        stopScan()
        state = LinkState.DISCONNECTED
        if (!quiet) error = "No board found. Check it has power and no other device is connected to it."
    }
    private val connectTimeout = Runnable { dropped() }
    private val reconnect = Runnable { device?.let(::open) }
    private var quiet = false

    init {
        if (supported) {
            context.registerReceiver(
                object : BroadcastReceiver() {
                    override fun onReceive(c: Context, intent: Intent) {
                        val value = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                        if (value == BluetoothAdapter.STATE_TURNING_OFF && state != LinkState.DISCONNECTED) {
                            disconnect()
                            error = "Bluetooth is off"
                        }
                    }
                },
                IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            )
        }
    }

    val enabled: Boolean get() = adapter?.isEnabled == true

    fun hasPermissions(): Boolean =
        BLUETOOTH_PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Only the most recent listener receives hits, so a dialog can take over the board. */
    fun onHit(listener: (Int) -> Unit): () -> Unit {
        listeners += listener
        return { listeners -= listener }
    }

    fun permissionDenied() {
        error = "Allow nearby devices for DartSync in Android settings to use the board."
    }

    /** Search for a board and connect to it. Requires [hasPermissions] and [enabled]. */
    fun connect() = search(null, silent = false)

    /** Reconnect to the last board on launch, without any prompts or errors. */
    fun autoConnect(address: String) {
        if (state == LinkState.DISCONNECTED && enabled && hasPermissions()) search(address, silent = true)
    }

    private fun search(preferred: String?, silent: Boolean) {
        if (state == LinkState.UNSUPPORTED) return
        disconnect()
        quiet = silent
        if (!enabled) {
            error = "Bluetooth is off"
            return
        }
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.P..Build.VERSION_CODES.R &&
            context.getSystemService(LocationManager::class.java)?.isLocationEnabled == false
        ) {
            if (!silent) error = "Turn on Location so Android can find the board"
            return
        }
        val scanner = adapter?.bluetoothLeScanner ?: return
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                if (scan !== this || !isBoard(result, preferred)) return
                stopScan()
                open(result.device)
            }

            override fun onScanFailed(errorCode: Int) {
                if (scan !== this) return
                stopScan()
                state = LinkState.DISCONNECTED
                if (!silent) error = "Bluetooth search failed ($errorCode)"
            }
        }
        scan = callback
        state = LinkState.SEARCHING
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, callback)
        handler.postDelayed(scanTimeout, SCAN_MS)
    }

    private fun isBoard(result: ScanResult, preferred: String?): Boolean {
        if (result.device.address == preferred) return true
        if (result.scanRecord?.serviceUuids?.contains(ParcelUuid(SERVICE)) == true) return true
        val name = result.scanRecord?.deviceName ?: result.device.name
        return name?.contains("gran", ignoreCase = true) == true
    }

    private fun stopScan() {
        handler.removeCallbacks(scanTimeout)
        scan?.let { if (enabled) adapter?.bluetoothLeScanner?.stopScan(it) }
        scan = null
    }

    private fun open(target: BluetoothDevice) {
        closeGatt()
        device = target
        if (!reconnecting) state = LinkState.CONNECTING
        gatt = target.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        handler.postDelayed(connectTimeout, CONNECT_MS)
    }

    private fun closeGatt() {
        handler.removeCallbacks(connectTimeout)
        gatt?.disconnect()
        gatt?.close()
        gatt = null
    }

    fun disconnect() {
        stopScan()
        handler.removeCallbacks(reconnect)
        closeGatt()
        device = null
        reconnecting = false
        retry = 0
        error = ""
        if (state != LinkState.UNSUPPORTED) state = LinkState.DISCONNECTED
    }

    /** The link failed or was lost: retry if it had been working, otherwise report it. */
    private fun dropped(message: String = "Couldn't connect to the board") {
        val wasConnected = state == LinkState.CONNECTED || reconnecting
        closeGatt()
        if (!wasConnected) {
            device = null
            state = LinkState.DISCONNECTED
            if (!quiet) error = message
            return
        }
        val delay = RETRY_MS.getOrNull(retry)
        if (delay == null) {
            disconnect()
            error = "Lost the board. Tap to reconnect."
            return
        }
        retry++
        reconnecting = true
        state = LinkState.RECONNECTING
        handler.postDelayed(reconnect, delay)
    }

    private fun connected() {
        handler.removeCallbacks(connectTimeout)
        readyAt = SystemClock.elapsedRealtime() + WARMUP_MS
        retry = 0
        reconnecting = false
        error = ""
        state = LinkState.CONNECTED
        device?.let { onAddress(it.address) }
    }

    private fun received(value: ByteArray) {
        val now = SystemClock.elapsedRealtime()
        if (now < readyAt) return
        val id = decodeHit(value)
        if (id == lastHit && now - lastHitAt < DEBOUNCE_MS) return
        lastHit = id
        lastHitAt = now
        listeners.lastOrNull()?.invoke(id)
    }

    private val callback = object : BluetoothGattCallback() {
        /** Hop to the main thread and ignore callbacks from connections already closed. */
        private fun onMain(source: BluetoothGatt, block: () -> Unit) {
            handler.post { if (source === gatt) block() }
        }

        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) = onMain(g) {
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                if (!g.discoverServices()) dropped()
            } else {
                dropped()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) = onMain(g) {
            val characteristic = g.getService(SERVICE)?.characteristics
                ?.firstOrNull { it.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0 }
            if (characteristic == null || !g.setCharacteristicNotification(characteristic, true)) {
                dropped("This device has no dartboard notifications")
                return@onMain
            }
            val descriptor = characteristic.getDescriptor(CLIENT_CONFIG)
            if (descriptor == null) connected() else subscribe(g, descriptor)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) = onMain(g) {
            if (status == BluetoothGatt.GATT_SUCCESS) connected() else dropped()
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            val copy = value.copyOf()
            onMain(g) { received(copy) }
        }

        @Deprecated("Called before Android 13")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            val copy = characteristic.value?.copyOf() ?: return
            onMain(g) { received(copy) }
        }
    }

    @Suppress("DEPRECATION")
    private fun subscribe(g: BluetoothGatt, descriptor: BluetoothGattDescriptor) {
        val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeDescriptor(descriptor, value)
        } else {
            descriptor.value = value
            g.writeDescriptor(descriptor)
        }
    }
}
