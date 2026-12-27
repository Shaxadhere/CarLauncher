package com.carlauncher.ct200h

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** Debug builds only. Extras: say "text" | parked minutes | second true (another player starts). */
class TestHooks : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        i.getStringExtra("home")?.split(',')?.let { (la, lo) -> (c.applicationContext as CarApp).bookmarks.save(Bookmark("HOME", "Home", Mark.HOME, Place("Home", "Test street", la.toDouble(), lo.toDouble()))) }
        i.getIntExtra("accoff", -1).takeIf { it >= 0 }?.let { m -> c.getSharedPreferences("power", 0).edit().putLong("accOff", android.os.SystemClock.elapsedRealtime() - m * 60_000L).commit() }
        i.getStringExtra("osrm")?.let { Net.osrmHost = it }
        i.getStringExtra("say")?.let { t -> MainActivity.current?.get()?.run { lifecycleScope.launch { goToSpoken(t) } } }
        i.getIntExtra("parked", -1).takeIf { it >= 0 }?.let { m -> (c.applicationContext as CarApp).check(m * 60_000L) }
        i.getIntExtra("backdate", -1).takeIf { it >= 0 }?.let { m -> // pretend the unit was last on m minutes ago; reboot straight after
            c.getSharedPreferences("power", 0).edit().putLong("wall", System.currentTimeMillis() - m * 60_000L).commit()
        }
        i.getIntExtra("setpark", -1).takeIf { it >= 0 }?.let { (c.applicationContext as CarApp).prefs.updateParkedMinutes(it) }
        val app = c.applicationContext as CarApp
        i.getStringExtra("obd")?.let { app.prefs.updateObd(it); app.link.start() }
        i.getIntExtra("hour", -1).takeIf { it >= 0 }?.let { h -> // pretend it is this hour in California
            app.testClock = System.currentTimeMillis() / 86_400_000 * 86_400_000 + (h + 8) * 3_600_000L
        }
        i.getIntExtra("limit", -1).takeIf { it >= 0 }?.let { app.prefs.updateSpeedAlert(it) }
        i.getFloatExtra("fuel", -1f).takeIf { it >= 0 }?.let { app.fuel.setLevel(it) }
        if (i.getBooleanExtra("second", false)) second = MediaSession(c.applicationContext, "second").apply {
            setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Phone song").putString(MediaMetadata.METADATA_KEY_ARTIST, "Phone Artist").putLong(MediaMetadata.METADATA_KEY_DURATION, 180_000).build())
            isActive = true
            setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 5000, 1f).build())
        }
    }
    companion object { private var second: MediaSession? = null }
}
