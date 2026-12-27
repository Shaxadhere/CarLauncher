package com.carlauncher.ct200h

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Buttons the bottom bar can hold besides installed apps. */
enum class DockButton(val title: String, val icon: ImageVector, val slot: Slot? = null) {
    NAV("Navigation", Icons.Rounded.Navigation, Slot.NAV), PHONE("Phone", Icons.Rounded.Call, Slot.PHONE), SETTINGS("Settings", Icons.Rounded.Settings),
    MUSIC("Music", Icons.Rounded.MusicNote, Slot.MUSIC), BLUETOOTH("Bluetooth", Icons.Rounded.Bluetooth),
    RADIO("Radio", Icons.Rounded.Radio, Slot.RADIO), CAMERA("Camera", Icons.Rounded.Videocam, Slot.CAMERA),
}

/** What the driver put in the bar: button names and "app:" plus an app's key. All apps is not in it, so it can't be lost. */
object DockList {
    const val MAX = 9
    val DEFAULT = listOf("NAV", "PHONE", "SETTINGS", "MUSIC", "BLUETOOTH")

    /** Null means never changed; an empty string is a bar the driver emptied. */
    fun parse(saved: String?) = saved?.split('\n')?.filter { it.isNotEmpty() }?.distinct()?.take(MAX) ?: DEFAULT
    fun add(l: List<String>, id: String) = if (id in l || l.size >= MAX) l else l + id
    fun move(l: List<String>, id: String, by: Int): List<String> {
        val i = l.indexOf(id); if (i < 0 || i + by !in l.indices) return l
        return l.toMutableList().apply { removeAt(i); add(i + by, id) }
    }
}

private class DockItem(val id: String, val title: String, val button: DockButton?, val app: AppEntry?)

private fun AppEntry.dockId() = "app:$key"
private fun DockButton.item() = DockItem(name, title, this, null)
private fun AppEntry.item() = DockItem(dockId(), label, null, this)

/** Leaves out apps that are not installed. */
private fun MainActivity.dockItems() = prefs.dock.mapNotNull { id ->
    if (id.startsWith("app:")) apps.byKey(id.removePrefix("app:"))?.item() else DockButton.entries.find { it.name == id }?.item()
}

fun MainActivity.inDock(app: AppEntry) = app.dockId() in prefs.dock
fun MainActivity.toggleDock(app: AppEntry) = prefs.updateDock(if (inDock(app)) prefs.dock - app.dockId() else DockList.add(prefs.dock, app.dockId()))
val MainActivity.dockFull get() = prefs.dock.size >= DockList.MAX

private fun MainActivity.press(i: DockItem) {
    val b = i.button
    when {
        i.app != null -> apps.launch(i.app)
        b == DockButton.SETTINGS -> overlay = Overlay.SETTINGS
        b == DockButton.BLUETOOTH -> open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS), Intent(Settings.ACTION_SETTINGS))
        b?.slot != null -> openSlot(b.slot)
    }
}

@Composable
private fun DockIcon(i: DockItem, size: Int) =
    if (i.app != null) Image(i.app.icon, i.title, Modifier.size((size + 7).dp)) else Icon(i.button!!.icon, i.title, Modifier.size(size.dp), Color(0xFFD8D8D8))

@Composable
fun Dock(a: MainActivity) = Row(Modifier.fillMaxWidth().height(58.dp).background(Color.Black).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
    val items = a.dockItems(); val left = (items.size + 1) / 2 // All apps counts too, and is always last
    @Composable fun button(i: DockItem) = Box(Modifier.size(54.dp).tap(onLong = { val s = i.button?.slot; if (s != null) a.pickSlot(s) else a.overlay = Overlay.DOCK }) { a.press(i) }, Alignment.Center) { DockIcon(i, 27) }
    Row(Modifier.weight(1f), Arrangement.SpaceAround) { for (i in items.take(left)) button(i) }
    IconBtn(Icons.Rounded.Remove, "Volume down", target = 54.dp) { a.media.changeVolume(false) }
    Column(Modifier.width(58.dp), horizontalAlignment = Alignment.CenterHorizontally) { Label("${a.media.volume}", 24, weight = FontWeight.Medium); Label("volume", 10, color = Muted) }
    IconBtn(Icons.Rounded.Add, "Volume up", target = 54.dp) { a.media.changeVolume(true) }
    Row(Modifier.weight(1f), Arrangement.SpaceAround) {
        for (i in items.drop(left)) button(i)
        IconBtn(Icons.Rounded.Apps, "All apps", target = 54.dp, size = 27.dp, tint = Color(0xFFD8D8D8)) { a.overlay = Overlay.APPS }
    }
}

@Composable
fun DockSheet(a: MainActivity) = Sheet(a, "Bottom bar") {
    val p = a.prefs; val items = a.dockItems()
    var chosen by remember { mutableStateOf<String?>(null) }
    val c = items.find { it.id == chosen }
    @Composable fun tile(i: DockItem, modifier: Modifier, onClick: () -> Unit) = Column(modifier.tap(BarShape, onClick = onClick).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(44.dp).background(if (i.app == null) Color(0xFF3A3A3A) else Color.Transparent, CircleShape), Alignment.Center) { DockIcon(i, if (i.app == null) 24 else 37) }
        Spacer(Modifier.height(4.dp)); Label(i.title, 11, Modifier.padding(horizontal = 3.dp), align = TextAlign.Center)
    }
    Row(Modifier.fillMaxWidth().height(86.dp).background(Color.Black, BarShape).padding(6.dp), Arrangement.Center, Alignment.CenterVertically) {
        for (i in items) tile(i, Modifier.weight(1f, false).width(100.dp).then(if (i.id == chosen) Modifier.border(2.dp, Lime, BarShape) else Modifier)) { chosen = if (chosen == i.id) null else i.id }
        if (items.isEmpty()) Label("Nothing here yet", 14, color = Muted)
    }
    Row(Modifier.fillMaxWidth().height(58.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (c == null) {
            Label(if (a.dockFull) "The bar is full. Tap a button above to remove it" else "Tap a button above to move or remove it. Tap one below to add it", 14, Modifier.weight(1f), color = Muted)
            if (p.dock != DockList.DEFAULT) Chip("Reset", false) { p.updateDock(DockList.DEFAULT) }
        } else {
            val ids = items.map { it.id }
            Label(c.title, 16, Modifier.weight(1f), weight = FontWeight.Medium)
            Chip("Move left", false) { p.updateDock(DockList.move(ids, c.id, -1)) }
            Chip("Move right", false) { p.updateDock(DockList.move(ids, c.id, 1)) }
            Chip("Remove", true) { p.updateDock(p.dock - c.id); chosen = null }
        }
    }
    val spare = DockButton.entries.map { it.item() }.plus(a.apps.all.map { it.item() }).filter { it.id !in p.dock }
    LazyVerticalGrid(GridCells.Adaptive(100.dp), Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(spare, key = { it.id }) { i -> tile(i, Modifier.fillMaxWidth()) { p.updateDock(DockList.add(p.dock, i.id)); chosen = null } }
    }
}
