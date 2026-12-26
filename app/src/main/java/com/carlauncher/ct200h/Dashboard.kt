package com.carlauncher.ct200h

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

const val MPS_TO_MPH = 2.236936f
const val MPS_TO_KMH = 3.6f

/**
 * Laid out on a canvas 600 units high (at least 940 wide) and scaled to the real screen,
 * so any landscape head unit gets the same design whatever density its firmware reports.
 */
@Composable
fun Dashboard(a: MainActivity) = BoxWithConstraints(Modifier.fillMaxSize().background(Bg)) {
    val scale = min(constraints.maxHeight / 600f, constraints.maxWidth / 940f)
    MaterialTheme(darkColorScheme(primary = Lime)) {
        CompositionLocalProvider(LocalDensity provides Density(scale, 1f)) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.weight(1f).fillMaxWidth().padding(12.dp, 12.dp, 12.dp, 10.dp), Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(456f).fillMaxHeight(), Arrangement.spacedBy(10.dp)) {
                        GreetingCard(a)
                        QuickCard(a, Modifier.weight(1f))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Bar(Icons.Rounded.Apps, "ALL APPS") { a.overlay = Overlay.APPS }
                            Bar(Icons.Rounded.Bluetooth, "BLUETOOTH") { a.open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS), Intent(Settings.ACTION_SETTINGS)) }
                            Bar(Icons.Outlined.Settings, "SETTINGS") { a.overlay = Overlay.SETTINGS }
                        }
                    }
                    Centre(a, Modifier.weight(542f).fillMaxHeight())
                    Column(Modifier.weight(456f).fillMaxHeight(), Arrangement.spacedBy(10.dp)) {
                        MusicCard(a)
                        MapCard(a, Modifier.weight(1f))
                    }
                }
                Dock(a)
            }
            Overlays(a)
            ListeningPanel(a)
            WelcomeBanner(a)
            if (a.night) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .45f))) // no pointer input: touches pass through
        }
        Splash()
    }
}

/** The logo on black while the dashboard loads. Drawn here too because Android skips its own splash screen for home screens. */
@Composable
private fun Splash() {
    var on by remember { mutableStateOf(!splashShown) }
    if (!on) return
    val fade = remember { androidx.compose.animation.core.Animatable(1f) }
    val grow = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(Unit) {
        splashShown = true
        grow.animateTo(1.3f, androidx.compose.animation.core.tween(1100))
        delay(300); fade.animateTo(0f, androidx.compose.animation.core.tween(350)); on = false
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }.background(Color(0xFF0B0C0E)).pointerInput(Unit) { detectTapGestures {} }, Alignment.Center) {
        Image(painterResource(R.drawable.lockup), "Lexus", Modifier.width(175.dp).graphicsLayer { scaleX = grow.value; scaleY = grow.value })
    }
}
private var splashShown = false // once per start of the app, not on every return to the home screen

@Composable
private fun GreetingCard(a: MainActivity) = Panel(Modifier.fillMaxWidth().height(90.dp)) {
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier.width(92.dp).fillMaxHeight().clip(CardShape).background(Brush.linearGradient(listOf(Lime, Color(0xFFB2D014))))
                .tap(CardShape) { a.overlay = Overlay.SETTINGS },
            Arrangement.Center, Alignment.CenterHorizontally,
        ) {
            Avatar(a, 44)
            Spacer(Modifier.height(5.dp))
            Label("Hi, ${a.prefs.name}", 13, Modifier.padding(horizontal = 4.dp), Ink, FontWeight.Medium)
        }
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 10.dp), Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val fmt = remember(a.prefs.clock24) { SimpleDateFormat(if (a.prefs.clock24) "HH:mm" else "h:mm a", Locale.getDefault()) }
                        Label(fmt.format(Date(a.now)).lowercase(), 17, weight = FontWeight.Medium)
                        a.weather?.let {
                            val t = if (a.prefs.fahrenheit) it.celsius * 9 / 5 + 32 else it.celsius
                            Label("${t.roundToInt()}°${if (a.prefs.fahrenheit) "F" else "C"}", 17, weight = FontWeight.Medium)
                        }
                    }
                    Label(a.town ?: SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date(a.now)), 11, color = Muted)
                }
                IconBtn(Icons.Outlined.PhoneInTalk, "Phone", target = 42.dp, tint = Color(0xFFD0D0D0), onLong = { a.pickSlot(Slot.PHONE) }) { a.openSlot(Slot.PHONE) }
            }
            Row(
                Modifier.fillMaxWidth().height(28.dp).background(Color(0x55161616), CircleShape).tap { if (!a.media.connected) a.openNotificationAccess() },
                Arrangement.Center, Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Notifications, null, Modifier.size(14.dp), Color(0xFFC8C8C8))
                Spacer(Modifier.width(6.dp))
                val n = MediaListener.count
                Label(if (a.media.connected) "$n notification${if (n == 1) "" else "s"}" else "Turn on notifications", 11, color = Color(0xFFC8C8C8))
            }
        }
    }
}

@Composable
fun Avatar(a: MainActivity, size: Int) {
    val photo = a.app.profile.photo
    if (photo != null) Image(photo, "Your photo", Modifier.size(size.dp).clip(CircleShape), contentScale = ContentScale.Crop)
    else Box(Modifier.size(size.dp).background(Ink, CircleShape), Alignment.Center) {
        Label(a.prefs.name.trim().take(1).uppercase().ifEmpty { "?" }, size / 2, color = Lime, weight = FontWeight.Medium)
    }
}

@Composable
private fun Bar(icon: ImageVector, text: String, onClick: () -> Unit) =
    Row(
        Modifier.fillMaxWidth().height(43.dp).clip(BarShape).background(Brush.horizontalGradient(listOf(Color(0xFF6A6A6A), Color(0xFF2F2F2F)))).tap(BarShape, onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp), White)
        Spacer(Modifier.width(18.dp))
        Label(text, 14, spacing = 1f, weight = FontWeight.Medium)
    }

@Composable
private fun QuickCard(a: MainActivity, modifier: Modifier) = Panel(modifier.fillMaxWidth()) {
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp)) {
        Row {
            for ((i, label) in listOf("Quick apps", "Trip computer", "Fuel").withIndex()) {
                val on = tab == i
                Row(Modifier.height(38.dp).tap { tab = i }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (on) { Box(Modifier.size(6.dp).background(Lime, CircleShape)); Spacer(Modifier.width(6.dp)) }
                    Label(label, 13, color = if (on) Lime else Muted)
                }
            }
        }
        if (tab == 1) Trip(a) else if (tab == 2) FuelTab(a) else {
            val pinned = a.apps.pinned()
            Column(Modifier.fillMaxSize(), Arrangement.SpaceEvenly) {
                for (row in 0..1) Row(Modifier.fillMaxWidth()) {
                    for (col in 0..3) Box(Modifier.weight(1f), Alignment.Center) {
                        val i = row * 4 + col
                        if (i < pinned.size) AppTile(pinned[i], 48, onLong = { a.overlay = Overlay.APPS }) { a.apps.launch(pinned[i]) }
                        else if (i == pinned.size) Column(Modifier.tap(BarShape) { a.overlay = Overlay.APPS }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(48.dp).background(Color(0x33000000), CircleShape), Alignment.Center) { Icon(Icons.Rounded.Add, null, tint = Muted) }
                            Spacer(Modifier.height(4.dp)); Label("Add", 11, color = Muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AppTile(app: AppEntry, size: Int, modifier: Modifier = Modifier, onLong: (() -> Unit)? = null, onClick: () -> Unit) =
    Column(modifier.tap(BarShape, onLong, onClick).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(app.icon, null, Modifier.size(size.dp))
        Spacer(Modifier.height(4.dp))
        Label(app.label, 11, Modifier.widthIn(max = 72.dp), align = TextAlign.Center)
    }

@Composable
private fun Trip(a: MainActivity) {
    val d = a.drive; val k = if (a.prefs.mph) MPS_TO_MPH else MPS_TO_KMH; val u = if (a.prefs.mph) "mph" else "km/h"
    val mins = d.tripMillis / 60000
    val avg = if (d.tripMillis > 1000) d.tripMeters / (d.tripMillis / 1000f) * k else 0f
    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp), Arrangement.SpaceEvenly) {
        Row { Stat("Distance", distance(d.tripMeters, a.prefs.mph), Modifier.weight(1f)); Stat("Driving time", "${mins / 60}h ${mins % 60}m", Modifier.weight(1f)) }
        Row { Stat("Average", "${avg.roundToInt()} $u", Modifier.weight(1f)); Stat("Top speed", "${(d.tripMax * k).roundToInt()} $u", Modifier.weight(1f)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val f = a.app.fuel; val used = d.tripMeters * f.use
            Stat("Fuel used", "≈ ${a.prefs.fuelUnit.volumeText(used)}", Modifier.weight(1f))
            Box(Modifier.weight(1f)) {
                Row(Modifier.height(40.dp).background(Color(0x44000000), CircleShape).tap { d.resetTrip() }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.RestartAlt, null, Modifier.size(18.dp), Lime); Spacer(Modifier.width(8.dp)); Label("Reset trip", 13)
                }
            }
        }
    }
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier) = Column(modifier) { Label(label, 12, color = Muted); Label(value, 22, weight = FontWeight.Medium) }

fun distance(meters: Float, miles: Boolean) = String.format(Locale.getDefault(), "%.1f %s", meters / if (miles) 1609.344f else 1000f, if (miles) "mi" else "km")

// ---------- centre ----------

/** Card with a notch for status icons and a bite on each side for the round buttons. */
private val CentreShape: Shape = androidx.compose.foundation.shape.GenericShape { s, _ ->
    val u = s.height / 520f // one layout unit
    val r = 26 * u; val cx = s.width / 2; val nw = 62 * u; val nd = 28 * u; val c = 16 * u
    val y = s.height * PILL_Y; val bh = 56 * u; val bd = 20 * u; val e = 22 * u
    fun side(x: Float, dir: Float, down: Boolean) {
        val m = if (down) 1f else -1f
        lineTo(x, y - m * (bh + e))
        cubicTo(x, y - m * bh, x + dir * bd, y - m * bh, x + dir * bd, y - m * (bh - e))
        lineTo(x + dir * bd, y + m * (bh - e))
        cubicTo(x + dir * bd, y + m * bh, x, y + m * bh, x, y + m * (bh + e))
    }
    moveTo(r, 0f)
    lineTo(cx - nw - c, 0f)
    cubicTo(cx - nw, 0f, cx - nw, nd, cx - nw + c * 1.4f, nd)
    lineTo(cx + nw - c * 1.4f, nd)
    cubicTo(cx + nw, nd, cx + nw, 0f, cx + nw + c, 0f)
    lineTo(s.width - r, 0f); quadraticTo(s.width, 0f, s.width, r)
    side(s.width, -1f, true)
    lineTo(s.width, s.height - r); quadraticTo(s.width, s.height, s.width - r, s.height)
    lineTo(r, s.height); quadraticTo(0f, s.height, 0f, s.height - r)
    side(0f, 1f, false)
    lineTo(0f, r); quadraticTo(0f, 0f, r, 0f); close()
}
private const val PILL_Y = 0.75f

@Composable
private fun Centre(a: MainActivity, modifier: Modifier) = BoxWithConstraints(modifier) {
    val d = a.drive; val p = a.prefs
    val shown = (d.speed * if (p.mph) MPS_TO_MPH else MPS_TO_KMH).roundToInt()
    val over = p.speedAlert > 0 && d.hasFix && shown > p.speedAlert
    val h = maxHeight

    Box(Modifier.fillMaxSize().clip(CentreShape).background(CentreBrush)) {
        Road(d, over)
        Image(painterResource(R.drawable.car), "Lexus CT 200h", Modifier.align(Alignment.TopCenter).offset(y = 126.dp).height(h - 126.dp - 68.dp), contentScale = ContentScale.FillHeight)
        CarLights(a.link.lightsOn == true, a.link.turn)

        Column(Modifier.padding(start = 18.dp, top = 12.dp)) { Label("LEXUS", 10, color = Muted, spacing = 2.5f); Label("CT 200h", 14, weight = FontWeight.Medium) }
        Row(
            Modifier.align(Alignment.TopEnd).padding(end = 14.dp, top = 14.dp).height(26.dp).clip(RoundedCornerShape(8.dp))
                .background(if (d.hasFix) Lime else Color(0xFF5A5A5A)).tap(RoundedCornerShape(8.dp)) { if (!d.hasPermission) a.requestLocation() }.padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val c = if (d.hasFix) Ink else White
            Icon(Icons.Rounded.GpsFixed, null, Modifier.size(13.dp), c); Spacer(Modifier.width(4.dp))
            Label(if (d.hasFix) "GPS" else if (d.hasPermission) "No GPS" else "Allow GPS", 11, color = c, weight = FontWeight.Medium)
        }

        Column(Modifier.align(Alignment.TopCenter).padding(top = 34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row {
                Label(if (d.hasFix) "$shown" else "--", 60, Modifier.alignByBaseline(), if (over) Red else White, FontWeight.Medium, spacing = -1f)
                Spacer(Modifier.width(5.dp))
                Label(if (p.mph) "mph" else "km/h", 15, Modifier.alignByBaseline())
            }
            Label("${distance(d.tripMeters, p.mph)} trip", 13, color = Color(0xFFC4C4C4))
        }

        FuelChip(a, Modifier.align(Alignment.TopEnd).padding(end = 10.dp, top = 48.dp))

        // Speed alert sign: tap to raise it, hold to turn it off.
        val step = if (p.mph) 5 else 10
        Box(Modifier.padding(start = 16.dp, top = 66.dp).size(46.dp).tap(onLong = { p.updateSpeedAlert(0) }) {
            p.updateSpeedAlert(when { p.speedAlert == 0 -> step * 6; p.speedAlert >= (if (p.mph) 85 else 140) -> 0; else -> p.speedAlert + step })
        }, Alignment.Center) {
            val on = p.speedAlert > 0
            Box(Modifier.size(36.dp).background(if (on) Color(0xFFE02B26) else Color(0xFF6A6A6A), CircleShape).padding(4.dp).background(if (on) Color.White else Color(0xFF3A3A3A), CircleShape), Alignment.Center) {
                Label(if (on) "${p.speedAlert}" else "off", if (on) 13 else 10, color = if (on) Color.Black else Muted, weight = FontWeight.SemiBold, spacing = 0f)
            }
        }

        Compass(d, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
    }

    Row(Modifier.align(Alignment.TopCenter).height(22.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
        StatusIcon(Icons.Rounded.Bluetooth, "Bluetooth", a.links.bluetooth); StatusIcon(Icons.Rounded.Wifi, "Wi-Fi", a.links.wifi); StatusIcon(Icons.Rounded.SignalCellularAlt, "Mobile data", a.links.cellular)
    }
    val pillY = h * PILL_Y - 39.dp
    Pill(if (a.night) Icons.Rounded.DarkMode else Icons.Outlined.LightMode, "Night dimming", a.night, Modifier.align(Alignment.TopStart).offset(x = (-14).dp, y = pillY)) { a.night = !a.night }
    Pill(if (a.media.muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, "Mute", a.media.muted, Modifier.align(Alignment.TopEnd).offset(x = 14.dp, y = pillY)) { a.media.toggleMute() }
}

@Composable
private fun StatusIcon(icon: ImageVector, desc: String, on: Boolean) = Icon(icon, "$desc ${if (on) "on" else "off"}", Modifier.size(15.dp), if (on) White else Color(0xFF5C5C5C))

@Composable
private fun Pill(icon: ImageVector, desc: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.size(46.dp, 78.dp).tap(onClick = onClick), Alignment.Center) {
        Column(Modifier.size(33.dp, 70.dp).background(Brush.verticalGradient(listOf(Color(0xFF6C6C6C), Color(0xFF454545))), CircleShape), Arrangement.SpaceEvenly, Alignment.CenterHorizontally) {
            Icon(icon, desc, Modifier.size(22.dp), if (on) Lime else Color(0xFFD5D5D5))
            Box(Modifier.size(6.dp).background(if (on) Lime else Color(0xFF222222), CircleShape))
        }
    }

/** Beams and tail lights follow the real car's lights; indicators blink with the real ones. */
@Composable
private fun CarLights(on: Boolean, turn: Int) {
    var lit by remember { mutableStateOf(true) }
    LaunchedEffect(turn) { lit = true; while (turn != 0) { delay(380); lit = !lit } }
    Canvas(Modifier.fillMaxSize()) {
        val s = (size.height - 194.dp.toPx()) / 1100f; val top = 126.dp.toPx(); val cx = size.width / 2; val u = 1.dp.toPx()
        fun glow(c: Color, x: Float, y: Float, r: Float) = Offset(cx + x * s, top + y * s).let { drawCircle(Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), it, r * s), r * s, it) }
        if (on) for (side in listOf(-1f, 1f)) {
            beam(cx + side * 150 * s, top + 90 * s, side, u, .55f)
            glow(Color(0xFFE8F4FF), side * 150f, 108f, 70f)
            glow(Color(0xF0FF2A20), side * 165f, 950f, 95f)
        }
        if (turn != 0 && lit) {
            val side = if (turn == 1) -1f else 1f; val amber = Color(0xFFFFA51E)
            glow(amber, side * 188f, 135f, 100f); glow(amber, side * 195f, 925f, 100f); glow(amber, side * 262f, 368f, 50f)
            for (i in 0..1) {
                val x = cx + side * (96 + i * 15) * u; val y = top + 180 * u; val p = Path().apply { moveTo(x, y - 14 * u); lineTo(x + side * 13 * u, y); lineTo(x, y + 14 * u) }
                drawPath(p, amber, style = androidx.compose.ui.graphics.drawscope.Stroke(5 * u, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
        }
    }
}

/** Lane markings that move with the car. */
@Composable
private fun Road(d: Drive, over: Boolean) {
    var phase by remember { mutableFloatStateOf(0f) }
    val moving = d.speed > 0f
    LaunchedEffect(moving) { while (moving) { phase = (phase + d.speed * 0.033f * 9f) % 60f; delay(33) } }
    Canvas(Modifier.fillMaxSize()) {
        val u = size.height / 520f; val cx = size.width / 2
        for (side in listOf(-1f, 1f)) {
            val x = cx + side * 112 * u
            var y = 120 * u - 60 * u + phase * u
            while (y < size.height - 60 * u) {
                val fade = ((y - 90 * u) / (120 * u)).coerceIn(0f, 1f) * ((size.height - 70 * u - y) / (90 * u)).coerceIn(0f, 1f)
                if (fade > 0f) drawLine(White.copy(alpha = .22f * fade), Offset(x, y), Offset(x, y + 30 * u), 2.5f * u)
                y += 60 * u
            }
        }
        if (over) drawCircle(Brush.radialGradient(listOf(Red.copy(alpha = .28f), Color.Transparent), Offset(cx, 80 * u), 150 * u), 150 * u, Offset(cx, 80 * u))
    }
}

private fun DrawScope.beam(x: Float, y: Float, side: Float, u: Float, alpha: Float) {
    val top = y - 66 * u
    val path = Path().apply { moveTo(x - side * 14 * u, y); lineTo(x - side * 18 * u, top); lineTo(x + side * 58 * u, top); lineTo(x + side * 14 * u, y + 8 * u); close() }
    drawPath(path, Brush.verticalGradient(listOf(Color.Transparent, White.copy(alpha = alpha)), top, y))
}

private val POINTS = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

@Composable
private fun Compass(d: Drive, modifier: Modifier) = Row(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
    val i = ((d.heading + 22.5f) / 45f).toInt() % 8
    for (o in -2..2) {
        val name = POINTS[(i + o + 8) % 8]
        if (o == 0) Box(Modifier.size(42.dp).shadow(10.dp, CircleShape, spotColor = Lime, ambientColor = Lime).background(Lime, CircleShape), Alignment.Center) { Label(name, if (name.length == 1) 24 else 18, color = Ink, weight = FontWeight.Medium) }
        else Label(name, 18, Modifier.width(38.dp), if (o in -1..1) Color(0xFFB0B0B0) else Color(0xFF686868), align = TextAlign.Center)
    }
}

// ---------- music ----------

@Composable
private fun MusicCard(a: MainActivity) = Panel(Modifier.fillMaxWidth().height(90.dp)) {
    val m = a.media
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 4.dp)) {
            Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Icons.Rounded.FastRewind, "Previous", target = 42.dp, size = 22.dp) { m.previous() }
                Box(Modifier.size(42.dp).tap { m.playPause() }, Alignment.Center) {
                    Box(Modifier.size(34.dp).background(White, CircleShape), Alignment.Center) { Icon(if (m.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (m.playing) "Pause" else "Play", Modifier.size(24.dp), Color(0xFF222222)) }
                }
                IconBtn(Icons.Rounded.FastForward, "Next", target = 42.dp, size = 22.dp) { m.next() }
                Row(Modifier.weight(1f), Arrangement.End, Alignment.CenterVertically) {
                    if (m.source == "Bluetooth") Icon(Icons.Rounded.Bluetooth, "From Bluetooth", Modifier.size(16.dp), Lime)
                }
                IconBtn(Icons.Rounded.QueueMusic, "Open music app", target = 42.dp, size = 22.dp, onLong = { a.pickSlot(Slot.MUSIC) }) { if (!m.openPlayer()) a.openSlot(Slot.MUSIC) }
            }
            Label(m.title.ifEmpty { if (m.source == "Bluetooth") "Bluetooth audio" else if (m.playing) "Playing" else if (m.connected) "Nothing playing" else "Tap to connect music" }, 13,
                Modifier.fillMaxWidth().tap(BarShape) { if (!m.connected) a.openNotificationAccess() else if (!m.openPlayer()) a.openSlot(Slot.MUSIC) }.padding(horizontal = 6.dp), weight = FontWeight.Medium)
            val frac = if (m.duration > 0) m.position.toFloat() / m.duration else 0f
            Row(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Label(time(m.position), 9, color = Muted)
                Canvas(Modifier.weight(1f).fillMaxHeight().pointerInput(Unit) { detectTapGestures { m.seek((it.x / size.width).coerceIn(0f, 1f)) } }) {
                    val y = size.height / 2
                    drawLine(Color(0xFF777777), Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
                    drawLine(White, Offset(0f, y), Offset(size.width * frac, y), 2.dp.toPx())
                    if (m.duration > 0) drawCircle(White, 5.dp.toPx(), Offset(size.width * frac, y))
                }
                Label(time(m.duration), 9, color = Muted)
            }
        }
        Column(Modifier.width(92.dp).fillMaxHeight().clip(CardShape).background(PurpleBrush).tap(CardShape) { if (!m.openPlayer()) a.openSlot(Slot.MUSIC) }, Arrangement.Center, Alignment.CenterHorizontally) {
            val art = m.art
            if (art != null) Image(art, null, Modifier.size(44.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            else Box(Modifier.size(44.dp).background(Color(0x33FFFFFF), CircleShape), Alignment.Center) { Icon(Icons.Rounded.MusicNote, null, Modifier.size(24.dp), White) }
            Spacer(Modifier.height(5.dp))
            Label(m.artist.ifEmpty { m.source.ifEmpty { "Music" } }, 13, Modifier.padding(horizontal = 6.dp), weight = FontWeight.Medium)
        }
    }
}

private fun time(ms: Long) = "${ms / 60000}:${(ms / 1000 % 60).toString().padStart(2, '0')}"

// ---------- dock ----------

@Composable
private fun Dock(a: MainActivity) = Row(
    Modifier.fillMaxWidth().height(58.dp).background(Color.Black).padding(horizontal = 40.dp), Arrangement.SpaceBetween, Alignment.CenterVertically,
) {
    @Composable fun slot(s: Slot, icon: ImageVector) = IconBtn(icon, s.title, target = 54.dp, size = 27.dp, tint = Color(0xFFD8D8D8), onLong = { a.pickSlot(s) }) { a.openSlot(s) }
    slot(Slot.NAV, Icons.Rounded.Navigation)
    slot(Slot.PHONE, Icons.Rounded.Call)
    slot(Slot.CAMERA, Icons.Rounded.Videocam)
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconBtn(Icons.Rounded.Remove, "Volume down", target = 54.dp) { a.media.changeVolume(false) }
        Column(Modifier.width(58.dp), horizontalAlignment = Alignment.CenterHorizontally) { Label("${a.media.volume}", 24, weight = FontWeight.Medium); Label("volume", 10, color = Muted) }
        IconBtn(Icons.Rounded.Add, "Volume up", target = 54.dp) { a.media.changeVolume(true) }
    }
    slot(Slot.MUSIC, Icons.Rounded.MusicNote)
    slot(Slot.RADIO, Icons.Rounded.Radio)
    IconBtn(Icons.Rounded.Apps, "All apps", target = 54.dp, size = 27.dp, tint = Color(0xFFD8D8D8)) { a.overlay = Overlay.APPS }
}
