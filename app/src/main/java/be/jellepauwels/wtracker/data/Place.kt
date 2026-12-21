package be.jellepauwels.wtracker.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A point the user saved on the map (v2): a name, a note and maybe a photo. */
@Entity(tableName = "places")
data class Place(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val lat: Double,
    val lon: Double,
    /** Height above sea level in metres, from the elevation data; null when unknown. */
    val elevation: Double?,
    val name: String,
    val note: String,
    /** File name of the photo in filesDir/places, or null without photo. */
    val photo: String?,
    val createdAt: Long,
)

/** One tag of a [Place]. Tags are stored in lower case. */
@Entity(
    tableName = "place_tags",
    primaryKeys = ["placeId", "tag"],
    foreignKeys = [ForeignKey(entity = Place::class, parentColumns = ["id"], childColumns = ["placeId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("tag")],
)
data class PlaceTag(val placeId: Long, val tag: String)

/** A place with its tags, as shown in the list and on the map. */
data class PlaceWithTags(val place: Place, val tags: List<String>)
