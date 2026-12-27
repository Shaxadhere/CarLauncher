package com.carlauncher.ct200h

import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun Overlays(a: MainActivity) {
    OpenSheet(a)
    AnimatedVisibility(a.overlay == Overlay.APPS, enter = slideInVertically(tween(320)) { it }, exit = slideOutVertically(tween(240)) { it }) { AppDrawer(a) }
}

@Composable
private fun OpenSheet(a: MainActivity) = when (a.overlay) {
    Overlay.NONE, Overlay.APPS -> Unit
    Overlay.PICK_SLOT -> Sheet(a, "Choose the ${a.slotToPick.title.lowercase()} app") {
        AppGrid(a) { AppTile(it, 60, Modifier.fillMaxWidth()) { a.prefs.setSlot(a.slotToPick, it.key); a.overlay = Overlay.NONE } }
    }
    Overlay.SETTINGS -> SettingsSheet(a)
    Overlay.SEARCH -> SearchSheet(a)
    Overlay.BOOKMARK -> BookmarkSheet(a)
    Overlay.CAR -> CarSheet(a)
    Overlay.REPORT -> ReportSheet(a)
    Overlay.FUEL -> FuelSheet(a)
    Overlay.STATIONS -> StationSheet(a)
    Overlay.DOCK -> DockSheet(a)
}

@Composable
fun Sheet(a: MainActivity, title: String, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().background(Color(0xFF191919)).clickable(remember { MutableInteractionSource() }, null) {}.padding(24.dp, 10.dp)) {
        Row(Modifier.fillMaxWidth().height(54.dp), verticalAlignment = Alignment.CenterVertically) {
            Label(title, 22, Modifier.weight(1f), weight = FontWeight.Medium)
            IconBtn(Icons.Rounded.Close, "Close", target = 54.dp, size = 30.dp) { a.overlay = Overlay.NONE }
        }
        content()
    }

@Composable
private fun AppGrid(a: MainActivity, tile: @Composable (AppEntry) -> Unit) =
    LazyVerticalGrid(GridCells.Adaptive(112.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        items(a.apps.all, key = { it.key }) { tile(it) }
    }

@Composable
private fun AppDrawer(a: MainActivity) {
    var chosen by remember { mutableStateOf<AppEntry?>(null) }
    Sheet(a, "All apps") {
        val c = chosen
        if (c == null) Label("Hold an app to add it to the bottom bar or uninstall it", 13, color = Muted)
        else Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Label(c.label, 16, weight = FontWeight.Medium)
            if (a.inDock(c) || !a.dockFull) Chip(if (a.inDock(c)) "Remove from bottom bar" else "Add to bottom bar", true) { a.toggleDock(c); chosen = null }
            else Chip("Bottom bar is full", false) { a.overlay = Overlay.DOCK }
            Chip("Uninstall", false) { a.apps.uninstall(c); chosen = null }
            Chip("Cancel", false) { chosen = null }
        }
        AppGrid(a) { app -> AppTile(app, 60, Modifier.fillMaxWidth(), onLong = { chosen = app }) { a.overlay = Overlay.NONE; a.apps.launch(app) } }
    }
}

@Composable
fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.height(42.dp).background(if (on) Lime else Color(0xFF444444), CircleShape).tap(onClick = onClick).padding(horizontal = 18.dp), Alignment.Center) {
        Label(text, 14, color = if (on) Ink else White, weight = FontWeight.Medium)
    }

@Composable
fun Field(value: String, hint: String, modifier: Modifier = Modifier, focus: FocusRequester? = null, keyboard: KeyboardType = KeyboardType.Text, next: Boolean = false, onDone: () -> Unit = {}, onChange: (String) -> Unit) =
    Box(modifier.height(48.dp).background(Color(0xFF3A3A3A), CircleShape).padding(horizontal = 20.dp), Alignment.CenterStart) {
        if (value.isEmpty()) Label(hint, 16, color = Muted)
        BasicTextField(value, onChange, Modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier), singleLine = true,
            textStyle = TextStyle(White, 16.sp, fontFamily = Outfit), cursorBrush = SolidColor(Lime),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = if (focus != null) ImeAction.Search else if (next) ImeAction.Next else ImeAction.Done),
            keyboardActions = KeyboardActions(onSearch = { onDone() }, onDone = { onDone(); defaultKeyboardAction(ImeAction.Done) }))
    }

@Composable
private fun SettingsSheet(a: MainActivity) = Sheet(a, "Settings") {
    val p = a.prefs
    Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.spacedBy(40.dp)) {
        Column(Modifier.weight(1f)) {
            var name by remember { mutableStateOf(p.name) }
            Setting("Your name") { Field(name, "Name", Modifier.width(200.dp)) { name = it.take(14); p.updateName(name) } }
            Setting("Your photo") {
                Avatar(a, 48); Spacer(Modifier.width(10.dp)); Chip("Choose", true) { a.choosePhoto() }
                if (a.app.profile.photo != null) { Spacer(Modifier.width(6.dp)); Chip("Remove", false) { a.app.profile.clear() } }
            }
            Setting("Speed and distance") { Choice("mph", "km/h", p.mph) { p.updateMph(it) } }
            Setting("Temperature") { Choice("°F", "°C", p.fahrenheit) { p.updateFahrenheit(it) } }
            Setting("Clock") { Choice("24 h", "12 h", p.clock24) { p.updateClock24(it) } }
            Setting("Dim screen after sunset") { Choice("On", "Off", p.autoNight) { p.updateAutoNight(it); a.weather?.let { w -> if (it) a.night = !w.isDay } } }
            Setting("Open when the car starts") { Choice("On", "Off", p.autoOpen) { p.updateAutoOpen(it); if (it && !a.app.canAutoOpen) a.allowAutoOpen() } }
            Setting("Welcome message") { Choice("On", "Off", p.welcome) { p.updateWelcome(it) } }
            Setting("Say it out loud") { Choice("On", "Off", p.speak) { p.updateSpeak(it) } }
            Label("Voice sound", 16); Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (w in VoiceWay.entries) Chip(w.label, p.voiceWay == w) { p.updateVoiceWay(w); a.speaker.say("This is ${a.prefs.name}'s car. If you can hear me, keep this setting.") } }
            Label("Tap each one and keep the one you can hear", 12, color = Muted)
            Setting("Welcome after parking for") {
                IconBtn(Icons.Rounded.Remove, "Less") { p.updateParkedMinutes(p.parkedMinutes - 5) }
                Label("${p.parkedMinutes} min", 18, Modifier.width(68.dp), align = androidx.compose.ui.text.style.TextAlign.Center)
                IconBtn(Icons.Rounded.Add, "More") { p.updateParkedMinutes(p.parkedMinutes + 5) }
            }
            Setting("Resume music when the car starts") { Choice("On", "Off", p.resumeMusic) { p.updateResumeMusic(it) } }
            Setting("Start guidance after voice search") { Choice("On", "Off", p.voiceStarts) { p.updateVoiceStarts(it) } }
            Setting("Speeding comments") { Choice("On", "Off", p.saySpeed) { p.updateSaySpeed(it) } }
            Setting("Mood") { Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (m in Mood.entries) Chip(m.label, p.mood == m) { p.updateMood(m) } } }
            Setting("Light reminders") { Choice("On", "Off", p.sayLights) { p.updateSayLights(it) } }
            Setting("Say \"Moving left\" and \"right\"") { Choice("On", "Off", p.sayTurns) { p.updateSayTurns(it) } }
            Setting("Low fuel reminders") { Choice("On", "Off", p.sayFuel) { p.updateSayFuel(it) } }
            Setting("Fuel tank size") {
                IconBtn(Icons.Rounded.Remove, "Smaller") { p.updateTank(p.tank - 1) }
                Label(litres(p.tank.toDouble()), 18, Modifier.width(84.dp), align = androidx.compose.ui.text.style.TextAlign.Center)
                IconBtn(Icons.Rounded.Add, "Larger") { p.updateTank(p.tank + 1) }
            }
            Label("Fuel average in", 16); Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (x in FuelUnit.entries) Chip(x.label, p.fuelUnit == x) { p.updateFuelUnit(x) } }
            Setting("Speed alert") {
                val step = if (p.mph) 5 else 10
                IconBtn(Icons.Rounded.Remove, "Lower") { p.updateSpeedAlert(p.speedAlert - step) }
                Label(if (p.speedAlert == 0) "Off" else "${p.speedAlert}", 18, Modifier.width(44.dp), align = androidx.compose.ui.text.style.TextAlign.Center)
                IconBtn(Icons.Rounded.Add, "Raise") { p.updateSpeedAlert(p.speedAlert + step) }
            }
        }
        Column(Modifier.weight(1f)) {
            LinkRow("Bottom bar", "Add or remove buttons") { a.overlay = Overlay.DOCK }
            LinkRow("Make this the home screen", if (a.app.isHome) "On" else "Off") { a.requestHome() }
            if (p.autoOpen && !a.app.canAutoOpen) LinkRow("Allow opening when the car starts", "Needed") { a.allowAutoOpen() }
            LinkRow("Try the welcome message") { a.overlay = Overlay.NONE; a.lifecycleScope.launch { a.app.greet(6000) } }
            LinkRow("Speech", a.speaker.status) { a.open(Intent("com.android.settings.TTS_SETTINGS"), Intent(Settings.ACTION_SETTINGS)) }
            LinkRow("Car lights and indicators", if (p.obd != null) a.link.status else if (p.lightSignal != null) "Lights only" else if (a.link.automatic) "Lights found" else "Set up") { a.overlay = Overlay.CAR }
            LinkRow("Music is coming from", a.media.source.ifEmpty { "Nothing playing" }) { if (!a.media.openPlayer()) a.openSlot(Slot.MUSIC) }
            LinkRow("Music and notification access", if (a.media.connected) "On" else "Off") { a.openNotificationAccess() }
            LinkRow("Location access", if (a.drive.hasPermission) "On" else "Off") { a.requestLocation() }
            LinkRow("Wi-Fi") { a.open(Intent(Settings.ACTION_WIFI_SETTINGS), Intent(Settings.ACTION_SETTINGS)) }
            LinkRow("Android settings") { a.open(Intent(Settings.ACTION_SETTINGS)) }
            LinkRow("Head unit report") { a.overlay = Overlay.REPORT }
            for (s in Slot.entries) LinkRow("${s.title} app", a.apps.forSlot(s)?.label ?: "Not set") { a.pickSlot(s) }
        }
    }
}

private fun MainActivity.allowAutoOpen() = open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")), Intent(Settings.ACTION_SETTINGS))

private fun MainActivity.requestHome() {
    if (Build.VERSION.SDK_INT >= 29) {
        val rm = getSystemService(RoleManager::class.java)
        if (rm?.isRoleAvailable(RoleManager.ROLE_HOME) == true && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
            @Suppress("DEPRECATION")
            if (runCatching { startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 1) }.isSuccess) return
        }
    }
    open(Intent(Settings.ACTION_HOME_SETTINGS), Intent(Settings.ACTION_SETTINGS))
}

@Composable
private fun Setting(label: String, control: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) { Label(label, 16, Modifier.weight(1f)); control() }

@Composable
private fun Choice(yes: String, no: String, value: Boolean, set: (Boolean) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Chip(yes, value) { set(true) }; Chip(no, !value) { set(false) } }

@Composable
private fun LinkRow(label: String, value: String = "", onClick: () -> Unit) = Row(Modifier.fillMaxWidth().height(50.dp).tap(BarShape, onClick = onClick).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Label(label, 16, Modifier.weight(1f)); Label(value, 14, color = Muted); Icon(Icons.Rounded.ChevronRight, null, tint = Muted)
}

@Composable
private fun SearchSheet(a: MainActivity) = Sheet(a, if (a.pickingPlace) "Find the address" else "Where to?") {
    var q by remember { mutableStateOf(a.searchText) }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { if (a.searchText.isEmpty()) focus.requestFocus() }
    LaunchedEffect(q) {
        if (q.trim().length < 3) { results = emptyList(); status = ""; return@LaunchedEffect }
        delay(500) // wait for a pause in typing
        status = "Searching"
        try { results = Net.search(q.trim(), a.drive.location); status = if (results.isEmpty()) "No places found" else "" }
        catch (e: CancellationException) { throw e } catch (_: Exception) { status = "Search needs an internet connection" }
    }
    fun go(place: Place) {
        if (a.pickingPlace) { a.editing = a.editing?.copy(place = place); a.overlay = Overlay.BOOKMARK }
        else scope.launch { status = "Finding a route"; status = a.routeTo(place).orEmpty() }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(q, "Place or address", Modifier.weight(1f), focus) { q = it }
        if (!a.pickingPlace) IconBtn(Icons.Rounded.Mic, "Say a destination", Modifier.background(Color(0xFF3A3A3A), CircleShape), target = 48.dp, tint = Lime) { a.overlay = Overlay.NONE; a.startListening() }
    }
    // Fixed height, so results never move under a finger.
    Box(Modifier.height(32.dp).padding(start = 12.dp), Alignment.CenterStart) { Label(status, 14, color = Muted) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 300.dp)) { // room to scroll above the keyboard
        if (q.isBlank() && !a.pickingPlace) items(a.bookmarks.all) { b ->
            PlaceRow(b.mark.icon, b.name, b.place?.let { p -> listOf(p.name, p.detail).filter { it.isNotEmpty() }.distinct().joinToString(", ") } ?: "Tap to set the address", Icons.Rounded.Edit, "Edit ${b.name}", { a.edit(b) }) { b.place?.let(::go) ?: a.edit(b) }
        }
        items(results) { place ->
            PlaceRow(Icons.Outlined.Place, place.name, place.detail, if (a.pickingPlace) null else Icons.Rounded.BookmarkAdd, "Save ${place.name}", { a.edit(a.bookmarks.blank(place).copy(name = place.name.take(20))) }) { go(place) }
        }
    }
}

@Composable
fun PlaceRow(icon: ImageVector, title: String, detail: String, action: ImageVector?, actionName: String, onAction: () -> Unit, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().height(54.dp).tap(BarShape, onClick = onClick).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(24.dp), Lime); Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) { Label(title, 16); Label(detail, 12, color = Muted) }
        if (action != null) IconBtn(action, actionName, target = 50.dp, tint = Muted, onClick = onAction)
    }

@Composable
private fun BookmarkSheet(a: MainActivity) {
    val b = a.editing ?: return
    val existing = a.bookmarks.all.any { it.id == b.id }
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    Sheet(a, if (existing) "Edit ${a.bookmarks.all.first { it.id == b.id }.name}" else "New saved place") {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Field(b.name, "Name, such as Mum's house", Modifier.weight(1f)) { a.editing = b.copy(name = it.take(20)) }
            if (existing) Chip("Delete", false) { a.bookmarks.delete(b); a.overlay = Overlay.NONE }
            Chip("Save", true) {
                if (b.place == null) status = "Set the address first"
                else { a.bookmarks.save(b.copy(name = b.name.trim().ifEmpty { b.mark.label })); a.overlay = Overlay.NONE }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Icon(Icons.Outlined.Place, null, Modifier.size(24.dp), if (b.place == null) Muted else Lime)
            Column(Modifier.weight(1f)) {
                Label(b.place?.name ?: "No address yet", 16); val d = status.ifEmpty { b.place?.detail.orEmpty() }
                if (d.isNotEmpty()) Label(d, 12, color = if (status.isEmpty()) Muted else Lime)
            }
            Chip("Search address", false) { a.openSearch(forBookmark = true) }
            Chip("Use where I am now", false) {
                val l = a.drive.location
                if (l == null) status = "Waiting for GPS" else scope.launch {
                    val near = try { Net.placeAt(l) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                    a.editing = a.editing?.copy(place = Place(near?.name ?: "Saved position", near?.detail ?: "%.5f, %.5f".format(l.latitude, l.longitude), l.latitude, l.longitude)); status = ""
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            for (m in Mark.entries) Column(Modifier.width(78.dp).background(if (m == b.mark) Lime else Color(0xFF333333), BarShape).tap(BarShape) {
                a.editing = b.copy(mark = m, name = if (b.name.isBlank() || Mark.entries.any { it.label == b.name }) (if (m == Mark.OTHER) "" else m.label) else b.name)
            }.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val c = if (m == b.mark) Ink else White
                Icon(m.icon, null, Modifier.size(24.dp), c); Spacer(Modifier.height(4.dp)); Label(m.label, 12, color = c)
            }
        }
    }
}

@Composable
fun ListeningPanel(a: MainActivity) {
    val l = a.listener
    if (!l.active) return
    LaunchedEffect(l.problem) { if (l.problem.isNotEmpty()) { delay(4000); l.cancel() } }
    Box(Modifier.fillMaxSize().background(Color(0xCC000000)).clickable(remember { MutableInteractionSource() }, null) { l.cancel() }, Alignment.Center) {
        Column(Modifier.width(460.dp).background(Color(0xFF242424), CardShape).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(84.dp).background(Lime, CircleShape).tap { l.start() }, Alignment.Center) { Icon(Icons.Rounded.Mic, "Listen again", Modifier.size(42.dp), Ink) }
            Spacer(Modifier.height(18.dp))
            Label(l.problem.ifEmpty { l.heard.ifEmpty { "Where to?" } }, 24, weight = FontWeight.Medium, lines = 2, align = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Label(if (l.problem.isEmpty()) "Say a place, or a saved name such as Home" else "Tap the microphone to try again", 14, color = Muted)
        }
    }
}

@Composable
fun WelcomeBanner(a: MainActivity) {
    val text = a.greeting ?: return
    LaunchedEffect(text) { delay(14_000); a.greeting = null }
    Box(Modifier.fillMaxSize().padding(top = 18.dp), Alignment.TopCenter) {
        Row(Modifier.widthIn(max = 720.dp).background(Color(0xFF202020), CardShape).border(1.5.dp, Lime, CardShape).tap(CardShape) { a.greeting = null }.padding(22.dp, 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.WavingHand, null, Modifier.size(34.dp), Lime); Spacer(Modifier.width(18.dp))
            Column {
                val i = text.indexOf(". ")
                Label(text.take(i), 22, weight = FontWeight.Medium); Label(text.drop(i + 2), 16, color = Color(0xFFD6D6D6), lines = 3)
            }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun CarSheet(a: MainActivity) = Sheet(a, "Car lights and indicators") {
    val p = a.prefs; val l = a.link
    var step by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf("") }
    Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.spacedBy(40.dp)) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp)) {
            Label("Lights now: ${when (l.lightsOn) { true -> "on"; false -> "off"; null -> "unknown" }}", 18, color = Lime, weight = FontWeight.Medium)
            Label("Indicator now: ${when (l.turn) { 1 -> "left"; 2 -> "right"; else -> if (l.status == "Receiving car signals") "off" else "unknown" }}", 18, color = Lime, weight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Label("Learn from the headlight wire", 18, weight = FontWeight.Medium)
            Label(if (l.automatic && p.lightSignal == null) "Your head unit already reports its lights. Only do this if the line above is wrong." else "Many head units know when the headlights are on. This finds out how yours shows it. No adapter needed.", 14, color = Muted, lines = 3)
            when (step) {
                0 -> Chip("Start", true) { l.learner.prepare(); result = ""; step = 1 }
                1 -> { Label("Turn the car's headlights OFF and wait 5 seconds.", 16, lines = 2); Chip("They are off", true) { l.learner.lightsOff(); step = 2 } }
                2 -> { Label("Now turn them ON and wait 5 seconds.", 16, lines = 2); Chip("They are on", true) {
                    if (l.learner.lightsOn() > 0) step = 3 else { result = FAILED; step = 0 }
                } }
                3 -> { Label("Turn them OFF once more and wait 5 seconds.", 16, lines = 2); Chip("They are off again", true) {
                    val s = l.learner.offAgain(); if (s != null) p.updateLightSignal(s)
                    result = if (s != null) "Learned. Switch the lights on and off to check the line above." else FAILED; step = 0
                } }
            }
            if (result.isNotEmpty()) Label(result, 14, color = Muted, lines = 3)
            if (p.lightSignal != null && step == 0) Chip("Forget", false) { p.updateLightSignal(null) }
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
            Label("Indicators (optional)", 18, weight = FontWeight.Medium, lines = 2)
            Label("Head units have no wire for the indicators, so those need an ELM327 adapter in the car's OBD socket. Leave this on None if you don't want one. Adapter: ${l.status}", 14, color = Muted, lines = 5)
            fun use(t: String?) { p.updateObd(t); if (t == null) l.stop() else l.start() }
            for (d in l.adapters()) Chip(d.name ?: d.address, p.obd == d.address) { use(d.address) }
            Chip("Wi-Fi adapter", p.obd == WIFI_OBD) { use(WIFI_OBD) }
            Chip("None", p.obd == null) { use(null) }
        }
    }
}

private const val FAILED = "Nothing followed the lights. Open Settings > Head unit report with the lights on, then with them off, and send photos of both."

/** Everything needed to work out how an unknown head unit behaves, on one screen to photograph. No personal data. */
@Composable
private fun ReportSheet(a: MainActivity) = Sheet(a, "Head unit report") {
    var rows by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    LaunchedEffect(Unit) { while (true) { rows = a.unitReport(); delay(2000) } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
        for ((k, v) in rows) Row { Label(k, 14, Modifier.width(150.dp), Muted); Label(v, 14, Modifier.weight(1f), lines = 6) }
    }
}

private fun MainActivity.unitReport(): List<Pair<String, String>> = listOf(
    "App" to runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty(),
    "Unit" to "${Build.MANUFACTURER} ${Build.MODEL}, ${Build.BOARD}, ${Build.HARDWARE}, Android ${Build.VERSION.RELEASE}",
    "Firmware" to Build.DISPLAY,
    "Maker's apps" to HeadUnit.MAKERS.filter { has(it) }.joinToString().ifEmpty { "none known" },
    "Light signals" to app.unit.lightSignals().entries.joinToString { "${it.key} ${if (it.value) "on" else "off"}" }.ifEmpty { "none known" },
    "Shared values" to app.unit.fyt.values.toSortedMap().entries.joinToString(" ") { "${it.key}:${it.value}" }.ifEmpty { "none" },
    "Learned" to (prefs.lightSignal ?: "nothing"),
    "Lights now" to "${when (link.lightsOn) { true -> "on"; false -> "off"; null -> "unknown" }}${if (link.lightsSure) "" else ", not proven"}",
) + media.report() + listOf(
    "Speech" to "${speaker.status}, ${prefs.voiceWay.label.lowercase()}",
    "Ignition" to app.lastIgnition,
    "Last route problem" to Net.routeProblem,
)

private const val WIFI_OBD = "wifi:192.168.0.10:35000" // what nearly every Wi-Fi ELM327 uses
