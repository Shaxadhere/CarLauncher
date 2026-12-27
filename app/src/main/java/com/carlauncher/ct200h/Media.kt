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
import android.util.Log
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

private const val QF_TRACK = "com.qf.action.BT.MUSIC.INFO" // one maker's Bluetooth app
private const val AVRCP = "android.bluetooth.avrcp-controller.profile.action.TRACK_EVENT"

/** Whether a package is a Bluetooth music app: "com.android.bluetooth", "com.syu.bt", "com.microntek.btmusic"... */
fun isBluetoothApp(pkg: String) = "bluetooth" in pkg.lowercase() || pkg.lowercase().split('.').any { it == "bt" || it.startsWith("btmusic") || it == "a2dp" }

/** Playing or not, from a signal that drops out for moments. Goes on at once and off only after [holdMs] of silence, unless the driver paused. */
class Steady(private val holdMs: Long = 4000) {
    private var heard = Long.MIN_VALUE / 2
    private var deafUntil = Long.MIN_VALUE / 2
    fun playing(signal: Boolean, now: Long): Boolean {
        if (now < deafUntil) return false
        if (signal) heard = now
        return now - heard < holdMs
    }
    /** The driver pressed pause: believe that straight away, although the sound takes a moment to stop. */
    fun paused(now: Long) { heard = Long.MIN_VALUE / 2; deafUntil = now + 2500 }
    fun pressedPlay() { deafUntil = Long.MIN_VALUE / 2 }
}

class Media(private val context: Context) {
    private val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val component = ComponentName(context, MediaListener::class.java)
    private var controller: MediaController? = null
    private var playback: PlaybackState? = null
    private var watching = false
    private val steady = Steady()
    private var lostAt = 0L          // when the last player disappeared; its track stays up for a while
    private var blankSince = 0L      // when the player started sending empty track names
    private var saidPlaying = false  // the Bluetooth session has reported "playing" at least once, so its state can be believed
    private var ticks = 0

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
            if (i.action == QF_TRACK) { track(i.getStringExtra("songName")?.takeIf { it != "Not Provided" }, i.getStringExtra("songSinger"), "Bluetooth"); return }
            if (controller != null && title.isNotEmpty()) return
            val m = if (i.action == AVRCP) @Suppress("DEPRECATION") i.getParcelableExtra<MediaMetadata>("android.bluetooth.avrcp-controller.profile.extra.METADATA") else null
            if (i.action == AVRCP) source = "Bluetooth"
            if (m != null) { show(m); return }
            (i.getStringExtra("track") ?: i.getStringExtra("title")).let { track(it, i.getStringExtra("artist"), source.ifEmpty { "Music" }) }
            if (i.hasExtra("playing") && !i.getBooleanExtra("playing", true)) steady.paused(now())
        }
        private fun track(name: String?, by: String?, from: String) {
            if (name.isNullOrBlank()) return
            title = name.trim(); artist = by.orEmpty().trim(); art = null; duration = 0; source = from; blankSince = 0; lostAt = now()
        }
    }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(m: MediaMetadata?) = show(m)
        override fun onPlaybackStateChanged(s: PlaybackState?) { showState(s); if (s?.state != PlaybackState.STATE_PLAYING) refresh() }
        override fun onSessionDestroyed() { lose(); refresh() }
    }

    fun start() {
        MediaListener.onConnected = { refresh() }
        ContextCompat.registerReceiver(context, announcements, IntentFilter().apply {
            addAction(AVRCP); addAction(QF_TRACK); addAction("com.android.music.metachanged"); addAction("com.android.music.playstatechanged")
        }, ContextCompat.RECEIVER_EXPORTED)
        refresh(); tick()
    }

    fun stop() {
        MediaListener.onConnected = null
        if (watching) msm.removeOnActiveSessionsChangedListener(sessions)
        watching = false
        context.unregisterReceiver(announcements)
        watch(emptyList())
        lose()
    }

    fun refresh() {
        val allowed = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            ?.split(':')?.any { ComponentName.unflattenFromString(it) == component } == true
        connected = allowed && runCatching {
            if (!watching) { msm.addOnActiveSessionsChangedListener(sessions, component); watching = true }
            pick(msm.getActiveSessions(component))
        }.isSuccess
        if (!connected) { lose(); watching = false }
    }

    private fun pick(list: List<MediaController>?) {
        watch(list.orEmpty())
        val current = list?.firstOrNull { it.sessionToken == controller?.sessionToken }
        val playingNow = list.orEmpty().filter { it.playbackState?.state == PlaybackState.STATE_PLAYING }
        // Staying with the current player matters: Bluetooth apps go blank or stopped for a moment between tracks.
        val best = current?.takeIf { it in playingNow || playingNow.isEmpty() && (it.hasTrack || isBluetoothApp(it.packageName)) }
            ?: playingNow.firstOrNull() ?: list?.firstOrNull { it.hasTrack } ?: list?.firstOrNull { isBluetoothApp(it.packageName) }
        if (best == null) lose() else if (best.sessionToken != controller?.sessionToken) attach(best)
    }

    // Assistants and browsers keep empty sessions open; those are not music.
    private val MediaController.hasTrack get() = !metadata?.description?.title.isNullOrBlank()

    private fun now() = SystemClock.elapsedRealtime()

    /** The player is gone. What it was playing stays on screen until [tick] is sure that the music has stopped. */
    private fun lose() {
        controller?.unregisterCallback(callback) ?: return
        controller = null; playback = null; active = false; lostAt = now()
    }

    private fun attach(c: MediaController) {
        controller?.unregisterCallback(callback)
        val back = title.isNotEmpty() && isBluetoothApp(c.packageName) && source == "Bluetooth" // the same phone again: keep its track until the new one arrives
        controller = c; lostAt = 0; saidPlaying = false
        c.registerCallback(callback)
        active = true
        source = c.packageName.let { p ->
            if (isBluetoothApp(p)) "Bluetooth"
            else runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(p, 0)).toString() } }.getOrDefault(p.substringAfterLast('.'))
        }
        if (!back) clearTrack()
        show(c.metadata); showState(c.playbackState)
    }

    private fun clearTrack() { title = ""; artist = ""; art = null; artUri = null; duration = 0; blankSince = 0 }

    private fun show(m: MediaMetadata?) {
        val name = (m?.description?.title?.toString() ?: m?.getString(MediaMetadata.METADATA_KEY_TITLE)).orEmpty()
        if (name.isBlank() && title.isNotEmpty()) { if (blankSince == 0L) blankSince = now(); return } // tick() clears it if no name follows
        title = name; blankSince = 0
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
        playback = s; if (s?.state == PlaybackState.STATE_PLAYING) saidPlaying = true; tick()
    }

    /** Called every second, and whenever the player reports something. */
    fun update() { if (++ticks % 5 == 0) refresh(); tick() } // some units forget to announce new players

    private fun tick() {
        val s = playback; val t = now(); val c = controller
        val bluetooth = source == "Bluetooth" || c == null && bluetoothAudio()
        val sound = if (Speaker.speaking) playing else audio.isMusicActive // our own voice is not music
        playing = when {
            c != null && !isBluetoothApp(c.packageName) -> s?.state == PlaybackState.STATE_PLAYING
            // Many Bluetooth apps never say that they are playing, or say it on and off. The sound itself settles it.
            c != null -> steady.playing(s?.state == PlaybackState.STATE_PLAYING || !saidPlaying && sound, t)
            else -> steady.playing(sound, t)
        }
        if (blankSince > 0 && t - blankSince > 10_000) clearTrack()
        if (c == null) {
            if (title.isNotEmpty() && t - lostAt > 10_000 && !(bluetooth && (playing || bluetoothAudio()))) clearTrack()
            // No player at all: sound then most likely comes from the head unit's own Bluetooth or radio app.
            if (title.isEmpty()) source = if (bluetoothAudio() || bluetooth && (playing || t - lostAt < 10_000)) "Bluetooth" else ""
        }
        position = when {
            s == null -> 0
            s.state == PlaybackState.STATE_PLAYING -> s.position + ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong()
            else -> s.position
        }.coerceIn(0, if (duration > 0) duration else Long.MAX_VALUE)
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
    fun playPause() {
        val c = controller; val pause = playing
        if (pause) steady.paused(now()) else steady.pressedPlay()
        if (c == null) key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        // A session that never tells its state can't be told apart from a paused one, so let it decide.
        else if (isBluetoothApp(c.packageName) && !saidPlaying) { for (a in 0..1) c.dispatchMediaButtonEvent(KeyEvent(a, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)) }
        else if (pause) c.transportControls.pause() else c.transportControls.play()
        tick()
    }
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

    /**
     * Sets the level itself, as the mute button does. Asking Android to nudge the volume up or down is simpler,
     * but many head units ignore that, so it is only the second choice.
     */
    fun changeVolume(up: Boolean) {
        val stream = AudioManager.STREAM_MUSIC
        fun level() = audio.getStreamVolume(stream)
        val before = level(); val max = audio.getStreamMaxVolume(stream)
        val step = (max / 30).coerceAtLeast(1)
        val want = if (up && before == 0 && beforeMute > 0) beforeMute else (before + if (up) step else -step).coerceIn(0, max)
        if (want == before) return
        volumeWay = "level"
        runCatching { audio.setStreamVolume(stream, want, 0) }.onFailure { Log.w("CTLauncher", "Volume", it) }
        tick()
        val mine = ++volumeAsks
        main.postDelayed({ // some units apply it a moment later
            if (mine == volumeAsks && level() == before) {
                volumeWay = "nudge"
                // With the unit's own volume bar showing, so there is always a way to change it.
                runCatching { audio.adjustStreamVolume(stream, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI) }
                if (level() == before && HeadUnit.MAKERS.any { "microntek" in it && context.has(it) }) {
                    volumeWay = "microntek"
                    runCatching { context.sendBroadcast(Intent("com.microntek.VOLUME_SET").putExtra("type", if (up) "add" else "sub")) }
                }
            }
            tick()
        }, 200)
    }
    private var volumeAsks = 0
    private var volumeWay = "not used yet"

    /** For the head unit report. */
    fun report() = listOf(
        "Players" to (runCatching { msm.getActiveSessions(component).joinToString { "${it.packageName} state ${it.playbackState?.state ?: "none"}${if (it.hasTrack) " with track" else ""}" } }.getOrNull()?.ifEmpty { "none" } ?: "no access"),
        "Sound" to "music ${if (audio.isMusicActive) "active" else "silent"}, Bluetooth audio ${if (bluetoothAudio()) "connected" else "not reported"}",
        "Volume" to "${audio.getStreamVolume(AudioManager.STREAM_MUSIC)} of ${audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}${if (audio.isVolumeFixed) ", fixed" else ""}, changed by: $volumeWay",
    )

    fun toggleMute() {
        runCatching {
            val v = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (v > 0) { beforeMute = v; audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0) }
            else audio.setStreamVolume(AudioManager.STREAM_MUSIC, if (beforeMute > 0) beforeMute else audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) / 4, 0)
        }
        tick()
    }
}
