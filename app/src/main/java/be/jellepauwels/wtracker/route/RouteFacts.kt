package be.jellepauwels.wtracker.route

import android.content.Context
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.search.SearchIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** What the routes list shows about a route besides its numbers. All found offline. */
data class RouteFacts(
    val startLat: Double,
    val startLon: Double,
    /** Country of the start point (country key such as "belgium"), or null when unknown. */
    val country: String?,
    /** Municipality of the start point, from the search index; null without index or nothing near. */
    val municipality: String?,
    /** Regions on the route without map, e.g. "Frankrijk (18 km)"; null when the maps cover it. */
    val missingMap: String?,
)

object RouteFactsRepository {
    // A route's points never change, so the facts are kept for the life of the app.
    // The map check is redone when the map files change (see [forget]).
    private val cache = ConcurrentHashMap<Long, RouteFacts>()

    suspend fun facts(context: Context, routeId: Long): RouteFacts? = cache[routeId] ?: withContext(Dispatchers.IO) {
        val route = RouteRepository.load(context, routeId) ?: return@withContext null
        val start = route.points.firstOrNull() ?: return@withContext null
        val coverage = runCatching { RouteCoverage.check(context, routeId) }.getOrNull()
        RouteFacts(
            startLat = start.lat,
            startLon = start.lon,
            country = RouteCoverage.countryOf(context, start.lat, start.lon),
            municipality = runCatching { SearchIndex.municipalityNear(context, start.lat, start.lon) }.getOrNull(),
            missingMap = coverage?.takeIf { !it.complete }?.let { RouteCoverage.describe(context, it) },
        ).also { cache[routeId] = it }
    }

    fun forget() = cache.clear()

    /** Country name in the app's language for a key from [RouteCoverage.countryOf]. */
    fun countryName(context: Context, key: String): String = when (key) {
        "belgium" -> context.getString(R.string.country_belgium)
        "netherlands" -> context.getString(R.string.country_netherlands)
        "luxembourg" -> context.getString(R.string.country_luxembourg)
        "france" -> context.getString(R.string.country_france)
        "germany" -> context.getString(R.string.country_germany)
        "bosnia", "bosnia and herzegovina" -> context.getString(R.string.country_bosnia)
        "spain" -> context.getString(R.string.country_spain)
        "switzerland" -> context.getString(R.string.country_switzerland)
        "austria" -> context.getString(R.string.country_austria)
        "italy" -> context.getString(R.string.country_italy)
        "slovenia" -> context.getString(R.string.country_slovenia)
        "croatia" -> context.getString(R.string.country_croatia)
        "montenegro" -> context.getString(R.string.country_montenegro)
        "uk" -> context.getString(R.string.country_uk)
        "ireland" -> context.getString(R.string.country_ireland)
        "portugal" -> context.getString(R.string.country_portugal)
        "denmark" -> context.getString(R.string.country_denmark)
        "andorra" -> context.getString(R.string.country_andorra)
        "liechtenstein" -> context.getString(R.string.country_liechtenstein)
        else -> key
    }
}
