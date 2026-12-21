package be.jellepauwels.wtracker.recording

import android.content.Context
import be.jellepauwels.wtracker.data.WandelDatabase
import be.jellepauwels.wtracker.settings.BodySettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Loading and recalculating saved hikes. */
object HikeRepository {

    /** The summary of one hike, recalculated from its points (null if it does not exist). */
    suspend fun summary(context: Context, hikeId: Long): HikeSummary? = withContext(Dispatchers.Default) {
        val dao = WandelDatabase.get(context).hikeDao()
        val hike = dao.hike(hikeId) ?: return@withContext null
        val summary = HikeReplay.summarize(hike, dao.points(hikeId), dao.runs(hikeId), BodySettings.body(context))
        // The energy use stays the one of that day (weight may have changed since).
        if (hike.kcal != null) summary.copy(stats = summary.stats.copy(kcal = hike.kcal)) else summary
    }

    /** Hikes recorded before phase 8 get their summary (distance, time, climb) for the list. */
    suspend fun backfillSummaries(context: Context) = withContext(Dispatchers.Default) {
        val dao = WandelDatabase.get(context).hikeDao()
        for (hike in dao.hikesWithoutSummary()) {
            val s = HikeReplay.summarize(hike, dao.points(hike.id), dao.runs(hike.id), null)
            dao.updateHike(
                hike.copy(
                    endTime = hike.endTime ?: dao.lastPointTime(hike.id) ?: hike.startTime,
                    distanceM = s.stats.distanceM,
                    totalMs = s.stats.totalMs,
                    ascentM = s.stats.elevation.ascentM,
                ),
            )
        }
    }
}
