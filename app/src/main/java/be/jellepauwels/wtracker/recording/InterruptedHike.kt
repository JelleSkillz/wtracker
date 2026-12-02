package be.jellepauwels.wtracker.recording

import android.content.Context
import be.jellepauwels.wtracker.data.Hike
import be.jellepauwels.wtracker.data.HikeState
import be.jellepauwels.wtracker.data.WandelDatabase

/** A hike that was still recording when the app stopped (closed by the system, crash). */
object InterruptedHike {

    /** The interrupted hike, or null. Not while a recording is running. */
    suspend fun find(context: Context): Hike? {
        if (RecordingState.recording.value != null) return null
        return WandelDatabase.get(context).hikeDao().unfinishedHike()
    }

    /** Saves the hike as it is: it ends at its last point. */
    suspend fun finish(context: Context, hike: Hike) {
        val dao = WandelDatabase.get(context).hikeDao()
        val end = dao.lastPointTime(hike.id) ?: hike.startTime
        dao.updateHike(hike.copy(endTime = end, state = HikeState.Finished))
    }
}
