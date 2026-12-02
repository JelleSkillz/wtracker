package be.jellepauwels.wtracker.stats

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class StatsCalculatorTest {

    /** Builds filtered points: one per second, walking east or standing still with a bit of wander. */
    private class Builder {
        val points = mutableListOf<StatsPoint>()
        var time = 0L
        private var east = 0.0
        private val random = Random(7)

        fun walk(seconds: Int, kmh: Double) = repeat(seconds) {
            time += 1000
            val step = kmh / 3.6
            east += step
            points += StatsPoint(time, 51.29, 4.49 + east / 69_600.0, step)
        }

        fun sit(seconds: Int) = repeat(seconds) {
            time += 1000
            val wander = random.nextDouble(-3.0, 3.0) / 69_600.0
            points += StatsPoint(time, 51.29, 4.49 + east / 69_600.0 + wander, 0.0)
        }

        fun skip(seconds: Int) {
            time += seconds * 1000L
        }
    }

    private val minute = 60_000L

    @Test
    fun steadyWalk() {
        val b = Builder()
        b.walk(600, 5.0)
        val s = StatsCalculator.compute(listOf(Run(0)), b.points, b.time)
        assertEquals(833.3, s.distanceM, 1.0)
        assertEquals(10 * minute, s.totalMs)
        assertEquals(10 * minute, s.movingMs)
        assertEquals(0, s.restCount)
        assertEquals(5.0, s.averageKmh, 0.05)
        assertEquals(5.0, s.walkingAverageKmh, 0.05)
        assertEquals(5.0, s.currentKmh, 0.2)
    }

    @Test
    fun fiveMinutesOnABench_isARestPause() {
        val b = Builder()
        b.walk(300, 5.0)
        b.sit(300)
        b.walk(300, 5.0)
        val s = StatsCalculator.compute(listOf(Run(0)), b.points, b.time)
        assertEquals(15 * minute, s.totalMs)
        assertEquals(1, s.restCount)
        assertEquals(5 * minute.toDouble(), s.restMs.toDouble(), 20_000.0)
        assertEquals(10 * minute.toDouble(), s.movingMs.toDouble(), 20_000.0)
        assertEquals(5.0, s.walkingAverageKmh, 0.2) // edges of the bench stop are a few seconds off
        assertEquals(833.3, s.distanceM, 1.0)
    }

    @Test
    fun shortStop_isNoRestPause() {
        val b = Builder()
        b.walk(300, 5.0)
        b.sit(70)
        b.walk(300, 5.0)
        val s = StatsCalculator.compute(listOf(Run(0)), b.points, b.time)
        assertEquals(0, s.restCount)
    }

    @Test
    fun manualPause_countsAsRestButNotAsTime() {
        val b = Builder()
        b.walk(300, 5.0)
        val pauseStart = b.time
        b.skip(600)
        val resume = b.time
        b.walk(300, 5.0)
        val runs = listOf(Run(0, pauseStart), Run(resume))
        val s = StatsCalculator.compute(runs, b.points, b.time)
        assertEquals(10 * minute, s.totalMs)
        assertEquals(1, s.restCount)
        assertEquals(10 * minute, s.restMs)
    }

    @Test
    fun vehiclePause_isNoRestAndNoTime() {
        val b = Builder()
        b.walk(300, 5.0)
        val carStart = b.time
        b.skip(900)
        val resume = b.time
        b.walk(300, 5.0)
        val runs = listOf(Run(0, carStart, RunEnd.Vehicle), Run(resume))
        val s = StatsCalculator.compute(runs, b.points, b.time)
        assertEquals(10 * minute, s.totalMs)
        assertEquals(0, s.restCount)
        assertEquals(5.0, s.averageKmh, 0.05)
    }

    @Test
    fun currentSpeed_followsTheLast30Seconds() {
        val b = Builder()
        b.walk(300, 3.0)
        b.walk(60, 6.0)
        val s = StatsCalculator.compute(listOf(Run(0)), b.points, b.time)
        assertEquals(6.0, s.currentKmh, 0.2)
    }
}
