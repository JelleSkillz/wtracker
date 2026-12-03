package be.jellepauwels.wtracker.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A route imported from a GPX file (phase 10), kept apart from the recorded hikes. */
@Entity(tableName = "routes")
data class ImportedRoute(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val importedAt: Long,
    val distanceM: Double,
    val ascentM: Double,
    val descentM: Double,
    val estimatedMs: Long,
)

/** One point of an imported route, in order ([seq]), with its distance from the start. */
@Entity(
    tableName = "route_points",
    foreignKeys = [ForeignKey(entity = ImportedRoute::class, parentColumns = ["id"], childColumns = ["routeId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("routeId")],
)
data class RoutePointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val routeId: Long,
    val seq: Int,
    val lat: Double,
    val lon: Double,
    val elevation: Double?,
    val distanceM: Double,
)
