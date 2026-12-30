package be.jellepauwels.wtracker.map

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import be.jellepauwels.wtracker.settings.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

sealed interface DownloadError {
    data object WifiRequired : DownloadError
    data class NotEnoughSpace(val neededBytes: Long, val availableBytes: Long) : DownloadError
    data object ChecksumMismatch : DownloadError
    data class Network(val detail: String?) : DownloadError
}

sealed interface DownloadState {
    data object Queued : DownloadState
    data class Downloading(val downloadedBytes: Long, val totalBytes: Long) : DownloadState {
        val progress: Float
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else -1f
    }

    data object Verifying : DownloadState
    data class Failed(val error: DownloadError) : DownloadState
}

/**
 * Downloads regional map packages in the background with HTTP Range resume, Wi-Fi check,
 * free-space check, and SHA-256 verification before activating files in [MapFiles.folder].
 */
object RegionDownloader {

    private const val SPACE_MARGIN = 50L * 1024 * 1024
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val MAX_REDIRECTS = 5
    private const val MAX_CONCURRENT_DOWNLOADS = 2

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloadSemaphore = Semaphore(MAX_CONCURRENT_DOWNLOADS)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val mutableStates = MutableStateFlow<Map<String, DownloadState>>(emptyMap())

    /** Live download state per region id. */
    val states: StateFlow<Map<String, DownloadState>> = mutableStates.asStateFlow()

    /** Starts or resumes downloading [region]. Keeps running if the Maps screen is closed. */
    fun start(
        context: Context,
        region: CatalogRegion,
        catalogVersion: String,
        baseUrl: String = RegionCatalog.DEFAULT_BASE_URL,
    ) {
        if (jobs[region.id]?.isActive == true) return
        val appContext = context.applicationContext
        mutableStates.update { it + (region.id to DownloadState.Queued) }
        val job = scope.launch {
            try {
                downloadSemaphore.withPermit {
                    downloadRegion(appContext, region, catalogVersion, baseUrl)
                }
                mutableStates.update { it - region.id }
            } catch (e: CancellationException) {
                mutableStates.update { it - region.id }
                throw e
            } catch (e: DownloadFailedException) {
                mutableStates.update { it + (region.id to DownloadState.Failed(e.error)) }
            } catch (e: Exception) {
                mutableStates.update { it + (region.id to DownloadState.Failed(DownloadError.Network(e.message))) }
            } finally {
                jobs.remove(region.id)
            }
        }
        jobs[region.id] = job
    }

    /** Queues multiple regions for download (at most [MAX_CONCURRENT_DOWNLOADS] run in parallel). */
    fun startAll(
        context: Context,
        regions: List<CatalogRegion>,
        catalogVersion: String,
        baseUrl: String = RegionCatalog.DEFAULT_BASE_URL,
    ) {
        for (region in regions) start(context, region, catalogVersion, baseUrl)
    }

    /** Cancels an active or queued download; partial .part files are kept so a later retry resumes. */
    fun cancel(regionId: String) {
        jobs.remove(regionId)?.cancel()
        mutableStates.update { it - regionId }
    }

    /** Cancels multiple active or queued downloads. */
    fun cancelAll(regionIds: Iterable<String>) {
        for (id in regionIds) cancel(id)
    }

    fun clearError(regionId: String) {
        mutableStates.update { current ->
            if (current[regionId] is DownloadState.Failed) current - regionId else current
        }
    }

    private suspend fun downloadRegion(
        context: Context,
        region: CatalogRegion,
        catalogVersion: String,
        baseUrl: String,
    ) {
        if (AppSettings.get(context).mapsWifiOnly && !isOnWifi(context)) {
            throw DownloadFailedException(DownloadError.WifiRequired)
        }

        val dir = MapFiles.folder(context)
        val totalBytes = region.files.sumOf { it.size }
        val existingPartBytes = region.files.sumOf { f ->
            val part = File(dir, "${f.localName(region.id)}.part")
            if (part.isFile) part.length().coerceAtMost(f.size) else 0L
        }
        val remainingBytes = (totalBytes - existingPartBytes).coerceAtLeast(0L)
        val availableBytes = dir.usableSpace
        if (availableBytes < remainingBytes + SPACE_MARGIN) {
            throw DownloadFailedException(DownloadError.NotEnoughSpace(remainingBytes + SPACE_MARGIN, availableBytes))
        }

        var completedBytes = 0L
        mutableStates.update { it + (region.id to DownloadState.Downloading(existingPartBytes, totalBytes)) }

        for (file in region.files) {
            coroutineContext.ensureActive()
            val localName = file.localName(region.id)
            val part = File(dir, "$localName.part")
            downloadFile(
                url = file.downloadUrl(baseUrl),
                part = part,
                expectedSize = file.size,
                onProgress = { fileDone ->
                    mutableStates.update {
                        it + (region.id to DownloadState.Downloading(completedBytes + fileDone, totalBytes))
                    }
                },
            )
            completedBytes += file.size
        }

        mutableStates.update { it + (region.id to DownloadState.Verifying) }

        val staged = region.files.map { file ->
            coroutineContext.ensureActive()
            val localName = file.localName(region.id)
            val part = File(dir, "$localName.part")
            if (file.sha256.isNotBlank()) {
                val actual = sha256Hex(part)
                if (!actual.equals(file.sha256, ignoreCase = true)) {
                    part.delete()
                    throw DownloadFailedException(DownloadError.ChecksumMismatch)
                }
            }
            part to File(dir, localName)
        }

        for ((part, target) in staged) {
            Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }

        RegionCatalog.markInstalled(
            context,
            InstalledRegion(
                id = region.id,
                version = catalogVersion,
                files = staged.map { it.second.name },
                size = totalBytes,
            ),
        )
        MapFiles.notifyChanged()
    }

    private suspend fun downloadFile(
        url: String,
        part: File,
        expectedSize: Long,
        onProgress: (Long) -> Unit,
    ) {
        if (part.isFile && expectedSize > 0L && part.length() == expectedSize) {
            onProgress(expectedSize)
            return
        }
        var offset = if (part.isFile && expectedSize > 0L && part.length() < expectedSize) part.length() else 0L
        if (offset == 0L && part.exists()) part.delete()

        val conn = openWithRedirects(url, offset)
        try {
            val code = conn.responseCode
            val append = when {
                code == HttpURLConnection.HTTP_PARTIAL && offset > 0L -> true
                code == HttpURLConnection.HTTP_OK -> {
                    offset = 0L
                    false
                }
                code == 416 && offset > 0L -> {
                    // Server rejected range (e.g. file changed on server): restart from 0.
                    conn.disconnect()
                    part.delete()
                    downloadFile(url, part, expectedSize, onProgress)
                    return
                }
                else -> throw IOException("HTTP $code")
            }

            onProgress(offset)
            var written = offset
            var lastReported = -1L
            conn.inputStream.use { inp ->
                FileOutputStream(part, append).use { out ->
                    val buffer = ByteArray(1 shl 16)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = inp.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        written += n
                        if (written - lastReported >= 256 * 1024L || written == expectedSize) {
                            lastReported = written
                            onProgress(written)
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    /** Follows HTTP 3xx redirects manually so Range headers survive cross-host redirects (GitHub Releases). */
    private fun openWithRedirects(initialUrl: String, rangeOffset: Long): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECTS + 1) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                if (rangeOffset > 0L) setRequestProperty("Range", "bytes=$rangeOffset-")
            }
            val code = conn.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw IOException("Redirect without Location")
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IOException("Too many redirects")
    }

    private fun isOnWifi(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private class DownloadFailedException(val error: DownloadError) : Exception()
}

/** Computes the lowercase hex SHA-256 digest of [file]. */
fun sha256Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(1 shl 16)
    file.inputStream().use { inp ->
        while (true) {
            val n = inp.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
