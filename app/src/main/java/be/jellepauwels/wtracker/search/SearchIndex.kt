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

import kotlin.math.roundToInt

/** One search hit from a search*.db index. [bbox] is minLat, minLon, maxLat, maxLon for areas and routes. */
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

/** Offline search across all imported search*.db files (made by data-pipeline/05_search_index.py). */
object SearchIndex {

    private const val CANDIDATES = 400
    private const val RESULTS = 40

    private data class OpenDb(val path: String, val lastModified: Long, val db: SQLiteDatabase)

    private val openDbs = LinkedHashMap<String, OpenDb>()

    fun isAvailable(context: Context) = MapFiles.searchDbs(context).isNotEmpty()

    /**
     * Results for [query] across all regional indexes, best first: exact name (or route number)
     * first, then names that start with the query, then by importance (city before hamlet) and
     * by distance to [near].
     */
    suspend fun search(context: Context, query: String, near: Pair<Double, Double>?): List<SearchResult> =
        withContext(Dispatchers.IO) {
            val tokens = normalize(query).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return@withContext emptyList()
            val databases = synchronized(this@SearchIndex) { openAll(context) }
            if (databases.isEmpty()) return@withContext emptyList()
            val match = tokens.joinToString(" ") { "$it*" }
            val q = tokens.joinToString(" ")
            val results = ArrayList<Pair<SearchResult, Int>>()
            databases.forEachIndexed { dbIndex, database ->
                runCatching {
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
                            val uniqueId = ((dbIndex.toLong() + 1L) shl 40) or (c.getLong(0) and 0xFFFFFFFFFFL)
                            val result = SearchResult(
                                id = uniqueId,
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
                }
            }
            val sorted = results
                .sortedWith(compareBy({ it.second }, { it.first.distanceM ?: 0.0 }))
                .map { it.first }
            deduplicateResults(sorted).take(RESULTS)
        }

    /** Municipality of the place nearest to (lat, lon) across all indexes, within about 5 km; null when none. */
    fun municipalityNear(context: Context, lat: Double, lon: Double): String? {
        val databases = synchronized(this) { openAll(context) }
        if (databases.isEmpty()) return null
        val d = 0.05
        val cos2 = Math.cos(Math.toRadians(lat)).let { it * it }
        val args = arrayOf(lat, lat, lon, lon, cos2, lat - d, lat + d, lon - d, lon + d)
            .map { it.toString() }.toTypedArray()
        var bestName: String? = null
        var bestDist = Double.POSITIVE_INFINITY
        for (database in databases) {
            runCatching {
                database.rawQuery(
                    "SELECT municipality, ((lat - ?) * (lat - ?) + (lon - ?) * (lon - ?) * ?) AS dist " +
                        "FROM places WHERE municipality IS NOT NULL AND lat BETWEEN ? AND ? AND lon BETWEEN ? AND ? " +
                        "ORDER BY dist LIMIT 1",
                    args,
                ).use { c ->
                    if (c.moveToFirst()) {
                        val dist = c.getDouble(1)
                        if (dist < bestDist) {
                            bestDist = dist
                            bestName = c.getString(0)
                        }
                    }
                }
            }
        }
        return bestName
    }

    /** Closes cached connections to removed or replaced indexes and opens any new ones. */
    private fun openAll(context: Context): List<SQLiteDatabase> {
        val files = MapFiles.searchDbs(context)
        val currentPaths = files.mapTo(HashSet()) { it.absolutePath }
        val removed = openDbs.keys.filter { it !in currentPaths }
        for (path in removed) {
            openDbs.remove(path)?.db?.let { runCatching { it.close() } }
        }
        val active = ArrayList<SQLiteDatabase>(files.size)
        for (file in files) {
            val path = file.absolutePath
            val mod = file.lastModified()
            val cached = openDbs[path]
            if (cached != null && cached.lastModified == mod && cached.db.isOpen) {
                active += cached.db
                continue
            }
            cached?.db?.let { runCatching { it.close() } }
            val opened = runCatching {
                SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READONLY)
            }.getOrNull()
            if (opened != null) {
                openDbs[path] = OpenDb(path, mod, opened)
                active += opened
            } else {
                openDbs.remove(path)
            }
        }
        return active
    }

    /**
     * Removes duplicates that appear in two adjacent regional search indexes (same normalized
     * name, kind, and within ~500 m), keeping the first (best-ranked) occurrence.
     */
    internal fun deduplicateResults(sorted: List<SearchResult>): List<SearchResult> {
        val seen = HashSet<String>(sorted.size)
        val out = ArrayList<SearchResult>(sorted.size)
        for (r in sorted) {
            // ~0.005 deg is roughly 500 m in latitude, enough to collapse border duplicates without merging distinct places.
            val key = "${r.kind}|${normalize(r.name)}|${(r.lat * 200).roundToInt()}|${(r.lon * 200).roundToInt()}"
            if (seen.add(key)) out += r
        }
        return out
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
