package be.jellepauwels.wtracker.ui.map

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.route.RouteMath
import be.jellepauwels.wtracker.map.MapColors
import be.jellepauwels.wtracker.route.LoadedRoute
import be.jellepauwels.wtracker.route.RouteProgress
import be.jellepauwels.wtracker.ui.formatDistance
import be.jellepauwels.wtracker.ui.formatDuration
import kotlin.math.roundToInt

/**
 * The shown route: name and numbers; while walking on it also done and remaining.
 * Tap to show the elevation profile with my position; the cross hides the route.
 */
@Composable
fun RouteBar(
    route: LoadedRoute,
    progress: RouteProgress?,
    onHide: () -> Unit,
    onReverse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val stats = route.stats
    ElevatedCard(onClick = { expanded = !expanded }, modifier = modifier.fillMaxWidth().animateContentSize()) {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    route.route.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = BLUE,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onHide, modifier = Modifier.size(36.dp)) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.route_hide), Modifier.size(18.dp))
                }
            }
            val line = when {
                progress == null -> stringResource(
                    R.string.route_summary,
                    formatDistance(context, stats.distanceM),
                    stats.elevation.ascentM.roundToInt(),
                    formatDuration(stats.estimatedMs),
                )
                progress.onRoute -> stringResource(
                    R.string.route_progress,
                    formatDistance(context, progress.doneM),
                    formatDistance(context, progress.remainingM),
                )
                else -> stringResource(R.string.route_off, formatDistance(context, progress.offRouteM))
            }
            Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 12.dp))
            if (expanded) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (progress != null) {
                        Text(
                            stringResource(
                                R.string.route_summary,
                                formatDistance(context, stats.distanceM),
                                stats.elevation.ascentM.roundToInt(),
                                formatDuration(stats.estimatedMs),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    IconButton(onClick = onReverse, modifier = Modifier.size(32.dp)) {
                        Icon(
                            painterResource(R.drawable.ic_swap_horiz),
                            stringResource(R.string.route_reverse),
                            Modifier.size(18.dp),
                        )
                    }
                }
                ElevationProfile(
                    stats.profile,
                    Modifier.padding(top = 4.dp, end = 12.dp),
                    showPosition = progress != null && progress.offRouteM <= RouteMath.SHOW_POSITION_M,
                    markerDistanceM = progress?.doneM,
                    markerColor = BLUE,
                    markerNear = progress?.onRoute == false,
                )
            }
        }
    }
}

private val BLUE = Color(android.graphics.Color.parseColor(MapColors.IMPORTED_ROUTE))
