package be.jellepauwels.wtracker.terrain

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/**
 * Height of a point from the elevation data (terrain*.pmtiles: Mapterhorn,
 * terrarium-encoded WebP tiles of 512 px, up to zoom 12, about 15 m per pixel in Belgium).
 * Used for the current height on the map and, in phase 7, for the climb of a hike.
 */
class TerrainElevation internal constructor(
    files: List<File>,
    private val decodeTile: (ByteArray) -> IntArray?,
) : AutoCloseable {

    constructor(files: List<File>) : this(files, ::decodeBitmap)

    private data class TileKey(val readerIndex: Int, val z: Int, val x: Int, val y: Int)

    private val readers = files.mapNotNull { runCatching { PmtilesReader(it) }.getOrNull() }
    private val tileCache = object : LinkedHashMap<TileKey, IntArray?>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<TileKey, IntArray?>) = size > TILE_CACHE
    }

    val available get() = readers.isNotEmpty()

    /** Height in metres above sea level, or null when there is no elevation data for this point. */
    @Synchronized
    fun elevationAt(lat: Double, lon: Double): Double? {
        for ((readerIndex, reader) in readers.withIndex()) {
            val z = reader.maxZoom
            val n = 1 shl z
            // Position in pixels on the whole world at this zoom, centre of pixel at .5
            val px = (lon + 180.0) / 360.0 * n * TILE_SIZE - 0.5
            val latRad = Math.toRadians(lat)
            val py = (1.0 - ln(tan(latRad) + 1.0 / kotlin.math.cos(latRad)) / PI) / 2.0 * n * TILE_SIZE - 0.5
            val x0 = floor(px).toLong()
            val y0 = floor(py).toLong()
            val fx = px - x0
            val fy = py - y0
            val h00 = height(readerIndex, reader, z, x0, y0) ?: continue
            val h10 = height(readerIndex, reader, z, x0 + 1, y0) ?: h00
            val h01 = height(readerIndex, reader, z, x0, y0 + 1) ?: h00
            val h11 = height(readerIndex, reader, z, x0 + 1, y0 + 1) ?: h00
            val top = h00 + (h10 - h00) * fx
            val bottom = h01 + (h11 - h01) * fx
            return top + (bottom - top) * fy
        }
        return null
    }

    /** Height of one pixel (world pixel coordinates at zoom [z]). */
    private fun height(readerIndex: Int, reader: PmtilesReader, z: Int, wx: Long, wy: Long): Double? {
        val tx = Math.floorDiv(wx, TILE_SIZE.toLong()).toInt()
        val ty = Math.floorDiv(wy, TILE_SIZE.toLong()).toInt()
        val pixels = pixels(readerIndex, reader, z, tx, ty) ?: return null
        val ix = (wx - tx.toLong() * TILE_SIZE).toInt()
        val iy = (wy - ty.toLong() * TILE_SIZE).toInt()
        return terrarium(pixels[iy * TILE_SIZE + ix])
    }

    private fun pixels(readerIndex: Int, reader: PmtilesReader, z: Int, x: Int, y: Int): IntArray? {
        val n = 1 shl z
        if (x !in 0 until n || y !in 0 until n) return null
        val key = TileKey(readerIndex, z, x, y)
        if (tileCache.containsKey(key)) return tileCache[key]
        val decoded = reader.tile(z, x, y)?.let(decodeTile)
        tileCache[key] = decoded
        return decoded
    }

    override fun close() = readers.forEach { it.close() }

    companion object {
        const val TILE_SIZE = 512
        private const val TILE_CACHE = 6

        private fun decodeBitmap(bytes: ByteArray): IntArray? {
            val options = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inPremultiplied = false
                inScaled = false
            }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
            if (bitmap.width != TILE_SIZE || bitmap.height != TILE_SIZE) {
                bitmap.recycle()
                return null
            }
            val pixels = IntArray(TILE_SIZE * TILE_SIZE)
            bitmap.getPixels(pixels, 0, TILE_SIZE, 0, 0, TILE_SIZE, TILE_SIZE)
            bitmap.recycle()
            return pixels
        }

        /** Terrarium encoding: height = R * 256 + G + B / 256 - 32768. */
        fun terrarium(argb: Int): Double {
            val r = (argb shr 16) and 0xFF
            val g = (argb shr 8) and 0xFF
            val b = argb and 0xFF
            return r * 256.0 + g + b / 256.0 - 32768.0
        }
    }
}
