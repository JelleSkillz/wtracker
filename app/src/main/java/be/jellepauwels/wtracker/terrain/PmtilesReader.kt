package be.jellepauwels.wtracker.terrain

import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream

/**
 * Minimal reader for local PMTiles v3 files: reads one tile by z/x/y.
 * MapLibre reads the same files for drawing; this reader is for our own lookups
 * (the height of a point). Spec: https://github.com/protomaps/PMTiles/blob/main/spec/v3/spec.md
 */
class PmtilesReader(file: File) : Closeable {

    private val raf = RandomAccessFile(file, "r")
    private val header: Header
    private val rootDirectory: List<Entry>
    private val leafCache = object : LinkedHashMap<Long, List<Entry>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, List<Entry>>) = size > LEAF_CACHE
    }

    init {
        try {
            val bytes = read(0, HEADER_SIZE)
            require(String(bytes, 0, 7, Charsets.US_ASCII) == "PMTiles" && bytes[7].toInt() == 3) {
                "Not a PMTiles v3 file: ${file.name}"
            }
            header = Header.parse(bytes)
            rootDirectory = readDirectory(header.rootDirOffset, header.rootDirLength)
        } catch (t: Throwable) {
            raf.close()
            throw t
        }
    }

    val minZoom get() = header.minZoom
    val maxZoom get() = header.maxZoom

    /** The raw tile bytes, or null when the file has no tile there. */
    @Synchronized
    fun tile(z: Int, x: Int, y: Int): ByteArray? {
        val id = tileId(z, x, y)
        var directory = rootDirectory
        repeat(MAX_DEPTH) {
            val entry = findEntry(directory, id) ?: return null
            if (entry.runLength > 0) {
                val data = read(header.tileDataOffset + entry.offset, entry.length)
                return decompress(data, header.tileCompression)
            }
            val leafOffset = header.leafDirsOffset + entry.offset
            directory = leafCache.getOrPut(leafOffset) { readDirectory(leafOffset, entry.length.toLong()) }
        }
        return null
    }

    override fun close() = raf.close()

    private fun readDirectory(offset: Long, length: Long): List<Entry> {
        val bytes = decompress(read(offset, length.toInt()), header.internalCompression)
        return parseDirectory(bytes)
    }

    private fun read(offset: Long, length: Int): ByteArray {
        require(offset >= 0 && length >= 0) { "Invalid PMTiles slice: offset=$offset length=$length" }
        val bytes = ByteArray(length)
        raf.seek(offset)
        raf.readFully(bytes)
        return bytes
    }

    internal data class Entry(val tileId: Long, val offset: Long, val length: Int, val runLength: Int)

    private class Header(
        val rootDirOffset: Long,
        val rootDirLength: Long,
        val leafDirsOffset: Long,
        val tileDataOffset: Long,
        val internalCompression: Int,
        val tileCompression: Int,
        val minZoom: Int,
        val maxZoom: Int,
    ) {
        companion object {
            fun parse(bytes: ByteArray): Header {
                val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                return Header(
                    rootDirOffset = b.getLong(8),
                    rootDirLength = b.getLong(16),
                    leafDirsOffset = b.getLong(40),
                    tileDataOffset = b.getLong(56),
                    internalCompression = bytes[97].toInt() and 0xFF,
                    tileCompression = bytes[98].toInt() and 0xFF,
                    minZoom = bytes[100].toInt() and 0xFF,
                    maxZoom = bytes[101].toInt() and 0xFF,
                )
            }
        }
    }

    internal companion object {
        const val HEADER_SIZE = 127
        const val MAX_DEPTH = 4
        const val LEAF_CACHE = 64
        const val COMPRESSION_NONE = 1
        const val COMPRESSION_GZIP = 2

        fun decompress(bytes: ByteArray, compression: Int): ByteArray = when (compression) {
            0, COMPRESSION_NONE -> bytes
            COMPRESSION_GZIP -> GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
            else -> throw IllegalStateException("Unsupported PMTiles compression $compression")
        }

        /** Tile id: all tiles of lower zooms first, then the Hilbert curve position at this zoom. */
        fun tileId(z: Int, x: Int, y: Int): Long {
            val n = 1L shl z
            var acc = ((1L shl (2 * z)) - 1) / 3
            var tx = x.toLong()
            var ty = y.toLong()
            var s = n / 2
            while (s > 0) {
                val rx = if (tx and s > 0) 1L else 0L
                val ry = if (ty and s > 0) 1L else 0L
                acc += s * s * ((3 * rx) xor ry)
                if (ry == 0L) {
                    if (rx == 1L) {
                        tx = n - 1 - tx
                        ty = n - 1 - ty
                    }
                    val t = tx; tx = ty; ty = t
                }
                s /= 2
            }
            return acc
        }

        fun parseDirectory(bytes: ByteArray): List<Entry> {
            var pos = 0
            fun varint(): Long {
                var result = 0L
                var shift = 0
                while (true) {
                    require(pos < bytes.size && shift < 64) { "Malformed varint in PMTiles directory" }
                    val b = bytes[pos++].toInt() and 0xFF
                    result = result or ((b and 0x7F).toLong() shl shift)
                    if (b and 0x80 == 0) return result
                    shift += 7
                }
            }
            val count = varint().toInt()
            require(count >= 0) { "Invalid PMTiles directory count: $count" }
            val ids = LongArray(count)
            var last = 0L
            for (i in 0 until count) { last += varint(); ids[i] = last }
            val runs = IntArray(count) { varint().toInt() }
            val lengths = IntArray(count) { varint().toInt() }
            val offsets = LongArray(count)
            for (i in 0 until count) {
                val v = varint()
                offsets[i] = if (v == 0L && i > 0) offsets[i - 1] + lengths[i - 1] else v - 1
            }
            return List(count) { Entry(ids[it], offsets[it], lengths[it], runs[it]) }
        }

        /** The last entry with tileId <= [id], if [id] falls inside it (or it is a leaf directory). */
        fun findEntry(entries: List<Entry>, id: Long): Entry? {
            var lo = 0
            var hi = entries.size - 1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val c = entries[mid].tileId.compareTo(id)
                when {
                    c == 0 -> return entries[mid]
                    c < 0 -> lo = mid + 1
                    else -> hi = mid - 1
                }
            }
            if (hi < 0) return null
            val e = entries[hi]
            return when {
                e.runLength == 0 -> e
                id - e.tileId < e.runLength -> e
                else -> null
            }
        }
    }
}
