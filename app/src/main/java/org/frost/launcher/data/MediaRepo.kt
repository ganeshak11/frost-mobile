package org.frost.launcher.data

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android only shares media sessions with notification listeners. Frost also
 * uses it for notification dots.
 */
class MediaListener : NotificationListenerService() {
    override fun onListenerConnected() { instance = this; refresh() }
    override fun onListenerDisconnected() {
        instance = null
        org.frost.launcher.system.Badges.packages = emptySet()
    }
    override fun onNotificationPosted(sbn: android.service.notification.StatusBarNotification?) = refresh()
    override fun onNotificationRemoved(sbn: android.service.notification.StatusBarNotification?) = refresh()

    private fun refresh() {
        val all = runCatching { activeNotifications.orEmpty().toList() }.getOrDefault(emptyList())
            .filter { it.packageName != packageName && it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY == 0 }
        org.frost.launcher.system.Badges.packages = all.filter { it.isClearable && !it.isOngoing }.map { it.packageName }.toSet()
    }

    companion object {
        @android.annotation.SuppressLint("StaticFieldLeak")
        var instance: MediaListener? = null
            private set
    }
}

data class MediaInfo(
    val title: String,
    val artist: String,
    val album: String,
    val art: Bitmap?,
    val source: String,
    val playing: Boolean,
    val position: Long,        // ms, at positionAt
    val positionAt: Long,      // elapsedRealtime
    val speed: Float,
    val duration: Long,        // ms, 0 if unknown
    val canPrev: Boolean,
    val canNext: Boolean,
    val canSeek: Boolean,
    val shuffle: Int,          // PlaybackStateCompat.SHUFFLE_MODE_*, -1 = not supported
    val repeat: Int,           // PlaybackStateCompat.REPEAT_MODE_*, -1 = not supported
) {
    fun positionNow(): Long {
        if (!playing) return position
        val p = position + ((SystemClock.elapsedRealtime() - positionAt) * speed).toLong()
        return if (duration > 0) p.coerceIn(0, duration) else p
    }
}

/**
 * The current media session (Spotify, YouTube, browsers, any player): track,
 * artwork, position and controls. Prefers whichever session is playing.
 */
class MediaRepo(private val context: Context) {
    private val msm = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, MediaListener::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    var info by mutableStateOf<MediaInfo?>(null)
        private set
    var hasAccess by mutableStateOf(true)
        private set

    private var sessions: List<MediaController> = emptyList()
    private var controller: MediaControllerCompat? = null
    private var artJob: Job? = null
    private var artFor: String? = null
    private var art: Bitmap? = null
    private val labels = mutableMapOf<String, String>()

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        sessions = list.orEmpty(); pick()
    }

    private val callback = object : MediaControllerCompat.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackStateCompat?) { pick() }
        override fun onMetadataChanged(metadata: MediaMetadataCompat?) = update()
        override fun onRepeatModeChanged(repeatMode: Int) = update()
        override fun onShuffleModeChanged(shuffleMode: Int) = update()
        override fun onSessionDestroyed() { pick() }
    }

    fun start() {
        try {
            msm.addOnActiveSessionsChangedListener(sessionsChanged, listener, main)
            sessions = msm.getActiveSessions(listener)
            hasAccess = true
            pick()
        } catch (e: SecurityException) {
            hasAccess = false
        }
    }

    fun stop() {
        runCatching { msm.removeOnActiveSessionsChangedListener(sessionsChanged) }
        controller?.unregisterCallback(callback)
        controller = null
    }

    private fun pick() {
        val best = sessions.firstOrNull { it.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING }
            ?: sessions.firstOrNull()
        val token = best?.sessionToken
        if (token == null) {
            controller?.unregisterCallback(callback); controller = null; info = null; return
        }
        if (controller?.sessionToken?.token != token) {
            controller?.unregisterCallback(callback)
            controller = MediaControllerCompat(context, MediaSessionCompat.Token.fromToken(token)).also {
                it.registerCallback(callback, main)
            }
        }
        update()
    }

    private fun update() {
        val c = controller ?: run { info = null; return }
        val m = c.metadata
        val st = c.playbackState
        val title = m?.getString(MediaMetadataCompat.METADATA_KEY_TITLE)
            ?: m?.getString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE) ?: ""
        val actions = st?.actions ?: 0L
        val pkg = c.packageName
        val label = labels.getOrPut(pkg) {
            runCatching {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            }.getOrDefault(pkg)
        }
        loadArt(m)
        info = MediaInfo(
            title = title,
            artist = m?.getString(MediaMetadataCompat.METADATA_KEY_ARTIST)
                ?: m?.getString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE) ?: "",
            album = m?.getString(MediaMetadataCompat.METADATA_KEY_ALBUM) ?: "",
            art = art,
            source = label,
            playing = st?.state == PlaybackStateCompat.STATE_PLAYING || st?.state == PlaybackStateCompat.STATE_BUFFERING,
            position = st?.position ?: 0,
            positionAt = st?.lastPositionUpdateTime?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime(),
            speed = st?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            duration = m?.getLong(MediaMetadataCompat.METADATA_KEY_DURATION)?.coerceAtLeast(0) ?: 0,
            canPrev = actions and PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS != 0L,
            canNext = actions and PlaybackStateCompat.ACTION_SKIP_TO_NEXT != 0L,
            canSeek = actions and PlaybackStateCompat.ACTION_SEEK_TO != 0L,
            shuffle = if (actions and PlaybackStateCompat.ACTION_SET_SHUFFLE_MODE != 0L) c.shuffleMode.coerceAtLeast(0) else -1,
            repeat = if (actions and PlaybackStateCompat.ACTION_SET_REPEAT_MODE != 0L) c.repeatMode.coerceAtLeast(0) else -1,
        )
    }

    /** Artwork: a bitmap in the metadata, or a URI the player points to (loaded off the main thread). */
    private fun loadArt(m: MediaMetadataCompat?) {
        val bmp = m?.getBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART)
            ?: m?.getBitmap(MediaMetadataCompat.METADATA_KEY_ART)
            ?: m?.getBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON)
        val uri = m?.getString(MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI)
            ?: m?.getString(MediaMetadataCompat.METADATA_KEY_ART_URI)
            ?: m?.getString(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON_URI)
        val key = (m?.getString(MediaMetadataCompat.METADATA_KEY_TITLE) ?: "") + "|" + (bmp?.generationId ?: uri)
        if (key == artFor) return
        artFor = key
        artJob?.cancel()
        art = bmp
        if (bmp != null || uri.isNullOrEmpty()) return
        artJob = scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val u = Uri.parse(uri)
                    val stream = if (u.scheme == "http" || u.scheme == "https") java.net.URL(uri).openStream()
                    else context.contentResolver.openInputStream(u)
                    stream?.use { BitmapFactory.decodeStream(it) }
                }.getOrNull()
            }
            if (artFor == key && loaded != null) { art = loaded; update() }
        }
    }

    // ---- controls -----------------------------------------------------------
    private val tc get() = controller?.transportControls
    fun playPause() { if (info?.playing == true) tc?.pause() else tc?.play() }
    fun next() = tc?.skipToNext()
    fun previous() = tc?.skipToPrevious()
    fun seekTo(ms: Long) = tc?.seekTo(ms)
    fun toggleShuffle() {
        val s = info?.shuffle ?: return
        tc?.setShuffleMode(if (s == PlaybackStateCompat.SHUFFLE_MODE_NONE) PlaybackStateCompat.SHUFFLE_MODE_ALL else PlaybackStateCompat.SHUFFLE_MODE_NONE)
    }
    /** None -> all -> one -> none, like Frost's None -> Playlist -> Track. */
    fun cycleRepeat() {
        val r = info?.repeat ?: return
        tc?.setRepeatMode(
            when (r) {
                PlaybackStateCompat.REPEAT_MODE_NONE -> PlaybackStateCompat.REPEAT_MODE_ALL
                PlaybackStateCompat.REPEAT_MODE_ALL, PlaybackStateCompat.REPEAT_MODE_GROUP -> PlaybackStateCompat.REPEAT_MODE_ONE
                else -> PlaybackStateCompat.REPEAT_MODE_NONE
            }
        )
    }
    fun openPlayer() {
        val pkg = controller?.packageName ?: return
        controller?.sessionActivity?.let { runCatching { it.send(); return } }
        context.packageManager.getLaunchIntentForPackage(pkg)?.let {
            it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK); context.startActivity(it)
        }
    }

}
