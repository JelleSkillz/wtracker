package be.jellepauwels.wtracker.route

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import be.jellepauwels.wtracker.data.ImportedRoute
import be.jellepauwels.wtracker.data.RoutePointEntity
import be.jellepauwels.wtracker.data.WandelDatabase
import be.jellepauwels.wtracker.recording.Heights
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException

/** An imported route with its points and statistics, ready to show. */
data class LoadedRoute(val route: ImportedRoute, val points: List<RoutePoint>, val stats: RouteStats)

/** Importing, loading and showing GPX routes. */
object RouteRepository {

    sealed interface ImportResult {
        data class Success(val id: Long, val name: String) : ImportResult
        data object NotGpx : ImportResult
        data class Failed(val error: Throwable) : ImportResult
    }

    /** True if the file looks like a GPX file by its name. */
    fun isGpxName(name: String?) = name?.endsWith(".gpx", ignoreCase = true) == true

    /** Reads a GPX file, adds heights from the elevation data and saves it as a route. */
    suspend fun import(context: Context, uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        try {
            val content = context.contentResolver.openInputStream(uri)?.use { GpxParser.parse(it) }
                ?: throw IOException("Cannot open $uri")
            val name = content.name
                ?: displayName(context, uri)?.substringBeforeLast('.')?.replace('_', ' ')
                ?: "Route"
            // Heights from our own elevation data (same as the hikes); the file's own height as fallback.
            val points = Heights(context).use { heights ->
                RouteMath.points(content.lines) { p -> heights.elevation(p.lat, p.lon) ?: p.ele }
            }
            val stats = RouteMath.stats(points)
            val route = ImportedRoute(
                name = name,
                importedAt = System.currentTimeMillis(),
                distanceM = stats.distanceM,
                ascentM = stats.elevation.ascentM,
                descentM = stats.elevation.descentM,
                estimatedMs = stats.estimatedMs,
            )
            val entities = points.mapIndexed { i, p ->
                RoutePointEntity(routeId = 0, seq = i, lat = p.lat, lon = p.lon, elevation = p.elevation, distanceM = p.distanceM)
            }
            val id = WandelDatabase.get(context).routeDao().insert(route, entities)
            ImportResult.Success(id, name)
        } catch (e: GpxFormatException) {
            ImportResult.NotGpx
        } catch (e: Exception) {
            ImportResult.Failed(e)
        }
    }

    suspend fun load(context: Context, id: Long): LoadedRoute? = withContext(Dispatchers.IO) {
        val dao = WandelDatabase.get(context).routeDao()
        val route = dao.route(id) ?: return@withContext null
        val points = dao.points(id).map { RoutePoint(it.lat, it.lon, it.elevation, it.distanceM) }
        LoadedRoute(route, points, RouteMath.stats(points))
    }

    fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
}

/** The route shown on the map (at most one). Remembered between app starts. */
object ShownRoute {
    private const val PREFS = "route"
    private const val KEY_ID = "shown_id"

    private val mutable = MutableStateFlow<LoadedRoute?>(null)
    val route: StateFlow<LoadedRoute?> = mutable.asStateFlow()

    /** Increases when the map should zoom to the whole route (after choosing it). */
    private val mutableFit = MutableStateFlow(0)
    val fitRequests: StateFlow<Int> = mutableFit.asStateFlow()

    suspend fun show(context: Context, id: Long) {
        val loaded = RouteRepository.load(context, id) ?: return
        prefs(context).edit().putLong(KEY_ID, id).apply()
        mutable.value = loaded
        mutableFit.value++
    }

    fun hide(context: Context) {
        prefs(context).edit().remove(KEY_ID).apply()
        mutable.value = null
    }

    /** After an app start: show the route that was shown before. */
    suspend fun restore(context: Context) {
        if (mutable.value != null) return
        val id = prefs(context).getLong(KEY_ID, 0)
        if (id == 0L) return
        mutable.value = RouteRepository.load(context, id) ?: run { hide(context); null }
    }

    /** The route was renamed or deleted in the list. */
    suspend fun refresh(context: Context, id: Long) {
        if (mutable.value?.route?.id != id) return
        val loaded = RouteRepository.load(context, id)
        if (loaded == null) hide(context) else mutable.value = loaded
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
