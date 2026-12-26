package com.carlauncher.ct200h

import android.content.Context
import android.location.Location
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.concurrent.thread

enum class Mark(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Rounded.Home), WORK("Work", Icons.Rounded.Work), HOTEL("Hotel", Icons.Rounded.Hotel),
    GYM("Gym", Icons.Rounded.FitnessCenter), SCHOOL("School", Icons.Rounded.School), SHOP("Shop", Icons.Rounded.ShoppingCart),
    FOOD("Food", Icons.Rounded.Restaurant), FUEL("Fuel", Icons.Rounded.LocalGasStation), FAMILY("Family", Icons.Rounded.Favorite), OTHER("Other", Icons.Rounded.Star),
}

/** [place] is null until the user sets an address. */
data class Bookmark(val id: String, val name: String, val mark: Mark, val place: Place?)

class Bookmarks(context: Context) {
    private val sp = context.getSharedPreferences("bookmarks", Context.MODE_PRIVATE)
    var all by mutableStateOf(load()); private set

    fun save(b: Bookmark) { store(if (all.any { it.id == b.id }) all.map { if (it.id == b.id) b else it } else all + b) }
    fun delete(b: Bookmark) = store(all.filter { it.id != b.id })
    fun blank(place: Place? = null) = Bookmark(UUID.randomUUID().toString(), "", Mark.OTHER, place)

    fun near(l: Location) = all.filter { it.place != null }.map { it to it.place!!.metersTo(l) }.filter { it.second < 150 }.minByOrNull { it.second }?.first
    fun named(words: String) = words.trim().lowercase().removePrefix("my ").removePrefix("the ").let { w -> all.find { it.place != null && it.name.trim().lowercase() == w } }

    private fun load(): List<Bookmark> {
        val s = sp.getString("list", null) ?: return listOf(Mark.HOME, Mark.WORK, Mark.HOTEL).map { Bookmark(it.name, it.label, it, null) }
        return runCatching {
            val a = JSONArray(s)
            (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
                Bookmark(o.getString("id"), o.getString("name"), Mark.entries.find { it.name == o.getString("mark") } ?: Mark.OTHER, o.optJSONObject("place")?.let(::placeOf))
            }
        }.getOrDefault(emptyList())
    }

    private fun store(l: List<Bookmark>) {
        all = l
        sp.edit().putString("list", JSONArray(l.map { b -> JSONObject().put("id", b.id).put("name", b.name).put("mark", b.mark.name).apply { b.place?.let { put("place", it.json()) } } }).toString()).apply()
    }
}

fun Place.json(): JSONObject = JSONObject().put("name", name).put("detail", detail).put("lat", lat).put("lon", lon)
fun placeOf(o: JSONObject) = Place(o.getString("name"), o.getString("detail"), o.getDouble("lat"), o.getDouble("lon"))
fun Place.metersTo(l: Location) = FloatArray(1).also { Location.distanceBetween(lat, lon, l.latitude, l.longitude, it) }[0]

/** The active route, kept through restarts until arrival or until it is cleared. */
class RouteStore(context: Context) {
    private val file = File(context.filesDir, "route.json")
    var current by mutableStateOf(load()); private set

    fun set(r: Route?) {
        current = r
        thread { synchronized(this) {
            if (r == null) file.delete()
            else file.writeText(JSONObject().put("place", r.place.json()).put("m", r.meters).put("s", r.seconds).put("points", JSONArray(r.points.map { JSONArray(it.toList()) })).toString())
        } }
    }

    fun onLocation(l: Location) { current?.let { if (it.place.metersTo(l) < 60) set(null) } }

    private fun load(): Route? = runCatching {
        val o = JSONObject(file.readText()); val a = o.getJSONArray("points")
        Route(placeOf(o.getJSONObject("place")), (0 until a.length()).map { a.getJSONArray(it).let { p -> doubleArrayOf(p.getDouble(0), p.getDouble(1)) } }, o.getDouble("m"), o.getDouble("s"))
    }.getOrNull()
}
