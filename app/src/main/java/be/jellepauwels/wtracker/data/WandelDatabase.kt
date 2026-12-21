package be.jellepauwels.wtracker.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        Hike::class,
        TrackPoint::class,
        HikeRun::class,
        ImportedRoute::class,
        RoutePointEntity::class,
        Place::class,
        PlaceTag::class,
    ],
    version = 6,
    exportSchema = true,
)
abstract class WandelDatabase : RoomDatabase() {
    abstract fun hikeDao(): HikeDao
    abstract fun routeDao(): RouteDao
    abstract fun placeDao(): PlaceDao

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

        /** Phase 10: imported GPX routes. */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS routes (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "name TEXT NOT NULL, importedAt INTEGER NOT NULL, distanceM REAL NOT NULL, " +
                        "ascentM REAL NOT NULL, descentM REAL NOT NULL, estimatedMs INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS route_points (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "routeId INTEGER NOT NULL, seq INTEGER NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL, " +
                        "elevation REAL, distanceM REAL NOT NULL, " +
                        "FOREIGN KEY(routeId) REFERENCES routes(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_route_points_routeId ON route_points (routeId)")
            }
        }

        /** v2: saved places with tags. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS places (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "lat REAL NOT NULL, lon REAL NOT NULL, elevation REAL, name TEXT NOT NULL, " +
                        "note TEXT NOT NULL, photo TEXT, createdAt INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS place_tags (placeId INTEGER NOT NULL, tag TEXT NOT NULL, " +
                        "PRIMARY KEY(placeId, tag), " +
                        "FOREIGN KEY(placeId) REFERENCES places(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_place_tags_tag ON place_tags (tag)")
            }
        }

        /** Composite index on (hikeId, time) for faster track point queries. */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_track_points_hikeId_time` ON `track_points` (`hikeId`, `time`)")
                db.execSQL("DROP INDEX IF EXISTS `index_track_points_hikeId`")
            }
        }

        @Volatile private var instance: WandelDatabase? = null

        fun get(context: Context): WandelDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    WandelDatabase::class.java,
                    "wtracker.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build().also { instance = it }
            }
    }
}
