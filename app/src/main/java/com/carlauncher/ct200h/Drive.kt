package com.carlauncher.ct200h

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** GPS speed, heading and trip computer. */
class Drive(private val context: Context) : LocationListener {
    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val sp = context.getSharedPreferences("trip", Context.MODE_PRIVATE)
    private var last: Location? = null
    private var lastFixAt = 0L
    private var savedAt = 0L
    private var running = false

    var onMoved: ((Float) -> Unit)? = null
    var onFix: ((Location) -> Unit)? = null
    // The car has not moved while parked, so the last position is right until GPS locks again.
    var location by mutableStateOf(sp.getString("lat", null)?.let { lat -> Location("saved").apply { latitude = lat.toDouble(); longitude = sp.getString("lon", "0")!!.toDouble() } }); private set
    var hasFix by mutableStateOf(false); private set
    var speed by mutableFloatStateOf(0f); private set      // m/s
    var heading by mutableFloatStateOf(0f); private set    // degrees, held while stopped
    var tripMeters by mutableFloatStateOf(sp.getFloat("m", 0f)); private set
    var tripMillis by mutableLongStateOf(sp.getLong("t", 0)); private set // time spent moving
    var tripMax by mutableFloatStateOf(sp.getFloat("max", 0f)); private set

    val hasPermission get() = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start() {
        if (!hasPermission || running) return
        running = true
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) runCatching {
            if (p in lm.allProviders) {
                if (location == null || location?.provider == "saved") lm.getLastKnownLocation(p)?.let { location = it }
                lm.requestLocationUpdates(p, if (p == LocationManager.GPS_PROVIDER) 500L else 10_000L, 0f, this, Looper.getMainLooper())
            }
        }
    }

    fun stop() { running = false; lm.removeUpdates(this); save() }

    /** Called every second: GPS that goes quiet must not leave an old speed on screen. */
    fun tick() {
        if (hasFix && SystemClock.elapsedRealtime() - lastFixAt > 5000) { hasFix = false; speed = 0f; last = null }
    }

    override fun onLocationChanged(l: Location) {
        // Coarse network positions are only useful for placing the map before GPS locks.
        if (l.provider != LocationManager.GPS_PROVIDER) { if (!hasFix) location = l; return }
        val now = SystemClock.elapsedRealtime()
        val prev = last
        val moved = prev?.distanceTo(l) ?: 0f
        val dt = if (prev != null) (l.elapsedRealtimeNanos - prev.elapsedRealtimeNanos) / 1e9f else 0f
        val v = when {
            l.hasSpeed() -> l.speed
            dt > 0.2f -> moved / dt
            else -> 0f
        }.let { if (it < 0.8f) 0f else it } // GPS jitter while parked
        if (v > 0f && l.accuracy < 40f && dt in 0.05f..5f) {
            val m = moved.coerceAtMost(v * dt * 2 + 5f)
            tripMeters += m; onMoved?.invoke(m)
            tripMillis += (dt * 1000).toLong()
            if (v > tripMax) tripMax = v
        }
        speed = v
        if (v > 1.5f) {
            // Cheap receivers report a bearing of exactly 0 when they mean "unknown".
            if (l.hasBearing() && l.bearing != 0f) heading = l.bearing
            else if (prev != null && moved > 3f) heading = (prev.bearingTo(l) + 360f) % 360f
        }
        last = l; lastFixAt = now; hasFix = true; location = l
        onFix?.invoke(l)
        if (now - savedAt > 15_000) { savedAt = now; save() }
    }

    fun resetTrip() { tripMeters = 0f; tripMillis = 0; tripMax = 0f; save() }

    private fun save() = sp.edit().putFloat("m", tripMeters).putLong("t", tripMillis).putFloat("max", tripMax).apply {
        location?.let { putString("lat", it.latitude.toString()); putString("lon", it.longitude.toString()) }
    }.apply()

    // Must exist: Android 10 and older call these directly.
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
}
