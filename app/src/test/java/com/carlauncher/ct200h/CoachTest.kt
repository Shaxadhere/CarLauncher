package com.carlauncher.ct200h

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class CoachTest {
    private fun run(seconds: Int, mood: Mood = Mood.FUNNY, coach: Coach = Coach(), from: Int = 0, now: (Int) -> CarNow) =
        (from until from + seconds).mapNotNull { s -> coach.next(now(s), mood, true, true, true)?.let { s to it.text } }
    private fun car(s: Int, over: Boolean = false, light: Light = Light.DAY, lights: Boolean? = false, turn: Int = 0, rain: Boolean = false, moving: Boolean = true) = CarNow(1_000_000L + s * 1000L, moving, over, light, lights, turn, rain)

    @Test fun indicatorsSpokenOncePerUse() = assertEquals(listOf(5 to "Moving left", 20 to "Moving right"),
        run(40) { car(it, turn = if (it in 5..12) 1 else if (it in 20..30) 2 else 0) })

    @Test fun speedingIsSustainedSpacedAndNeverRepeatsBackToBack() {
        val said = run(600) { car(it, over = true) }
        assertEquals(3, said.first().first); assertTrue(said.zipWithNext().all { (a, b) -> b.first - a.first >= 60 && a.second != b.second })
        assertTrue(run(20) { car(it, over = it % 4 < 2) }.isEmpty())
    }

    @Test fun nightWithoutLights() {
        val said = run(400) { car(it, light = Light.NIGHT) }
        assertEquals(listOf(10, 190, 370), said.map { it.first }); assertTrue("Turn your lights on" in said[0].second)
        assertEquals(1, run(4000) { car(it, light = Light.NIGHT, lights = null) }.size)
        assertTrue(run(400) { car(it, light = Light.NIGHT, lights = true) }.isEmpty())
        assertTrue(run(400) { car(it, light = Light.NIGHT, moving = false) }.isEmpty())
    }

    @Test fun dayWithLights() {
        assertEquals(1, run(2000) { car(it, lights = true) }.size)
        assertTrue(run(2000) { car(it, lights = true, rain = true) }.isEmpty())
        assertTrue(run(300) { car(it, lights = it in 10..50) }.isEmpty()) // tunnel
        assertTrue(run(2000) { car(it, lights = null) }.isEmpty())
    }

    @Test fun sun() {
        fun at(t: String, lat: Double, lon: Double) = Coach.lightAt(lat, lon, Instant.parse(t).toEpochMilli())
        assertEquals(Light.DAY, at("2026-12-26T20:00:00Z", 37.4, -122.1)); assertEquals(Light.NIGHT, at("2026-12-27T03:00:00Z", 37.4, -122.1))
        assertEquals(Light.TWILIGHT, at("2026-12-27T01:00:00Z", 37.4, -122.1)) // sunset is 16:56 local
        assertEquals(Light.DAY, at("2026-06-21T12:00:00Z", 51.5, 0.0)); assertEquals(Light.NIGHT, at("2026-06-21T00:00:00Z", 51.5, 0.0))
    }

    @Test fun frames() {
        fun f(s: String) = ToyotaFrames.parse(s)!!
        assertEquals(1, ToyotaFrames.turn(f("6140000001000000000"))); assertEquals(2, ToyotaFrames.turn(f("6140000002000000000")))
        assertEquals(0, ToyotaFrames.turn(f("6140000003000000000"))); assertEquals(0, ToyotaFrames.turn(f("6140000001800000000")))
        assertEquals(true, ToyotaFrames.headlights(f("6220000002000000000"))); assertEquals(false, ToyotaFrames.headlights(f("6220000009000000000")))
        assertNull(ToyotaFrames.parse("BUFFER FULL")); assertNull(ToyotaFrames.turn(f("6220000002000000000")))
    }
}
