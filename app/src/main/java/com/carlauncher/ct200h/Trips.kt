package com.carlauncher.ct200h

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Runs a network call; null when it fails. */
private suspend fun <T> attempt(block: suspend () -> T?): T? = try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

private fun MainActivity.fuelWarning(r: Route): String? {
    val range = app.fuel.range ?: return null
    return if (prefs.sayFuel && r.meters > range * .9) "Your fuel may not last for this trip. You have about ${app.fuel.spoken(range)} left." else null
}

/** Draws the route to a place. Returns a message when that is not possible. */
suspend fun MainActivity.routeTo(place: Place, speakWarning: Boolean = true): String? {
    val from = drive.location ?: return "Waiting for GPS"
    val r = attempt { Net.route(from, place) } ?: return if (links.online) "No driving route found" else "Routes need an internet connection"
    route = r; overlay = Overlay.NONE
    fuelWarning(r)?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show(); if (speakWarning) speaker.say(it) }
    return null
}

suspend fun MainActivity.openBookmark(b: Bookmark) {
    if (b.place == null) { editing = b; overlay = Overlay.BOOKMARK; return }
    routeTo(b.place)?.let { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() }
}

fun MainActivity.startListening() {
    if (!listener.available) { Toast.makeText(this, "Voice search needs a speech app, such as Google, on this head unit", Toast.LENGTH_LONG).show(); return }
    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) askMic.launch(Manifest.permission.RECORD_AUDIO)
    else listener.start()
}

/** Sets the destination from a spoken phrase, answering out loud. */
suspend fun MainActivity.goToSpoken(spoken: String) {
    val words = destinationIn(spoken)
    if (words.isEmpty()) return
    val saved = bookmarks.named(words)
    val unset = bookmarks.all.find { it.place == null && it.name.equals(words, true) }
    if (saved == null && unset != null) { editing = unset; overlay = Overlay.BOOKMARK; speaker.say("${unset.name} has no address yet"); return }
    val here = drive.location
    val place = saved?.place ?: attempt { Net.search(words, here).let { l -> l.firstOrNull { here == null || it.metersTo(here) < 300_000 } ?: l.firstOrNull() } }
    val name = saved?.name ?: place?.name
    val problem = if (place == null) (if (links.online) "I couldn't find $words" else "Voice search needs an internet connection") else routeTo(place, speakWarning = false)
    if (problem != null) { speaker.say(problem); searchText = words; overlay = Overlay.SEARCH; return }
    speaker.say("Route to $name, ${((route?.seconds ?: 0.0) / 60).roundToInt().coerceAtLeast(1)} minutes. ${route?.let { fuelWarning(it) }.orEmpty()}")
    if (prefs.voiceStarts) { delay(if (route?.let { fuelWarning(it) } != null) 8000 else 3500); place?.let(::navigate) }
}

/** Greets the driver, waiting a little for the internet: hotspots connect some time after the car starts. */
suspend fun MainActivity.greet(waitMs: Long = 40_000) {
    val until = SystemClock.elapsedRealtime() + waitMs
    var w: Weather? = null; var city: String? = null; var place: String? = null
    while (true) {
        drive.location?.let { l ->
            w = w ?: attempt { Net.weather(l) }
            city = city ?: attempt { Net.town(l) }?.substringBefore(',')
            place = place ?: bookmarks.near(l)?.let { if (it.mark == Mark.HOME) "at home" else "at ${it.name}" } ?: attempt { Net.placeAt(l)?.let { "${if (it.isStreet) "on" else "at"} ${it.name}" } }
        }
        if ((w != null && city != null && place != null) || SystemClock.elapsedRealtime() > until || (w != null && SystemClock.elapsedRealtime() > until - waitMs + 8000)) break
        delay(2000)
    }
    w?.let { weather = it }
    val sentence = w?.let {
        val t = (if (prefs.fahrenheit) it.celsius * 9 / 5 + 32 else it.celsius).roundToInt()
        val d = it.description
        "${city?.let { c -> "$c weather" } ?: "The weather"} is $t degrees ${if ("rain" in d && d != "raining" || d == "thunderstorms") "with" else "and"} $d."
    }
    val text = listOfNotNull("Welcome ${prefs.name}.", sentence, place?.let { "You are $it." }, if (app.fuel.low && prefs.sayFuel) "Fuel is low, about ${app.fuel.spoken(app.fuel.range!!)} left." else null, "Enjoy your ride.").joinToString(" ")
    greeting = text
    if (prefs.speak) speaker.say(text)
}
