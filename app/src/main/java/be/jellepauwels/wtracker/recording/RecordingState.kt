package be.jellepauwels.wtracker.recording

import android.os.SystemClock
import be.jellepauwels.wtracker.stats.HikeStats
import be.jellepauwels.wtracker.stats.ProfilePoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the screen needs to know about a running recording. Null = not recording. */
data class Recording(
    val hikeId: Long,
    val paused: Boolean = false,
    /** Paused automatically because of a vehicle (car, bus, train). */
    val vehicle: Boolean = false,
    val stats: HikeStats = HikeStats(),
    /** Recorded time before the current run (sum of earlier runs between pauses). */
    val elapsedBeforeMs: Long = 0,
    /** [SystemClock.elapsedRealtime] when the current run started; null while paused. */
    val runningSince: Long? = SystemClock.elapsedRealtime(),
) {
    /** Distance of the valid points, in metres. */
    val distanceM: Double get() = stats.distanceM

    /** Recorded time, without pauses. */
    fun elapsedMs(now: Long = SystemClock.elapsedRealtime()): Long =
        elapsedBeforeMs + (runningSince?.let { now - it } ?: 0)
}

/** Shared between [RecordingService] (writes) and the map screen (reads). */
object RecordingState {
    internal val mutable = MutableStateFlow<Recording?>(null)
    val recording: StateFlow<Recording?> = mutable

    /** Counted points of the running recording, one list per segment (split at pauses). */
    internal val mutableTrack = MutableStateFlow<List<List<LatLon>>>(emptyList())
    val track: StateFlow<List<List<LatLon>>> = mutableTrack

    /** Smoothed elevation profile of the running recording (distance, height). */
    internal val mutableProfile = MutableStateFlow<List<ProfilePoint>>(emptyList())
    val profile: StateFlow<List<ProfilePoint>> = mutableProfile

    internal fun addPoint(point: LatLon) {
        val segments = mutableTrack.value
        mutableTrack.value = if (segments.isEmpty()) listOf(listOf(point))
        else segments.dropLast(1) + listOf(segments.last() + point)
    }

    /** After a pause the line continues as a new segment. */
    internal fun newSegment() {
        if (mutableTrack.value.lastOrNull()?.isNotEmpty() == true) {
            mutableTrack.value = mutableTrack.value + listOf(emptyList())
        }
    }
}

/** A point of the track drawn on the map. */
data class LatLon(val lat: Double, val lon: Double)
