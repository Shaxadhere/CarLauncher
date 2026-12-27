package com.carlauncher.ct200h

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import kotlin.concurrent.thread

/** Decodes Toyota/Lexus body messages. IDs and bits are from the opendbc project's Toyota definitions. */
object ToyotaFrames {
    const val BLINKERS = 0x614
    const val LIGHTS = 0x622

    class Frame(val id: Int, val data: IntArray)

    /** "6140000002900000000", as an ELM327 prints it with headers on and spaces off. */
    fun parse(line: String): Frame? {
        val s = line.filter { it != ' ' }
        if (s.length < 5 || s.length % 2 == 0 || s.any { it.digitToIntOrNull(16) == null }) return null
        return Frame(s.substring(0, 3).toInt(16), IntArray((s.length - 3) / 2) { s.substring(3 + it * 2, 5 + it * 2).toInt(16) })
    }

    /** 0 off, 1 left, 2 right. Hazards are not a turn. */
    fun turn(f: Frame): Int? {
        if (f.id != BLINKERS || f.data.size < 4) return null
        if (f.data[3] and 0x08 != 0) return 0
        return ((f.data[3] shr 4) and 3).let { if (it == 3) 0 else it }
    }

    /** Low or high beam. Parking and daytime running lights alone do not count. */
    fun headlights(f: Frame): Boolean? = if (f.id != LIGHTS || f.data.size < 4) null else f.data[3] and 0x60 != 0
}

/**
 * Lights and indicators. Three sources:
 *  - an ELM327 OBD adapter, only ever listening ("monitor" mode), never sending to the car;
 *  - the head unit's headlight wire, through the signals that known makers use (see [HeadUnit]), found automatically;
 *  - the same wire on other units, through whatever their software changes (see [Learner]).
 */
class CarLink(private val context: Context, private val prefs: Prefs, private val unit: HeadUnit) {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var generation = 0
    private var link: Closeable? = null
    private var turnAt = 0L

    var status by mutableStateOf("Off"); private set
    var turn by mutableIntStateOf(0); private set
    private var obdLights by mutableStateOf<Boolean?>(null)
    private var wireLights by mutableStateOf<Boolean?>(null)
    private var unitLights by mutableStateOf<Boolean?>(null)
    private val vote = LightVote(prefs.lightsSeen)
    val lightsOn: Boolean? get() = obdLights ?: wireLights ?: unitLights
    /** Good enough to give advice on. A signal that has only ever been on might be stuck. */
    val lightsSure get() = obdLights != null || wireLights != null || vote.proven
    /** The head unit reports its lights without any setup. */
    val automatic get() = unitLights != null
    val learner = Learner(context, unit)

    /** Called every second. */
    fun tick() {
        if (turn != 0 && SystemClock.elapsedRealtime() - turnAt > 20_000) turn = 0 // missed the "off" message
        wireLights = prefs.lightSignal?.let { learner.read(it) }
        unitLights = vote.lights(unit.lightSignals()); prefs.updateLightsSeen(vote.seen)
    }

    @SuppressLint("MissingPermission")
    fun adapters(): List<BluetoothDevice> = runCatching { bluetooth()?.bondedDevices?.toList() }.getOrNull().orEmpty()
    private fun bluetooth() = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    fun start() {
        stop()
        val target = prefs.obd ?: return
        val mine = ++generation
        thread(name = "obd") {
            while (generation == mine) {
                show(mine, "Connecting")
                val problem = runCatching { session(target, mine) }.exceptionOrNull()
                if (generation != mine) break
                Log.i("CTLauncher", "OBD link ended: ${problem?.message}")
                main.post { if (generation == mine) { obdLights = null; turn = 0 } }
                show(mine, "Not connected")
                Thread.sleep(10_000)
            }
        }
    }

    fun stop() { generation++; runCatching { link?.close() }; link = null; obdLights = null; turn = 0; status = "Off" }

    private fun show(mine: Int, s: String) { main.post { if (generation == mine) status = s } }

    @SuppressLint("MissingPermission")
    private fun session(target: String, mine: Int) {
        val input: InputStream; val output: OutputStream
        if (target.startsWith("wifi:")) {
            val (host, port) = target.removePrefix("wifi:").split(':')
            val s = Socket(); link = s
            s.connect(InetSocketAddress(host, port.toInt()), 5000)
            input = s.getInputStream(); output = s.getOutputStream()
        } else {
            val s = bluetooth()!!.getRemoteDevice(target).createRfcommSocketToServiceRecord(UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")); link = s
            s.connect()
            input = s.inputStream; output = s.outputStream
        }
        link.use {
            fun send(c: String) { output.write("$c\r".toByteArray()); output.flush() }
            fun reply(): String = buildString { while (true) { val c = input.read(); if (c < 0) error("closed"); if (c.toChar() == '>') break; append(c.toChar()) } }
            // Echo, line feeds and spaces off, headers on, CAN 11-bit 500k, silent monitoring, filter that passes 0x614 and 0x622.
            for (c in listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH1", "ATSP6", "ATCAF0", "ATCSM1", "ATCF600", "ATCM7C9")) { send(c); reply() }
            show(mine, "Connected, waiting for car signals")
            send("ATMA")
            val line = StringBuilder(); var seen = false
            while (generation == mine) {
                val c = input.read(); if (c < 0) error("closed")
                when (val ch = c.toChar()) {
                    '>' -> { Thread.sleep(200); send("ATMA") } // buffer filled up; carry on listening
                    '\r', '\n' -> {
                        val f = ToyotaFrames.parse(line.toString()); line.clear()
                        if (f != null) {
                            val t = ToyotaFrames.turn(f); val h = ToyotaFrames.headlights(f)
                            if ((t != null || h != null) && !seen) { seen = true; show(mine, "Receiving car signals") }
                            if (t != null || h != null) main.post { if (generation == mine) { t?.let { turn = it; turnAt = SystemClock.elapsedRealtime() }; h?.let { obdLights = it } } }
                        }
                    }
                    else -> if (line.length < 64) line.append(ch)
                }
            }
        }
    }
}

/** Finds which value inside the head unit follows the headlight wire, by comparing everything readable with the lights off, on and off again. */
class Learner(private val context: Context, private val unit: HeadUnit) {
    private var before: Map<String, String> = emptyMap()
    private var found: List<String> = emptyList()

    /** Asks the unit for everything it shares; the answers take a second or two. */
    fun prepare() = unit.fyt.follow(FytBus.ALL)

    fun lightsOff() { before = snapshot() }

    /** Remembers everything that changed, as "key=off=on". Returns how many. */
    fun lightsOn(): Int {
        val after = snapshot()
        found = after.filter { (k, v) -> before[k] != v && IGNORE.none { it in k.lowercase() } }.map { (k, v) -> "$k=${before[k] ?: ABSENT}=$v" }
        return found.size
    }

    /** Of those, the likeliest one that has gone back. Things that changed by chance rarely do. */
    fun offAgain(): String? = found.filter { read(it) == false }.maxByOrNull { s -> HINTS.indexOfFirst { it in s.substringBefore('=').lowercase() }.let { if (it < 0) 0 else HINTS.size - it } }

    fun read(signal: String): Boolean? {
        val (key, off, on) = signal.split('=').takeIf { it.size == 3 } ?: return null
        val now = value(key) ?: return if (off == ABSENT) false else null
        if (now == on) return true
        if (now == off) return false
        val n = now.toFloatOrNull() ?: return null; val a = off.toFloatOrNull() ?: return null; val b = on.toFloatOrNull() ?: return null
        return kotlin.math.abs(n - b) < kotlin.math.abs(n - a)
    }

    private fun value(key: String): String? = if (key == UI) uiMode() else runCatching {
        val (table, name) = key.split('/', limit = 2)
        when (table) {
            "system" -> Settings.System.getString(context.contentResolver, name)
            "global" -> Settings.Global.getString(context.contentResolver, name)
            "prop" -> HeadUnit.property(name)
            "fyt" -> name.toInt().let { unit.fyt.follow(listOf(it)); unit.fyt.values[it]?.toString() }
            else -> Settings.Secure.getString(context.contentResolver, name)
        }
    }.getOrNull()

    private fun uiMode() = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK).toString()

    private fun snapshot(): Map<String, String> = buildMap {
        put(UI, uiMode())
        for ((k, v) in HeadUnit.properties()) if ('=' !in v && '=' !in k && value("prop/$k") == v) put("prop/$k", v)
        for ((k, v) in unit.fyt.values) put("fyt/$k", "$v")
        for ((table, uri) in listOf("system" to Settings.System.CONTENT_URI, "global" to Settings.Global.CONTENT_URI, "secure" to Settings.Secure.CONTENT_URI)) runCatching {
            context.contentResolver.query(uri, arrayOf("name", "value"), null, null, null)?.use { c -> while (c.moveToNext()) { val k = "$table/${c.getString(0)}"; val v = c.getString(1); if (v != null && '=' !in v && '=' !in k && value(k) == v) put(k, v) } }
        }
    }

    private companion object {
        const val UI = "ui_mode"
        const val ABSENT = "(none)"
        val HINTS = listOf("headl", "ill", "lamp", "light", "car_mode", "night", "ui_mode", "brightness", "fyt/")
        val IGNORE = listOf("volume", "time", "count", "battery", "wifi", "location", "sync", "uptime", "logd", "gsm", "net.", "dhcp")
    }
}
