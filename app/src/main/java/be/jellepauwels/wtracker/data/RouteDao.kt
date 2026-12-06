package be.jellepauwels.wtracker.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface RouteDao {
    @Insert
    suspend fun insertRoute(route: ImportedRoute): Long

    @Insert
    suspend fun insertPoints(points: List<RoutePointEntity>)

    /** Saves a route with its points in one go. Returns the new id. */
    @Transaction
    suspend fun insert(route: ImportedRoute, points: List<RoutePointEntity>): Long {
        val id = insertRoute(route)
        insertPoints(points.map { it.copy(routeId = id) })
        return id
    }

    @Query("SELECT * FROM routes ORDER BY importedAt DESC")
    fun routes(): Flow<List<ImportedRoute>>

    @Query("SELECT * FROM routes WHERE id = :id")
    suspend fun route(id: Long): ImportedRoute?

    @Query("SELECT * FROM routes WHERE id = :id")
    fun routeFlow(id: Long): Flow<ImportedRoute?>

    @Query("SELECT * FROM route_points WHERE routeId = :routeId ORDER BY seq")
    suspend fun points(routeId: Long): List<RoutePointEntity>

    @Query("SELECT * FROM routes ORDER BY id")
    suspend fun allRoutes(): List<ImportedRoute>

    @Query("SELECT COUNT(*) FROM route_points WHERE routeId = :routeId")
    suspend fun pointCount(routeId: Long): Int

    @Query("SELECT * FROM route_points WHERE routeId = :routeId ORDER BY seq LIMIT 1")
    suspend fun firstPoint(routeId: Long): RoutePointEntity?

    @Query("UPDATE routes SET importedAt = :time WHERE id = :id")
    suspend fun touch(id: Long, time: Long)

    @Query("UPDATE routes SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM routes WHERE id = :id")
    suspend fun delete(id: Long)
}
