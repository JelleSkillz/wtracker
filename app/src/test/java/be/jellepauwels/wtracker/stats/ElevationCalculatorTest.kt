package be.jellepauwels.wtracker.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin
import kotlin.random.Random

class ElevationCalculatorTest {

    /** A walk of [count] points, 1 per second, 1.2 m apart, height from [height] (distance -> m). */
    private fun walk(count: Int, start: Long = 0, step: Double = 1.2, height: (Double) -> Double?): List<StatsPoint> =
        List(count) { i ->
            val d = i * step
            StatsPoint(start + i * 1000L, 51.0 + d / 111_195.0, 4.4, if (i == 0) 0.0 else step, height(d))
        }

    private val noise = Random(42)
    private fun wobble(amplitude: Double) = (noise.nextDouble() * 2 - 1) * amplitude

    @Test
    fun flatWalkWithNoiseHasAlmostNoClimb() {
        val points = walk(3000) { 10.0 + wobble(1.5) } // 3.6 km on flat ground, ±1.5 m wobble
        val stats = ElevationCalculator.stats(listOf(Run(0)), points)
        assertTrue("ascent ${stats.ascentM}", stats.ascentM < 3.0)
        assertTrue("descent ${stats.descentM}", stats.descentM < 3.0)
    }

    @Test
    fun oneSlopeUp() {
        // 1.2 km from 100 m to 220 m, then 600 m flat
        val points = walk(1500) { d -> if (d < 1200) 100 + d * 0.1 else 220.0 }.map {
            it.copy(elevation = it.elevation!! + wobble(1.0))
        }
        val stats = ElevationCalculator.stats(listOf(Run(0)), points)
        assertEquals(120.0, stats.ascentM, 6.0)
        assertTrue("descent ${stats.descentM}", stats.descentM < 3.0)
        assertEquals(220.0, stats.maxM!!, 3.0)
        assertEquals(100.0, stats.minM!!, 3.0)
    }

    @Test
    fun upAndDownThreeTimes() {
        // Three hills of 40 m over 3.6 km
        val points = walk(3000) { d -> 50 + 20 * (1 - kotlin.math.cos(d / 1200.0 * 2 * Math.PI)) }
        val stats = ElevationCalculator.stats(listOf(Run(0)), points)
        assertEquals(120.0, stats.ascentM, 8.0)
        assertEquals(120.0, stats.descentM, 8.0)
    }

    @Test
    fun smallBumpsBelowTheThresholdDoNotCount() {
        val points = walk(2000) { d -> 30 + 1.0 * sin(d / 20.0) }
        val stats = ElevationCalculator.stats(listOf(Run(0)), points)
        assertEquals(0.0, stats.ascentM, 0.001)
    }

    @Test
    fun heightJumpAcrossACarRideDoesNotCount() {
        // Walk on 100 m, drive (no points), walk on 300 m
        val first = walk(300) { 100.0 }
        val second = walk(300, start = 1_000_000) { 300.0 }
        val runs = listOf(Run(0, 299_000, RunEnd.Vehicle), Run(1_000_000))
        val stats = ElevationCalculator.stats(runs, first + second)
        assertEquals(0.0, stats.ascentM, 0.001)
        assertEquals(300.0, stats.maxM!!, 0.001)
    }

    @Test
    fun pointsWithoutHeightAreSkipped() {
        val points = walk(1000) { d -> if (d.toInt() % 10 == 0) null else 10 + d * 0.05 }
        val stats = ElevationCalculator.stats(listOf(Run(0)), points)
        assertEquals(60.0, stats.ascentM, 5.0)
        val profile = ElevationCalculator.profile(listOf(Run(0)), points)
        assertTrue(profile.size < points.size)
    }
}
