package be.jellepauwels.wtracker.recording

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the screen needs to know about a running recording. Null = not recording. */
data class Recording(
    val hikeId: Long,
    /** Distance of the valid points, in metres. */
    val distanceM: Double = 0.0,
    val paused: Boolean = false,
    /** Recorded time before the current run (sum of earlier runs between pauses). */
    val elapsedBeforeMs: Long = 0,
    /** [SystemClock.elapsedRealtime] when the current run started; null while paused. */
    val runningSince: Long? = SystemClock.elapsedRealtime(),
) {
    /** Recorded time, without pauses. */
    fun elapsedMs(now: Long = SystemClock.elapsedRealtime()): Long =
        elapsedBeforeMs + (runningSince?.let { now - it } ?: 0)
}

/** Shared between [RecordingService] (writes) and the map screen (reads). */
object RecordingState {
    internal val mutable = MutableStateFlow<Recording?>(null)
    val recording: StateFlow<Recording?> = mutable
}
