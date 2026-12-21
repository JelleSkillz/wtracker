package be.jellepauwels.wtracker.map

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** One downloadable file inside a regional package (basemap, terrain, contours, routes or search). */
data class CatalogFile(
    val name: String,
    val size: Long,
    val sha256: String,
    val url: String? = null,
) {
    /**
     * Local filename in the app's maps folder.
     * Supports both region-prefixed names ("basemap-belgium-antwerp.pmtiles") and legacy short
     * names ("basemap.pmtiles" -> "basemap-belgium-antwerp.pmtiles").
     */
    fun localName(regionId: String): String {
        if (name.contains('-')) return name
        val dot = name.lastIndexOf('.')
        return if (dot > 0) "${name.substring(0, dot)}-$regionId${name.substring(dot)}" else "$name-$regionId"
    }

    /** Download URL for this file, relative to [baseUrl] when no explicit [url] is set. */
    fun downloadUrl(baseUrl: String): String =
        url?.takeIf { it.isNotBlank() } ?: "${baseUrl.trimEnd('/')}/$name"
}

/** One downloadable region in catalog.json (e.g. a Belgian province or French region). */
data class CatalogRegion(
    val id: String,
    val country: String,
    val nameNl: String,
    val nameEn: String,
    val bbox: DoubleArray,
    val size: Long,
    val files: List<CatalogFile>,
) {
    fun displayName(languageTag: String): String =
        if (languageTag.lowercase().startsWith("nl")) nameNl else nameEn
}

/** The full regional catalogue published alongside the map packages. */
data class MapCatalog(
    val version: String,
    val regions: List<CatalogRegion>,
)

/** Locally recorded state of one downloaded region. */
data class InstalledRegion(
    val id: String,
    val version: String,
    val files: List<String>,
    val size: Long,
)

enum class RegionStatus { NotInstalled, Installed, UpdateAvailable }

/** Computes the status of [region] against [catalogVersion] and the locally [installed] record. */
fun regionStatus(
    region: CatalogRegion,
    catalogVersion: String,
    installed: InstalledRegion?,
): RegionStatus = when {
    installed == null -> RegionStatus.NotInstalled
    installed.version != catalogVersion -> RegionStatus.UpdateAvailable
    else -> RegionStatus.Installed
}

/**
 * Fetches, caches and tracks regional map packages from GitHub Releases.
 * Network calls only happen when the user explicitly opens/refreshes the Maps screen or starts a download.
 */
object RegionCatalog {

    const val DEFAULT_BASE_URL = "https://github.com/JelleSkillz/wtracker/releases/download/maps-v2"
    private const val CACHE_FILE = "catalog-cache.json"
    private const val INSTALLED_FILE = "installed-regions.json"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000

    /** Loads the last fetched catalog from disk, or null if none was cached yet. */
    suspend fun loadCached(context: Context): MapCatalog? = withContext(Dispatchers.IO) {
        val file = File(MapFiles.folder(context), CACHE_FILE)
        if (!file.isFile) return@withContext null
        runCatching { parseCatalog(file.readText()) }.getOrNull()
    }

    /** Downloads catalog.json from [baseUrl], parses it, and updates the local cache. */
    suspend fun fetch(context: Context, baseUrl: String = DEFAULT_BASE_URL): Result<MapCatalog> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = URL("${baseUrl.trimEnd('/')}/catalog.json")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) throw IOException("HTTP $code")
                    val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val parsed = parseCatalog(text)
                    File(MapFiles.folder(context), CACHE_FILE).writeText(text, Charsets.UTF_8)
                    parsed
                } finally {
                    conn.disconnect()
                }
            }
        }

    /** Returns all installed regions whose files are still present on disk. */
    fun installed(context: Context): Map<String, InstalledRegion> {
        val dir = MapFiles.folder(context)
        val file = File(dir, INSTALLED_FILE)
        if (!file.isFile) return emptyMap()
        val parsed = runCatching { parseInstalled(file.readText()) }.getOrDefault(emptyList())
        return parsed
            .filter { r -> r.files.isNotEmpty() && r.files.all { File(dir, it).isFile } }
            .associateBy { it.id }
    }

    /** Records [region] as installed in installed-regions.json. */
    @Synchronized
    fun markInstalled(context: Context, region: InstalledRegion) {
        val current = installed(context).toMutableMap()
        current[region.id] = region
        saveInstalled(context, current.values)
    }

    /** Deletes all files belonging to [regionId] (including partial downloads) and refreshes the map. */
    @Synchronized
    fun deleteRegion(context: Context, regionId: String, catalogRegion: CatalogRegion? = null) {
        val dir = MapFiles.folder(context)
        val current = installed(context).toMutableMap()
        val removed = current.remove(regionId)
        val toDelete = buildSet {
            removed?.files?.let(::addAll)
            catalogRegion?.files?.forEach { add(it.localName(regionId)) }
        }
        for (name in toDelete) {
            File(dir, name).delete()
            File(dir, "$name.part").delete()
        }
        saveInstalled(context, current.values)
        MapFiles.notifyChanged()
    }

    private fun saveInstalled(context: Context, regions: Collection<InstalledRegion>) {
        val dir = MapFiles.folder(context)
        val target = File(dir, INSTALLED_FILE)
        val part = File(dir, "$INSTALLED_FILE.part")
        part.writeText(serializeInstalled(regions), Charsets.UTF_8)
        part.renameTo(target)
    }

    fun parseCatalog(json: String): MapCatalog {
        val root = JSONObject(json)
        val version = root.optString("version", "")
        val regionsArr = root.optJSONArray("regions") ?: JSONArray()
        val regions = ArrayList<CatalogRegion>(regionsArr.length())
        for (i in 0 until regionsArr.length()) {
            val r = regionsArr.getJSONObject(i)
            val id = r.getString("id")
            val nameObj = r.optJSONObject("name")
            val nameNl = nameObj?.optString("nl", id) ?: id
            val nameEn = nameObj?.optString("en", nameNl) ?: nameNl
            val bboxArr = r.optJSONArray("bbox")
            val bbox = if (bboxArr != null && bboxArr.length() == 4) {
                doubleArrayOf(
                    bboxArr.getDouble(0),
                    bboxArr.getDouble(1),
                    bboxArr.getDouble(2),
                    bboxArr.getDouble(3),
                )
            } else {
                DoubleArray(0)
            }
            val filesArr = r.optJSONArray("files") ?: JSONArray()
            val files = ArrayList<CatalogFile>(filesArr.length())
            for (j in 0 until filesArr.length()) {
                val f = filesArr.getJSONObject(j)
                files += CatalogFile(
                    name = f.getString("name"),
                    size = f.getLong("size"),
                    sha256 = f.optString("sha256", ""),
                    url = f.optString("url", "").takeIf { it.isNotBlank() },
                )
            }
            val size = r.optLong("size", files.sumOf { it.size })
            regions += CatalogRegion(
                id = id,
                country = r.optString("country", ""),
                nameNl = nameNl,
                nameEn = nameEn,
                bbox = bbox,
                size = size,
                files = files,
            )
        }
        return MapCatalog(version = version, regions = regions)
    }

    private fun parseInstalled(json: String): List<InstalledRegion> {
        val arr = JSONArray(json)
        val out = ArrayList<InstalledRegion>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val filesArr = o.optJSONArray("files") ?: JSONArray()
            val files = (0 until filesArr.length()).map { filesArr.getString(it) }
            out += InstalledRegion(
                id = o.getString("id"),
                version = o.optString("version", ""),
                files = files,
                size = o.optLong("size", 0L),
            )
        }
        return out
    }

    private fun serializeInstalled(regions: Collection<InstalledRegion>): String {
        val arr = JSONArray()
        for (r in regions.sortedBy { it.id }) {
            val files = JSONArray()
            r.files.forEach { files.put(it) }
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("version", r.version)
                    .put("size", r.size)
                    .put("files", files),
            )
        }
        return arr.toString(1)
    }
}
