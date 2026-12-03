package be.jellepauwels.wtracker.stats

/** One point of the elevation profile: distance from the start and smoothed height. */
data class ProfilePoint(val distanceM: Double, val elevationM: Double)

/** Climbing statistics (README "Wandelstatistieken"). Heights in metres above sea level. */
data class ElevationStats(
    val ascentM: Double = 0.0,
    val descentM: Double = 0.0,
    val maxM: Double? = null,
    val minM: Double? = null,
)

/** Thresholds of the elevation calculation, in one place. */
data class ElevationConfig(
    /** Heights are averaged over this stretch of track (m), so GPS wobble does not add up. */
    val smoothingWindowM: Double = 50.0,
    /** A height difference counts once it reaches this value (m, hysteresis). */
    val thresholdM: Double = 3.0,
)

/**
 * Elevation profile, climb and descent from the filtered points. Plain Kotlin, covered by
 * unit tests. Each run (stretch between Start/Resume and Pause/Stop/vehicle) is handled on
 * its own, so a height difference across a pause or a car ride does not count as climbing.
 */
object ElevationCalculator {

    /** Smoothed profile over the whole hike (all runs, distance keeps counting). */
    fun profile(runs: List<Run>, points: List<StatsPoint>, config: ElevationConfig = ElevationConfig()): List<ProfilePoint> =
        runProfiles(runs, points, config).flatten()

    fun stats(runs: List<Run>, points: List<StatsPoint>, config: ElevationConfig = ElevationConfig()): ElevationStats {
        var ascent = 0.0
        var descent = 0.0
        var max: Double? = null
        var min: Double? = null
        for (profile in runProfiles(runs, points, config)) {
            if (profile.isEmpty()) continue
            var reference = profile.first().elevationM
            for (p in profile) {
                val e = p.elevationM
                if (e - reference >= config.thresholdM) {
                    ascent += e - reference
                    reference = e
                } else if (reference - e >= config.thresholdM) {
                    descent += reference - e
                    reference = e
                }
                max = maxOf(max ?: e, e)
                min = minOf(min ?: e, e)
            }
        }
        return ElevationStats(ascent, descent, max, min)
    }

    /** One smoothed profile per run; points without a height are skipped. */
    private fun runProfiles(runs: List<Run>, points: List<StatsPoint>, config: ElevationConfig): List<List<ProfilePoint>> {
        // Cumulative distance over all points, so the profiles line up along the hike.
        val all = ArrayList<Pair<StatsPoint, Double>>(points.size)
        var distance = 0.0
        for (p in points) {
            distance += p.distanceM
            all += p to distance
        }
        val groups = if (runs.isEmpty()) listOf(all) else runs.map { run ->
            val end = run.end ?: Long.MAX_VALUE
            all.filter { it.first.time >= run.start && it.first.time <= end }
        }
        return groups.map { group ->
            smooth(group.mapNotNull { (p, d) -> p.elevation?.let { ProfilePoint(d, it) } }, config.smoothingWindowM)
        }
    }

    /** Centred moving average over a distance window (two pointers, linear time). */
    internal fun smooth(raw: List<ProfilePoint>, windowM: Double): List<ProfilePoint> {
        if (raw.size < 3 || windowM <= 0) return raw
        val half = windowM / 2
        val result = ArrayList<ProfilePoint>(raw.size)
        var lo = 0
        var hi = 0
        var sum = 0.0
        for (i in raw.indices) {
            val d = raw[i].distanceM
            while (hi < raw.size && raw[hi].distanceM <= d + half) sum += raw[hi++].elevationM
            while (raw[lo].distanceM < d - half) sum -= raw[lo++].elevationM
            result += ProfilePoint(d, sum / (hi - lo))
        }
        return result
    }
}
