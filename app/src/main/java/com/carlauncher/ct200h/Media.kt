package com.carlauncher.ct200h

import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.media.session.MediaSession
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import kotlin.concurrent.thread

/** Exists so Android lets us read media sessions; also counts notifications. */
class MediaListener : NotificationListenerService() {
    override fun onListenerConnected() { update(); onConnected?.invoke() }
    override fun onNotificationPosted(n: StatusBarNotification?) = update()
    override fun onNotificationRemoved(n: StatusBarNotification?) = update()
    private fun update() { count = runCatching { activeNotifications.count { it.isClearable } }.getOrDefault(0) }

    companion object {
        var count by mutableIntStateOf(0); private set
        var onConnected: (() -> Unit)? = null
    }
}

private const val AVRCP = "android.bluetooth.avrcp-controller.profile.action.TRACK_EVENT"

class Media(private val context: Context) {
    private val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val component = ComponentName(context, MediaListener::class.java)
    private var controller: MediaController? = null
    private var playback: PlaybackState? = null
    private var watching = false

    var connected by mutableStateOf(false); private set
    var active by mutableStateOf(false); private set
    var title by mutableStateOf(""); private set
    var artist by mutableStateOf(""); private set
    var art by mutableStateOf<ImageBitmap?>(null); private set
    var playing by mutableStateOf(false); private set
    var duration by mutableStateOf(0L); private set
    var position by mutableStateOf(0L); private set
    /** Where the sound comes from, for example "Bluetooth" or "Spotify". */
    var source by mutableStateOf(""); private set
    var volume by mutableIntStateOf(0); private set
    var muted by mutableStateOf(false); private set
    private var beforeMute = 0
    private var artUri: String? = null
    private val main = Handler(Looper.getMainLooper())

    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { pick(it) }
    // Every session is watched: a phone starting to play over Bluetooth must take over from a paused app.
    private val watched = HashMap<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()
    private fun watch(list: List<MediaController>) {
        val tokens = list.map { it.sessionToken }.toSet()
        watched.keys.filter { it !in tokens }.forEach { t -> watched.remove(t)?.let { (c, cb) -> c.unregisterCallback(cb) } }
        for (c in list) if (c.sessionToken !in watched) {
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(s: PlaybackState?) { if (s?.state == PlaybackState.STATE_PLAYING && c.sessionToken != controller?.sessionToken) attach(c) }
                override fun onMetadataChanged(m: MediaMetadata?) { if (controller == null) refresh() }
            }
            c.registerCallback(cb); watched[c.sessionToken] = c to cb
        }
    }

    // Players without a media session, including some Bluetooth music apps, announce tracks this way.
    private val announcements = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (controller != null) return
            val m = if (i.action == AVRCP) @Suppress("DEPRECATION") i.getParcelableExtra<MediaMetadata>("android.bluetooth.avrcp-controller.profile.extra.METADATA") else null
            if (i.action == AVRCP) source = "Bluetooth"
            if (m != null) { show(m); return }
            (i.getStringExtra("track") ?: i.getStringExtra("title"))?.let { title = it; artist = i.getStringExtra("artist").orEmpty(); art = null; duration = 0; if (source.isEmpty()) source = "Music" }
            if (i.hasExtra("playing")) playing = i.getBooleanExtra("playing", false)
        }
    }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(m: MediaMetadata?) = show(m)
        override fun onPlaybackStateChanged(s: PlaybackState?) { showState(s); if (s?.state != PlaybackState.STATE_PLAYING) refresh() }
        override fun onSessionDestroyed() { attach(null); refresh() }
    }

    fun start() {
        MediaListener.onConnected = { refresh() }
        ContextCompat.registerReceiver(context, announcements, IntentFilter().apply {
            addAction(AVRCP); addAction("com.android.music.metachanged"); addAction("com.android.music.playstatechanged")
        }, ContextCompat.RECEIVER_EXPORTED)
        refresh(); tick()
    }

    fun stop() {
        MediaListener.onConnected = null
        if (watching) msm.removeOnActiveSessionsChangedListener(sessions)
        watching = false
        context.unregisterReceiver(announcements)
        watch(emptyList())
        attach(null)
    }

    fun refresh() {
        val allowed = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            ?.split(':')?.any { ComponentName.unflattenFromString(it) == component } == true
        connected = allowed && runCatching {
            if (!watching) { msm.addOnActiveSessionsChangedListener(sessions, component); watching = true }
            pick(msm.getActiveSessions(component))
        }.isSuccess
        if (!connected) { attach(null); watching = false }
    }

    private fun pick(list: List<MediaController>?) {
        watch(list.orEmpty())
        val best = list?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list?.firstOrNull { it.sessionToken == controller?.sessionToken && it.hasTrack }
            ?: list?.firstOrNull { it.hasTrack }
        if (best?.sessionToken != controller?.sessionToken) attach(best)
    }

    // Assistants and browsers keep empty sessions open; those are not music.
    private val MediaController.hasTrack get() = !metadata?.description?.title.isNullOrBlank()

    private fun attach(c: MediaController?) {
        controller?.unregisterCallback(callback)
        controller = c
        c?.registerCallback(callback)
        active = c != null
        source = c?.packageName?.let { p ->
            if ("bluetooth" in p || p.endsWith(".bt")) "Bluetooth"
            else runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(p, 0)).toString() } }.getOrDefault(p.substringAfterLast('.'))
        }.orEmpty()
        show(c?.metadata); showState(c?.playbackState)
    }

    private fun show(m: MediaMetadata?) {
        title = m?.description?.title?.toString() ?: m?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        artist = m?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: m?.description?.subtitle?.toString().orEmpty()
        duration = m?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0) ?: 0
        val b: Bitmap? = m?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m?.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: m?.description?.iconBitmap
        art = b?.asImageBitmap()
        // Bluetooth cover art usually arrives as a link rather than a picture.
        val uri = if (b != null) null else m?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI) ?: m?.getString(MediaMetadata.METADATA_KEY_ART_URI) ?: m?.description?.iconUri?.toString()
        artUri = uri
        if (uri != null && uri.startsWith("content:")) thread {
            val loaded = runCatching { context.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it) } }.getOrNull()
            if (loaded != null) main.post { if (artUri == uri) art = loaded.asImageBitmap() }
        }
    }

    private fun showState(s: PlaybackState?) {
        playback = s; playing = s?.state == PlaybackState.STATE_PLAYING; tick()
    }

    fun tick() {
        val s = playback
        position = when {
            s == null -> 0
            playing -> s.position + ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong()
            else -> s.position
        }.coerceIn(0, if (duration > 0) duration else Long.MAX_VALUE)
        // Sound with no session or track names: most likely the head unit's own Bluetooth or radio app.
        if (controller == null && title.isEmpty()) { val on = audio.isMusicActive && !Speaker.speaking; playing = on; source = if (on && bluetoothAudio()) "Bluetooth" else "" }
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val v = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        volume = Math.round(v * 100f / max)
        muted = v == 0
    }

    private fun bluetoothAudio() = runCatching {
        // 11 is BluetoothProfile.A2DP_SINK: this device is receiving music from a phone.
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.getProfileConnectionState(11) == BluetoothProfile.STATE_CONNECTED
    }.getOrDefault(false)

    fun resume() { if (!playing && !audio.isMusicActive) controller?.transportControls?.play() ?: key(KeyEvent.KEYCODE_MEDIA_PLAY) }

    // Without a session, media keys still reach most players and the head unit's own music app.
    fun playPause() { val c = controller; if (c == null) key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) else if (playing) c.transportControls.pause() else c.transportControls.play() }
    fun next() { controller?.transportControls?.skipToNext() ?: key(KeyEvent.KEYCODE_MEDIA_NEXT) }
    fun previous() { controller?.transportControls?.skipToPrevious() ?: key(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
    fun seek(fraction: Float) { if (duration > 0) { controller?.transportControls?.seekTo((duration * fraction).toLong()) } }
    fun openPlayer(): Boolean {
        val pkg = controller?.packageName ?: return false
        val i = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        return context.open(i)
    }

    private fun key(code: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    fun changeVolume(up: Boolean) {
        runCatching { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0) }
        tick()
    }

    fun toggleMute() {
        runCatching {
            val v = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (v > 0) { beforeMute = v; audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0) }
            else audio.setStreamVolume(AudioManager.STREAM_MUSIC, if (beforeMute > 0) beforeMute else audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) / 4, 0)
        }
        tick()
    }
}
