package com.carlauncher.ct200h

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppEntry(val key: String, val label: String, val pkg: String, val icon: ImageBitmap)

/** Shortcuts whose app differs between head units. Guessed by name, and the user can reassign them. */
enum class Slot(val title: String, val words: List<String>) {
    NAV("Navigation", listOf("maps", "waze", "navi", "sygic", "here wego")),
    PHONE("Phone", listOf("bluetooth", "bt phone", "phone", "dialer")),
    MUSIC("Music", listOf("spotify", "yt music", "youtube music", "music", "poweramp")),
    RADIO("Radio", listOf("radio", "fm")),
    CAMERA("Camera", listOf("dvr", "dash cam", "avin", "aux", "camera")),
}

class Apps(private val context: Context, private val scope: CoroutineScope, private val prefs: Prefs) {
    var all by mutableStateOf<List<AppEntry>>(emptyList()); private set

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = reload()
    }

    fun start() {
        context.registerReceiver(receiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })
        reload()
    }

    fun stop() = context.unregisterReceiver(receiver)

    fun reload() {
        scope.launch {
            val list = withContext(Dispatchers.IO) {
                val pm = context.packageManager
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    .filter { it.activityInfo.packageName != context.packageName }
                    .mapNotNull { r ->
                        runCatching {
                            val a = r.activityInfo
                            AppEntry(ComponentName(a.packageName, a.name).flattenToString(), r.loadLabel(pm).toString(),
                                a.packageName, r.loadIcon(pm).toBitmap(112, 112).asImageBitmap())
                        }.getOrNull()
                    }.distinctBy { it.key }.sortedBy { it.label.lowercase() }
            }
            all = list
        }
    }

    fun byKey(key: String?) = key?.let { k -> all.find { it.key == k } }

    fun forSlot(slot: Slot): AppEntry? = byKey(prefs.slots[slot]) ?: slot.words.firstNotNullOfOrNull { w ->
        all.find { it.label.lowercase().split(' ', '-', '.').let { parts -> w in parts } || (' ' in w && w in it.label.lowercase()) }
    }

    /** Pinned apps, or sensible ones until the user picks. */
    fun pinned(): List<AppEntry> =
        if (prefs.pinned.isNotEmpty()) prefs.pinned.mapNotNull(::byKey)
        else (Slot.entries.mapNotNull(::forSlot) + all).distinctBy { it.key }.take(PIN_MAX)

    fun togglePin(app: AppEntry) {
        val cur = pinned().map { it.key }
        when {
            app.key in cur -> prefs.updatePinned(cur - app.key)
            cur.size >= PIN_MAX -> prefs.updatePinned(cur.dropLast(1) + app.key)
            else -> prefs.updatePinned(cur + app.key)
        }
    }

    fun launch(app: AppEntry) = context.open(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(ComponentName.unflattenFromString(app.key)))

    fun uninstall(app: AppEntry) = context.open(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.pkg}")))

    companion object { const val PIN_MAX = 8 }
}

/** Starts the first intent the device can handle. Head unit firmware often lacks standard screens. */
fun Context.open(vararg intents: Intent): Boolean {
    for (i in intents) try {
        startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true
    } catch (_: ActivityNotFoundException) {
    } catch (_: SecurityException) {
    }
    Toast.makeText(this, "This head unit has no app for that", Toast.LENGTH_SHORT).show()
    return false
}
