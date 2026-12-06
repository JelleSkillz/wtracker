package be.jellepauwels.wtracker.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapCoverageTest {
    /** A straight line going south from Brussels, a point every 100 m (about 0.0009° latitude). */
    private fun line(km: Double): List<RoutePoint> {
        val n = (km * 10).toInt()
        return (0..n).map { i -> RoutePoint(50.85 - i * 0.000899, 4.35, null, i * 100.0) }
    }

    private val square = Region("test", "Test", "Test", listOf(listOf(
        doubleArrayOf(4.0, 49.0), doubleArrayOf(5.0, 49.0), doubleArrayOf(5.0, 50.0), doubleArrayOf(4.0, 50.0), doubleArrayOf(4.0, 49.0),
    )))

    @Test
    fun samplesEvery500m() {
        val samples = MapCoverage.samples(line(2.0))
        assertEquals(listOf(0.0, 500.0, 1000.0, 1500.0, 2000.0), samples.map { it.distanceM })
    }

    @Test
    fun everythingCovered() {
        val result = MapCoverage.check(line(5.0), { _, _, _ -> true }, { _, _ -> null })
        assertTrue(result.complete)
    }

    @Test
    fun missingPartIsCountedPerRegion() {
        // Map only north of 50.83° latitude.
        val (_, yLimit) = MapCoverage.tile(50.83, 4.35, MapCoverage.ZOOM)
        val result = MapCoverage.check(line(10.0), { _, _, y -> y < yLimit }, { lat, lon -> square.takeIf { it.contains(lat, lon) } })
        assertFalse(result.complete)
        assertTrue(result.missingKm > 3.0)
        assertNull(result.regions.single().first) // 50.8 is north of the square: unknown region
    }

    @Test
    fun pointInRegion() {
        assertTrue(square.contains(49.5, 4.5))
        assertFalse(square.contains(50.5, 4.5))
    }
}
