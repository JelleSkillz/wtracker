package be.jellepauwels.wtracker.ui.map

import androidx.compose.runtime.collectAsState
import be.jellepauwels.wtracker.recording.RecordingState
import kotlin.math.roundToInt
import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import be.jellepauwels.wtracker.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import be.jellepauwels.wtracker.recording.Recording
import be.jellepauwels.wtracker.ui.formatDistance
import be.jellepauwels.wtracker.ui.formatDuration
import be.jellepauwels.wtracker.ui.formatSpeed
import be.jellepauwels.wtracker.ui.theme.TrackColors
import kotlinx.coroutines.delay

/**
 * Temporary recording controls (the final layout is still open, README "Open punten"):
 * a round record button, or while recording a card with big numbers (time, distance,
 * current speed) and Pause / Stop. Tap the card for all statistics.
 */
@Composable
fun RecordingControls(
    recording: Recording?,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onPauseResume: () -> Unit,
    modifier: Modifier = Modifier,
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
    LaunchedEffect(recording.runningSince) {
        if (recording.runningSince == null) return@LaunchedEffect
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }

    var expanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val stats = recording.stats

    Card(modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp).clickable { expanded = !expanded }) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (recording.vehicle) {
                    Text(
                        text = stringResource(R.string.vehicle_title),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Row {
                    StatCell(stringResource(R.string.stat_time), formatDuration(recording.elapsedMs(now)), Modifier.weight(1f))
                    StatCell(stringResource(R.string.stat_distance), formatDistance(context, recording.distanceM), Modifier.weight(1f))
                    StatCell(stringResource(R.string.stat_speed), formatSpeed(context, stats.currentKmh), Modifier.weight(1f))
                }
                if (expanded) {
                    val profile by RecordingState.profile.collectAsState()
                    ElevationProfile(profile, Modifier.padding(vertical = 4.dp))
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
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledIconButton(
                    onClick = onPauseResume,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painter = painterResource(if (recording.paused) R.drawable.ic_play else R.drawable.ic_pause),
                        contentDescription = stringResource(
                            if (recording.paused) R.string.recording_resume else R.string.recording_pause,
                        ),
                    )
                }
                FilledIconButton(
                    onClick = { confirmStop = true },
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = TrackColors.recorded),
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_stop),
                        contentDescription = stringResource(R.string.recording_stop),
                        tint = Color.White,
                    )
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

internal fun formatMeters(m: Double) = "${m.roundToInt()} m"

/** One statistic: a small label above a big, easy to read value. */
@Composable
internal fun StatCell(label: String, value: String, modifier: Modifier = Modifier, small: Boolean = false) {
    Column(modifier = modifier) {
        Text(text = label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, fontSize = if (small) 20.sp else 28.sp, fontWeight = FontWeight.Bold, maxLines = 1)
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
