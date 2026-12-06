package be.jellepauwels.wtracker.search

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import be.jellepauwels.wtracker.map.MapFiles
import be.jellepauwels.wtracker.route.RouteMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.text.Normalizer

/** One search hit from search.db. [bbox] is minLat, minLon, maxLat, maxLon for areas and routes. */
data class SearchResult(
    val id: Long,
    val name: String,
    val kind: String,
    val lat: Double,
    val lon: Double,
    val bbox: DoubleArray?,
    val ref: String?,
    val near: String?,
    val ele: Int?,
    /** The municipality the place lies in (not for municipalities themselves). */
    val municipality: String?,
    /** Province (Belgium, Netherlands) or "Groothertogdom Luxemburg". */
    val province: String?,
    /** Distance from my position (m), if known. */
    val distanceM: Double?,
)

/** Offline search in search.db (made by data-pipeline/05_search_index.py). */
object SearchIndex {

    private const val CANDIDATES = 400
    private const val RESULTS = 40

    @Volatile private var db: SQLiteDatabase? = null
    @Volatile private var dbPath: String? = null

    fun isAvailable(context: Context) = MapFiles.searchDb(context) != null

    /**
     * Results for [query], best first: exact name (or route number) first, then names that
     * start with the query, then by importance (city before hamlet) and by distance to [near].
     */
    suspend fun search(context: Context, query: String, near: Pair<Double, Double>?): List<SearchResult> =
        withContext(Dispatchers.IO) {
            val tokens = normalize(query).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return@withContext emptyList()
            val database = open(context) ?: return@withContext emptyList()
            val match = tokens.joinToString(" ") { "$it*" }
            val q = tokens.joinToString(" ")
            val results = ArrayList<Pair<SearchResult, Int>>()
            database.rawQuery(
                "SELECT p.id, p.name, p.kind, p.rank, p.lat, p.lon, p.min_lat, p.min_lon, p.max_lat, p.max_lon, " +
                    "p.ref, p.near, p.ele, p.municipality, p.province FROM search JOIN places p ON p.id = search.docid " +
                    "WHERE search MATCH ? ORDER BY p.rank LIMIT $CANDIDATES",
                arrayOf(match),
            ).use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(1)
                    val ref = c.getStringOrNull(10)
                    val lat = c.getDouble(4)
                    val lon = c.getDouble(5)
                    val n = normalize(name).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
                    val r = ref?.let { normalize(it).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim() }
                    val score = when {
                        n == q || r == q -> 0
                        n.startsWith(q) || r?.startsWith(q) == true -> 1
                        else -> 2
                    }
                    val result = SearchResult(
                        id = c.getLong(0),
                        name = name,
                        kind = c.getString(2),
                        lat = lat,
                        lon = lon,
                        bbox = if (c.isNull(6)) null else doubleArrayOf(c.getDouble(6), c.getDouble(7), c.getDouble(8), c.getDouble(9)),
                        ref = ref,
                        near = c.getStringOrNull(11),
                        ele = if (c.isNull(12)) null else c.getInt(12),
                        municipality = c.getStringOrNull(13),
                        province = c.getStringOrNull(14),
                        distanceM = near?.let { RouteMath.distance(it.first, it.second, lat, lon) },
                    )
                    results += result to (score * 100 + c.getInt(3))
                }
            }
            results.sortedWith(compareBy({ it.second }, { it.first.distanceM ?: 0.0 }))
                .map { it.first }
                .take(RESULTS)
        }

    /** Municipality of the place in the index nearest to (lat, lon), within about 5 km; null when none. */
    fun municipalityNear(context: Context, lat: Double, lon: Double): String? {
        val db = synchronized(this) { open(context) } ?: return null
        val d = 0.05
        db.rawQuery(
            "SELECT municipality FROM places WHERE municipality IS NOT NULL AND lat BETWEEN ? AND ? AND lon BETWEEN ? AND ? " +
                "ORDER BY (lat - ?) * (lat - ?) + (lon - ?) * (lon - ?) * ? LIMIT 1",
            arrayOf(lat - d, lat + d, lon - d, lon + d, lat, lat, lon, lon, Math.cos(Math.toRadians(lat)).let { it * it })
                .map { it.toString() }.toTypedArray(),
        ).use { c -> return if (c.moveToFirst()) c.getString(0) else null }
    }

    private fun open(context: Context): SQLiteDatabase? {
        val file = MapFiles.searchDb(context) ?: return null
        db?.let { if (dbPath == file.absolutePath && it.isOpen) return it }
        return SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY).also {
            db = it
            dbPath = file.absolutePath
        }
    }

    /** Lower case without accents: "Liège" -> "liege". */
    fun normalize(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

    private fun android.database.Cursor.getStringOrNull(i: Int) = if (isNull(i)) null else getString(i)
}

/** My last known position, for sorting search results by distance. */
object LastPosition {
    @Volatile var value: Pair<Double, Double>? = null
}

/** The chosen search result, shown on the map with a pin (or the route highlighted). */
object SearchTarget {
    private val mutable = MutableStateFlow<SearchResult?>(null)
    val target: StateFlow<SearchResult?> = mutable.asStateFlow()

    /** Increases on every choice, so choosing the same place twice moves the map again. */
    private val mutableCount = MutableStateFlow(0)
    val choices: StateFlow<Int> = mutableCount.asStateFlow()

    fun choose(result: SearchResult) {
        mutable.value = result
        mutableCount.value++
    }

    fun clear() {
        mutable.value = null
    }
}
