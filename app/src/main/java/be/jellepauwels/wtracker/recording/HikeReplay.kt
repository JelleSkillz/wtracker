package be.jellepauwels.wtracker.recording

import be.jellepauwels.wtracker.data.Hike
import be.jellepauwels.wtracker.data.HikeRun
import be.jellepauwels.wtracker.data.PointFlag
import be.jellepauwels.wtracker.data.TrackPoint
import be.jellepauwels.wtracker.data.height
import be.jellepauwels.wtracker.stats.Body
import be.jellepauwels.wtracker.stats.ElevationCalculator
import be.jellepauwels.wtracker.stats.HikeStats
import be.jellepauwels.wtracker.stats.ProfilePoint
import be.jellepauwels.wtracker.stats.Run
import be.jellepauwels.wtracker.stats.RunEnd
import be.jellepauwels.wtracker.stats.StatsCalculator
import be.jellepauwels.wtracker.stats.StatsPoint
import be.jellepauwels.wtracker.trackfilter.Flag
import be.jellepauwels.wtracker.trackfilter.RawPoint
import be.jellepauwels.wtracker.trackfilter.TrackFilter

/** Everything the summary screen shows about one hike. */
data class HikeSummary(
    val hike: Hike,
    val stats: HikeStats,
    val profile: List<ProfilePoint>,
    /** Counted track, one list per segment. */
    val track: List<List<LatLon>>,
    /** Stretches that did not count (vehicle, GPS jump), one list per stretch. */
    val ignoredStretches: List<List<LatLon>>,
    /** Distance that did not count: vehicle and GPS jumps (m). */
    val ignoredM: Double,
)

/**
 * Recalculates a saved hike: the saved points go through the same filters and statistics
 * as live, with the saved runs (pause times). That gives the same numbers as at Stop.
 * Hikes recorded before phase 8 have no saved runs: those are rebuilt from the segments.
 */
object HikeReplay {

    fun runsFrom(saved: List<HikeRun>): List<Run> =
        saved.map { Run(it.start, it.end, if (it.endedBy == RunEnd.Vehicle.name) RunEnd.Vehicle else RunEnd.Manual) }

    fun toHikeRuns(hikeId: Long, runs: List<Run>): List<HikeRun> =
        runs.map { HikeRun(hikeId = hikeId, start = it.start, end = it.end, endedBy = it.endedBy.name) }

    fun summarize(hike: Hike, points: List<TrackPoint>, savedRuns: List<HikeRun>, body: Body?): HikeSummary {
        val filter = TrackFilter()
        val statsPoints = ArrayList<StatsPoint>(points.size)
        val track = mutableListOf<MutableList<LatLon>>()
        val ignored = mutableListOf<List<LatLon>>()
        var ignoredM = 0.0
        var lastCounted: TrackPoint? = null
        var previous: TrackPoint? = null
        val rebuiltRuns = mutableListOf<Run>()
        var vehicleStretch: MutableList<LatLon>? = null

        for (p in points) {
            if (previous == null || previous.segment != p.segment) {
                filter.newSegment()
                track += mutableListOf<LatLon>()
                previous?.let { prev -> rebuiltRuns[rebuiltRuns.size - 1] = rebuiltRuns.last().copy(end = prev.time) }
                rebuiltRuns += Run(p.time)
                lastCounted = null
            }
            previous = p
            // Every point goes through the filter, exactly as live (also the vehicle points).
            val r = RawPoint(p.time, p.lat, p.lon, p.accuracy, p.speed)
            val result = filter.add(r)
            if (p.flag == PointFlag.Vehicle) {
                // Vehicle stretch: from the last counted point, along the vehicle points.
                val stretch = vehicleStretch ?: mutableListOf<LatLon>().also { st ->
                    lastCounted?.let { st += LatLon(it.lat, it.lon) }
                    vehicleStretch = st
                }
                stretch.lastOrNull()?.let { ignoredM += TrackFilter.distance(raw(it), r) }
                stretch += LatLon(p.lat, p.lon)
            } else if (result.flag == Flag.Valid || result.flag == Flag.Estimated) {
                vehicleStretch?.let { st ->
                    st += LatLon(p.lat, p.lon)
                    ignored += st.toList()
                    vehicleStretch = null
                }
            }
            if (result.newSegment) {
                // GPS jump after signal loss: the stretch in between does not count.
                lastCounted?.let { from ->
                    ignoredM += TrackFilter.distance(raw(from), r)
                    ignored += listOf(LatLon(from.lat, from.lon), LatLon(p.lat, p.lon))
                }
                track += mutableListOf<LatLon>()
            }
            result.drawn.forEach { track.last() += LatLon(it.lat, it.lon) }
            if (result.flag == Flag.Valid || result.flag == Flag.Estimated) {
                statsPoints += StatsPoint(p.time, p.lat, p.lon, result.distanceM, p.height)
                lastCounted = p
            }
        }
        vehicleStretch?.let { if (it.size > 1) ignored += it.toList() }
        previous?.let { prev -> if (rebuiltRuns.isNotEmpty()) rebuiltRuns[rebuiltRuns.size - 1] = rebuiltRuns.last().copy(end = prev.time) }

        val runs = if (savedRuns.isNotEmpty()) runsFrom(savedRuns) else rebuiltRuns
        val now = hike.endTime ?: points.lastOrNull()?.time ?: hike.startTime
        val closedRuns = runs.map { if (it.end == null) it.copy(end = now) else it }
        val stats = StatsCalculator.compute(closedRuns, statsPoints, now, body)
        return HikeSummary(
            hike = hike,
            stats = stats,
            profile = ElevationCalculator.profile(closedRuns, statsPoints),
            track = track.filter { it.size > 1 },
            ignoredStretches = ignored.filter { it.size > 1 },
            ignoredM = ignoredM,
        )
    }

    private fun raw(p: TrackPoint) = RawPoint(p.time, p.lat, p.lon, p.accuracy, p.speed)
    private fun raw(p: LatLon) = RawPoint(0, p.lat, p.lon, null, null)
}
