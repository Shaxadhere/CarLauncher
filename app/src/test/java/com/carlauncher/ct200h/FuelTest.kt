package com.carlauncher.ct200h

import org.junit.Assert.*
import org.junit.Test

class FuelTest {
    private var t = 0L
    private fun fill(l: Double, km: Double, full: Boolean = true, odoKm: Double? = null) = Fill(++t, l, null, full, km * 1000, odoKm?.times(1000))
    private fun l100(x: Tank) = x.use * 100_000

    @Test fun nothingMeasuredUntilTwoFullTanks() {
        assertTrue(FuelMath.tanks(listOf(fill(40.0, 700.0))).isEmpty())
        assertEquals(5.6, FuelUnit.L_100.economy(FuelMath.use(emptyList())), .01)
        val one = FuelMath.tanks(listOf(fill(40.0, 9.0), fill(30.0, 600.0)))
        assertEquals(5.0, l100(one.single()), 1e-6)
    }

    @Test fun partFillsCountTowardsTheNextFullTank() {
        val x = FuelMath.tanks(listOf(fill(40.0, 0.0), fill(10.0, 300.0, full = false), fill(20.0, 300.0)))
        assertEquals(5.0, l100(x.single()), 1e-6)
    }

    @Test fun odometerBeatsGps() {
        val x = FuelMath.tanks(listOf(fill(40.0, 0.0, odoKm = 100_000.0), fill(30.0, 350.0, odoKm = 100_600.0)))
        assertEquals(5.0, l100(x.single()), 1e-6)
    }

    @Test fun implausibleTanksAreLeftOut() {
        val x = FuelMath.tanks(listOf(fill(40.0, 0.0), fill(40.0, 20.0), fill(30.0, 600.0), fill(1.0, 600.0)))
        assertEquals(5.0, l100(x.single()), 1e-6)
    }

    @Test fun averageIsWeightedAndUsesFiveTanks() {
        val x = FuelMath.tanks(listOf(fill(40.0, 0.0), fill(60.0, 400.0)) + List(4) { fill(20.0, 400.0) } + fill(8.0, 100.0))
        assertEquals((4 * 20 + 8) / (4 * 400 + 100.0) * 100, FuelMath.use(x) * 100_000, 1e-6)
    }

    @Test fun deletingKeepsTheDistance() {
        val a = fill(40.0, 100.0); val b = fill(5.0, 200.0); val c = fill(30.0, 300.0)
        assertEquals(500_000.0, FuelMath.without(listOf(a, b, c), b).first.last().meters, 1e-6)
        val (rest, back) = FuelMath.without(listOf(a, b, c), c); assertEquals(2, rest.size); assertEquals(300_000.0, back, 1e-6)
    }

    @Test fun suggestedAmounts() {
        assertEquals(listOf(10, 15, 20, 25, 30), FuelMath.amounts(45f)); assertEquals(listOf(10, 15, 20), FuelMath.amounts(20f))
        assertFalse(FuelMath.fills(10.0, 10.0, 45f)); assertFalse(FuelMath.fills(null, 30.0, 45f)); assertTrue(FuelMath.fills(30.0, 15.0, 45f))
    }

    @Test fun units() {
        val use = 5.6e-5 // 5.6 L/100 km
        assertEquals(17.86, FuelUnit.KM_L.economy(use), .01); assertEquals(5.6, FuelUnit.L_100.economy(use), 1e-9)
    }
}
