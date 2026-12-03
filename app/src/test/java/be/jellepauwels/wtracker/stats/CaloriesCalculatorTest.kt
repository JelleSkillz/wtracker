package be.jellepauwels.wtracker.stats

import org.junit.Assert.assertEquals
import org.junit.Test

class CaloriesCalculatorTest {

    /** [seconds] points, 1 per second, at [kmh], starting at [start]. */
    private fun walk(seconds: Int, kmh: Double, start: Long = 0): List<StatsPoint> {
        val step = kmh / 3.6
        return List(seconds) { i ->
            val d = i * step
            StatsPoint(start + i * 1000L, 51.0 + d / 111_195.0, 4.4, if (i == 0) 0.0 else step)
        }
    }

    @Test
    fun metFollowsTheTable() {
        assertEquals(2.8, CaloriesCalculator.met(3.0), 0.001)
        assertEquals(3.5, CaloriesCalculator.met(5.0), 0.001)
        assertEquals(5.0, CaloriesCalculator.met(6.5), 0.001)
        assertEquals(4.25, CaloriesCalculator.met(5.75), 0.001)
    }

    @Test
    fun oneHourAtFiveKmhForSeventyKg() {
        val points = walk(3600, 5.0)
        val kcal = CaloriesCalculator.compute(listOf(Run(0, 3_599_000)), points, 3_600_000, Body(70.0), 0.0)
        assertEquals(3.5 * 70, kcal, 6.0) // 245 kcal
    }

    @Test
    fun backpackAndClimbAddEnergy() {
        val points = walk(3600, 5.0)
        val runs = listOf(Run(0, 3_599_000))
        val flat = CaloriesCalculator.compute(runs, points, 3_600_000, Body(70.0, 10.0), 0.0)
        val hilly = CaloriesCalculator.compute(runs, points, 3_600_000, Body(70.0, 10.0), 300.0)
        assertEquals(3.5 * 80, flat, 7.0)
        // 80 kg x 300 m x 9.81 / 0.25 / 4184 = 225 kcal extra
        assertEquals(225.1, hilly - flat, 0.5)
    }

    @Test
    fun standingStillCountsAsRest() {
        // 30 minutes on a bench
        val points = List(1800) { StatsPoint(it * 1000L, 51.0, 4.4, 0.0) }
        val kcal = CaloriesCalculator.compute(listOf(Run(0, 1_799_000)), points, 1_800_000, Body(70.0), 0.0)
        assertEquals(1.3 * 70 * 0.5, kcal, 3.0) // 45.5 kcal
    }
}
