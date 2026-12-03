package be.jellepauwels.wtracker.terrain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    /** Only runs on the PC after ./02_terrain.sh: every Belgian tile at zoom 12 can be read. */
    @Test
    fun readsEveryTileOfTheBelgiumFile() {
        val file = File("../data-pipeline/output/terrain.pmtiles")
        assumeTrue(file.exists())
        PmtilesReader(file).use { reader ->
            val z = reader.maxZoom
            val (x0, y0) = tile(z, 2.6, 51.45)
            val (x1, y1) = tile(z, 6.35, 49.55)
            for (x in x0..x1) for (y in y0..y1) assertNotNull("tile $z/$x/$y", reader.tile(z, x, y))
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
