package be.jellepauwels.wtracker.route

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/** A region with map outline, as in assets/regions.geojson. [polygons]: polygons of rings of (lon, lat). */
class Region(val id: String, val nameNl: String, val nameEn: String, val polygons: List<List<DoubleArray>>) {
    private val minLon = polygons.minOf { r -> r.minOf { it[0] } }
    private val maxLon = polygons.maxOf { r -> r.maxOf { it[0] } }
    private val minLat = polygons.minOf { r -> r.minOf { it[1] } }
    private val maxLat = polygons.maxOf { r -> r.maxOf { it[1] } }

    /** Polygons here are flattened per ring: a point is inside when an odd number of rings contain it. */
    fun contains(lat: Double, lon: Double): Boolean {
        if (lon < minLon || lon > maxLon || lat < minLat || lat > maxLat) return false
        var inside = false
        for (ring in polygons) if (MapCoverage.inRing(ring, lon, lat)) inside = !inside
        return inside
    }
}

/** Where a route has no map: missing kilometres in total, and per named region. */
data class Coverage(val missingKm: Double, val regions: List<Pair<Region?, Double>>) {
    val complete get() = missingKm == 0.0
}

/** Does a route lie on the imported map files? Kept apart from Android so it can be tested. */
object MapCoverage {
    /** Distance between checked points along the route. */
    const val STEP_M = 500.0
    /** Zoom of the tiles that are looked up: about 10 km wide in Belgium. */
    const val ZOOM = 12

    /**
     * Checks a point every [STEP_M] along the route. [hasMap] says whether a map tile exists there;
     * [regionOf] names the region of a point without map (null when unknown).
     */
    fun check(points: List<RoutePoint>, hasMap: (z: Int, x: Int, y: Int) -> Boolean, regionOf: (lat: Double, lon: Double) -> Region?): Coverage {
        if (points.isEmpty()) return Coverage(0.0, emptyList())
        val missing = LinkedHashMap<Region?, Double>()
        var total = 0.0
        val known = HashMap<Long, Boolean>()
        for (p in samples(points)) {
            val (x, y) = tile(p.lat, p.lon, ZOOM)
            val ok = known.getOrPut(x.toLong() shl 32 or y.toLong()) { hasMap(ZOOM, x, y) }
            if (ok) continue
            val km = STEP_M / 1000
            total += km
            val region = regionOf(p.lat, p.lon)
            missing[region] = (missing[region] ?: 0.0) + km
        }
        return Coverage(total, missing.entries.sortedByDescending { it.value }.map { it.key to it.value })
    }

    /** The route's points at every [STEP_M], plus the last point. */
    fun samples(points: List<RoutePoint>): List<RoutePoint> {
        val result = ArrayList<RoutePoint>()
        var next = 0.0
        for (p in points) {
            if (p.distanceM >= next) {
                result.add(p)
                next = p.distanceM + STEP_M
            }
        }
        if (result.last() !== points.last()) result.add(points.last())
        return result
    }

    /** Web Mercator tile (x, y) of a point at zoom [z]. */
    fun tile(lat: Double, lon: Double, z: Int): Pair<Int, Int> {
        val n = 1 shl z
        val x = floor((lon + 180.0) / 360.0 * n).toInt().coerceIn(0, n - 1)
        val latRad = Math.toRadians(lat)
        val y = floor((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n).toInt().coerceIn(0, n - 1)
        return x to y
    }

    /** Ray casting: is (lon, lat) inside [ring]? */
    fun inRing(ring: List<DoubleArray>, lon: Double, lat: Double): Boolean {
        var inside = false
        var j = ring.size - 1
        for (i in ring.indices) {
            val xi = ring[i][0]; val yi = ring[i][1]
            val xj = ring[j][0]; val yj = ring[j][1]
            if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }
}
