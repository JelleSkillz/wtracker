package be.jellepauwels.wtracker.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Hike::class, TrackPoint::class], version = 2, exportSchema = false)
abstract class WandelDatabase : RoomDatabase() {
    abstract fun hikeDao(): HikeDao

    companion object {
        /** Phase 7: height above sea level per point. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE track_points ADD COLUMN altitudeMsl REAL")
                db.execSQL("ALTER TABLE track_points ADD COLUMN elevation REAL")
            }
        }

        @Volatile private var instance: WandelDatabase? = null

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
