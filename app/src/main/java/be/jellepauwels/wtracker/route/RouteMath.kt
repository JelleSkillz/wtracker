package be.jellepauwels.wtracker.route

import be.jellepauwels.wtracker.stats.ElevationCalculator
import be.jellepauwels.wtracker.stats.ElevationStats
import be.jellepauwels.wtracker.stats.ProfilePoint
import be.jellepauwels.wtracker.stats.Run
import be.jellepauwels.wtracker.stats.StatsPoint
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/** A route point with its height (from the file or the elevation data) and distance from the start. */
data class RoutePoint(val lat: Double, val lon: Double, val elevation: Double?, val distanceM: Double)

/** Summary of an imported route. */
data class RouteStats(
    val distanceM: Double,
    val elevation: ElevationStats,
    val profile: List<ProfilePoint>,
    val estimatedMs: Long,
)

/** Where I am relative to a route. */
data class RouteProgress(
    /** Distance along the route to the nearest point on it (m). */
    val doneM: Double,
    val remainingM: Double,
    /** Distance from me to the route (m). */
    val offRouteM: Double,
    /** The nearest point on the route. */
    val lat: Double = 0.0,
    val lon: Double = 0.0,
) {
    val onRoute get() = offRouteM <= RouteMath.ON_ROUTE_M
}

object RouteMath {

    /** Within this distance of the route you are "on" it (m). */
    const val ON_ROUTE_M = 50.0

    /** Further than this from the route, the map shows no "you are here" point on it. */
    const val SHOW_POSITION_M = 2_000.0

    /** Duration estimate: walking pace plus extra time per metre of climbing. */
    const val PACE_KMH = 4.5
    const val MINUTES_PER_10M_ASCENT = 1.0

    /** A jump between two lines of a file larger than this is a gap: not walked, not drawn (m). */
    const val GAP_M = 100.0

    /**
     * Joins the lines of a file into one route (lines one after the other) with distances.
     * Between lines that do not connect (more than [GAP_M] apart, common in files made from
     * OpenStreetMap) no distance is added; [isGap] finds those places again.
     */
    fun points(lines: List<List<GpxPoint>>, height: (GpxPoint) -> Double?): List<RoutePoint> {
        val out = ArrayList<RoutePoint>(lines.sumOf { it.size })
        var distance = 0.0
        var previous: GpxPoint? = null
        for (line in lines) {
            for (p in line) {
                previous?.let {
                    val step = distance(it.lat, it.lon, p.lat, p.lon)
                    if (p !== line.first() || step <= GAP_M) distance += step
                }
                out += RoutePoint(p.lat, p.lon, height(p), distance)
                previous = p
            }
        }
        return out
    }

    fun stats(points: List<RoutePoint>): RouteStats {
        val distance = points.lastOrNull()?.distanceM ?: 0.0
        // Reuse the hike calculation: one run, one "second" per point.
        val statsPoints = points.mapIndexed { i, p ->
            StatsPoint(
                time = i * 1000L,
                lat = p.lat,
                lon = p.lon,
                distanceM = if (i == 0) 0.0 else p.distanceM - points[i - 1].distanceM,
                elevation = p.elevation,
            )
        }
        val runs = listOf(Run(0, points.size * 1000L))
        val elevation = ElevationCalculator.stats(runs, statsPoints)
        val profile = ElevationCalculator.profile(runs, statsPoints)
        return RouteStats(distance, elevation, profile, estimate(distance, elevation.ascentM))
    }

    /** True between two points that lie on different, unconnected lines. */
    fun isGap(a: RoutePoint, b: RoutePoint) = a.distanceM == b.distanceM && distance(a.lat, a.lon, b.lat, b.lon) > 1.0

    /** The route split at the gaps, for drawing. */
    fun parts(points: List<RoutePoint>): List<List<RoutePoint>> {
        val parts = mutableListOf<MutableList<RoutePoint>>()
        points.forEachIndexed { i, p ->
            if (i == 0 || isGap(points[i - 1], p)) parts += mutableListOf<RoutePoint>()
            parts.last() += p
        }
        return parts.filter { it.size >= 2 }
    }

    fun estimate(distanceM: Double, ascentM: Double): Long {
        val hours = distanceM / 1000 / PACE_KMH
        val minutes = hours * 60 + ascentM / 10 * MINUTES_PER_10M_ASCENT
        return (minutes * 60_000).roundToLong()
    }

    /**
     * Nearest point on the route to (lat, lon). A local flat projection is good enough
     * at the scale of a route segment. [hint] (the previous result's index) is not needed.
     */
    fun progress(points: List<RoutePoint>, lat: Double, lon: Double): RouteProgress? {
        if (points.size < 2) return null
        val kx = 111_320.0 * cos(Math.toRadians(lat))
        val ky = 110_574.0
        var best = Double.MAX_VALUE
        var bestAlong = 0.0
        var bestLat = points[0].lat
        var bestLon = points[0].lon
        for (i in 0 until points.size - 1) {
            val a = points[i]
            val b = points[i + 1]
            if (isGap(a, b)) continue
            val ax = (a.lon - lon) * kx
            val ay = (a.lat - lat) * ky
            val bx = (b.lon - lon) * kx
            val by = (b.lat - lat) * ky
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
            val px = ax + t * dx
            val py = ay + t * dy
            val d2 = px * px + py * py
            if (d2 < best) {
                best = d2
                bestAlong = a.distanceM + t * (b.distanceM - a.distanceM)
                bestLat = a.lat + t * (b.lat - a.lat)
                bestLon = a.lon + t * (b.lon - a.lon)
            }
        }
        val total = points.last().distanceM
        return RouteProgress(bestAlong, total - bestAlong, sqrt(best), bestLat, bestLon)
    }

    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val h = sin(dLat / 2).let { it * it } +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).let { it * it }
        return 2 * 6_371_008.8 * asin(sqrt(h))
    }

    /** Compass bearing in degrees (0 = north, 90 = east) from the first to the second point. */
    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val f1 = Math.toRadians(lat1)
        val f2 = Math.toRadians(lat2)
        val dLon = Math.toRadians(lon2 - lon1)
        val y = sin(dLon) * cos(f2)
        val x = cos(f1) * sin(f2) - sin(f1) * cos(f2) * cos(dLon)
        return (Math.toDegrees(kotlin.math.atan2(y, x)) + 360) % 360
    }

    /** Walking direction at the start: towards the first point at least [aheadM] metres along. */
    fun startBearing(points: List<RoutePoint>, aheadM: Double = START_AHEAD_M): Double? {
        if (points.size < 2) return null
        val first = points.first()
        val target = points.firstOrNull { it.distanceM - first.distanceM >= aheadM } ?: points.last()
        if (target === first) return null
        return bearing(first.lat, first.lon, target.lat, target.lon)
    }

    private const val START_AHEAD_M = 40.0
}
