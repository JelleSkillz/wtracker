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

/** "2:07" (hours:minutes) or "45 min" below 1 hour; for remaining walking time. */
fun formatDurationShort(context: Context, millis: Long): String {
    val totalMin = (millis.coerceAtLeast(0) + 30_000) / 60_000
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) context.getString(R.string.duration_hm, h, m)
    else context.getString(R.string.duration_min, m)
}

/** Clock time such as "15:18", following the phone's 12/24-hour preference. */
fun formatClockTime(context: Context, epochMillis: Long): String =
    android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(epochMillis))

/** Distance split into (number, unit), e.g. ("6,31", "km") or ("850", "m"). */
fun splitDistance(context: Context, meters: Double): Pair<String, String> =
    if (meters < 1000) meters.toInt().toString() to context.getString(R.string.unit_m)
    else String.format(Locale.getDefault(), "%.2f", meters / 1000) to context.getString(R.string.unit_km)

/** Speed split into (number, unit), e.g. ("4,5", "km/u"). */
fun splitSpeed(context: Context, kmh: Double): Pair<String, String> =
    String.format(Locale.getDefault(), "%.1f", kmh) to context.getString(R.string.unit_kmh)
