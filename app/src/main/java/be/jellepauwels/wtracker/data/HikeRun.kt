package be.jellepauwels.wtracker.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One stretch of recording (Start/Resume until Pause/Stop/vehicle), wall clock.
 * Saved so a hike can be recalculated later with exactly the same times as live.
 */
@Entity(
    tableName = "hike_runs",
    foreignKeys = [ForeignKey(entity = Hike::class, parentColumns = ["id"], childColumns = ["hikeId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("hikeId")],
)
data class HikeRun(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val hikeId: Long,
    val start: Long,
    val end: Long?,
    /** "Manual" or "Vehicle" (see stats.RunEnd). */
    val endedBy: String,
)
