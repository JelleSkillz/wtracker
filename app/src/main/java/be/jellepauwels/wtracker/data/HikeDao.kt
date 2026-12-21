package be.jellepauwels.wtracker.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface HikeDao {
    @Insert
    suspend fun insertHike(hike: Hike): Long

    @Update
    suspend fun updateHike(hike: Hike)

    @Query("SELECT * FROM hikes WHERE id = :id")
    suspend fun hike(id: Long): Hike?

    @Query("SELECT * FROM hikes WHERE id = :id")
    fun hikeFlow(id: Long): Flow<Hike?>

    /** Finished hikes, newest first. */
    @Query("SELECT * FROM hikes WHERE state = 'Finished' ORDER BY startTime DESC")
    fun finishedHikes(): Flow<List<Hike>>

    @Query("SELECT * FROM hikes WHERE state = 'Finished' AND distanceM IS NULL")
    suspend fun hikesWithoutSummary(): List<Hike>

    @Query("UPDATE hikes SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String?)

    @Query("DELETE FROM hikes WHERE id = :id")
    suspend fun deleteHike(id: Long)

    @Query("SELECT * FROM hike_runs WHERE hikeId = :hikeId ORDER BY start")
    suspend fun runs(hikeId: Long): List<HikeRun>

    @Query("DELETE FROM hike_runs WHERE hikeId = :hikeId")
    suspend fun deleteRuns(hikeId: Long)

    @Insert
    suspend fun insertRuns(runs: List<HikeRun>)

    @Transaction
    suspend fun replaceRuns(hikeId: Long, runs: List<HikeRun>) {
        deleteRuns(hikeId)
        insertRuns(runs)
    }

    /** A hike that was still recording when the app stopped (crash, killed by the system). */
    @Query("SELECT * FROM hikes WHERE state != 'Finished' ORDER BY startTime DESC LIMIT 1")
    suspend fun unfinishedHike(): Hike?

    @Insert
    suspend fun insertPoint(point: TrackPoint): Long

    @Query("SELECT MAX(time) FROM track_points WHERE hikeId = :hikeId")
    suspend fun lastPointTime(hikeId: Long): Long?

    /** Filters can change the flag of earlier points (recovery after signal loss, vehicle). */
    @Query("UPDATE track_points SET flag = :flag WHERE hikeId = :hikeId AND time = :time")
    suspend fun setFlag(hikeId: Long, time: Long, flag: PointFlag)

    @Query("SELECT * FROM track_points WHERE hikeId = :hikeId ORDER BY time")
    suspend fun points(hikeId: Long): List<TrackPoint>

    @Query("SELECT * FROM track_points WHERE hikeId = :hikeId AND flag = 'Valid' ORDER BY time ASC LIMIT 1")
    suspend fun firstValidPoint(hikeId: Long): TrackPoint?

    @Query("SELECT * FROM track_points WHERE hikeId = :hikeId AND flag = 'Valid' ORDER BY time DESC LIMIT 1")
    suspend fun lastValidPoint(hikeId: Long): TrackPoint?

    /** Points that still miss a height (recorded before phase 7, or without elevation data). */
    @Query(
        "SELECT * FROM track_points WHERE id > :afterId AND " +
            "(elevation IS NULL OR (altitudeMsl IS NULL AND altitude IS NOT NULL)) ORDER BY id LIMIT :limit",
    )
    suspend fun pointsWithoutHeight(afterId: Long, limit: Int): List<TrackPoint>

    @Query("UPDATE track_points SET elevation = :elevation, altitudeMsl = :altitudeMsl WHERE id = :id")
    suspend fun setHeight(id: Long, elevation: Double?, altitudeMsl: Double?)
}
