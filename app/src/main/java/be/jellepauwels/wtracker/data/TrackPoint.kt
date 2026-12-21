package be.jellepauwels.wtracker.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One raw GPS point of a hike. All points are kept; [flag] says whether a point counts,
 * so filters can be tuned later and hikes recalculated.
 */
@Entity(
    tableName = "track_points",
    foreignKeys = [
        ForeignKey(
            entity = Hike::class,
            parentColumns = ["id"],
            childColumns = ["hikeId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["hikeId", "time"])],
)
data class TrackPoint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val hikeId: Long,
    /** Epoch milliseconds (GPS time). */
    val time: Long,
    val lat: Double,
    val lon: Double,
    /** GPS altitude in metres (WGS84 ellipsoid, about 45 m too high in Belgium), if known. */
    val altitude: Double?,
    /** GPS altitude converted to metres above sea level (Android 14+), if known. */
    val altitudeMsl: Double? = null,
    /** Height above sea level from the elevation data (terrain*.pmtiles), if available. */
    val elevation: Double? = null,
    /** Horizontal accuracy in metres (68 %), if known. */
    val accuracy: Float?,
    /** Speed in m/s, if known. */
    val speed: Float?,
    val flag: PointFlag = PointFlag.Valid,
    /** A new segment starts after a pause, so the line is not drawn across the gap. */
    val segment: Int = 0,
)

/** Whether a point counts. Set by the filters (phase 4: accuracy; phase 5: more). */
/** Best known height above sea level: elevation data first, GPS as fallback. */
val TrackPoint.height: Double? get() = elevation ?: altitudeMsl

enum class PointFlag { Valid, Outlier, Estimated, Vehicle }
