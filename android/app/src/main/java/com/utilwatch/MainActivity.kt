package com.utilwatch

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

private const val PREVIEW_SCALE = 6
private const val TICK_MS = 1000L

/** Setup, plus a live view of what the app reads and sends. */
class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var info: TextView
    private lateinit var preview: ImageView
    private lateinit var grant: Button
    private lateinit var findAgain: Button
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
        findAgain = Button(this).apply {
            text = "Find watch again"
            setOnClickListener { MediaListener.instance?.watch?.forget() }
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val gap = (16 * resources.displayMetrics.density).toInt()
            setPadding(gap, gap, gap, gap)
            addView(grant)
            addView(info)
            addView(preview)
            addView(findAgain)
        }
        // A separate parent, because fitsSystemWindows replaces a view's own padding.
        setContentView(FrameLayout(this).apply {
            fitsSystemWindows = true
            addView(content)
        })
        requestPermissions(
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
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
        tick.run()
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    private fun render() {
        val listener = MediaListener.instance
        grant.visibility = if (listener == null) View.VISIBLE else View.GONE
        findAgain.visibility = if (listener == null) View.GONE else View.VISIBLE
        if (listener == null) {
            info.text = "Notification access is off. If the switch is greyed out, open this app's App info, " +
                "tap the ⋮ menu and choose Allow restricted settings."
            preview.setImageDrawable(null)
            shownCover = null
            return
        }
        info.text = """
            Watch: ${listener.watch.status}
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

    private fun clock(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

    private fun previewBitmap(xbm: ByteArray): Bitmap {
        val pixels = IntArray(ART_SIDE * ART_SIDE) {
            if (xbmPixel(xbm, it % ART_SIDE, it / ART_SIDE)) Color.WHITE else Color.BLACK
        }
        val b = Bitmap.createBitmap(pixels, ART_SIDE, ART_SIDE, Bitmap.Config.ARGB_8888)
        return Bitmap.createScaledBitmap(b, ART_SIDE * PREVIEW_SCALE, ART_SIDE * PREVIEW_SCALE, false)
    }
}
