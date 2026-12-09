package com.utilwatch

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanResult
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

private const val PREVIEW_SCALE = 6
private const val TICK_MS = 1000L
private const val PAIR_REQUEST = 1

/** Setup, plus a live view of what the app reads and sends. */
class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var info: TextView
    private lateinit var preview: ImageView
    private lateinit var grant: Button
    private lateinit var pair: Button
    private val companions by lazy { getSystemService(CompanionDeviceManager::class.java) }
    private var pairProblem = ""
    private var shownCover: ByteArray? = null

    private val tick = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        info = TextView(this).apply { textSize = 16f }
        preview = ImageView(this)
        grant = Button(this).apply {
            text = "Grant notification access"
            setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }
        pair = Button(this).apply { setOnClickListener { pair() } }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val gap = (16 * resources.displayMetrics.density).toInt()
            setPadding(gap, gap, gap, gap)
            addView(grant)
            addView(info)
            addView(preview)
            addView(pair)
        }
        // A separate parent, because fitsSystemWindows replaces a view's own padding.
        setContentView(FrameLayout(this).apply {
            fitsSystemWindows = true
            addView(content)
        })
        requestPermissions(
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.ACCESS_COARSE_LOCATION,  // for the weather
            ),
            1,
        )
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        MediaListener.instance?.watch?.start()
        MediaListener.instance?.refreshWeather()
    }

    override fun onResume() {
        super.onResume()
        // Android doesn't always bring the listener back after the app is updated.
        val me = ComponentName(this, MediaListener::class.java)
        val granted = getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(me)
        if (granted && MediaListener.instance == null) NotificationListenerService.requestRebind(me)
        MediaListener.instance?.refreshWeather()  // with the app open, Android lets it read the location
        @Suppress("DEPRECATION") companions.associations.forEach(::observe)  // again after a reinstall; harmless otherwise
        tick.run()
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    private fun render() {
        val listener = MediaListener.instance
        grant.visibility = if (listener == null) View.VISIBLE else View.GONE
        pair.visibility = if (listener == null) View.GONE else View.VISIBLE
        @Suppress("DEPRECATION")
        pair.text = if (companions.associations.isEmpty()) "Pair watch" else "Pair again"
        if (listener == null) {
            info.text = "Notification access is off. If the switch is greyed out, open this app's App info, " +
                "tap the ⋮ menu and choose Allow restricted settings."
            preview.setImageDrawable(null)
            shownCover = null
            return
        }
        info.text = """
            Watch: ${listener.watch.status}
            Watch battery: ${listener.watch.battery?.let { if (it.charging) "charging, %.2f V".format(it.millivolts / 1000.0) else "${it.percent}%%, %.2f V".format(it.millivolts / 1000.0) } ?: "not heard yet"}${if (pairProblem.isEmpty()) "" else "\n$pairProblem"}
            Player: ${listener.player.ifEmpty { "none" }}
            Title: ${listener.title}
            Artist: ${listener.artist}
            State: ${listener.state}
            Position: ${clock(listener.positionMs())} / ${clock(listener.durationMs)}
            Phone battery: ${listener.battery}%
            Weather: ${listener.weather.ifEmpty { "none yet" }}
        """.trimIndent()
        if (listener.cover !== shownCover) {
            shownCover = listener.cover
            preview.setImageBitmap(listener.cover?.let(::previewBitmap))
        }
    }

    /**
     * Android's own pairing: it finds the watch, asks the user, then remembers it, keeps this app
     * out of battery restrictions, and wakes WatchNearby whenever the watch comes into range.
     */
    @Suppress("DEPRECATION")  // onDeviceFound: Android 13+ calls onAssociationPending, which passes it on
    private fun pair() {
        pairProblem = ""
        MediaListener.instance?.watch?.stop()  // the watch only advertises, so only shows up, while nothing is connected to it
        val request = AssociationRequest.Builder()
            .addDeviceFilter(BluetoothLeDeviceFilter.Builder().setNamePattern(WATCH_NAME).build())
            .setSingleDevice(true)
            .build()
        companions.associate(request, object : CompanionDeviceManager.Callback() {
            override fun onDeviceFound(chooser: IntentSender) = startIntentSenderForResult(chooser, PAIR_REQUEST, null, 0, 0, 0)
            override fun onFailure(error: CharSequence?) {
                pairProblem = "Pairing: ${error ?: "watch not found"}. Is it on and nearby?"
                MediaListener.instance?.watch?.start()
            }
        }, handler)
    }

    @Deprecated("Plain Activity, no ActivityResult library")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != PAIR_REQUEST) return super.onActivityResult(requestCode, resultCode, data)
        val watch = MediaListener.instance?.watch
        val address = if (resultCode == RESULT_OK) pairedAddress(data) else null
        if (address == null) {
            watch?.start()
            return
        }
        Log.i(TAG, "paired with $address")
        observe(address)
        if (watch != null) watch.use(address)
        else getSharedPreferences("watch", MODE_PRIVATE).edit().putString("address", address).apply()
    }

    @Suppress("DEPRECATION")
    private fun pairedAddress(data: Intent?): String? =
        when (val d = data?.getParcelableExtra<Parcelable>(CompanionDeviceManager.EXTRA_DEVICE)) {
            is ScanResult -> d.device.address
            is BluetoothDevice -> d.address
            else -> if (Build.VERSION.SDK_INT >= 33) {
                data?.getParcelableExtra(CompanionDeviceManager.EXTRA_ASSOCIATION, AssociationInfo::class.java)
                    ?.deviceMacAddress?.toString()?.uppercase()
            } else null
        }

    @Suppress("DEPRECATION")  // the address version: the request version needs Android 16
    private fun observe(address: String) {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)) return
        try {
            companions.startObservingDevicePresence(address)
        } catch (e: Exception) {
            Log.w(TAG, "can't watch for $address: $e")
        }
    }

    private fun clock(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

    private fun previewBitmap(xbm: ByteArray): Bitmap {
        val pixels = IntArray(ART_SIDE * ART_SIDE) {
            if (xbmPixel(xbm, it % ART_SIDE, it / ART_SIDE)) Color.WHITE else Color.BLACK
        }
        val b = Bitmap.createBitmap(pixels, ART_SIDE, ART_SIDE, Bitmap.Config.ARGB_8888)
        return Bitmap.createScaledBitmap(b, ART_SIDE * PREVIEW_SCALE, ART_SIDE * PREVIEW_SCALE, false)
    }
}
