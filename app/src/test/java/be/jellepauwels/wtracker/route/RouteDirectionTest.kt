package be.jellepauwels.wtracker.route

import be.jellepauwels.wtracker.stats.ProfilePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteDirectionTest {

    // Straight north route, ~2224 m long.
    private val straightRoute = RouteMath.points(
        listOf(
            listOf(
                GpxPoint(50.000, 5.0),
                GpxPoint(50.005, 5.0),
                GpxPoint(50.010, 5.0),
                GpxPoint(50.015, 5.0),
                GpxPoint(50.020, 5.0),
            ),
        ),
    ) { null }

    // Square loop (~4.4 km): north -> east -> south -> west back to start.
    private val loopRoute = RouteMath.points(
        listOf(
            listOf(
                GpxPoint(50.000, 5.000),
                GpxPoint(50.010, 5.000),
                GpxPoint(50.010, 5.015),
                GpxPoint(50.000, 5.015),
                GpxPoint(50.000, 5.000),
            ),
        ),
    ) { null }

    @Test
    fun reverseFlipsPointsAndDistances() {
        val reversed = RouteMath.reverse(straightRoute)
        assertEquals(straightRoute.size, reversed.size)
        assertEquals(0.0, reversed.first().distanceM, 0.01)
        assertEquals(straightRoute.last().distanceM, reversed.last().distanceM, 0.01)
        assertEquals(straightRoute.last().lat, reversed.first().lat, 0.0)
        assertEquals(straightRoute.first().lat, reversed.last().lat, 0.0)

        // Progress at 50.005 is 556 m forward, so 1668 m in reverse.
        val forward = RouteMath.progress(straightRoute, 50.005, 5.0)!!
        val backward = RouteMath.progress(reversed, 50.005, 5.0)!!
        assertEquals(forward.remainingM, backward.doneM, 1.0)
        assertEquals(forward.doneM, backward.remainingM, 1.0)
    }

    @Test
    fun reverseProfileMirrorsLeftToRight() {
        val profile = listOf(
            ProfilePoint(0.0, 100.0),
            ProfilePoint(300.0, 250.0),
            ProfilePoint(1000.0, 150.0),
        )
        val flipped = RouteMath.reverseProfile(profile, 1000.0)
        assertEquals(
            listOf(
                ProfilePoint(0.0, 150.0),
                ProfilePoint(700.0, 250.0),
                ProfilePoint(1000.0, 100.0),
            ),
            flipped,
        )
    }

    @Test
    fun detectsForwardAndReverseWalking() {
        val forwardWalk = listOf(
            50.001 to 5.0,
            50.002 to 5.0,
            50.003 to 5.0,
            50.004 to 5.0,
        )
        assertFalse(RouteMath.isReversed(straightRoute, forwardWalk))
        assertTrue(RouteMath.isReversed(straightRoute, forwardWalk.reversed()))
    }

    @Test
    fun detectsReverseOnLoopDespiteStartEndWrap() {
        // Starts right at the loop start (50.000, 5.000) and walks east (the last segment in reverse).
        val reverseLoopWalk = listOf(
            50.000 to 5.000,
            50.000 to 5.001,
            50.000 to 5.002,
            50.000 to 5.003,
            50.000 to 5.004,
        )
        assertTrue(RouteMath.isReversed(loopRoute, reverseLoopWalk))
    }

    @Test
    fun keepsCurrentDirectionBelowThreshold() {
        // Only ~22 m of movement: below threshold, so keeps currentlyReversed.
        val tinyWalk = listOf(50.0050 to 5.0, 50.0048 to 5.0)
        assertFalse(RouteMath.isReversed(straightRoute, tinyWalk, currentlyReversed = false))
        assertTrue(RouteMath.isReversed(straightRoute, tinyWalk, currentlyReversed = true))
    }

    @Test
    fun ignoresOffRoutePoints() {
        val walk = listOf(
            50.010 to 5.050, // far off-route
            50.008 to 5.000,
            50.006 to 5.000,
            50.004 to 5.000,
            50.015 to 5.050, // far off-route
        )
        assertTrue(RouteMath.isReversed(straightRoute, walk))
    }

    @Test
    fun remainingEstimateUsesOwnWalkingPaceAfter500m() {
        val profile = listOf(ProfilePoint(0.0, 100.0), ProfilePoint(10_000.0, 300.0))
        // 5 km remaining at 4.0 km/h walking average = 1 h 15 min.
        val ms = RouteMath.remainingEstimateMs(
            totalDistanceM = 10_000.0,
            doneM = 5_000.0,
            profile = profile,
            walkedDistanceM = 5_000.0,
            walkingAverageKmh = 4.0,
        )
        assertEquals(75 * 60_000L, ms)
    }

    @Test
    fun remainingEstimateFallsBackToRoutePaceAndClimbEarlyOn() {
        val profile = listOf(
            ProfilePoint(0.0, 100.0),
            ProfilePoint(4_500.0, 200.0),
            ProfilePoint(9_000.0, 400.0),
        )
        // Before 500 m walked: 9 km at 4.5 km/h (2 h) + 300 m climb (30 min) = 150 min.
        val ms = RouteMath.remainingEstimateMs(
            totalDistanceM = 9_000.0,
            doneM = 0.0,
            profile = profile,
            walkedDistanceM = 100.0,
            walkingAverageKmh = 0.0,
        )
        assertEquals(150 * 60_000L, ms)
        assertEquals(0L, RouteMath.remainingEstimateMs(9_000.0, 9_100.0, profile, 9_000.0, 4.0))
    }
}
