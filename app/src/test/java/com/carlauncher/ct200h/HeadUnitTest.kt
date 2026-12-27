package com.carlauncher.ct200h

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class HeadUnitTest {
    @Test fun lightsNeedProofBeforeOffIsBelieved() {
        val v = LightVote()
        assertNull(v.lights(mapOf("car_mode" to false))); assertFalse(v.proven)
        assertEquals(true, v.lights(mapOf("car_mode" to true))); assertTrue(v.proven)
        assertEquals(false, v.lights(mapOf("car_mode" to false)))
        assertEquals(false, LightVote(v.seen).lights(mapOf("car_mode" to false))) // remembered after a restart
    }

    @Test fun aStuckSignalLosesToAWorkingOne() {
        val v = LightVote()
        v.lights(mapOf("Headlamp" to true, "fyt" to true))
        assertEquals(false, v.lights(mapOf("Headlamp" to true, "fyt" to false)))
        val dead = LightVote(); dead.lights(mapOf("car_mode" to false, "fyt" to true))
        assertEquals(false, dead.lights(mapOf("car_mode" to false, "fyt" to false))); assertEquals(true, dead.lights(mapOf("car_mode" to false, "fyt" to true)))
    }

    @Test fun lightKeys() {
        fun on(name: String, v: Int) = LightKeys.SETTINGS.first { it.name == name }.decode(v)
        assertEquals(true, on("mcu_no_source_device_state", 6)); assertEquals(false, on("mcu_no_source_device_state", 5))
        assertEquals(true, on("show_mode", 0)); assertNull(on("car_mode", 7))
    }

    @Test fun musicDoesNotFlicker() {
        val s = Steady()
        // One second on, two seconds off, over and over: always playing.
        assertTrue((0 until 60).all { s.playing(it % 3 == 0, it * 1000L) })
        assertFalse(s.playing(false, 70_000))
        assertTrue(s.playing(true, 71_000)); s.paused(71_100)
        assertFalse(s.playing(true, 72_000)); assertFalse(s.playing(false, 74_000)) // the sound fades out after pause
        s.pressedPlay(); assertTrue(s.playing(true, 74_100))
    }

    @Test fun bluetoothApps() {
        for (p in listOf("com.android.bluetooth", "com.syu.bt", "com.tw.bt", "com.microntek.btmusic", "com.hcn.bluetoothservice", "com.nwd.android.bt")) assertTrue(p, isBluetoothApp(p))
        for (p in listOf("com.spotify.music", "com.google.android.youtube", "com.bt.x.subtitles".replace("bt.", "btx."))) assertFalse(p, isBluetoothApp(p))
    }

    @Test fun packedLine() {
        // Google's published example, which has five decimals.
        val p = Net.polyline6("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(3, p.size); assertEquals(3.85, p[0][1], 1e-9); assertEquals(-12.02, p[0][0], 1e-9); assertEquals(4.3252, p[2][1], 1e-9)
    }

    private fun <T> race(vararg j: suspend () -> T) = runBlocking { firstOf(100, CoroutineScope(Dispatchers.IO), j.toList()) }
    @Test fun secondServerTakesOver() {
        assertEquals(0 to "a", race<String>({ "a" }, { "b" }))
        assertEquals(1 to "b", race<String>({ error("down") }, { "b" }))
        assertEquals(1 to "b", race<String>({ delay(5000); "a" }, { "b" }))               // hangs, like broken IPv6
        assertEquals(0 to "a", race<String>({ delay(300); "a" }, { error("down") }))       // slow but fine
        assertThrows(NoRoute::class.java) { race<String>({ throw NoRoute() }, { error("too far") }) }
        assertThrows(IllegalStateException::class.java) { race<String>({ error("x") }, { error("y") }) }
    }
}
