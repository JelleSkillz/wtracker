package be.jellepauwels.wtracker.map

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Map files (.pmtiles) live in the app's private storage, in the folder "maps".
 * The user imports them with the file picker or downloads them per region in the Maps screen;
 * they stay there until removed.
 *
 * Several files can sit next to each other (one set per region).
 * A file whose name starts with "basemap" is used as a base map,
 * a file whose name starts with "terrain" as elevation data (relief shading, height lookup),
 * a file whose name starts with "contours" as contour lines,
 * a file whose name starts with "routes" as hiking routes, node numbers and MTB paths.
 * Search indexes "search.db" and "search-*.db" live in the same folder.
 */
object MapFiles {

    private const val FOLDER = "maps"
    private const val EXTENSION = ".pmtiles"
    private const val BASEMAP_PREFIX = "basemap"
    private const val TERRAIN_PREFIX = "terrain"
    private const val CONTOURS_PREFIX = "contours"
    private const val ROUTES_PREFIX = "routes"
    private const val SEARCH_PREFIX = "search"
    private const val SEARCH_EXTENSION = ".db"

    private val mutableChanges = MutableStateFlow(0)

    /** Increments whenever files in the maps folder are added, updated or deleted. */
    val changes: StateFlow<Int> = mutableChanges.asStateFlow()

    fun notifyChanged() {
        mutableChanges.value++
    }

    /** All imported search indexes (search.db and search-*.db), sorted by name. */
    fun searchDbs(context: Context): List<File> =
        folder(context).listFiles { f ->
            f.isFile && f.name.startsWith(SEARCH_PREFIX) && f.name.endsWith(SEARCH_EXTENSION)
        }?.sortedBy { it.name }.orEmpty()

    /** The imported map files, grouped by kind. */
    data class Imported(
        val basemaps: List<File>,
        val terrains: List<File>,
        val contours: List<File>,
        val routes: List<File> = emptyList(),
    )

    fun imported(context: Context) = Imported(
        basemaps(context),
        terrains(context),
        filesStartingWith(context, CONTOURS_PREFIX),
        filesStartingWith(context, ROUTES_PREFIX),
    )

    fun folder(context: Context): File = File(context.filesDir, FOLDER).apply { mkdirs() }

    /** All imported base map files, sorted by name. */
    fun basemaps(context: Context): List<File> = filesStartingWith(context, BASEMAP_PREFIX)

    /** All imported elevation data files, sorted by name. */
    fun terrains(context: Context): List<File> = filesStartingWith(context, TERRAIN_PREFIX)

    private fun filesStartingWith(context: Context, prefix: String): List<File> =
        folder(context).listFiles { f -> f.isFile && f.name.startsWith(prefix) && f.name.endsWith(EXTENSION) }
            ?.sortedBy { it.name }
            .orEmpty()

    sealed interface ImportResult {
        data class Success(val file: File) : ImportResult
        data object NotPmtiles : ImportResult
        data object NotEnoughSpace : ImportResult
        data class Failed(val error: Throwable) : ImportResult
    }

    /**
     * Copies the chosen file into the maps folder. A file with the same name is replaced.
     * [onProgress] gets a value between 0 and 1 (or -1 when the size is unknown) on the main thread.
     */
    suspend fun import(
        context: Context,
        uri: Uri,
        onProgress: (Float) -> Unit,
    ): ImportResult = withContext(Dispatchers.IO) {
        var temp: File? = null
        try {
            val (displayName, size) = queryNameAndSize(context, uri)
            val name = displayName?.let(::safeFileName)
            val isSearch = name != null && name.startsWith(SEARCH_PREFIX, ignoreCase = true) && name.endsWith(SEARCH_EXTENSION, ignoreCase = true)
            if (name == null || (!isSearch && !name.endsWith(EXTENSION, ignoreCase = true))) {
                return@withContext ImportResult.NotPmtiles
            }
            val dir = folder(context)
            if (size > 0 && dir.usableSpace < size + SPACE_MARGIN) {
                return@withContext ImportResult.NotEnoughSpace
            }

            val target = if (isSearch) {
                File(dir, name.substring(0, name.length - SEARCH_EXTENSION.length).lowercase() + SEARCH_EXTENSION)
            } else {
                File(dir, name.substring(0, name.length - EXTENSION.length) + EXTENSION)
            }
            val part = File(dir, "${target.name}.part").also { temp = it }
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
            input.use { inp ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(1 shl 20)
                    var copied = 0L
                    var lastReported = -1
                    var reportedUnknown = false
                    while (true) {
                        val n = inp.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        copied += n
                        if (size > 0) {
                            val percent = (copied * 100 / size).toInt()
                            if (percent != lastReported) {
                                lastReported = percent
                                val progress = copied.toFloat() / size
                                withContext(Dispatchers.Main) { onProgress(progress) }
                            }
                        } else if (!reportedUnknown) {
                            reportedUnknown = true
                            withContext(Dispatchers.Main) { onProgress(-1f) }
                        }
                    }
                }
            }
            if (if (isSearch) !isSqlite(part) else !isPmtiles(part)) {
                part.delete()
                return@withContext ImportResult.NotPmtiles
            }
            Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            temp = null
            notifyChanged()
            ImportResult.Success(target)
        } catch (e: CancellationException) {
            temp?.delete()
            throw e
        } catch (e: Exception) {
            temp?.delete()
            ImportResult.Failed(e)
        }
    }

    /** PMTiles v3 files start with the ASCII bytes "PMTiles" followed by version byte 3. */
    private fun isPmtiles(file: File): Boolean = file.inputStream().use { inp ->
        val header = ByteArray(8)
        inp.read(header) == 8 &&
            String(header, 0, 7, Charsets.US_ASCII) == "PMTiles" &&
            header[7].toInt() == 3
    }

    /** SQLite files start with "SQLite format 3". */
    private fun isSqlite(file: File): Boolean = file.inputStream().use { inp ->
        val header = ByteArray(15)
        inp.read(header) == 15 && String(header, Charsets.US_ASCII) == "SQLite format 3"
    }

    private fun queryNameAndSize(context: Context, uri: Uri): Pair<String?, Long> {
        context.contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null,
        )?.use { c ->
            if (c.moveToFirst()) {
                val name = c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let(c::getString)
                val size = c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }
                    ?.let(c::getLong) ?: -1L
                return name to size
            }
        }
        return uri.lastPathSegment to -1L
    }

    /** Keeps only safe characters, so a picked name can never point outside the maps folder. */
    private fun safeFileName(name: String): String? =
        name.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
            .takeIf { it.isNotBlank() && it != "." && it != ".." }

    private const val SPACE_MARGIN = 50L * 1024 * 1024
}
