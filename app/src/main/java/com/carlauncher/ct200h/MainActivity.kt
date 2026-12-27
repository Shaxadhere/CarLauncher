package com.carlauncher.ct200h

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

enum class Overlay { NONE, APPS, SETTINGS, SEARCH, PICK_SLOT, BOOKMARK, CAR, FUEL, STATIONS, REPORT, DOCK }

class MainActivity : ComponentActivity() {
    val app get() = application as CarApp
    val prefs get() = app.prefs
    val bookmarks get() = app.bookmarks
    lateinit var apps: Apps
    val drive get() = app.drive
    val link get() = app.link
    val speaker get() = app.speaker
    lateinit var media: Media
    lateinit var links: Links
    lateinit var listener: Listener

    val listening get() = ::listener.isInitialized && listener.busy

    var overlay by mutableStateOf(Overlay.NONE)
    var slotToPick by mutableStateOf(Slot.NAV)
    var now by mutableLongStateOf(System.currentTimeMillis())
    var weather: Weather?
        get() = app.weather
        set(v) { app.weather = v }
    var town by mutableStateOf<String?>(null)
    var night by mutableStateOf(false)
    var route: Route?
        get() = app.routes.current
        set(v) = app.routes.set(v)
    var greeting: String?
        get() = app.greeting
        set(v) { app.greeting = v }
    var searchText = ""                               // what the search panel opens with
    var editing by mutableStateOf<Bookmark?>(null)    // bookmark being created or changed
    var pickingPlace = false                          // search result goes to [editing] instead of a route

    private val askLocation = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { drive.start(); if (drive.hasPermission) DriveService.start(this) }
    private val pickPhoto = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) lifecycleScope.launch { if (!app.profile.set(uri)) Toast.makeText(this@MainActivity, "That picture could not be opened", Toast.LENGTH_SHORT).show() }
    }
    fun choosePhoto() { runCatching { pickPhoto.launch("image/*") }.onFailure { Toast.makeText(this, "This head unit has no gallery or file app", Toast.LENGTH_SHORT).show() } }
    val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) listener.start() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 28) window.attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Android can open one copy as the home screen and one as an app. Two would both greet and both draw maps.
        current?.get()?.takeIf { it !== this }?.finishAndRemoveTask()
        current = WeakReference(this)
        apps = Apps(this, lifecycleScope, prefs); media = Media(this); links = Links(this)
        listener = Listener(this) { text -> lifecycleScope.launch { goToSpoken(text) } }
        drive.onFix = { app.onGpsTime(it.time); app.routes.onLocation(it) }
        apps.start()
        if (!drive.hasPermission) requestLocation()
        setContent {
            BackHandler { listener.cancel(); overlay = Overlay.NONE } // Home screen: back closes a panel, never the launcher.
            Dashboard(this)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { while (true) { now = System.currentTimeMillis(); if (!DriveService.running) app.driveTick(); media.update(); links.tick(); delay(1000) } }
                launch { weatherLoop() }
                launch { while (true) { delay(20_000); if (links.online) completeRoute() } }
                launch {
                    snapshotFlow { app.startedAt }.collect { at ->
                        if (at == 0L) return@collect
                        app.greeted()
                        if (SystemClock.elapsedRealtime() - at > 180_000) return@collect // opened long after starting
                        lifecycleScope.launch { if (prefs.resumeMusic) { delay(5000); media.resume() } }
                    }
                }
            }
        }
    }

    private suspend fun weatherLoop() {
        while (true) {
            val l = drive.location
            val ok = l != null && try {
                val w = Net.weather(l)
                if (prefs.autoNight && w.isDay != weather?.isDay) night = !w.isDay
                weather = w
                Net.town(l)?.let { town = it }
                true
            } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
            delay(if (ok) 15 * 60_000L else if (l == null) 2_000L else 20_000L)
        }
    }

    fun requestLocation() = askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) +
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_CONNECT) else emptyArray())

    fun openSlot(slot: Slot) {
        val app = apps.forSlot(slot)
        if (app != null) apps.launch(app) else pickSlot(slot)
    }

    fun pickSlot(slot: Slot) { slotToPick = slot; overlay = Overlay.PICK_SLOT }

    fun openNotificationAccess() = open(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"), Intent(Settings.ACTION_SETTINGS))

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); overlay = Overlay.NONE }
    override fun onStart() { super.onStart(); app.check(); app.launcherVisible = true; drive.start(); if (drive.hasPermission) DriveService.start(this); media.start(); links.start() }
    override fun onStop() { listener.cancel(); app.launcherVisible = false; if (!DriveService.running) drive.stop(); media.stop(); links.stop(); super.onStop() }
    override fun onDestroy() { apps.stop(); super.onDestroy() }

    companion object { internal var current: WeakReference<MainActivity>? = null }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) WindowInsetsControllerCompat(window, window.decorView).run {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
