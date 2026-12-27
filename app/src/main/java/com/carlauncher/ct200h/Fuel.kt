package com.carlauncher.ct200h

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

enum class FuelUnit(val label: String) {
    KM_L("km/L"), L_100("L/100 km");

    /** [use] is litres per metre. */
    fun economy(use: Double) = if (this == KM_L) 0.001 / use else use * 100_000
    fun economyText(use: Double) = String.format(Locale.getDefault(), "%.1f %s", economy(use), label)
}

fun litres(l: Double): String = String.format(Locale.getDefault(), "%.1f L", l)

/** One visit to the pump. [meters] is the GPS distance since the visit before; [odometer] (metres) is what the driver typed in, if anything. */
class Fill(val time: Long, val litres: Double, val cost: Double?, val full: Boolean, val meters: Double, val odometer: Double?)

/** Distance and fuel between two full tanks, the only span over which real use can be measured. */
class Tank(val time: Long, val meters: Double, val litres: Double) { val use get() = litres / meters }

/** No Android code, so the sums can be unit tested. */
object FuelMath {
    /** 5.6 L/100 km, the car's official combined figure, until there are two full tanks to measure. */
    const val OFFICIAL_USE = 3.785412 / (42 * 1609.344)
    private val PLAUSIBLE = 2.5e-5..20e-5 // 2.5 to 20 L/100 km; anything else means distance or a fill was missed

    fun tanks(fills: List<Fill>): List<Tank> = buildList {
        var start: Fill? = null; var m = 0.0; var l = 0.0
        for (f in fills) {
            m += f.meters; l += f.litres
            if (!f.full) continue
            val from = start?.odometer
            val dist = if (from != null && f.odometer != null && f.odometer > from) f.odometer - from else m
            if (start != null && dist > 0 && l / dist in PLAUSIBLE) add(Tank(f.time, dist, l))
            start = f; m = 0.0; l = 0.0
        }
    }

    /** Amounts offered when adding fuel. */
    fun amounts(tank: Float) = listOf(10, 15, 20, 25, 30).filter { it <= tank }
    /** Whether [added] litres on top of [level] about fills the tank. */
    fun fills(level: Double?, added: Double, tank: Float) = added >= tank * .95 || level != null && level + added >= tank * .95

    /** Average over the last five tanks, so it follows the seasons and the driver. */
    fun use(tanks: List<Tank>) = tanks.takeLast(5).let { t -> if (t.isEmpty()) OFFICIAL_USE else t.sumOf { it.litres } / t.sumOf { it.meters } }

    fun without(fills: List<Fill>, gone: Fill): Pair<List<Fill>, Double> { // the distance moves to the next fill, or back to the running count
        val i = fills.indexOf(gone); if (i < 0) return fills to 0.0
        val next = fills.getOrNull(i + 1) ?: return fills - gone to gone.meters
        return fills.map { if (it === next) Fill(it.time, it.litres, it.cost, it.full, it.meters + gone.meters, it.odometer) else it } - gone to 0.0
    }
}

/** Fuel level, worked out from the distance driven, and the log of fills. */
class Fuel(context: Context, private val prefs: Prefs) {
    private val sp = context.getSharedPreferences("fuel", Context.MODE_PRIVATE)
    private var unsaved = 0.0
    private var warned = sp.getInt("warned", 0)

    /** Litres in the tank; negative until the driver has set it. */
    private var litres by mutableDoubleStateOf(sp.getString("litres", null)?.toDoubleOrNull() ?: -1.0)
    var since by mutableDoubleStateOf(sp.getString("since", null)?.toDoubleOrNull() ?: 0.0); private set
    var fills by mutableStateOf(load()); private set
    var tanks by mutableStateOf(FuelMath.tanks(fills)); private set

    val use get() = FuelMath.use(tanks)
    val measured get() = tanks.isNotEmpty()
    val level: Double? get() = if (litres < 0) null else litres
    val fraction: Float? get() = level?.let { (it / prefs.tank).toFloat().coerceIn(0f, 1f) }
    val range: Double? get() = level?.let { it / use }
    val low get() = range?.let { fraction!! < .15f || it < 80_000 } == true
    /** Price per litre at the last fill that has one. */
    val price get() = fills.lastOrNull { it.cost != null }?.let { it.cost!! / it.litres }

    fun drove(m: Float) {
        since += m; unsaved += m
        if (litres > 0) litres = (litres - m * use).coerceAtLeast(0.0)
        if (unsaved > 200) save()
    }

    fun setLevel(fraction: Float) { litres = fraction.coerceIn(0f, 1f) * prefs.tank.toDouble(); if (!low) warned = 0; save() }

    fun add(l: Double, cost: Double?, full: Boolean, odometer: Double?) {
        val f = Fill(System.currentTimeMillis(), l, cost, full, since, odometer)
        fills = fills + f; tanks = FuelMath.tanks(fills); since = 0.0
        if (full) litres = prefs.tank.toDouble() else if (litres >= 0) litres = (litres + l).coerceAtMost(prefs.tank.toDouble())
        if (!low) warned = 0
        save()
    }

    fun delete(f: Fill) {
        val (rest, back) = FuelMath.without(fills, f)
        fills = rest; tanks = FuelMath.tanks(rest); since += back; save()
    }

    /** Something to say when fuel gets low, and once more when it is nearly gone. */
    fun warning(): String? {
        val r = range ?: return null
        val stage = if (r < 30_000) 2 else if (low) 1 else 0
        if (stage <= warned) return null
        warned = stage; save()
        return if (stage == 2) "Fuel is very low. Only about ${spoken(r)} left. Please fill up now." else "Fuel is getting low. You have about ${spoken(r)} left."
    }

    fun spoken(m: Double) = "${(m / if (prefs.mph) 1609.344 else 1000.0).roundToInt()} ${if (prefs.mph) "miles" else "kilometers"}"

    private fun save() {
        unsaved = 0.0
        sp.edit().putString("litres", "$litres").putString("since", "$since").putInt("warned", warned).putString("fills", JSONArray(fills.map { f ->
            JSONObject().put("t", f.time).put("l", f.litres).put("full", f.full).put("m", f.meters).apply { f.cost?.let { put("c", it) }; f.odometer?.let { put("o", it) } }
        }).toString()).apply()
    }

    private fun load(): List<Fill> = runCatching {
        val a = JSONArray(sp.getString("fills", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            Fill(o.getLong("t"), o.getDouble("l"), if (o.has("c")) o.getDouble("c") else null, o.getBoolean("full"), o.getDouble("m"), if (o.has("o")) o.getDouble("o") else null)
        }
    }.getOrDefault(emptyList())
}
