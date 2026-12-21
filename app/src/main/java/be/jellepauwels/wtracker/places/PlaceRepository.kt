package be.jellepauwels.wtracker.places

import android.content.Context
import be.jellepauwels.wtracker.data.Place
import be.jellepauwels.wtracker.data.PlaceWithTags
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import be.jellepauwels.wtracker.data.WandelDatabase
import be.jellepauwels.wtracker.recording.Heights
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Saving, changing and deleting saved places. */
object PlaceRepository {

    /** All saved places with their tags, newest first; updates when something changes. */
    fun all(context: Context): Flow<List<PlaceWithTags>> {
        val dao = WandelDatabase.get(context).placeDao()
        return combine(dao.places(), dao.tags()) { places, tags ->
            val byPlace = tags.groupBy({ it.placeId }, { it.tag })
            places.map { PlaceWithTags(it, byPlace[it.id].orEmpty().sorted()) }
        }
    }

    /** Saves a new place at [lat], [lon], with its height from the elevation data. Returns the new id. */
    suspend fun add(context: Context, lat: Double, lon: Double, name: String, note: String, photo: String?, tags: List<String>): Long =
        withContext(Dispatchers.IO) {
            val elevation = Heights(context).use { it.elevation(lat, lon) }
            val place = Place(
                lat = lat,
                lon = lon,
                elevation = elevation,
                name = name.trim(),
                note = note.trim(),
                photo = photo,
                createdAt = System.currentTimeMillis(),
            )
            WandelDatabase.get(context).placeDao().insert(place, tags)
        }

    /** Saves the changed name, note, photo and tags of [place]. */
    suspend fun update(context: Context, place: Place, tags: List<String>) = withContext(Dispatchers.IO) {
        WandelDatabase.get(context).placeDao().update(place.copy(name = place.name.trim(), note = place.note.trim()), tags)
    }

    /** Deletes [place] and its tags. */
    suspend fun delete(context: Context, place: Place) = withContext(Dispatchers.IO) {
        WandelDatabase.get(context).placeDao().delete(place.id)
        PlacePhotos.delete(context, place.photo)
    }
}
