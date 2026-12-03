package be.jellepauwels.wtracker.export

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.data.Hike
import be.jellepauwels.wtracker.data.height
import be.jellepauwels.wtracker.data.PointFlag
import be.jellepauwels.wtracker.data.TrackPoint
import be.jellepauwels.wtracker.data.WandelDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Writes a hike as GPX 1.1 and shares it through the Android share menu. */
object GpxExport {

    /** Opens the share menu with the hike as .gpx file. Returns false if the hike was not found. */
    suspend fun share(context: Context, hikeId: Long): Boolean {
        val file = withContext(Dispatchers.IO) {
            val dao = WandelDatabase.get(context).hikeDao()
            val hike = dao.hike(hikeId) ?: return@withContext null
            write(context, hike, dao.points(hikeId))
        } ?: return false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("application/gpx+xml")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, context.getString(R.string.gpx_share)))
        return true
    }

    private fun write(context: Context, hike: Hike, points: List<TrackPoint>): File {
        val dir = File(context.cacheDir, "gpx").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // Only keep the latest export.
        val name = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.ROOT).format(Date(hike.startTime))
        val file = File(dir, "wtracker_$name.gpx")
        file.bufferedWriter().use { out ->
            out.write(toGpx(hike, points, context.getString(R.string.app_name)))
        }
        return file
    }

    /** Only points that count (flag Valid); one track segment per recording segment. */
    fun toGpx(hike: Hike, points: List<TrackPoint>, creator: String): String {
        val time = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val title = hike.name ?: SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date(hike.startTime))
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<gpx version=\"1.1\" creator=\"").append(escape(creator))
                .append("\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
            append("  <metadata><time>").append(time.format(Date(hike.startTime))).append("</time></metadata>\n")
            append("  <trk>\n    <name>").append(escape(title)).append("</name>\n")
            points.filter { it.flag == PointFlag.Valid }.groupBy { it.segment }.toSortedMap().values.forEach { segment ->
                append("    <trkseg>\n")
                for (p in segment) {
                    append("      <trkpt lat=\"").append(p.lat).append("\" lon=\"").append(p.lon).append("\">")
                    p.height?.let { append("<ele>").append("%.1f".format(Locale.ROOT, it)).append("</ele>") }
                    append("<time>").append(time.format(Date(p.time))).append("</time>")
                    append("</trkpt>\n")
                }
                append("    </trkseg>\n")
            }
            append("  </trk>\n</gpx>\n")
        }
    }

    private fun escape(text: String) =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
