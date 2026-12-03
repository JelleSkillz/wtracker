package be.jellepauwels.wtracker.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import be.jellepauwels.wtracker.stats.ProfilePoint
import be.jellepauwels.wtracker.ui.formatDistance
import be.jellepauwels.wtracker.ui.theme.TrackColors
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Elevation profile: height against distance, with a dot at the current position (the end).
 * The height axis shows at least [MIN_RANGE_M], so a flat walk also looks flat.
 */
@Composable
fun ElevationProfile(
    profile: List<ProfilePoint>,
    modifier: Modifier = Modifier,
    height: Dp = 90.dp,
    showPosition: Boolean = true,
    /** Where to put the dot (distance along the profile, m); null = at the end. */
    markerDistanceM: Double? = null,
) {
    if (profile.size < 2) return
    val context = LocalContext.current
    val points = downsample(profile, MAX_POINTS)
    val minE = points.minOf { it.elevationM }
    val maxE = points.maxOf { it.elevationM }
    val middle = (minE + maxE) / 2
    val range = max(maxE - minE, MIN_RANGE_M)
    val bottom = middle - range / 2
    val totalDistance = max(points.last().distanceM - points.first().distanceM, 1.0)
    val lineColor = TrackColors.recorded
    val fillColor = lineColor.copy(alpha = 0.15f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    Box(modifier = modifier.fillMaxWidth().height(height)) {
        Canvas(modifier = Modifier.fillMaxWidth().height(height).padding(top = 14.dp, bottom = 14.dp)) {
            fun x(p: ProfilePoint) = ((p.distanceM - points.first().distanceM) / totalDistance * size.width).toFloat()
            fun y(p: ProfilePoint) = (size.height - (p.elevationM - bottom) / range * size.height).toFloat()
            val line = Path().apply {
                moveTo(x(points.first()), y(points.first()))
                points.drop(1).forEach { lineTo(x(it), y(it)) }
            }
            val area = Path().apply {
                addPath(line)
                lineTo(x(points.last()), size.height)
                lineTo(x(points.first()), size.height)
                close()
            }
            drawPath(area, fillColor)
            drawPath(line, lineColor, style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round))
            if (!showPosition) return@Canvas
            val now = markerDistanceM?.let { d -> at(points, d) } ?: points.last()
            drawCircle(Color.White, radius = 5.dp.toPx(), center = Offset(x(now), y(now)))
            drawCircle(lineColor, radius = 3.5.dp.toPx(), center = Offset(x(now), y(now)))
        }
        Text("${maxE.roundToInt()} m", fontSize = 10.sp, color = labelColor, modifier = Modifier.align(Alignment.TopStart))
        Text("${minE.roundToInt()} m", fontSize = 10.sp, color = labelColor, modifier = Modifier.align(Alignment.BottomStart))
        Text(
            formatDistance(context, totalDistance),
            fontSize = 10.sp,
            color = labelColor,
            modifier = Modifier.align(Alignment.BottomEnd),
        )
    }
}

/** The profile point at distance [d], interpolated between the two points around it. */
private fun at(points: List<ProfilePoint>, d: Double): ProfilePoint {
    if (d <= points.first().distanceM) return points.first()
    for (i in 1 until points.size) {
        val b = points[i]
        if (b.distanceM >= d) {
            val a = points[i - 1]
            val t = if (b.distanceM == a.distanceM) 0.0 else (d - a.distanceM) / (b.distanceM - a.distanceM)
            return ProfilePoint(d, a.elevationM + t * (b.elevationM - a.elevationM))
        }
    }
    return points.last()
}

/** At most [max] points, keeping the first and the last. */
private fun downsample(points: List<ProfilePoint>, max: Int): List<ProfilePoint> {
    if (points.size <= max) return points
    val step = points.size.toDouble() / (max - 1)
    return List(max - 1) { points[(it * step).toInt()] } + points.last()
}

private const val MAX_POINTS = 300
private const val MIN_RANGE_M = 20.0
