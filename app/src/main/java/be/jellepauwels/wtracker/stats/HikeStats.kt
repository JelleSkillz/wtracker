package be.jellepauwels.wtracker.stats

import kotlin.math.cos

/** A point that passed the GPS filters, with the distance it added (0 if it added none). */
data class StatsPoint(
    val time: Long,
    val lat: Double,
    val lon: Double,
    val distanceM: Double,
    /** Height above sea level (m): from the elevation data, else GPS. Null if unknown. */
    val elevation: Double? = null,
)

/** Why a run (stretch between Start/Resume and Pause/Stop) ended. */
enum class RunEnd { Manual, Vehicle }

/** One stretch of recording. [end] null = still running. */
data class Run(val start: Long, val end: Long? = null, val endedBy: RunEnd = RunEnd.Manual)

/** All live hiking statistics (README "Wandelstatistieken"). Speeds in km/h. */
data class HikeStats(
    val distanceM: Double = 0.0,
    /** Start to now/Stop, without manual pauses and vehicle stretches. */
    val totalMs: Long = 0,
    /** [totalMs] without standing still. */
    val movingMs: Long = 0,
    /** Rest pauses: standing still for [StatsConfig.restMinMs] or more, plus manual pauses. */
    val restCount: Int = 0,
    val restMs: Long = 0,
    val averageKmh: Double = 0.0,
    val walkingAverageKmh: Double = 0.0,
    /** Over the last [StatsConfig.currentSpeedWindowMs]. */
    val currentKmh: Double = 0.0,
    val elevation: ElevationStats = ElevationStats(),
    /** Estimated energy use; null without a body weight in the settings. */
    val kcal: Double? = null,
)

/** Thresholds of the statistics, in one place. */
data class StatsConfig(
    /** Standing still: less than this displacement ... (m) */
    val stillDistanceM: Double = 10.0,
    /** ... within this time (ms). */
    val stillWindowMs: Long = 60_000,
    /** Standing still this long counts as a rest pause (ms). */
    val restMinMs: Long = 120_000,
    val currentSpeedWindowMs: Long = 30_000,
)

/**
 * Calculates [HikeStats] from the runs and the filtered points. A plain function without
 * Android code, used live (once per second) and for saved hikes, and covered by unit tests.
 */
object StatsCalculator {

    fun compute(
        runs: List<Run>,
        points: List<StatsPoint>,
        now: Long,
        body: Body? = null,
        config: StatsConfig = StatsConfig(),
    ): HikeStats {
        if (runs.isEmpty()) return HikeStats()
        val distance = points.sumOf { it.distanceM }

        var total = 0L
        var stillTotal = 0L
        var restCount = 0
        var restMs = 0L
        for ((i, run) in runs.withIndex()) {
            val end = run.end ?: now
            total += (end - run.start).coerceAtLeast(0)
            val inRun = points.filter { it.time >= run.start && it.time <= end }
            for (still in stillIntervals(inRun, config)) {
                stillTotal += still.second - still.first
                if (still.second - still.first >= config.restMinMs) {
                    restCount++
                    restMs += still.second - still.first
                }
            }
            // A manual pause between two runs is a rest pause too.
            val next = runs.getOrNull(i + 1)
            if (next != null && run.end != null && run.endedBy == RunEnd.Manual) {
                restCount++
                restMs += (next.start - run.end).coerceAtLeast(0)
            }
        }
        val moving = (total - stillTotal).coerceAtLeast(0)

        val current = runs.last()
        val windowStart = maxOf(now - config.currentSpeedWindowMs, current.start)
        var recent = 0.0
        for (p in points) {
            if (p.time > windowStart && p.time <= now) recent += p.distanceM
        }
        val currentKmh = if (current.end == null && now > windowStart) kmh(recent, now - windowStart) else 0.0

        val elevation = ElevationCalculator.stats(runs, points)
        return HikeStats(
            distanceM = distance,
            totalMs = total,
            movingMs = moving,
            restCount = restCount,
            restMs = restMs,
            averageKmh = kmh(distance, total),
            walkingAverageKmh = kmh(distance, moving),
            currentKmh = currentKmh,
            elevation = elevation,
            kcal = body?.let { CaloriesCalculator.compute(runs, points, now, it, elevation.ascentM, config) },
        )
    }

    /**
     * Stretches of standing still: every full window of [StatsConfig.stillWindowMs] in which
     * all points stay within [StatsConfig.stillDistanceM] of the first one. Overlapping
     * windows are merged.
     */
    fun stillIntervals(points: List<StatsPoint>, config: StatsConfig = StatsConfig()): List<Pair<Long, Long>> {
        val result = mutableListOf<Pair<Long, Long>>()
        val minSpan = config.stillWindowMs * 9 / 10
        val maxDistSq = config.stillDistanceM * config.stillDistanceM
        var start = 0
        for (end in points.indices) {
            val endTime = points[end].time
            while (endTime - points[start].time > config.stillWindowMs) start++
            val first = points[start]
            if (endTime - first.time < minSpan) continue
            val lonScale = METERS_PER_DEGREE * cos(Math.toRadians(first.lat))
            var still = true
            for (i in start + 1..end) {
                val p = points[i]
                val dy = (p.lat - first.lat) * METERS_PER_DEGREE
                val dx = (p.lon - first.lon) * lonScale
                if (dx * dx + dy * dy >= maxDistSq) {
                    still = false
                    break
                }
            }
            if (!still) continue
            val interval = first.time to endTime
            val last = result.lastOrNull()
            if (last != null && interval.first <= last.second) {
                result[result.size - 1] = last.first to interval.second
            } else {
                result += interval
            }
        }
        return result
    }

    private fun kmh(meters: Double, millis: Long) = if (millis <= 0) 0.0 else meters / (millis / 1000.0) * 3.6

    private const val METERS_PER_DEGREE = 111_195.0
}
