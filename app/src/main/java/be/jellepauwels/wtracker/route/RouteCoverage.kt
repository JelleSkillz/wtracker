package be.jellepauwels.wtracker.route

import android.content.Context
import be.jellepauwels.wtracker.map.CatalogRegion
import be.jellepauwels.wtracker.map.MapCatalog
import be.jellepauwels.wtracker.map.MapFiles
import be.jellepauwels.wtracker.terrain.PmtilesReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Checks on the phone whether the base maps cover an imported route, and names the missing regions. */
object RouteCoverage {
    @Volatile private var regions: List<Region>? = null

    /** Coverage of the route with [routeId], or null when the route is gone. */
    suspend fun check(context: Context, routeId: Long): Coverage? = withContext(Dispatchers.IO) {
        val route = RouteRepository.load(context, routeId) ?: return@withContext null
        val readers = MapFiles.basemaps(context).mapNotNull { runCatching { PmtilesReader(it) }.getOrNull() }
        try {
            val all = regions(context)
            MapCoverage.check(
                route.points,
                hasMap = { z, x, y -> readers.any { r -> z in r.minZoom..r.maxZoom && r.tile(z, x, y) != null } },
                regionOf = { lat, lon -> all.firstOrNull { it.contains(lat, lon) } },
            )
        } finally {
            readers.forEach { it.close() }
        }
    }

    /** Country key of a point ("belgium", "netherlands", "luxembourg", "france", "germany", "bosnia", "spain", "italy", ...), or null outside the known regions. */
    fun countryOf(context: Context, lat: Double, lon: Double): String? =
        regions(context).firstOrNull { it.contains(lat, lon) }?.id?.substringBefore('-')

    /** "Frankrijk (12 km), Luik (3 km)": the missing regions, the biggest part first. */
    fun describe(context: Context, coverage: Coverage): String {
        val dutch = context.resources.configuration.locales[0].language == "nl"
        return coverage.regions.joinToString(", ") { (region, km) ->
            val name = region?.let { if (dutch) it.nameNl else it.nameEn }
                ?: context.getString(be.jellepauwels.wtracker.R.string.coverage_unknown_region)
            "$name (${String.format(Locale.getDefault(), "%.0f", maxOf(km, 1.0))} km)"
        }
    }

    /** Matches missing region IDs from a coverage check against downloadable packages in [catalog]. */
    fun matchCatalogRegions(missingRegionIds: List<String>, catalog: MapCatalog): List<CatalogRegion> {
        val byId = catalog.regions.associateBy { it.id }
        return missingRegionIds.distinct().mapNotNull { byId[it] }
    }

    /** Returns the known region containing (lat, lon), or null outside the known regions. */
    suspend fun regionAt(context: Context, lat: Double, lon: Double): Region? = withContext(Dispatchers.IO) {
        regions(context).firstOrNull { it.contains(lat, lon) }
    }

    /**
     * Returns the known region at (lat, lon) when no imported base map covers that tile,
     * or null when the point is already covered or outside the known regions.
     */
    suspend fun missingRegionAt(context: Context, lat: Double, lon: Double): Region? = withContext(Dispatchers.IO) {
        val region = regions(context).firstOrNull { it.contains(lat, lon) } ?: return@withContext null
        val (x, y) = MapCoverage.tile(lat, lon, MapCoverage.ZOOM)
        val readers = MapFiles.basemaps(context).mapNotNull { runCatching { PmtilesReader(it) }.getOrNull() }
        val covered = try {
            readers.any { r -> MapCoverage.ZOOM in r.minZoom..r.maxZoom && r.tile(MapCoverage.ZOOM, x, y) != null }
        } finally {
            readers.forEach { it.close() }
        }
        if (covered) null else region
    }

    fun regionDisplayName(context: Context, region: Region): String {
        val dutch = context.resources.configuration.locales[0].language == "nl"
        return if (dutch) region.nameNl else region.nameEn
    }

    private fun regions(context: Context): List<Region> = regions ?: synchronized(this) {
        regions ?: parse(context.assets.open("regions.geojson").bufferedReader().use { it.readText() }).also { regions = it }
    }

    private fun parse(json: String): List<Region> {
        val features = JSONObject(json).getJSONArray("features")
        return (0 until features.length()).map { i ->
            val f = features.getJSONObject(i)
            val p = f.getJSONObject("properties")
            val polygons = f.getJSONObject("geometry").getJSONArray("coordinates")
            val rings = ArrayList<List<DoubleArray>>()
            for (a in 0 until polygons.length()) {
                val polygon = polygons.getJSONArray(a)
                for (b in 0 until polygon.length()) rings.add(ring(polygon.getJSONArray(b)))
            }
            Region(p.getString("id"), p.getString("nl"), p.getString("en"), rings)
        }
    }

    private fun ring(array: JSONArray) = (0 until array.length()).map { i ->
        val c = array.getJSONArray(i)
        doubleArrayOf(c.getDouble(0), c.getDouble(1))
    }
}
