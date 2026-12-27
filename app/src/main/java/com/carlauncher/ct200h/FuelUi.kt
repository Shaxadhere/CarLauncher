package com.carlauncher.ct200h

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val Amber = Color(0xFFFFB02E)
private fun colour(f: Fuel) = when { f.fraction == null -> Muted; f.low -> Red; f.fraction!! < .3f -> Amber; else -> Lime }
private fun rounded(m: Double, miles: Boolean) = "${(m / if (miles) 1609.344 else 1000.0).roundToInt()} ${if (miles) "mi" else "km"}"
private fun money(v: Double) = NumberFormat.getCurrencyInstance().format(v)

/** Level and range beside the speed. */
@Composable
fun FuelChip(a: MainActivity, modifier: Modifier) {
    val f = a.app.fuel; val c = colour(f)
    Column(modifier.tap(RoundedCornerShape(10.dp)) { a.overlay = Overlay.FUEL }.padding(5.dp), Arrangement.spacedBy(3.dp), Alignment.End) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.LocalGasStation, "Fuel", Modifier.size(15.dp), c); Spacer(Modifier.width(4.dp))
            Label(f.fraction?.let { "${(it * 100).roundToInt()}%" } ?: "Set fuel", 14, color = if (f.low) Red else White, weight = FontWeight.Medium)
        }
        Box(Modifier.width(66.dp).height(5.dp).clip(CircleShape).background(Color(0x66000000))) { Box(Modifier.fillMaxHeight().fillMaxWidth(f.fraction ?: 0f).background(c)) }
        Label(f.range?.let { "${rounded(it, a.prefs.mph)} left" } ?: "range --", 12, color = Color(0xFFC4C4C4))
    }
}

/** The Fuel tab of the quick card. */
@Composable
fun FuelTab(a: MainActivity) {
    val f = a.app.fuel; val c = colour(f); val v = f.fraction ?: 0f
    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp), Arrangement.SpaceEvenly, Alignment.CenterHorizontally) {
        Box(Modifier.size(180.dp).tap { a.overlay = Overlay.FUEL }, Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(10.dp)) {
                val s = Stroke(13.dp.toPx(), cap = StrokeCap.Round)
                drawArc(Color(0x55000000), 135f, 270f, false, style = s)
                if (v > 0) drawArc(c, 135f, 270f * v, false, style = s)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Label(f.fraction?.let { "${(it * 100).roundToInt()}%" } ?: "--", 38, weight = FontWeight.Medium)
                Label(f.level?.let(::litres) ?: "Set level", 14, color = Muted)
            }
        }
        Row {
            Stat("Range", f.range?.let { rounded(it, a.prefs.mph) } ?: "--", Modifier.weight(1f))
            Stat(if (f.measured) "Average" else "Average (official)", a.prefs.fuelUnit.economyText(f.use), Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Chip("Add fuel", true, Modifier.weight(1f)) { a.overlay = Overlay.FUEL }
            Chip("Stations", false, Modifier.weight(1f)) { a.overlay = Overlay.STATIONS }
        }
    }
}

@Composable
fun FuelSheet(a: MainActivity) = Sheet(a, "Fuel") {
    val f = a.app.fuel; val p = a.prefs; val u = p.fuelUnit
    Row(Modifier.fillMaxSize(), Arrangement.spacedBy(36.dp)) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Label(f.fraction?.let { "${(it * 100).roundToInt()}%" } ?: "--", 40, Modifier.weight(1f), color = colour(f), weight = FontWeight.Medium)
                Label(f.range?.let { "${rounded(it, p.mph)} left" } ?: "Set the level below", 20, weight = FontWeight.Medium)
            }
            Gauge(f)
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Label("E", 13, color = Muted); Label("Slide to match your car's gauge", 13, color = Muted); Label("F", 13, color = Muted)
            }
            Spacer(Modifier.height(14.dp))
            val month = remember(f.fills) {
                val from = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0) }.timeInMillis
                f.fills.filter { it.time >= from }.sumOf { it.cost ?: 0.0 }
            }
            val price = f.price; val per = if (p.mph) 1609.344 else 1000.0
            Row {
                Stat(if (f.measured) "Average" else "Average (official)", "${u.economyText(f.use)}", Modifier.weight(1f))
                Stat("In the tank", f.level?.let { "${litres(it)} of ${p.tank.roundToInt()}" } ?: "--", Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row {
                Stat("Since last fill", rounded(f.since, p.mph), Modifier.weight(1f))
                Stat("Best tank", f.tanks.minByOrNull { it.use }?.let { "${u.economyText(it.use)}" } ?: "--", Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row {
                Stat(if (p.mph) "Cost per mile" else "Cost per km", price?.let { money(it * f.use * per) } ?: "--", Modifier.weight(1f))
                Stat("Spent this month", if (month > 0) money(month) else "--", Modifier.weight(1f))
            }
            Spacer(Modifier.height(14.dp))
            Label("Level and range are worked out from GPS distance, so check your car's own gauge too.", 12, color = Muted, lines = 2)
        }
        Column(Modifier.weight(1f)) {
            var amount by remember { mutableStateOf("") }
            var cost by remember { mutableStateOf("") }
            var odo by remember { mutableStateOf("") }
            var full by remember { mutableStateOf(true) }
            var status by remember { mutableStateOf("") }
            val focus = androidx.compose.ui.platform.LocalFocusManager.current
            fun number(s: String) = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(amount, "Liters", Modifier.weight(1f), keyboard = KeyboardType.Decimal, next = true) { amount = it.take(7) }
                Field(cost, "Total paid", Modifier.weight(1f), keyboard = KeyboardType.Decimal, next = true) { cost = it.take(9) }
                Field(odo, "Odometer", Modifier.weight(1.1f), keyboard = KeyboardType.Decimal) { odo = it.take(8) }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (n in FuelMath.amounts(p.tank)) Chip("$n L", number(amount) == n.toDouble(), Modifier.weight(1f)) {
                    amount = "$n"; status = ""; focus.clearFocus()
                    full = FuelMath.fills(f.level, n.toDouble(), p.tank) // or the gauge would jump to 100% after 10 litres
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Chip("Filled up", full) { full = true }; Chip("Part fill", !full) { full = false }
                Spacer(Modifier.weight(1f))
                Chip("Save fill", true) {
                    val l = number(amount)
                    status = when {
                        l == null -> "Enter how much fuel you put in"
                        l > p.tank * 1.1 -> "That is more than the tank holds"
                        else -> {
                            f.add(l, number(cost), full, number(odo)?.times(if (p.mph) 1609.344 else 1000.0)); amount = ""; cost = ""; odo = ""; focus.clearFocus()
                            if (!full && f.level == null) "Saved. Now set the level on the left" else "Saved"
                        }
                    }
                }
            }
            Box(Modifier.height(30.dp), Alignment.CenterStart) {
                Label(status.ifEmpty { if (f.measured) "" else "Fill up twice to see your own average" }, 13, color = if (status.isEmpty()) Muted else Lime)
            }
            if (f.tanks.size > 1) TankChart(f, u)
            val day = remember { SimpleDateFormat("d MMM", Locale.getDefault()) }
            var asked by remember { mutableStateOf<Fill?>(null) } // deleting takes a second tap
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(f.fills.asReversed()) { x ->
                    Row(Modifier.fillMaxWidth().height(46.dp), verticalAlignment = Alignment.CenterVertically) {
                        Label(day.format(Date(x.time)), 15, Modifier.width(74.dp), color = Muted)
                        Label(litres(x.litres), 15, Modifier.weight(1f))
                        Label(x.cost?.let(::money) ?: "", 15, Modifier.weight(1f))
                        val t = f.tanks.find { it.time == x.time }
                        Label(t?.let { "${u.economyText(it.use)}" } ?: if (x.full) "Full" else "Part", 15, Modifier.weight(1.2f), color = if (t != null) Lime else Muted)
                        if (asked === x) Chip("Delete?", false) { f.delete(x); asked = null } else IconBtn(Icons.Rounded.Delete, "Delete fill", tint = Muted, size = 20.dp) { asked = x }
                    }
                }
            }
        }
    }
}

@Composable
private fun Gauge(f: Fuel) {
    val c = colour(f); val v = f.fraction ?: 0f
    Canvas(Modifier.fillMaxWidth().height(54.dp)
        .pointerInput(Unit) { detectTapGestures { f.setLevel(it.x / size.width) } }
        .pointerInput(Unit) { detectHorizontalDragGestures { ch, _ -> ch.consume(); f.setLevel(ch.position.x / size.width) } }) {
        val n = 20; val gap = 4.dp.toPx(); val w = (size.width - gap * (n - 1)) / n; val r = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
        for (i in 0 until n) drawRoundRect(if (v * n > i + .01f) c else Color(0xFF383838), androidx.compose.ui.geometry.Offset(i * (w + gap), 8.dp.toPx()), androidx.compose.ui.geometry.Size(w, size.height - 16.dp.toPx()), r)
    }
}

/** Economy of the last tanks, newest on the right. */
@Composable
private fun TankChart(f: Fuel, u: FuelUnit) {
    val t = f.tanks.takeLast(8); val top = t.maxOf { u.economy(it.use) }
    Row(Modifier.fillMaxWidth().height(92.dp).padding(bottom = 8.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
        for ((i, x) in t.withIndex()) Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.Bottom, Alignment.CenterHorizontally) {
            val e = u.economy(x.use)
            Label("${if (e < 20) (e * 10).roundToInt() / 10.0 else e.roundToInt()}", 12, color = if (i == t.lastIndex) White else Muted)
            Spacer(Modifier.height(3.dp))
            Box(Modifier.widthIn(max = 44.dp).fillMaxWidth().height((62 * e / top).dp).background(if (i == t.lastIndex) Lime else Color(0xFF5C5C5C), RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
        }
    }
}

@Composable
fun StationSheet(a: MainActivity) = Sheet(a, "Fuel stations nearby") {
    var list by remember { mutableStateOf<List<Place>>(emptyList()) }
    var status by remember { mutableStateOf("Searching") }
    val scope = rememberCoroutineScope()
    val here = remember { a.drive.location }
    LaunchedEffect(Unit) {
        if (here == null) { status = "Waiting for GPS"; return@LaunchedEffect }
        try { list = Net.stations(here); status = if (list.isEmpty()) "No stations found within 25 km" else "" }
        catch (e: CancellationException) { throw e } catch (_: Exception) { status = "Finding stations needs an internet connection" }
    }
    if (status.isNotEmpty()) Label(status, 14, color = Muted)
    LazyColumn(Modifier.fillMaxSize()) {
        items(list) { s ->
            val far = here?.let { s.metersTo(it) } ?: 0f
            val out = a.app.fuel.range?.let { far * 1.3 > it } == true // roads are longer than a straight line
            PlaceRow(Icons.Rounded.LocalGasStation, s.name, listOf("${distance(far, a.prefs.mph)} away", s.detail, if (out) "may be out of range" else "").filter { it.isNotEmpty() }.joinToString(", "), null, "", {}) {
                scope.launch { status = "Finding a route"; status = a.routeTo(s).orEmpty() }
            }
        }
    }
}
