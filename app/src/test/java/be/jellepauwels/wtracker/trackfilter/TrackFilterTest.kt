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

    @Test
    fun indoorGpsDriftWhileEating_neverTriggersVehicle() {
        val filter = TrackFilter()
        val t = TestTrack()
        t.move(100, 1.4) // walk to restaurant
        var events = 0
        for (p in t.points) {
            if (filter.add(p).event != null) events++
        }
        val baseEast = t.east
        var time = t.time
        // 2 minutes indoors: alternating noisy high-speed fixes (both poor and ok accuracy) around the same table.
        repeat(120) { i ->
            time += 1000
            val offsetM = if (i % 2 == 0) 20.0 else -20.0
            val acc = if (i % 3 == 0) 45f else 15f
            val p = RawPoint(
                time = time,
                lat = 51.29,
                lon = 4.49 + (baseEast + offsetM) / 69_600.0,
                accuracy = acc,
                speed = 5.5f, // ~20 km/h indoor Doppler noise, but net displacement stays < 100 m
            )
            if (filter.add(p).event == FilterEvent.VehicleDetected) events++
        }
        assertEquals(0, events)
    }

    @Test
    fun manualPause_autoResumesWhenWalkingOffFromSameSpot() {
        val filter = TrackFilter()
        val t = TestTrack()
        t.move(60, 1.4)
        t.points.forEach { filter.add(it) }

        filter.pause()
        assertTrue(filter.canAutoResume)

        var time = t.time
        var east = t.east
        // Sit on terrace for 30 min (10 s fixes, tiny wander): must stay paused.
        repeat(180) { i ->
            time += 10_000
            val wander = if (i % 2 == 0) 1.5 else -1.5
            val r = filter.add(pointAt(time, east + wander, accuracy = 5f, speed = 0f))
            assertEquals(null, r.event)
        }

        // Leave terrace at 4.5 km/h (1.25 m/s) with 10 s pause-watch fixes: must auto-resume.
        var resumed: FilterResult? = null
        repeat(8) {
            time += 10_000
            east += 12.5
            val r = filter.add(pointAt(time, east, accuracy = 6f, speed = 1.25f))
            if (r.event == FilterEvent.AutoResumed) resumed = r
        }
        val result = requireNotNull(resumed) { "expected AutoResumed" }
        assertTrue(result.newSegment)
        assertTrue(result.drawn.size >= 3)
        assertTrue(result.distanceM >= 30.0)
        assertEquals(false, filter.canAutoResume)
    }

    @Test
    fun manualPause_indoorNoSignalThenWalkOutWithoutDopplerSpeed_autoResumes() {
        val filter = TrackFilter()
        val t = TestTrack()
        t.move(60, 1.4)
        t.points.forEach { filter.add(it) }

        filter.pause()

        // 45 minutes indoors with no GPS fixes, then walk out 15 m from the door at 5 km/h (speed = null).
        var time = t.time + 45 * 60_000L
        var east = t.east + 15.0
        var resumed = false
        repeat(6) {
            val r = filter.add(pointAt(time, east, accuracy = 8f, speed = null))
            if (r.event == FilterEvent.AutoResumed) resumed = true
            time += 10_000
            east += 14.0
        }
        assertTrue("expected AutoResumed after leaving restaurant", resumed)
    }

    @Test
    fun manualPause_shortRestroomWalk_doesNotAutoResume() {
        val filter = TrackFilter()
        val t = TestTrack()
        t.move(60, 1.4)
        t.points.forEach { filter.add(it) }

        filter.pause()

        var time = t.time
        val base = t.east
        // Walk 12 m to restroom, wait, walk 12 m back.
        val positions = listOf(0.0, 6.0, 12.0, 12.0, 12.0, 6.0, 0.0, 0.0)
        for (offset in positions) {
            time += 10_000
            val r = filter.add(pointAt(time, base + offset, accuracy = 5f, speed = 0.8f))
            assertEquals(null, r.event)
        }
        assertTrue(filter.canAutoResume)
    }

    @Test
    fun manualPause_leavingByCar_disablesAutoResumeEvenWhenWalkingLater() {
        val filter = TrackFilter()
        val t = TestTrack()
        t.move(60, 1.4)
        t.points.forEach { filter.add(it) }

        filter.pause()

        var time = t.time
        var east = t.east
        var movedAwayCount = 0
        // Drive away at 40 km/h (11.1 m/s) with 10 s fixes.
        repeat(6) {
            time += 10_000
            east += 111.0
            val r = filter.add(pointAt(time, east, accuracy = 6f, speed = 11.1f))
            if (r.event == FilterEvent.PauseMovedAway) movedAwayCount++
            assertTrue(r.event != FilterEvent.AutoResumed)
        }
        assertEquals(1, movedAwayCount)
        assertEquals(false, filter.canAutoResume)

        // Later get out of the car and walk 100 m: must still stay paused.
        repeat(10) {
            time += 10_000
            east += 14.0
            val r = filter.add(pointAt(time, east, accuracy = 5f, speed = 1.4f))
            assertEquals(null, r.event)
        }
    }

    @Test
    fun manualPause_teleportedFarAwayAndReturned_neverAutoResumes() {
        val filter = TrackFilter()
        val t = TestTrack()
        t.move(60, 1.4)
        t.points.forEach { filter.add(it) }

        filter.pause()

        // First fix after a signal gap is 400 m away (> 250 m): auto-resume locked off.
        var time = t.time + 120_000
        val far = filter.add(pointAt(time, t.east + 400.0, accuracy = 8f, speed = 1.0f))
        assertEquals(FilterEvent.PauseMovedAway, far.event)
        assertEquals(false, filter.canAutoResume)

        // Even after coming back to the exact pause spot and walking, it must stay paused.
        var east = t.east
        repeat(8) {
            time += 10_000
            east += 14.0
            val r = filter.add(pointAt(time, east, accuracy = 5f, speed = 1.4f))
            assertEquals(null, r.event)
        }
    }

    private fun pointAt(time: Long, eastM: Double, accuracy: Float?, speed: Float?) = RawPoint(
        time = time,
        lat = 51.29,
        lon = 4.49 + eastM / 69_600.0,
        accuracy = accuracy,
        speed = speed,
    )
}
