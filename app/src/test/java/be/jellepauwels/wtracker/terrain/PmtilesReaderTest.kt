package be.jellepauwels.wtracker.terrain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

class PmtilesReaderTest {

    private fun resource(name: String) = File(javaClass.classLoader!!.getResource("terrain/$name")!!.toURI())

    @Test
    fun tileIdsFollowTheSpec() {
        assertEquals(0L, PmtilesReader.tileId(0, 0, 0))
        assertEquals(1L, PmtilesReader.tileId(1, 0, 0))
        assertEquals(2L, PmtilesReader.tileId(1, 0, 1))
        assertEquals(3L, PmtilesReader.tileId(1, 1, 1))
        assertEquals(4L, PmtilesReader.tileId(1, 1, 0))
        assertEquals(5L, PmtilesReader.tileId(2, 0, 0))
        assertEquals(19078479L, PmtilesReader.tileId(12, 3423, 1763))
    }

    @Test
    fun readsTheSameTileAsThePmtilesTool() {
        PmtilesReader(resource("botrange.pmtiles")).use { reader ->
            assertEquals(12, reader.maxZoom)
            assertArrayEquals(resource("botrange-12-2117-1380.webp").readBytes(), reader.tile(12, 2117, 1380))
            assertNull(reader.tile(12, 2118, 1380))
            assertNull(reader.tile(11, 1058, 690))
        }
    }

    @Test
    fun terrariumDecoding() {
        // 694 m: 694 + 32768 = 33462 = 130 * 256 + 182
        val argb = (0xFF shl 24) or (130 shl 16) or (182 shl 8) or 0
        assertEquals(694.0, TerrainElevation.terrarium(argb), 0.001)
    }

    @Test
    fun terrainElevation_interpolatesBilinearlyAndCachesTiles() {
        fun encodeTerrarium(heightM: Double): Int {
            val raw = ((heightM + 32768.0) * 256.0).toInt()
            val r = (raw shr 16) and 0xFF
            val g = (raw shr 8) and 0xFF
            val b = raw and 0xFF
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        // Synthetic ramp inside tile 12/2117/1380: height(ix, iy) = 100 + ix + 2 * iy.
        var decodeCalls = 0
        val syntheticTile = IntArray(TerrainElevation.TILE_SIZE * TerrainElevation.TILE_SIZE) { idx ->
            val ix = idx % TerrainElevation.TILE_SIZE
            val iy = idx / TerrainElevation.TILE_SIZE
            encodeTerrarium(100.0 + ix + 2.0 * iy)
        }
        TerrainElevation(listOf(resource("botrange.pmtiles"))) {
            decodeCalls++
            syntheticTile
        }.use { terrain ->
            assertTrue(terrain.available)
            val z = 12
            val n = 1 shl z
            val size = TerrainElevation.TILE_SIZE
            // Pixel (10.5, 20.5) inside tile (2117, 1380): halfway between four pixel centres -> 100 + 10.5 + 2*20.5 = 151.5
            val wx = 2117.0 * size + 10.5 + 0.5
            val wy = 1380.0 * size + 20.5 + 0.5
            val lon = wx / (n * size) * 360.0 - 180.0
            val lat = Math.toDegrees(kotlin.math.atan(kotlin.math.sinh(PI * (1.0 - 2.0 * wy / (n * size)))))

            val h1 = terrain.elevationAt(lat, lon)
            assertNotNull(h1)
            assertEquals(151.5, h1!!, 0.05)

            // Second lookup inside the same tile hits the cache.
            val h2 = terrain.elevationAt(lat, lon)
            assertEquals(h1, h2!!, 0.0001)
            assertEquals(1, decodeCalls)

            // Outside the single tile in botrange.pmtiles returns null.
            assertNull(terrain.elevationAt(0.0, 0.0))
        }
    }

    /**
     * Only runs on the PC after ./02_terrain.sh: the whole file can be read (also through the
     * leaf directories), and places in every country have elevation tiles.
     */
    @Test
    fun readsTheWholeTerrainFile() {
        val file = File("../data-pipeline/output/terrain.pmtiles")
        assumeTrue(file.exists())
        PmtilesReader(file).use { reader ->
            val z = reader.maxZoom
            val (x0, y0) = tile(z, 2.48, 53.6)
            val (x1, y1) = tile(z, 7.24, 49.4)
            var found = 0
            for (x in x0..x1) for (y in y0..y1) if (reader.tile(z, x, y) != null) found++
            assertTrue("tiles found: $found", found > 1000)
            val places = mapOf(
                "Botrange" to (6.0932 to 50.5013),
                "Brussel" to (4.3517 to 50.8466),
                "Amsterdam" to (4.9041 to 52.3676),
                "Vaalserberg" to (6.0208 to 50.7548),
                "Luxemburg" to (6.1296 to 49.6116),
            )
            for ((name, lonLat) in places) {
                val (x, y) = tile(z, lonLat.first, lonLat.second)
                assertNotNull(name, reader.tile(z, x, y))
            }
        }
    }

    private fun tile(z: Int, lon: Double, lat: Double): Pair<Int, Int> {
        val n = 1 shl z
        val r = Math.toRadians(lat)
        val x = floor((lon + 180) / 360 * n).toInt()
        val y = floor((1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 * n).toInt()
        return x to y
    }
}
