package be.jellepauwels.wtracker.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.ui.theme.MapUiColors
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** Longest the bar may be. */
private val MAX_WIDTH = 100.dp

/**
 * Scale bar (m / km). [metersPerPixel] comes from the map at the current zoom and latitude.
 * Shows a round distance (1, 2 or 5 × 10ⁿ m) that fits in [MAX_WIDTH].
 */
@Composable
fun ScaleBar(metersPerPixel: Double, modifier: Modifier = Modifier) {
    if (metersPerPixel <= 0.0 || metersPerPixel.isNaN()) return
    val density = LocalDensity.current
    val maxPx = with(density) { MAX_WIDTH.toPx() }
    val meters = roundDistance(metersPerPixel * maxPx)
    val width = with(density) { (meters / metersPerPixel).toFloat().toDp() }
    val label = if (meters >= 1000) {
        stringResource(R.string.scale_km, (meters / 1000).toInt())
    } else {
        stringResource(R.string.scale_m, meters.toInt())
    }

    Column(
        modifier = modifier
            .background(MapUiColors.badgeBackground, RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Text(text = label, fontSize = 10.sp, lineHeight = 11.sp, color = MapUiColors.badgeSubtleText)
        Box(
            modifier = Modifier
                .width(width)
                .height(3.dp)
                .background(MapUiColors.badgeSubtleText),
        )
    }
}

/** Largest 1, 2 or 5 × 10ⁿ that is not more than [max]. */
internal fun roundDistance(max: Double): Double {
    val power = 10.0.pow(floor(log10(max)))
    return when {
        max >= 5 * power -> 5 * power
        max >= 2 * power -> 2 * power
        else -> power
    }
}
