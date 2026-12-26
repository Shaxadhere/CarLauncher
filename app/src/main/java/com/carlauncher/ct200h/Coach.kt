package com.carlauncher.ct200h

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class Mood(val label: String) { FUNNY("Funny"), CHILL("Chill"), SERIOUS("Serious") }
enum class Light { DAY, TWILIGHT, NIGHT }

/** What the car is doing right now. [lightsOn] is null when nothing can tell us. */
class CarNow(val time: Long, val moving: Boolean, val over: Boolean, val light: Light?, val lightsOn: Boolean?, val turn: Int, val poorVisibility: Boolean)

/** Decides what to say while driving. No Android code, so the timing rules can be unit tested. */
class Coach(private val random: Random = Random.Default) {
    class Line(val text: String)

    private var turn = 0
    private var overSince = 0L
    private var lastSpeeding = NEVER
    private var lastPhrase = ""
    private var nightSince = 0L
    private var lastNight = NEVER
    private var dayLitSince = 0L
    private var dayTold = false

    fun next(n: CarNow, mood: Mood, speeding: Boolean, lights: Boolean, indicators: Boolean): Line? {
        val turned = n.turn != turn && n.turn in 1..2
        turn = n.turn
        if (turned && indicators) return Line(if (n.turn == 1) "Moving left" else "Moving right")

        if (!n.over) overSince = 0 else {
            if (overSince == 0L) overSince = n.time
            if (speeding && n.time - overSince >= 3_000 && n.time - lastSpeeding >= 60_000) {
                lastSpeeding = n.time
                lastPhrase = PHRASES.getValue(mood).filter { it != lastPhrase }.random(random)
                return Line(lastPhrase)
            }
        }

        // Unknown lights get one gentle reminder a night; lights known to be off get repeated ones.
        if (n.light == Light.NIGHT && n.moving && n.lightsOn != true) {
            if (nightSince == 0L) nightSince = n.time
            val wait = if (n.lightsOn == false) 180_000L else Long.MAX_VALUE
            if (lights && n.time - nightSince >= 10_000 && (lastNight == NEVER || n.time - lastNight >= wait)) {
                lastNight = n.time
                return Line(if (n.lightsOn == false) "It's night time. Turn your lights on to increase visibility." else "It's night time. Make sure your lights are on.")
            }
        } else {
            nightSince = 0
            if (n.light == Light.DAY || n.lightsOn == true) lastNight = NEVER
        }

        // A minute's patience, so tunnels and car parks don't trigger it. Rain and fog are good reasons for lights.
        if (n.light == Light.DAY && n.lightsOn == true && n.moving && !n.poorVisibility) {
            if (dayLitSince == 0L) dayLitSince = n.time
            if (lights && !dayTold && n.time - dayLitSince >= 60_000) { dayTold = true; return Line("It's daytime and your lights are on. You can switch them off.") }
        } else {
            dayLitSince = 0
            if (n.lightsOn == false) dayTold = false
        }
        return null
    }

    companion object {
        private const val NEVER = Long.MIN_VALUE / 2
        val PHRASES = mapOf(
            Mood.FUNNY to listOf(
                "Okay, we are speeding...", "Easy there, this is a hybrid, not a rocket.", "Are we late, or just excited?", "The speed limit called. It misses you.",
                "I didn't see anything. But that camera might have.", "Slow down, the snacks are sliding.", "Somewhere, a traffic cop just smiled.",
                "Fuel economy has left the chat.", "Fast and curious, are we? Let's ease off.", "My circuits are sweating. Ease off a little.",
                "Your insurance company just felt a chill.", "Save some road for the others.",
            ),
            Mood.CHILL to listOf(
                "We're going a bit fast. No rush.", "Ease off, enjoy the view.", "Smooth and steady gets us there.", "Deep breath, lighter foot.",
                "The road isn't going anywhere. Take it easy.", "Let's glide for a while.",
            ),
            Mood.SERIOUS to listOf("You are over your speed limit.", "Please slow down.", "Speed is too high. Reduce your speed.", "Check your speed."),
        )

        /** Height of the sun in degrees, good to about half a degree. Works offline. */
        fun sunHeight(lat: Double, lon: Double, utcMillis: Long): Double {
            val d = utcMillis / 86_400_000.0 - 10957.5 // days since 1 Jan 2000, noon
            val g = Math.toRadians(357.529 + 0.98560028 * d)
            val l = Math.toRadians(280.459 + 0.98564736 * d + 1.915 * sin(g) + 0.020 * sin(2 * g))
            val e = Math.toRadians(23.439)
            val dec = asin(sin(e) * sin(l)); val ra = Math.atan2(cos(e) * sin(l), cos(l))
            val hour = Math.toRadians(280.46061837 + 360.98564736629 * d + lon) - ra
            val la = Math.toRadians(lat)
            return Math.toDegrees(asin(sin(la) * sin(dec) + cos(la) * cos(dec) * cos(hour)))
        }

        fun lightAt(lat: Double, lon: Double, utcMillis: Long) = sunHeight(lat, lon, utcMillis).let { if (it > 3) Light.DAY else if (it < -4) Light.NIGHT else Light.TWILIGHT }
    }
}
