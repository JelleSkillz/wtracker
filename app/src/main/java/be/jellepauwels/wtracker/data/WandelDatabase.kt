package be.jellepauwels.wtracker.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Hike::class, TrackPoint::class], version = 2, exportSchema = true)
abstract class WandelDatabase : RoomDatabase() {
    abstract fun hikeDao(): HikeDao

    companion object {
        @Volatile private var instance: WandelDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_track_points_hikeId_time` ON `track_points` (`hikeId`, `time`)")
                db.execSQL("DROP INDEX IF EXISTS `index_track_points_hikeId`")
            }
        }

        fun get(context: Context): WandelDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    WandelDatabase::class.java,
                    "wtracker.db",
                ).addMigrations(MIGRATION_1_2).build().also { instance = it }
            }
    }
}
