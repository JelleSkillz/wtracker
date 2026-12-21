package be.jellepauwels.wtracker.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RouteBearingTest {
    @Test
    fun compassDirections() {
        assertEquals(0.0, RouteMath.bearing(51.0, 4.0, 51.1, 4.0), 0.5)
        assertEquals(90.0, RouteMath.bearing(51.0, 4.0, 51.0, 4.1), 0.5)
        assertEquals(180.0, RouteMath.bearing(51.0, 4.0, 50.9, 4.0), 0.5)
        assertEquals(270.0, RouteMath.bearing(51.0, 4.0, 51.0, 3.9), 0.5)
    }

    @Test
    fun startLooksAheadFortyMetres() {
        // First 10 m east (a GPS wobble), then north: the arrow follows the real start, north-east-ish.
        val points = listOf(
            RoutePoint(51.0, 4.0, null, 0.0),
            RoutePoint(51.0, 4.00014, null, 10.0),
            RoutePoint(51.0009, 4.00014, null, 110.0),
        )
        assertEquals(6.0, RouteMath.startBearing(points)!!, 3.0)
        assertNull(RouteMath.startBearing(points.take(1)))
    }
}
