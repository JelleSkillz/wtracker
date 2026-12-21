package be.jellepauwels.wtracker.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** One recorded hike ("tocht"). */
@Entity(tableName = "hikes")
data class Hike(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String? = null,
    /** Epoch milliseconds. */
    val startTime: Long,
    /** Epoch milliseconds; null while recording. */
    val endTime: Long? = null,
    val state: HikeState = HikeState.Recording,
    // Summary, saved at Stop (for the list; the summary screen recalculates the rest).
    val distanceM: Double? = null,
    /** Recorded time without manual pauses and vehicle stretches. */
    val totalMs: Long? = null,
    val ascentM: Double? = null,
    /** Estimated energy use with the weight at that time; null without a weight. */
    val kcal: Double? = null,
)

enum class HikeState { Recording, Paused, Finished }
