package com.carlauncher.ct200h

import android.location.Location
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

class Weather(val celsius: Double, val isDay: Boolean, val humidity: Int, val code: Int, val windKmh: Double) {
    val poorVisibility get() = code >= 45 // any fog, rain, snow or storm
    /** Rain, snow, fog and storms first; otherwise whatever would be most noticeable outside. */
    val description: String get() = when (code) {
        45, 48 -> "foggy"
        51, 53, 55 -> "drizzling"
        56, 57, 66, 67 -> "freezing rain"
        61, 80 -> "light rain"
        63, 81 -> "raining"
        65, 82 -> "heavy rain"
        71, 73, 75, 77, 85, 86 -> "snowing"
        95, 96, 99 -> "thunderstorms"
        else -> when {
            windKmh >= 38 -> "windy"
            celsius >= 24 && humidity >= 65 -> "humid"
            code == 3 -> "cloudy"
            code == 2 -> "partly cloudy"
            else -> if (isDay) "sunny" else "clear"
        }
    }
}
class Place(val name: String, val detail: String, val lat: Double, val lon: Double, val isStreet: Boolean = false, val kind: String = "")
/** [points] is empty when the destination is set but no route could be loaded; [meters] is then a straight line. */
class Route(val place: Place, val points: List<DoubleArray>, val meters: Double, val seconds: Double)

/** The routing service answered, and there is no road between the two places. */
class NoRoute : Exception("no road")
class HttpError(val code: Int, val body: String) : Exception("HTTP $code")

/** Tries each job in turn, starting the next one when the last fails or is slow. The first success wins. Returns it with its position. */
suspend fun <T> firstOf(headStartMs: Long, scope: CoroutineScope, jobs: List<suspend () -> T>): Pair<Int, T> {
    val done = Channel<Pair<Int, Result<T>>>(jobs.size)
    var started = 0; var failed = 0; var problem: Throwable? = null
    fun next() { val i = started++; scope.launch { done.send(i to runCatching { jobs[i]() }) } }
    next()
    while (true) {
        val (i, r) = (if (started < jobs.size) withTimeoutOrNull(headStartMs) { done.receive() } else done.receive()) ?: run { next(); null } ?: continue
        if (r.isSuccess) return i to r.getOrThrow()
        val e = r.exceptionOrNull()!!
        if (problem == null || e is NoRoute) problem = e
        if (++failed == jobs.size) throw problem
        if (started < jobs.size && failed == started) next()
    }
}

/** Free, keyless services: Open-Meteo, Photon (OpenStreetMap search), OSRM and Valhalla (routing). */
object Net {
    private val NAMEABLE = setOf("amenity", "shop", "tourism", "building", "office", "aeroway", "highway", "railway", "healthcare", "craft", "place")
    private val KINDS = mapOf("airport" to setOf("aerodrome", "international"), "hospital" to setOf("hospital"), "hotel" to setOf("hotel"), "station" to setOf("station", "halt", "bus_station"),
        "university" to setOf("university"), "school" to setOf("school"), "park" to setOf("park"), "beach" to setOf("beach"), "mall" to setOf("mall"), "museum" to setOf("museum"))

    private suspend fun get(url: String): JSONObject = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000; c.readTimeout = 10000
            c.setRequestProperty("User-Agent", "CTLauncher/1.0")
            if (c.responseCode >= 400) throw HttpError(c.responseCode, c.errorStream?.bufferedReader()?.readText().orEmpty())
            JSONObject(c.inputStream.bufferedReader().readText())
        } finally { c.disconnect() }
    }

    private fun f(d: Double, digits: Int) = String.format(Locale.US, "%.${digits}f", d)

    // Weather and town name only need a rough position, so only a rough one (about 1 km) is sent.
    suspend fun weather(l: Location): Weather {
        val o = get("https://api.open-meteo.com/v1/forecast?latitude=${f(l.latitude, 2)}&longitude=${f(l.longitude, 2)}&current=temperature_2m,is_day,relative_humidity_2m,weather_code,wind_speed_10m").getJSONObject("current")
        return Weather(o.getDouble("temperature_2m"), o.getInt("is_day") == 1, o.optInt("relative_humidity_2m"), o.optInt("weather_code"), o.optDouble("wind_speed_10m", 0.0))
    }

    suspend fun town(l: Location): String? {
        val p = get("https://photon.komoot.io/reverse?lat=${f(l.latitude, 2)}&lon=${f(l.longitude, 2)}").getJSONArray("features").optJSONObject(0)?.getJSONObject("properties") ?: return null
        return listOf("city", "town", "village", "county").firstNotNullOfOrNull { p.optString(it).ifEmpty { null } }
            .let { city -> listOfNotNull(city, p.optString("state").ifEmpty { p.optString("country") }.ifEmpty { null }).distinct().joinToString(", ") }.ifEmpty { null }
    }

    /** What is at this exact spot. Null when nothing named is close. */
    suspend fun placeAt(l: Location): Place? {
        val a = get("https://photon.komoot.io/reverse?limit=8&lat=${f(l.latitude, 5)}&lon=${f(l.longitude, 5)}").getJSONArray("features")
        // Somewhere a person would name, not the nearest tree or bench.
        return (0 until a.length()).map { a.getJSONObject(it) }.filter { it.getJSONObject("properties").optString("osm_key") in NAMEABLE }
            .firstNotNullOfOrNull { o -> toPlace(o, "")?.takeIf { it.metersTo(l) < 120 } }
    }

    /** Nearest first. Only a rough position (about 100 m) is sent. */
    suspend fun stations(l: Location): List<Place> {
        val a = get("https://photon.komoot.io/reverse?limit=15&radius=25&osm_tag=amenity:fuel&lat=${f(l.latitude, 3)}&lon=${f(l.longitude, 3)}").getJSONArray("features")
        return (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull { o ->
            val p = toPlace(o, "Fuel station") ?: return@mapNotNull null
            if (o.getJSONObject("properties").optString("name").isEmpty()) Place("Fuel station", p.detail, p.lat, p.lon) else p
        }.sortedBy { it.metersTo(l) }
    }

    suspend fun search(q: String, near: Location?): List<Place> {
        val bias = near?.let { "&lat=${f(it.latitude, 2)}&lon=${f(it.longitude, 2)}" }.orEmpty()
        val a = get("https://photon.komoot.io/api/?limit=6&q=${URLEncoder.encode(q, "UTF-8")}$bias").getJSONArray("features")
        return (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull { toPlace(it, q) }
            .distinctBy { it.name to it.detail }
            .let { l -> // "San Jose airport" means the airport, not the Airport Inn
                val kind = KINDS.entries.find { it.key in q.lowercase().split(' ') }?.value ?: return@let l
                l.sortedByDescending { it.kind in kind }
            }
    }

    private fun toPlace(o: JSONObject, fallback: String): Place? {
            val p = o.getJSONObject("properties"); val c = o.getJSONObject("geometry").getJSONArray("coordinates")
            fun s(k: String) = p.optString(k).ifEmpty { null }
            val street = listOfNotNull(s("housenumber"), s("street")).joinToString(" ").ifEmpty { null }
            return Place(s("name") ?: street ?: fallback.ifEmpty { return null }, listOfNotNull(street, s("city") ?: s("county"), s("state") ?: s("country")).distinct().joinToString(", "), c.getDouble(1), c.getDouble(0), s("housenumber") == null && (s("name") == null || s("type") == "street" || s("osm_key") == "highway"), s("osm_value").orEmpty())
    }

    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var best = 0
    internal var osrmHost = "router.project-osrm.org"
    /** Why the last route failed, for the head unit report. */
    var routeProblem = "none"; private set

    /** Two independent servers: a head unit that cannot reach one can often reach the other. The one that worked goes first next time. */
    suspend fun route(from: Location, to: Place): Route {
        val servers = listOf<Pair<String, suspend () -> Route>>("OSRM" to { osrm(from, to) }, "Valhalla" to { valhalla(from, to) })
        val order = servers.indices.sortedBy { if (it == best) -1 else it }
        val notes = java.util.Collections.synchronizedList(ArrayList<String>())
        try {
            val (i, r) = firstOf(3000, io, order.map { k -> suspend { try { servers[k].second() } catch (e: Exception) { notes += "${servers[k].first}: ${e.javaClass.simpleName} ${e.message.orEmpty().take(80)}"; Log.w("CTLauncher", "Route", e); throw e } } })
            best = order[i]
            return r
        } finally { if (notes.isNotEmpty()) routeProblem = notes.joinToString("; ") }
    }

    private suspend fun valhalla(from: Location, to: Place): Route {
        val q = """{"locations":[{"lat":${f(from.latitude, 5)},"lon":${f(from.longitude, 5)}},{"lat":${f(to.lat, 5)},"lon":${f(to.lon, 5)}}],"costing":"auto","directions_type":"none"}"""
        val t = try { get("https://valhalla1.openstreetmap.de/route?json=${URLEncoder.encode(q, "UTF-8")}").getJSONObject("trip") }
            catch (e: HttpError) { throw if (runCatching { JSONObject(e.body).getInt("error_code") }.getOrNull() in setOf(170, 171, 442)) NoRoute() else e }
        val s = t.getJSONObject("summary")
        return Route(to, polyline6(t.getJSONArray("legs").getJSONObject(0).getString("shape")), s.getDouble("length") * 1000, s.getDouble("time"))
    }

    /** Google's packed line format with six decimals. Returns longitude, latitude pairs. */
    fun polyline6(s: String): List<DoubleArray> {
        val out = ArrayList<DoubleArray>(); var i = 0; var lat = 0; var lon = 0
        fun next(): Int { var shift = 0; var v = 0; while (true) { val b = s[i++].code - 63; v = v or ((b and 31) shl shift); shift += 5; if (b < 32) break }; return if (v and 1 != 0) (v shr 1).inv() else v shr 1 }
        while (i < s.length) { lat += next(); lon += next(); out += doubleArrayOf(lon / 1e6, lat / 1e6) }
        return out
    }

    private suspend fun osrm(from: Location, to: Place): Route {
        val o = try { get("https://$osrmHost/route/v1/driving/${f(from.longitude, 5)},${f(from.latitude, 5)};${f(to.lon, 5)},${f(to.lat, 5)}?overview=full&geometries=geojson") } catch (e: HttpError) { throw if ("NoRoute" in e.body || "NoSegment" in e.body) NoRoute() else e }
        // The router moves unreachable points to the nearest connected road, even on another continent.
        val ends = o.getJSONArray("waypoints")
        if (!(0 until ends.length()).all { ends.getJSONObject(it).getDouble("distance") < 5000 }) throw NoRoute()
        val r = o.getJSONArray("routes").getJSONObject(0)
        val c = r.getJSONObject("geometry").getJSONArray("coordinates")
        return Route(to, (0 until c.length()).map { c.getJSONArray(it).let { p -> doubleArrayOf(p.getDouble(0), p.getDouble(1)) } }, r.getDouble("distance"), r.getDouble("duration"))
    }
}
