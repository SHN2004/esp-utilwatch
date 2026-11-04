package com.utilwatch

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.util.Log
import java.net.URL
import java.nio.ByteBuffer
import java.util.concurrent.Executors

const val TAG = "UtilWatch"
private const val NET_TIMEOUT_MS = 5000

/**
 * Follows whichever player is active and passes it on to the watch. Android only hands out
 * media sessions to a notification listener, so that's what this is, though it ignores notifications.
 * Everything except cover loading runs on the main thread.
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

    private val main = Handler(Looper.getMainLooper())
    private val artWorker = Executors.newSingleThreadExecutor()
    private var controllers = emptyList<MediaController>()
    private var current: MediaController? = null
    private var coverUri: String? = null
    private var coverRequest = 0
    private var lastLog = ""

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = refresh(artMayChange = true)
        override fun onPlaybackStateChanged(state: PlaybackState?) = refresh(artMayChange = false)
    }

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { follow(it.orEmpty()) }

    override fun onCreate() {
        super.onCreate()
        watch = Watch(this, ::command)
    }

    override fun onListenerConnected() {
        instance = this
        val sessions = getSystemService(MediaSessionManager::class.java)
        val me = ComponentName(this, MediaListener::class.java)
        sessions.addOnActiveSessionsChangedListener(sessionsChanged, me, main)
        follow(sessions.getActiveSessions(me))
        watch.start()
    }

    override fun onListenerDisconnected() {
        instance = null
        getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(sessionsChanged)
        follow(emptyList())
        watch.stop()
    }

    override fun onDestroy() {
        artWorker.shutdown()
        super.onDestroy()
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
        artWorker.execute {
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
