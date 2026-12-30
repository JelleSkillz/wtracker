package be.jellepauwels.wtracker.ui.map

import android.os.SystemClock
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.recording.Recording
import be.jellepauwels.wtracker.recording.RecordingState
import be.jellepauwels.wtracker.ui.formatClockTime
import be.jellepauwels.wtracker.ui.formatDistance
import be.jellepauwels.wtracker.ui.formatDuration
import be.jellepauwels.wtracker.ui.formatDurationShort
import be.jellepauwels.wtracker.ui.formatSpeed
import be.jellepauwels.wtracker.ui.splitDistance
import be.jellepauwels.wtracker.ui.splitSpeed
import be.jellepauwels.wtracker.ui.theme.MapUiColors
import be.jellepauwels.wtracker.ui.theme.TrackColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Compact floating recording pill: time, distance, speed and side-by-side Pause / Stop buttons,
 * with a subtle footer showing average speed and (when following a route) ETA + remaining time.
 * Tap the pill to expand all statistics and the live elevation profile.
 */
@Composable
fun RecordingControls(
    recording: Recording?,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onPauseResume: () -> Unit,
    modifier: Modifier = Modifier,
    remainingEstimateMs: Long? = null,
) {
    if (recording == null) {
        FloatingActionButton(
            onClick = onStart,
            containerColor = TrackColors.recorded,
            contentColor = Color.White,
            modifier = modifier,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_record),
                contentDescription = stringResource(R.string.recording_start),
            )
        }
        return
    }

    var confirmStop by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var wallNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(recording.runningSince) {
        if (recording.runningSince == null) return@LaunchedEffect
        while (true) {
            now = SystemClock.elapsedRealtime()
            wallNow = System.currentTimeMillis()
            delay(1000)
        }
    }

    var expanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val stats = recording.stats
    val (distVal, distUnit) = splitDistance(context, recording.distanceM)
    val (speedVal, speedUnit) = splitSpeed(context, stats.currentKmh)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MapUiColors.pillBackground,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MapUiColors.pillBorder),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .animateContentSize()
            .clickable { expanded = !expanded },
    ) {
        Column {
            if (recording.vehicle) {
                Text(
                    text = stringResource(R.string.vehicle_title),
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp),
                )
            }
            // Main compact row: 3 hairline-separated stats + side-by-side Pause / Stop buttons.
            Row(
                modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompactStat(
                        label = stringResource(R.string.stat_time),
                        value = formatDuration(recording.elapsedMs(now)),
                        unit = null,
                        dotColor = if (recording.paused) Color.Gray else TrackColors.recorded,
                        modifier = Modifier.weight(1.05f),
                    )
                    PillDivider()
                    CompactStat(
                        label = stringResource(R.string.stat_distance),
                        value = distVal,
                        unit = distUnit,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                    PillDivider()
                    CompactStat(
                        label = stringResource(R.string.stat_speed),
                        value = speedVal,
                        unit = speedUnit,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = onPauseResume,
                        shape = CircleShape,
                        color = Color.Transparent,
                        border = BorderStroke(1.dp, MapUiColors.pillButtonBorder),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(if (recording.paused) R.drawable.ic_play else R.drawable.ic_pause),
                                contentDescription = stringResource(
                                    if (recording.paused) R.string.recording_resume else R.string.recording_pause,
                                ),
                                tint = MapUiColors.pillText,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Surface(
                        onClick = { confirmStop = true },
                        shape = CircleShape,
                        color = TrackColors.recorded.copy(alpha = 0.14f),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_stop),
                                contentDescription = stringResource(R.string.recording_stop),
                                tint = TrackColors.recorded,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            // Subtle footer strip: average speed + (when on a route) ETA and remaining walking time.
            HorizontalDivider(thickness = 0.5.dp, color = MapUiColors.pillDivider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MapUiColors.pillFooter)
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = MapUiColors.pillMutedText)) {
                            append(stringResource(R.string.stat_avg_short))
                            append(" ")
                        }
                        withStyle(SpanStyle(color = MapUiColors.pillText, fontWeight = FontWeight.SemiBold)) {
                            append(formatSpeed(context, stats.averageKmh))
                        }
                    },
                    style = TextStyle(fontSize = 11.sp, fontFeatureSettings = "tnum"),
                    maxLines = 1,
                )
                if (remainingEstimateMs != null && remainingEstimateMs > 0L) {
                    val etaText = formatClockTime(context, wallNow + remainingEstimateMs)
                    val remainingText = stringResource(
                        R.string.stat_remaining_short,
                        formatDurationShort(context, remainingEstimateMs),
                    )
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = MapUiColors.pillMutedText)) {
                                append(stringResource(R.string.stat_eta))
                                append(" ")
                            }
                            withStyle(SpanStyle(color = TrackColors.imported, fontWeight = FontWeight.SemiBold)) {
                                append(etaText)
                            }
                            withStyle(SpanStyle(color = MapUiColors.pillMutedText)) {
                                append(" · ")
                                append(remainingText)
                            }
                        },
                        style = TextStyle(fontSize = 11.sp, fontFeatureSettings = "tnum"),
                        maxLines = 1,
                    )
                }
            }

            if (expanded) {
                HorizontalDivider(thickness = 0.5.dp, color = MapUiColors.pillDivider)
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val profile by RecordingState.profile.collectAsState()
                    ElevationProfile(profile, Modifier.padding(vertical = 2.dp))
                    Row {
                        StatCell(stringResource(R.string.stat_moving_time), formatDuration(stats.movingMs), Modifier.weight(1f), small = true)
                        StatCell(
                            stringResource(R.string.stat_rests),
                            stringResource(R.string.stat_rests_value, stats.restCount, formatDuration(stats.restMs)),
                            Modifier.weight(1f),
                            small = true,
                        )
                    }
                    Row {
                        StatCell(stringResource(R.string.stat_average), formatSpeed(context, stats.averageKmh), Modifier.weight(1f), small = true)
                        StatCell(stringResource(R.string.stat_walking_average), formatSpeed(context, stats.walkingAverageKmh), Modifier.weight(1f), small = true)
                    }
                    val elevation = stats.elevation
                    Row {
                        StatCell(stringResource(R.string.stat_ascent), formatMeters(elevation.ascentM), Modifier.weight(1f), small = true)
                        StatCell(stringResource(R.string.stat_descent), formatMeters(elevation.descentM), Modifier.weight(1f), small = true)
                    }
                    stats.kcal?.let { kcal ->
                        Row {
                            StatCell(
                                stringResource(R.string.stat_kcal),
                                stringResource(R.string.stat_kcal_value, kcal.roundToInt()),
                                Modifier.weight(1f),
                                small = true,
                            )
                        }
                    }
                    Row {
                        StatCell(stringResource(R.string.stat_highest), elevation.maxM?.let(::formatMeters) ?: "–", Modifier.weight(1f), small = true)
                        StatCell(stringResource(R.string.stat_lowest), elevation.minM?.let(::formatMeters) ?: "–", Modifier.weight(1f), small = true)
                    }
                }
            }
        }
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text(stringResource(R.string.recording_stop_confirm_title)) },
            text = { Text(stringResource(R.string.recording_stop_confirm_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmStop = false
                    onStop()
                }) { Text(stringResource(R.string.recording_stop)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmStop = false }) {
                    Text(stringResource(R.string.recording_continue))
                }
            },
        )
    }
}

@Composable
private fun CompactStat(
    label: String,
    value: String,
    unit: String?,
    modifier: Modifier = Modifier,
    dotColor: Color? = null,
) {
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (dotColor != null) {
                Box(Modifier.size(6.dp).background(dotColor, CircleShape))
            }
            Text(
                text = label,
                fontSize = 10.sp,
                lineHeight = 11.sp,
                color = MapUiColors.pillMutedText,
                maxLines = 1,
                softWrap = false,
            )
        }
        Text(
            text = buildAnnotatedString {
                append(value)
                if (unit != null) {
                    withStyle(SpanStyle(fontSize = 10.sp, fontWeight = FontWeight.Normal, color = MapUiColors.pillMutedText)) {
                        append(" ")
                        append(unit)
                    }
                }
            },
            style = TextStyle(
                fontSize = 14.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MapUiColors.pillText,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(top = 1.dp),
        )
    }
}

@Composable
private fun PillDivider() {
    Box(
        Modifier
            .width(0.5.dp)
            .height(24.dp)
            .background(MapUiColors.pillDivider),
    )
}

internal fun formatMeters(m: Double) = "${m.roundToInt()} m"

/** One statistic in the expanded card: a small label above a bold value. */
@Composable
internal fun StatCell(label: String, value: String, modifier: Modifier = Modifier, small: Boolean = false) {
    Column(modifier = modifier) {
        Text(text = label, fontSize = 11.sp, color = MapUiColors.pillMutedText)
        Text(
            text = value,
            style = TextStyle(
                fontSize = if (small) 18.sp else 22.sp,
                fontWeight = FontWeight.Bold,
                color = MapUiColors.pillText,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
        )
    }
}

/** Narrow bar for full screen: recording time and distance, ticking every second. */
@Composable
fun RecordingStrip(recording: Recording, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(recording.runningSince) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }
    val context = LocalContext.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .background(Color(0xE6FFFFFF), RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Box(Modifier.size(8.dp).background(if (recording.paused) Color.Gray else TrackColors.recorded, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(
            formatDuration(recording.elapsedMs(now)) + "  ·  " + formatDistance(context, recording.distanceM),
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF333333),
        )
    }
}
