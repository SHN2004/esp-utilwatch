package com.utilwatch

import android.Manifest
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.location.Location
import android.location.LocationManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.util.Log
import java.net.URL
import java.nio.ByteBuffer
import java.util.TimeZone
import java.util.concurrent.Executors

const val TAG = "UtilWatch"
private const val NET_TIMEOUT_MS = 5000
private const val TICK_MS = 30 * 60 * 1000L
private const val WEATHER_PREFS = "weather"
private const val WEATHER_URL = "url"

/**
 * Follows whichever player is active and passes it on to the watch, along with the time, battery
 * and weather. Android only hands out media sessions to a notification listener, so that's what
 * this is, though it ignores notifications. Everything except downloads and cover loading runs on
 * the main thread.
 */
class MediaListener : NotificationListenerService() {
    companion object {
        var instance: MediaListener? = null
            private set
    }

    lateinit var watch: Watch
        private set
    var player = ""
        private set
    var title = ""
        private set
    var artist = ""
        private set
    var durationMs = 0L
        private set
    var state = "stop"
        private set
    var cover: ByteArray? = null
        private set
    var battery = -1
        private set
    var weather = ""
        private set

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var controllers = emptyList<MediaController>()
    private var current: MediaController? = null
    private var coverUri: String? = null
    private var coverRequest = 0
    private var lastLog = ""
    private var weatherAt = 0L  // when the current weather was asked for, 0 if the last try failed

    private val clockChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = sendTime()
    }

    private val batteryChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level < 0 || scale <= 0) return
            battery = level * 100 / scale
            watch.send("battery", batteryLine(battery))  // fires often, but an unchanged line isn't resent
        }
    }

    private val tick = AlarmManager.OnAlarmListener {
        sendTime()
        refreshWeather()
        scheduleTick()
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = refresh(artMayChange = true)
        override fun onPlaybackStateChanged(state: PlaybackState?) = refresh(artMayChange = false)
    }

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { follow(it.orEmpty()) }

    override fun onCreate() {
        super.onCreate()
        watch = Watch(this, ::onWatchConnected, ::command)
    }

    override fun onListenerConnected() {
        instance = this
        val sessions = getSystemService(MediaSessionManager::class.java)
        val me = ComponentName(this, MediaListener::class.java)
        sessions.addOnActiveSessionsChangedListener(sessionsChanged, me, main)
        follow(sessions.getActiveSessions(me))
        val clockEvents = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        registerReceiver(clockChanged, clockEvents, RECEIVER_NOT_EXPORTED)
        registerReceiver(batteryChanged, IntentFilter(Intent.ACTION_BATTERY_CHANGED), RECEIVER_NOT_EXPORTED)
        scheduleTick()
        watch.start()
        watch.nearby()  // usually rebound because the watch just came into range, so try straight away
    }

    override fun onListenerDisconnected() {
        instance = null
        getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(sessionsChanged)
        follow(emptyList())
        unregisterReceiver(clockChanged)
        unregisterReceiver(batteryChanged)
        getSystemService(AlarmManager::class.java).cancel(tick)
        watch.stop()
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    private fun onWatchConnected() {
        sendTime()  // the line kept from the last connection is out of date
        refreshWeather()
    }

    private fun scheduleTick() {
        getSystemService(AlarmManager::class.java).set(
            AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + TICK_MS, "utilwatch:tick", tick, main,
        )
    }

    private fun sendTime() {
        val now = System.currentTimeMillis()
        watch.send("time", timeLine((now + TimeZone.getDefault().getOffset(now)) / 1000))
    }

    /** Fetches the weather if the watch is connected and what it has is out of date. */
    fun refreshWeather() {
        val now = SystemClock.elapsedRealtime()
        if (!watch.connected || (weatherAt != 0L && now - weatherAt < TICK_MS)) return
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val locations = getSystemService(LocationManager::class.java)
        if (!locations.isLocationEnabled) return
        watch.drop("weather")  // the watch judges age by arrival, so never resend an old reading as new
        weatherAt = now

        val providers = locations.getProviders(true)
        val known = providers.mapNotNull { locations.getLastKnownLocation(it) }.maxByOrNull { it.time }
        val provider = providers.firstOrNull { it != LocationManager.PASSIVE_PROVIDER }
        if (known != null || provider == null || getSharedPreferences(WEATHER_PREFS, MODE_PRIVATE).contains(WEATHER_URL)) {
            fetchWeather(known)
        } else {
            locations.getCurrentLocation(provider, null, mainExecutor) { fetchWeather(it) }
        }
    }

    // Android can hide the location from a background app, so the last rounded address is kept for then.
    private fun fetchWeather(location: Location?) {
        val prefs = getSharedPreferences(WEATHER_PREFS, MODE_PRIVATE)
        location?.let { prefs.edit().putString(WEATHER_URL, weatherUrl(it.latitude, it.longitude)).apply() }
        val url = prefs.getString(WEATHER_URL, null)
        if (url == null) {
            Log.i(TAG, "no location for the weather yet")
            weatherAt = 0
            return
        }
        worker.execute {
            val result = runCatching {
                val connection = URL(url).openConnection().apply {
                    connectTimeout = NET_TIMEOUT_MS
                    readTimeout = NET_TIMEOUT_MS
                }
                parseWeather(connection.getInputStream().use { it.readBytes() }.decodeToString())
            }.onFailure { Log.w(TAG, "weather failed: ${it.javaClass.simpleName}") }.getOrNull()
            main.post {
                if (result == null) {
                    weatherAt = 0
                } else {
                    weather = "${result.first}°C, ${result.second}"
                    watch.send("weather", weatherLine(result.first, result.second))
                }
            }
        }
    }

    private fun follow(list: List<MediaController>) {
        controllers.forEach { it.unregisterCallback(controllerCallback) }
        controllers = list
        controllers.forEach { it.registerCallback(controllerCallback, main) }
        refresh(artMayChange = true)
    }

    private fun refresh(artMayChange: Boolean) {
        val withSong = controllers.filter { it.metadata != null }
        val chosen = withSong.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: withSong.firstOrNull { it.packageName == current?.packageName }
            ?: withSong.firstOrNull()
        val switched = chosen?.packageName != current?.packageName
        current = chosen

        val metadata = chosen?.metadata
        player = chosen?.packageName.orEmpty()
        title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE).orEmpty()
        artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE).orEmpty()
        durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0) ?: 0
        state = when (chosen?.playbackState?.state) {
            PlaybackState.STATE_PLAYING -> "play"
            null, PlaybackState.STATE_NONE, PlaybackState.STATE_STOPPED, PlaybackState.STATE_ERROR -> "stop"
            else -> "pause"
        }

        watch.send("musicinfo", musicInfo(artist, title, durationMs / 1000, player))
        watch.send("musicstate", musicState(state, positionMs() / 1000))
        if (artMayChange || switched) loadCover(metadata)

        val log = "$player: '$title' by '$artist', ${durationMs / 1000}s long, at ${positionMs() / 1000}s, $state"
        if (log != lastLog) Log.i(TAG, log)
        lastLog = log
    }

    /** Where the player is now, allowing for the time since it last reported. */
    fun positionMs(): Long {
        val s = current?.playbackState ?: return 0
        if (s.position < 0) return 0
        if (s.state != PlaybackState.STATE_PLAYING) return s.position
        return s.position + ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong()
    }

    private fun loadCover(metadata: MediaMetadata?) {
        val key = listOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART,
            MediaMetadata.METADATA_KEY_ART,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON,
        ).firstOrNull { metadata?.getBitmap(it) != null }
        val bitmap = key?.let { metadata?.getBitmap(it) }
        val uri = if (bitmap != null) null else listOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
            MediaMetadata.METADATA_KEY_ART_URI,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
        ).firstNotNullOfOrNull { metadata?.getString(it)?.ifEmpty { null } }

        if (uri != null && uri == coverUri) return  // metadata updates repeat it, no need to fetch again
        coverUri = uri
        val request = ++coverRequest
        worker.execute {
            var from = key ?: uri ?: "nowhere"
            val xbm = runCatching {
                val source = bitmap ?: uri?.let { fetchImage(it) }
                source?.let {
                    from += ", ${it.width}x${it.height}"
                    ditherToXbm(scaledPixels(it))
                }
            }.onFailure { Log.w(TAG, "cover failed: $it") }.getOrNull()
            main.post { if (request == coverRequest) setCover(xbm, from) }
        }
    }

    private fun setCover(xbm: ByteArray?, from: String) {
        // Players repeat their metadata several times per track, so only log real changes.
        if (!xbm.contentEquals(cover)) {
            Log.i(TAG, "cover from $from")
            xbm?.let { asciiPreview(it).lines().forEach { row -> Log.i(TAG, row) } }
        }
        cover = xbm
        watch.send("musicart", musicArt(xbm))
    }

    private fun fetchImage(uri: String): Bitmap {
        val parsed = Uri.parse(uri)
        val stream = if (parsed.scheme == "http" || parsed.scheme == "https") {
            URL(uri).openConnection().apply {
                connectTimeout = NET_TIMEOUT_MS
                readTimeout = NET_TIMEOUT_MS
            }.getInputStream()
        } else {
            contentResolver.openInputStream(parsed) ?: error("can't open $uri")
        }
        val bytes = stream.use { it.readBytes() }
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSampleSize(maxOf(1, minOf(info.size.width, info.size.height) / (ART_SIDE * 2)))
        }
    }

    // Halves before the final scale, since a single bilinear step from 500px would skip most of the pixels.
    private fun scaledPixels(src: Bitmap): IntArray {
        val soft = if (src.config == Bitmap.Config.HARDWARE) src.copy(Bitmap.Config.ARGB_8888, false) else src
        val side = minOf(soft.width, soft.height)
        var b = Bitmap.createBitmap(soft, (soft.width - side) / 2, (soft.height - side) / 2, side, side)
        while (b.width >= ART_SIDE * 2) b = Bitmap.createScaledBitmap(b, b.width / 2, b.width / 2, true)
        b = Bitmap.createScaledBitmap(b, ART_SIDE, ART_SIDE, true)
        return IntArray(ART_SIDE * ART_SIDE).also { b.getPixels(it, 0, ART_SIDE, 0, 0, ART_SIDE, ART_SIDE) }
    }

    private fun command(name: String) {
        val c = current ?: return
        val controls = c.transportControls
        when (name) {
            "playpause" -> if (c.playbackState?.state == PlaybackState.STATE_PLAYING) controls.pause() else controls.play()
            "next" -> controls.skipToNext()
            "previous" -> controls.skipToPrevious()
            "volumeup" -> c.adjustVolume(AudioManager.ADJUST_RAISE, 0)
            "volumedown" -> c.adjustVolume(AudioManager.ADJUST_LOWER, 0)
        }
    }
}
