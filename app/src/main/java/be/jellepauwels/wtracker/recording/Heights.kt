package be.jellepauwels.wtracker.recording

import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.location.altitude.AltitudeConverter
import android.os.Build
import be.jellepauwels.wtracker.data.WandelDatabase
import be.jellepauwels.wtracker.map.MapFiles
import be.jellepauwels.wtracker.terrain.TerrainElevation

/**
 * Height of a point above sea level.
 * - From the elevation data (terrain*.pmtiles): accurate and steady, the preferred source.
 * - From the GPS: its altitude is above the WGS84 ellipsoid (about 45 m too high in Belgium).
 *   Android 14+ converts it offline to metres above sea level.
 */
class Heights(private val context: Context) : AutoCloseable {

    private val terrain = TerrainElevation(MapFiles.terrains(context))
    private val converter = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) AltitudeConverter() else null

    /** From the elevation data; fast once the tile is loaded. */
    fun elevation(lat: Double, lon: Double): Double? = terrain.elevationAt(lat, lon)

    /** GPS altitude converted to metres above sea level. Slow the first time: not on the main thread. */
    fun altitudeMsl(lat: Double, lon: Double, altitude: Double): Double? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        val location = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = lat
            longitude = lon
            this.altitude = altitude
        }
        return runCatching {
            converter!!.addMslAltitudeToLocation(context, location)
            location.mslAltitudeMeters
        }.getOrNull()
    }

    override fun close() = terrain.close()

    companion object {
        /** Adds the heights to points recorded before phase 7 (or before the elevation data). */
        suspend fun backfill(context: Context) {
            val dao = WandelDatabase.get(context).hikeDao()
            Heights(context).use { heights ->
                var after = 0L
                while (true) {
                    val points = dao.pointsWithoutHeight(after, BATCH)
                    if (points.isEmpty()) break
                    for (p in points) {
                        val elevation = p.elevation ?: heights.elevation(p.lat, p.lon)
                        val msl = p.altitudeMsl ?: p.altitude?.let { heights.altitudeMsl(p.lat, p.lon, it) }
                        if (elevation != p.elevation || msl != p.altitudeMsl) dao.setHeight(p.id, elevation, msl)
                    }
                    after = points.last().id
                }
            }
        }

        private const val BATCH = 500
    }
}
