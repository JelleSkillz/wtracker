package be.jellepauwels.wtracker.ui.hikes

import android.content.Context
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.data.WandelDatabase
import be.jellepauwels.wtracker.route.RouteMath
import be.jellepauwels.wtracker.search.SearchIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** Start and end within this distance (metres) count as a loop ("Lus Brasschaat"). */
const val HIKE_LOOP_DISTANCE_M = 500.0

/**
 * Formats the start and end municipalities of a hike:
 * - "Brasschaat → Kapellen" when they differ
 * - "Lus Brasschaat" (via [loopLabel]) when they match and start/end are close
 * - "Brasschaat" when they match without being a loop, or only one side is known
 * - null when neither is known
 */
fun formatHikePlace(
    startMunicipality: String?,
    endMunicipality: String?,
    isLoop: Boolean,
    loopLabel: (String) -> String,
): String? {
    val start = startMunicipality?.takeIf { it.isNotBlank() }
    val end = endMunicipality?.takeIf { it.isNotBlank() }
    return when {
        start == null && end == null -> null
        start != null && end == null -> start
        start == null && end != null -> end
        start.equals(end, ignoreCase = true) -> if (isLoop) loopLabel(start!!) else start
        else -> "$start → $end"
    }
}

/** Looks up and caches the start/end municipality label of finished hikes, offline. */
object HikePlaceRepository {
    // Empty string caches a "not found" result so we do not re-query SQLite on every scroll.
    private val cache = ConcurrentHashMap<Long, String>()

    suspend fun place(context: Context, hikeId: Long): String? {
        cache[hikeId]?.let { return it.ifEmpty { null } }
        return withContext(Dispatchers.IO) {
            val dao = WandelDatabase.get(context).hikeDao()
            val start = dao.firstValidPoint(hikeId)
            val end = dao.lastValidPoint(hikeId)
            if (start == null || end == null) {
                cache[hikeId] = ""
                return@withContext null
            }
            val startMuni = runCatching { SearchIndex.municipalityNear(context, start.lat, start.lon) }.getOrNull()
            val endMuni = if (start.id == end.id) {
                startMuni
            } else {
                runCatching { SearchIndex.municipalityNear(context, end.lat, end.lon) }.getOrNull()
            }
            val isLoop = start.id != end.id &&
                RouteMath.distance(start.lat, start.lon, end.lat, end.lon) <= HIKE_LOOP_DISTANCE_M
            val label = formatHikePlace(startMuni, endMuni, isLoop) {
                context.getString(R.string.hike_place_loop, it)
            }
            cache[hikeId] = label ?: ""
            label
        }
    }

    fun forget() = cache.clear()
}
