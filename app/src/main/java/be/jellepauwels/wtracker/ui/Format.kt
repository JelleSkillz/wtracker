package be.jellepauwels.wtracker.ui

import android.content.Context
import be.jellepauwels.wtracker.R
import java.util.Locale

/** "850 m" below 1 km, "1,23 km" (with the phone's decimal sign) above. */
fun formatDistance(context: Context, meters: Double): String =
    if (meters < 1000) context.getString(R.string.distance_m, meters.toInt())
    else context.getString(R.string.distance_km, meters / 1000)

/** "1:05:09" or "5:09". */
fun formatDuration(millis: Long): String {
    val total = millis.coerceAtLeast(0) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(Locale.ROOT, h, m, s)
    else "%d:%02d".format(Locale.ROOT, m, s)
}

/** "4,8 km/u" with the phone's decimal sign. */
fun formatSpeed(context: Context, kmh: Double): String = context.getString(R.string.speed_kmh, kmh)
