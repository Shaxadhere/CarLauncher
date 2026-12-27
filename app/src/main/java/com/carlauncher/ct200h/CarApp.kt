package com.carlauncher.ct200h

import android.app.Application
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/**
 * Works out when the car has been started after a stop. Head unit firmwares have no common "ignition on"
 * signal, so this measures instead: time spent asleep, time switched off, or time with the screen off.
 */
class CarApp : Application() {
    lateinit var prefs: Prefs; private set
    lateinit var bookmarks: Bookmarks; private set
    lateinit var routes: RouteStore; private set
    lateinit var drive: Drive; private set
    lateinit var link: CarLink; private set
    lateinit var profile: Profile; private set
    lateinit var fuel: Fuel; private set
    lateinit var unit: HeadUnit; private set
    val speaker by lazy { Speaker(this) { prefs.voiceWay } }
    private val scope = MainScope()
    var greeting by mutableStateOf<String?>(null)
    private val coach = Coach()
    var weather by mutableStateOf<Weather?>(null)
    var launcherVisible = false

    /** Twice a second while driving, whatever app is on screen. */
    fun driveTick() {
        drive.tick(); link.tick()
        val l = drive.location
        val limit = prefs.speedAlert
        val light = l?.let { Coach.lightAt(it.latitude, it.longitude, testClock ?: System.currentTimeMillis()) }
        // An unproven signal may stop the "check your lights" question at night, but never starts advice.
        val lights = if (link.lightsSure || light != Light.DAY) link.lightsOn else null
        val now = CarNow(SystemClock.elapsedRealtime(), drive.speed > 2f, limit > 0 && drive.hasFix && Math.round(drive.speed * if (prefs.mph) MPS_TO_MPH else MPS_TO_KMH) > limit,
            light, lights, link.turn, weather?.poorVisibility == true)
        val mic = MainActivity.current?.get()?.listening == true // never talk over the driver
        val quiet = !Speaker.speaking && !mic // anything but indicators waits until the last message has finished
        coach.next(now, prefs.mood, prefs.saySpeed && quiet, prefs.sayLights && quiet, prefs.sayTurns && !mic)?.let {
            Log.i("CTLauncher", "Coach: ${it.text}")
            speaker.say(it.text)
        }
        if (prefs.sayFuel && drive.speed > 2f && !Speaker.speaking && !mic) fuel.warning()?.let { Log.i("CTLauncher", "Fuel: $it"); speaker.say(it) }
    }
    internal var testClock: Long? = null

    private val sp by lazy { getSharedPreferences("power", MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())
    private var screenOffAt = 0L

    /** elapsedRealtime of a start that the launcher has not handled yet, 0 if none. */
    var startedAt by mutableLongStateOf(0L); private set
    /** Clock was behind the last saved time after a boot, so parking time is unknown until GPS gives the real time. */
    private var clockUnsure = false

    private val beat = object : Runnable {
        override fun run() { check(); handler.postDelayed(this, 60_000) } // stops by itself while the unit sleeps
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_OFF) { check(leaving = true); screenOffAt = SystemClock.elapsedRealtime() }
            else {
                val off = if (screenOffAt > 0) SystemClock.elapsedRealtime() - screenOffAt else 0
                screenOffAt = 0
                check(off)
            }
        }
    }

    /** The unit's own word that the ignition went on or off. Some units never sleep or turn the screen off, so nothing else would tell. */
    private val ignition = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val off = i.action in Ignition.OFF || i.action == "com.microntek.bootcheck" && i.getStringExtra("class") == "poweroff"
            if (!off && i.action !in Ignition.ON) return
            Log.i("CTLauncher", "Ignition ${if (off) "off" else "on"}: ${i.action}")
            lastIgnition = i.action!!
            if (off) { check(leaving = true); sp.edit().putLong("accOff", SystemClock.elapsedRealtime()).apply() }
            else check(ignitionOffMs())
        }
    }
    var lastIgnition = "never received"; private set
    /** How long the ignition has been off, 0 when unknown. */
    private fun ignitionOffMs(): Long {
        val at = sp.getLong("accOff", 0); sp.edit().remove("accOff").apply()
        return if (at > 0) (SystemClock.elapsedRealtime() - at).coerceAtLeast(0) else 0
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this); bookmarks = Bookmarks(this); routes = RouteStore(this)
        drive = Drive(this); unit = HeadUnit(this); link = CarLink(this, prefs, unit); profile = Profile(this); fuel = Fuel(this, prefs)
        drive.onMoved = fuel::drove
        registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON) })
        ContextCompat.registerReceiver(this, ignition, IntentFilter().apply { (Ignition.ON + Ignition.OFF + "com.microntek.bootcheck").forEach(::addAction) }, ContextCompat.RECEIVER_EXPORTED)
        unit.start()
        speaker // connects the speech engine now, so it is ready for the welcome
        beat.run()
    }

    /** Compares the clocks with the last time the unit was known to be running, then saves them again. */
    fun check(offMs: Long = 0, leaving: Boolean = false) {
        // Units wake up now and then while parked. Counting that as a start would greet an empty car and reset the clock.
        if (!leaving && !getSystemService(PowerManager::class.java).isInteractive) return
        val wall = System.currentTimeMillis(); val elapsed = SystemClock.elapsedRealtime(); val up = SystemClock.uptimeMillis()
        val savedWall = sp.getLong("wall", 0)
        if (savedWall > 0) {
            val boot = Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)
            val rebooted = boot != sp.getInt("boot", -1) || elapsed < sp.getLong("elapsed", 0)
            val parked = if (rebooted) {
                clockUnsure = wall < savedWall
                wall - savedWall
            } else maxOf((elapsed - sp.getLong("elapsed", 0)) - (up - sp.getLong("up", 0)), offMs)
            if (rebooted && clockUnsure) return // keep the old time to compare with once the clock is right
            clockUnsure = false
            if (parked >= prefs.parkedMinutes * 60_000L) {
                Log.i("CTLauncher", "Started after ${parked / 60_000} min parked")
                onCarStart(elapsed)
            }
        }
        save(wall, elapsed, up)
    }

    /** GPS time settles the question for units that lose their clock when switched off. */
    fun onGpsTime(time: Long) {
        if (!clockUnsure) return
        clockUnsure = false
        val parked = time - sp.getLong("wall", 0)
        if (parked >= prefs.parkedMinutes * 60_000L) onCarStart(SystemClock.elapsedRealtime())
        save(time, SystemClock.elapsedRealtime(), SystemClock.uptimeMillis())
    }

    private fun save(wall: Long, elapsed: Long, up: Long) = sp.edit().putLong("wall", wall).putLong("elapsed", elapsed).putLong("up", up)
        .putInt("boot", Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)).apply()

    private var lastStart = 0L
    private fun onCarStart(at: Long) {
        if (lastStart > 0 && at - lastStart < 120_000) return // waking up and the screen turning on both report the same start
        lastStart = at; startedAt = at
        if (prefs.autoOpen) openLauncher()
        if (prefs.welcome) scope.launch { greet(settleMs = 7000) }
    }

    fun greeted() { startedAt = 0 }

    fun openLauncher() {
        runCatching { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Log.w("CTLauncher", "Could not open on start", it) }
    }

    val isHome: Boolean get() = if (Build.VERSION.SDK_INT >= 29) getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true
        else packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName == packageName

    /** Android 10+ only lets the home app, or one allowed over other apps, open itself. */
    val canAutoOpen: Boolean get() = Build.VERSION.SDK_INT < 29 || isHome || Settings.canDrawOverlays(this)
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val app = c.applicationContext as CarApp
        app.check()
        if (app.prefs.autoOpen) app.openLauncher()
    }
}
