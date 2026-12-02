package be.jellepauwels.wtracker.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [Hike::class, TrackPoint::class], version = 1, exportSchema = false)
abstract class WandelDatabase : RoomDatabase() {
    abstract fun hikeDao(): HikeDao

    companion object {
        @Volatile private var instance: WandelDatabase? = null

        fun get(context: Context): WandelDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    WandelDatabase::class.java,
                    "wtracker.db",
                ).build().also { instance = it }
            }
    }
}
