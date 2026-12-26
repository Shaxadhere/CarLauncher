package com.carlauncher.ct200h

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** Keeps the trip computer and spoken reminders going while another app, such as Google Maps, is on screen. */
class DriveService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val app get() = application as CarApp
    private var stillSince = 0L

    private val tick = object : Runnable {
        override fun run() {
            app.driveTick()
            // Parked with the launcher closed: stop using GPS.
            if (app.launcherVisible || app.drive.speed > 0) stillSince = SystemClock.elapsedRealtime()
            if (SystemClock.elapsedRealtime() - stillSince > 15 * 60_000) stopSelf() else handler.postDelayed(this, 500)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        @Suppress("DEPRECATION")
        val b = if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel("drive", "Driving", NotificationManager.IMPORTANCE_LOW)); Notification.Builder(this, "drive")
        } else Notification.Builder(this)
        startForeground(1, b.setSmallIcon(android.R.drawable.ic_menu_compass).setContentTitle("Trip computer and reminders are on").setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build())
        stillSince = SystemClock.elapsedRealtime()
        running = true
        app.drive.start(); app.link.start(); handler.post(tick)
    }

    override fun onDestroy() { handler.removeCallbacks(tick); running = false; app.link.stop(); if (!app.launcherVisible) app.drive.stop(); super.onDestroy() }
    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int) = START_NOT_STICKY

    companion object {
        var running = false; private set
        fun start(c: Context) { if (!running) runCatching { androidx.core.content.ContextCompat.startForegroundService(c, Intent(c, DriveService::class.java)) } }
    }
}
