package be.jellepauwels.wtracker.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Hike::class, TrackPoint::class, HikeRun::class], version = 3, exportSchema = false)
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

        /** Phase 8: saved runs and a summary per hike. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE hikes ADD COLUMN distanceM REAL")
                db.execSQL("ALTER TABLE hikes ADD COLUMN totalMs INTEGER")
                db.execSQL("ALTER TABLE hikes ADD COLUMN ascentM REAL")
                db.execSQL("ALTER TABLE hikes ADD COLUMN kcal REAL")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS hike_runs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "hikeId INTEGER NOT NULL, start INTEGER NOT NULL, `end` INTEGER, endedBy TEXT NOT NULL, " +
                        "FOREIGN KEY(hikeId) REFERENCES hikes(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_hike_runs_hikeId ON hike_runs (hikeId)")
            }
        }

        @Volatile private var instance: WandelDatabase? = null

        fun get(context: Context): WandelDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    WandelDatabase::class.java,
                    "wtracker.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
            }
    }
}
