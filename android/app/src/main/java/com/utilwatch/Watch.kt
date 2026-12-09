package com.utilwatch

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.UUID

private val UART_SERVICE = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
private val UART_RX = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")
private val UART_TX = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")
private val NOTIFY_CONFIG = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

// "Bangle.js UtilWatch" is what music/music.ino advertises until the firmware is renamed.
val WATCH_NAME = Regex("(Bangle\\.js )?UtilWatch").toPattern()
private const val WANTED_MTU = 247
private const val MIN_CHUNK = 20
private const val RETRY_MS = 5000L
private const val MAX_COMMAND_LINE = 256
private const val FLUSH_LINE = "flush"
private const val LOGGED_LINE = 120

/**
 * The Bluetooth link to the watch. Pairing (MainActivity) gives it the watch's address; from then on
 * Android reconnects whenever the watch is in range, and WatchNearby hurries it along.
 * Everything runs on the main thread, including the Bluetooth callbacks.
 */
// Uses the older Bluetooth write calls because the replacements need Android 13 and these still work.
@Suppress("DEPRECATION")
@SuppressLint("MissingPermission")  // start() checks the permissions
class Watch(
    private val context: Context,
    private val onConnected: () -> Unit,
    private val onCommand: (String) -> Unit,
) {
    var status = "Not started"
        private set
    val connected get() = rx != null
    var battery: WatchBattery? = null  // the watch's latest status line
        private set

    private val main = Handler(Looper.getMainLooper())
    private val adapter = context.getSystemService(BluetoothManager::class.java).adapter
    private val prefs = context.getSharedPreferences("watch", Context.MODE_PRIVATE)
    private val batteryLog = BatteryLog(context.filesDir)
    private var started = false
    private var gatt: BluetoothGatt? = null
    private var rx: BluetoothGattCharacteristic? = null
    private var chunkSize = MIN_CHUNK
    private var writing = false

    private val latest = LinkedHashMap<String, String>()  // the newest line of each type, resent on reconnect
    private val sent = HashMap<String, String>()
    private val pending = LinkedHashMap<String, String>()  // a newer line replaces an unsent one of its type
    private val chunks = ArrayDeque<ByteArray>()
    private val incoming = StringBuilder()

    fun start() {
        if (started) return
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            status = "Bluetooth permission needed"
            return
        }
        started = true
        findOrConnect()
    }

    fun stop() {
        started = false
        main.removeCallbacksAndMessages(null)
        gatt?.close()
        linkDown()
        status = "Stopped"
    }

    /** The watch the user just paired. */
    fun use(address: String) {
        stop()
        prefs.edit().putString("address", address).apply()
        start()
    }

    /** Android has just seen the watch advertising: connect now instead of waiting for the slow background connect. */
    fun nearby() {
        val address = prefs.getString("address", null)
        if (!started || address == null || !adapter.isEnabled || gatt != null && status != "Waiting for watch") return
        Log.i(TAG, "watch nearby, connecting")
        main.removeCallbacksAndMessages(null)
        gatt?.close()
        linkDown()
        status = "Connecting"
        connect(adapter.getRemoteDevice(address), autoConnect = false)  // times out after ~30 s and falls back to waiting
    }

    fun send(type: String, line: String) {
        latest[type] = line
        pending.remove(type)
        if (sent[type] != line) pending[type] = line
        pump()
    }

    /** Stops resending a line that's gone stale, and lets the next one through even if it's identical. */
    fun drop(type: String) {
        latest.remove(type)
        pending.remove(type)
        sent.remove(type)
    }

    private fun findOrConnect() {
        if (!started) return
        val address = prefs.getString("address", null)
        if (!adapter.isEnabled) {
            status = "Bluetooth is off"
            main.postDelayed({ findOrConnect() }, RETRY_MS)
        } else if (address == null) {
            status = "Not paired: tap Pair watch"
        } else {
            status = "Waiting for watch"
            connect(adapter.getRemoteDevice(address), autoConnect = true)
        }
    }

    private fun connect(device: BluetoothDevice, autoConnect: Boolean) {
        gatt = device.connectGatt(
            context, autoConnect, gattCallback, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, main,
        )
    }

    private fun linkDown() {
        gatt = null
        rx = null
        writing = false
        chunks.clear()
        pending.clear()
        sent.clear()
        incoming.clear()
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, code: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && code == BluetoothGatt.GATT_SUCCESS) {
                Log.i(TAG, "connected")
                status = "Connecting"
                g.requestMtu(WANTED_MTU)
                return
            }
            Log.i(TAG, "disconnected, code $code")
            g.close()
            linkDown()
            status = "Waiting for watch"
            main.postDelayed({ findOrConnect() }, RETRY_MS)
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, code: Int) {
            chunkSize = if (code == BluetoothGatt.GATT_SUCCESS) mtu - 3 else MIN_CHUNK
            Log.i(TAG, "chunk size $chunkSize")
            g.discoverServices()
        }

        override fun onServicesDiscovered(g: BluetoothGatt, code: Int) {
            val service = g.getService(UART_SERVICE)
            val tx = service?.getCharacteristic(UART_TX)
            rx = service?.getCharacteristic(UART_RX)
            if (tx == null || rx == null) {
                Log.w(TAG, "no UART service on this device")
                g.disconnect()
                return
            }
            g.setCharacteristicNotification(tx, true)
            val config = tx.getDescriptor(NOTIFY_CONFIG)
            if (config == null) {
                linkUp()  // the watch notifies regardless
            } else {
                config.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                g.writeDescriptor(config)
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, code: Int) = linkUp()

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, code: Int) {
            writing = false
            if (code == BluetoothGatt.GATT_SUCCESS) pump() else g.disconnect()
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            for (b in c.value) {
                if (b.toInt() != '\n'.code) {
                    if (incoming.length < MAX_COMMAND_LINE) incoming.append(b.toInt().toChar())
                    continue
                }
                val line = incoming.toString()
                parseCommand(line)?.let {
                    Log.i(TAG, "command $it")
                    onCommand(it)
                }
                parseStatus(line)?.let {
                    battery = it
                    batteryLog.add(it)
                    Log.i(TAG, "watch battery ${it.millivolts} mV ${it.percent}%${if (it.charging) " charging" else ""}")
                }
                incoming.clear()
            }
        }
    }

    private fun linkUp() {
        status = "Connected"
        // A bare newline ends any half-received line from the last connection.
        pending.clear()
        pending[FLUSH_LINE] = "\n"
        pending.putAll(latest)
        onConnected()
        pump()
    }

    // Sends the next chunk. The write's response comes back to onCharacteristicWrite, which calls this again.
    private fun pump() {
        val g = gatt
        val c = rx
        if (g == null || c == null || writing) return
        if (chunks.isEmpty()) {
            val type = pending.keys.firstOrNull() ?: return
            val line = pending.remove(type)!!
            sent[type] = line
            val bytes = line.toByteArray(Charsets.US_ASCII)
            for (i in bytes.indices step chunkSize) {
                chunks.addLast(bytes.copyOfRange(i, minOf(i + chunkSize, bytes.size)))
            }
            Log.i(TAG, "sending $type, ${bytes.size} bytes in ${chunks.size} chunks: ${line.take(LOGGED_LINE).trim()}")
        }
        c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        c.value = chunks.removeFirst()
        writing = true
        if (!g.writeCharacteristic(c)) {
            Log.w(TAG, "write refused")
            writing = false
            g.disconnect()
        }
    }
}
