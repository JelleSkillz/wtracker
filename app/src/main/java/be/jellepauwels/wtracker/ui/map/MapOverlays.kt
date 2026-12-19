package be.jellepauwels.wtracker.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.location.GnssQuality
import be.jellepauwels.wtracker.map.MapOrientation
import be.jellepauwels.wtracker.ui.theme.MapUiColors
import kotlin.math.roundToInt

/**
 * Shows the map orientation. The needle always points to north on the map.
 * Filled (primary colour) while the map turns with the walking direction.
 */
@Composable
internal fun OrientationButton(orientation: MapOrientation, bearing: Float, onClick: () -> Unit) {
    val following = orientation == MapOrientation.HeadingUp
    SmallFloatingActionButton(
        onClick = onClick,
        containerColor = if (following) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.primaryContainer,
    ) {
        // Needle (and the "N" in north-up mode) turn together, so they keep pointing north.
        Box(modifier = Modifier.size(32.dp).rotate(-bearing)) {
            if (!following) {
                Text(
                    text = stringResource(R.string.compass_north),
                    fontSize = 9.sp,
                    lineHeight = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_compass_needle),
                contentDescription = stringResource(
                    if (following) R.string.orientation_heading_up else R.string.orientation_north_up,
                ),
                tint = Color.Unspecified,
                modifier = Modifier
                    .align(if (following) Alignment.Center else Alignment.BottomCenter)
                    .size(if (following) 24.dp else 20.dp),
            )
        }
    }
}

/** Centre on my position and follow me. Filled (primary colour) while the map follows. */
@Composable
internal fun LocationButton(following: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    SmallFloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        containerColor = if (following) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.primaryContainer,
        contentColor = if (following) MaterialTheme.colorScheme.onPrimary
        else MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_my_location),
            contentDescription = stringResource(
                if (following) R.string.location_following else R.string.location_center,
            ),
        )
    }
}

@Composable
internal fun ImportProgressCard(progress: Float, modifier: Modifier = Modifier) {
    Card(modifier = modifier.padding(32.dp)) {
        Column(modifier = Modifier.padding(16.dp).width(240.dp)) {
            if (progress < 0f) {
                Text(stringResource(R.string.import_busy), style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(modifier = Modifier.padding(top = 12.dp))
            } else {
                Text(
                    stringResource(R.string.import_progress, (progress * 100).toInt()),
                    style = MaterialTheme.typography.bodyMedium,
                )
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
}

/** Bottom-left overlay: GPS quality, current elevation, scale bar and attribution. */
@Composable
internal fun MapStatusOverlay(
    accuracyM: Float?,
    gnss: GnssQuality?,
    elevationM: Double?,
    metersPerPixel: Double,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (gnss != null || accuracyM != null) {
            val parts = buildList {
                accuracyM?.let { add(stringResource(R.string.gps_accuracy, it.roundToInt())) }
                gnss?.let { q ->
                    add(stringResource(R.string.gps_satellites, q.used, q.visible))
                    if (q.dualFrequency) add(stringResource(R.string.gps_dual_frequency))
                }
            }
            MapBadge(
                text = stringResource(R.string.gps_label) + " " + parts.joinToString(" · "),
                fontSize = 11.sp,
                color = MapUiColors.badgeText,
            )
        }
        elevationM?.let { height ->
            MapBadge(
                text = stringResource(R.string.current_elevation, height.roundToInt()),
                fontSize = 13.sp,
                color = MapUiColors.badgeText,
            )
        }
        ScaleBar(metersPerPixel)
        MapBadge(
            text = stringResource(R.string.map_attribution),
            fontSize = 10.sp,
            color = MapUiColors.badgeSubtleText,
            horizontalPadding = 4.dp,
            verticalPadding = 1.dp,
        )
    }
}

@Composable
private fun MapBadge(
    text: String,
    fontSize: TextUnit,
    color: Color,
    horizontalPadding: Dp = 6.dp,
    verticalPadding: Dp = 2.dp,
) {
    Text(
        text = text,
        fontSize = fontSize,
        color = color,
        modifier = Modifier
            .background(MapUiColors.badgeBackground, RoundedCornerShape(4.dp))
            .padding(horizontal = horizontalPadding, vertical = verticalPadding),
    )
}
