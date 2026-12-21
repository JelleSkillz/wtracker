package be.jellepauwels.wtracker.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaceDao {
    @Insert
    suspend fun insertPlace(place: Place): Long

    @Update
    suspend fun updatePlace(place: Place)

    @Insert
    suspend fun insertTags(tags: List<PlaceTag>)

    @Query("DELETE FROM place_tags WHERE placeId = :placeId")
    suspend fun deleteTags(placeId: Long)

    /** Saves a new place with its tags. Returns the new id. */
    @Transaction
    suspend fun insert(place: Place, tags: List<String>): Long {
        val id = insertPlace(place)
        insertTags(tags.map { PlaceTag(id, it) })
        return id
    }

    /** Saves changes to a place and replaces its tags. */
    @Transaction
    suspend fun update(place: Place, tags: List<String>) {
        updatePlace(place)
        deleteTags(place.id)
        insertTags(tags.map { PlaceTag(place.id, it) })
    }

    @Query("SELECT * FROM places ORDER BY createdAt DESC")
    fun places(): Flow<List<Place>>

    @Query("SELECT * FROM place_tags")
    fun tags(): Flow<List<PlaceTag>>

    @Query("SELECT * FROM places WHERE id = :id")
    suspend fun place(id: Long): Place?

    @Query("SELECT tag FROM place_tags WHERE placeId = :placeId ORDER BY tag")
    suspend fun tagsOf(placeId: Long): List<String>

    /** All tags ever used, the most used first. */
    @Query("SELECT tag FROM place_tags GROUP BY tag ORDER BY COUNT(*) DESC, tag")
    suspend fun usedTags(): List<String>

    @Query("DELETE FROM places WHERE id = :id")
    suspend fun delete(id: Long)
}
