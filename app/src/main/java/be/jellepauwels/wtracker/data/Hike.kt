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
)

enum class HikeState { Recording, Paused, Finished }
