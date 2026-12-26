package com.carlauncher.ct200h

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState

/** Debug builds only: a silent media session for testing the music card on an emulator. */
class DemoPlayer : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (session != null) return
        val s = MediaSession(c.applicationContext, "demo"); session = s
        var track = 1
        fun state(playing: Boolean, pos: Long) = s.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO)
            .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, pos, if (playing) 1f else 0f).build())
        fun meta() {
            val b = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
            Canvas(b).drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 200f, 200f, 0xFFFFB347.toInt(), 0xFFE0457B.toInt(), Shader.TileMode.CLAMP) })
            s.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Demo track $track").putString(MediaMetadata.METADATA_KEY_ARTIST, "Demo Artist")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 214_000).putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, b).build())
        }
        s.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = state(true, s.controller.playbackState?.position ?: 0)
            override fun onPause() = state(false, s.controller.playbackState?.position ?: 0)
            override fun onSkipToNext() { track++; meta(); state(true, 0) }
            override fun onSkipToPrevious() { track--; meta(); state(true, 0) }
            override fun onSeekTo(pos: Long) = state(true, pos)
        })
        meta(); state(true, 95_000); s.isActive = true
    }
    companion object { private var session: MediaSession? = null }
}
