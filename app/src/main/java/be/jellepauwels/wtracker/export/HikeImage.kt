package be.jellepauwels.wtracker.export

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.core.content.FileProvider
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.map.MapColors
import be.jellepauwels.wtracker.recording.HikeSummary
import be.jellepauwels.wtracker.ui.formatDistance
import be.jellepauwels.wtracker.ui.formatDuration
import be.jellepauwels.wtracker.ui.formatSpeed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/** A picture of a hike to share: the overview map with the main numbers and the profile below. */
object HikeImage {

    suspend fun share(context: Context, summary: HikeSummary, title: String, subtitle: String, map: Bitmap) {
        val file = withContext(Dispatchers.Default) {
            val image = draw(context, summary, title, subtitle, map)
            val dir = File(context.cacheDir, "share").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() } // Only keep the latest picture.
            File(dir, "wtracker_${summary.hike.id}.png").also { f ->
                f.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
                image.recycle()
            }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, context.getString(R.string.share_image)))
    }

    private fun draw(context: Context, s: HikeSummary, title: String, subtitle: String, map: Bitmap): Bitmap {
        val w = map.width
        val u = w / 400f // One "unit": the picture is laid out for a 400 wide screen.
        val pad = 20 * u
        val panel = 290 * u
        val out = Bitmap.createBitmap(w, (map.height + panel).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        c.drawBitmap(map, 0f, 0f, null)

        val dark = Color.parseColor("#1C1B1F")
        val grey = Color.parseColor("#6E6E6E")
        fun paint(size: Float, color: Int, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size * u
            this.color = color
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

        var y = map.height + pad + 22 * u
        c.drawText(ellipsize(title, paint(22f, dark, true), w - 2 * pad), pad, y, paint(22f, dark, true))
        y += 20 * u
        c.drawText(subtitle, pad, y, paint(13f, grey))

        // Three big numbers.
        val stats = s.stats
        val big = listOf(
            context.getString(R.string.stat_distance) to formatDistance(context, stats.distanceM),
            context.getString(R.string.stat_time) to formatDuration(stats.totalMs),
            context.getString(R.string.stat_ascent) to "${stats.elevation.ascentM.roundToInt()} m",
        )
        y += 42 * u
        drawColumns(c, big, pad, w - pad, y, paint(26f, Color.parseColor(MapColors.RECORDED_TRACK), true), paint(12f, grey))

        // A row of smaller numbers.
        val small = buildList {
            add(context.getString(R.string.stat_walking_average) to formatSpeed(context, stats.walkingAverageKmh))
            add(context.getString(R.string.stat_descent) to "${stats.elevation.descentM.roundToInt()} m")
            stats.kcal?.let { add(context.getString(R.string.stat_kcal) to "${it.roundToInt()} kcal") }
                ?: stats.elevation.maxM?.let { add(context.getString(R.string.stat_highest) to "${it.roundToInt()} m") }
        }
        y += 48 * u
        drawColumns(c, small, pad, w - pad, y, paint(17f, dark, true), paint(12f, grey))

        // Elevation profile.
        val top = y + 30 * u
        val bottom = out.height - 30 * u
        drawProfile(c, s, pad, top, w - pad, bottom)
        c.drawText(context.getString(R.string.app_name), pad, out.height - 10 * u, paint(11f, grey))
        return out
    }

    /** Values (big) with their label below, in equal columns. */
    private fun drawColumns(c: Canvas, items: List<Pair<String, String>>, left: Float, right: Float, y: Float, value: Paint, label: Paint) {
        val col = (right - left) / 3
        items.forEachIndexed { i, (name, text) ->
            val x = left + i * col
            c.drawText(text, x, y, value)
            c.drawText(ellipsize(name, label, col - label.textSize * 1.2f), x, y + label.textSize * 1.4f, label)
        }
    }

    private fun drawProfile(c: Canvas, s: HikeSummary, left: Float, top: Float, right: Float, bottom: Float) {
        val points = s.profile
        if (points.size < 2 || bottom - top < 10) return
        val minE = points.minOf { it.elevationM }
        val maxE = points.maxOf { it.elevationM }
        val range = max(maxE - minE, 20.0)
        val base = (minE + maxE) / 2 - range / 2
        val d0 = points.first().distanceM
        val total = max(points.last().distanceM - d0, 1.0)
        fun x(d: Double) = (left + (d - d0) / total * (right - left)).toFloat()
        fun y(e: Double) = (bottom - (e - base) / range * (bottom - top)).toFloat()
        val step = max(1, points.size / 400)
        val line = Path()
        points.forEachIndexed { i, p ->
            if (i % step != 0 && i != points.lastIndex) return@forEachIndexed
            if (i == 0) line.moveTo(x(p.distanceM), y(p.elevationM)) else line.lineTo(x(p.distanceM), y(p.elevationM))
        }
        val area = Path(line).apply {
            lineTo(right, bottom)
            lineTo(left, bottom)
            close()
        }
        val pink = Color.parseColor(MapColors.RECORDED_TRACK)
        c.drawPath(area, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pink; alpha = 40 })
        c.drawPath(line, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pink
            style = Paint.Style.STROKE
            strokeWidth = (right - left) / 200
            strokeJoin = Paint.Join.ROUND
        })
    }

    private fun ellipsize(text: String, paint: Paint, width: Float): String {
        if (paint.measureText(text) <= width) return text
        var end = text.length
        while (end > 1 && paint.measureText(text, 0, end) + paint.measureText("…") > width) end--
        return text.substring(0, end) + "…"
    }
}
