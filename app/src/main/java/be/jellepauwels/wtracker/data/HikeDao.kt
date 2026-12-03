package be.jellepauwels.wtracker.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update

@Dao
interface HikeDao {
    @Insert
    suspend fun insertHike(hike: Hike): Long

    @Update
    suspend fun updateHike(hike: Hike)

    @Query("SELECT * FROM hikes WHERE id = :id")
    suspend fun hike(id: Long): Hike?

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

    /** Points that still miss a height (recorded before phase 7, or without elevation data). */
    @Query(
        "SELECT * FROM track_points WHERE id > :afterId AND " +
            "(elevation IS NULL OR (altitudeMsl IS NULL AND altitude IS NOT NULL)) ORDER BY id LIMIT :limit",
    )
    suspend fun pointsWithoutHeight(afterId: Long, limit: Int): List<TrackPoint>

    @Query("UPDATE track_points SET elevation = :elevation, altitudeMsl = :altitudeMsl WHERE id = :id")
    suspend fun setHeight(id: Long, elevation: Double?, altitudeMsl: Double?)
}
