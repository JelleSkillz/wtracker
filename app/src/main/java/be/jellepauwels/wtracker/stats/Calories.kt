package be.jellepauwels.wtracker.stats

/** Body weight and optional backpack, in kg (settings, only kept on the phone). */
data class Body(val weightKg: Double, val backpackKg: Double = 0.0)

/**
 * Estimated energy use of a hike (README "Wandelstatistieken"). Always shown as an estimate.
 * - Walking: MET value by speed x weight x hours, per stretch of about a minute.
 * - Climbing: extra mass x height x 9.81 / 0.25 (efficiency) / 4184 kcal.
 * - Standing still and pauses: MET 1.3 (rest).
 * Weight = body + backpack (the backpack is carried as well).
 */
object CaloriesCalculator {

    /** MET values by walking speed (km/h); straight lines in between. */
    private val metTable = listOf(2.0 to 2.3, 3.0 to 2.8, 5.0 to 3.5, 6.5 to 5.0, 8.0 to 6.5)
    private const val REST_MET = 1.3
    private const val MUSCLE_EFFICIENCY = 0.25
    private const val JOULES_PER_KCAL = 4184.0
    private const val STRETCH_MS = 60_000L

    fun met(kmh: Double): Double {
        if (kmh <= metTable.first().first) return metTable.first().second
        if (kmh >= metTable.last().first) return metTable.last().second
        val i = metTable.indexOfFirst { it.first >= kmh }
        val (s0, m0) = metTable[i - 1]
        val (s1, m1) = metTable[i]
        return m0 + (m1 - m0) * (kmh - s0) / (s1 - s0)
    }

    fun compute(
        runs: List<Run>,
        points: List<StatsPoint>,
        now: Long,
        body: Body,
        ascentM: Double,
        config: StatsConfig = StatsConfig(),
    ): Double {
        val mass = body.weightKg + body.backpackKg
        var walking = 0.0
        var restMs = 0L
        for ((i, run) in runs.withIndex()) {
            val end = run.end ?: now
            val inRun = points.filter { it.time >= run.start && it.time <= end }
            val still = StatsCalculator.stillIntervals(inRun, config)
            restMs += still.sumOf { it.second - it.first }
            // Moving points, cut into stretches of about a minute.
            var stretchStart: Long? = null
            var stretchDistance = 0.0
            var last: Long? = null
            fun closeStretch() {
                val s = stretchStart ?: return
                val ms = (last ?: s) - s
                if (ms > 0) walking += met(stretchDistance / (ms / 1000.0) * 3.6) * mass * ms / 3_600_000.0
                stretchStart = null
                stretchDistance = 0.0
            }
            for (p in inRun) {
                if (still.any { p.time >= it.first && p.time <= it.second }) {
                    closeStretch()
                    last = null
                    continue
                }
                if (stretchStart == null) stretchStart = last ?: p.time
                stretchDistance += p.distanceM
                last = p.time
                if (p.time - stretchStart!! >= STRETCH_MS) {
                    closeStretch()
                    stretchStart = p.time
                }
            }
            closeStretch()
            // Manual pause before the next run: rest.
            val next = runs.getOrNull(i + 1)
            if (next != null && run.end != null && run.endedBy == RunEnd.Manual) restMs += (next.start - run.end).coerceAtLeast(0)
        }
        val rest = REST_MET * body.weightKg * restMs / 3_600_000.0
        val climb = mass * ascentM * 9.81 / MUSCLE_EFFICIENCY / JOULES_PER_KCAL
        return walking + rest + climb
    }
}
