package be.jellepauwels.wtracker.trackfilter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackFilterTest {

    @Test
    fun standingStill_addsNoDistance() {
        val t = TestTrack()
        t.stand(300, noiseM = 2.5)
        val run = runFilter(t.points)
        assertTrue("distance ${run.distance}", run.distance < 5)
    }

    @Test
    fun straightLine_matchesRealDistance() {
        val t = TestTrack()
        t.move(700, 1.4) // 980 m
        val run = runFilter(t.points)
        assertEquals(t.east, run.distance, t.east * 0.02)
    }

    @Test
    fun gpsNoise_staysWithinFivePercent() {
        val t = TestTrack()
        t.move(700, 1.4, noiseM = 2.0)
        val run = runFilter(t.points)
        assertEquals(t.east, run.distance, t.east * 0.05)
    }

    @Test
    fun poorAccuracyAtStart_doesNotCount() {
        val t = TestTrack()
        t.stand(30, accuracy = 24f, noiseM = 15.0) // GPS warming up
        t.move(300, 1.4)
        val run = runFilter(t.points)
        assertEquals(420.0, run.distance, 420 * 0.03)
    }

    @Test
    fun signalLossWithOneFalsePoint_distanceDoesNotJump() {
        val t = TestTrack()
        t.move(200, 1.4)
        t.noSignal(30, 1.4)
        t.falsePoint(2000.0)
        t.move(200, 1.4)
        val run = runFilter(t.points)
        // Walked about 600 m in total; the 2 km false point must never count.
        assertTrue("distance ${run.distance}", run.distance < t.east * 1.05)
        assertEquals(Flag.Outlier, run.flags[200])
    }

    @Test
    fun tunnel_plausibleGapCountsAsEstimated() {
        val t = TestTrack()
        t.move(150, 1.4)
        t.noSignal(60, 1.4) // 84 m without signal
        t.move(150, 1.4)
        val run = runFilter(t.points)
        assertEquals(t.east, run.distance, t.east * 0.03)
        assertTrue(run.flags.values.contains(Flag.Estimated))
    }

    @Test
    fun carRideInTheMiddle_doesNotCount() {
        val t = TestTrack()
        t.move(360, 1.4) // ~500 m walking
        val walkedBefore = t.east
        t.move(360, 13.9) // 5 km by car, 50 km/h
        val carEnd = t.east
        t.move(360, 1.4) // ~500 m walking
        val walked = walkedBefore + (t.east - carEnd)
        val run = runFilter(t.points)
        assertTrue(run.events.contains(FilterEvent.VehicleDetected))
        assertTrue(run.events.contains(FilterEvent.WalkingAgain))
        // After "Resume" the first minute at walking pace is not counted (it was still paused).
        assertEquals(walked, run.distance, walked * 0.15)
        assertTrue("distance ${run.distance}", run.distance < walked * 1.02)
    }

    @Test
    fun shortSpeedSpike_isNoVehicle() {
        val t = TestTrack()
        t.move(200, 1.4)
        t.glitch(5, 20.0) // a few seconds of jumpy GPS with a high speed
        t.move(200, 1.4)
        val run = runFilter(t.points)
        assertTrue(run.events.isEmpty())
        assertEquals(t.east, run.distance, t.east * 0.05)
    }

    @Test
    fun implausibleGap_splitsSegmentWithoutCountingJumpDistance() {
        val t = TestTrack()
        t.move(100, 1.4) // 140 m
        val walkedBefore = t.east
        t.noSignal(30, 15.0) // 450 m in 30 s = 54 km/h (> bridgeSpeedKmh)
        val afterJump = t.east
        t.move(100, 1.4) // 140 m
        val walked = walkedBefore + (t.east - afterJump)
        val filter = TrackFilter()
        var distance = 0.0
        var splitSeen = false
        for (p in t.points) {
            val r = filter.add(p)
            distance += r.distanceM
            if (r.newSegment && p.id > 0) splitSeen = true
        }
        assertTrue("expected a new segment after implausible gap", splitSeen)
        assertEquals(walked, distance, walked * 0.05)
    }

    @Test
    fun nullAccuracyAndDuplicateTimestamp_areHandledSafely() {
        val filter = TrackFilter()
        val missingAcc = filter.add(RawPoint(time = 1000, lat = 51.29, lon = 4.49, accuracy = null, speed = 1f))
        assertEquals(Flag.Outlier, missingAcc.flag)

        val first = filter.add(RawPoint(time = 2000, lat = 51.29, lon = 4.49, accuracy = 5f, speed = 1f))
        assertEquals(Flag.Valid, first.flag)

        val duplicateTime = filter.add(RawPoint(time = 2000, lat = 51.2901, lon = 4.49, accuracy = 5f, speed = 1f))
        assertEquals(Flag.Outlier, duplicateTime.flag)
    }

    @Test
    fun newSegment_doesNotCountDistanceAcrossManualPause() {
        val filter = TrackFilter()
        val p1 = RawPoint(time = 1000, lat = 51.29, lon = 4.49, accuracy = 5f, speed = 1.4f)
        val p2 = RawPoint(time = 2000, lat = 51.30, lon = 4.49, accuracy = 5f, speed = 1.4f)
        assertEquals(Flag.Valid, filter.add(p1).flag)
        filter.newSegment()
        val resumed = filter.add(p2)
        assertEquals(Flag.Valid, resumed.flag)
        assertEquals(true, resumed.newSegment)
        assertEquals(0.0, resumed.distanceM, 0.001)
    }
}
