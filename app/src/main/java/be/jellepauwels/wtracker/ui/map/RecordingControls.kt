package be.jellepauwels.wtracker.ui.map

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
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
import be.jellepauwels.wtracker.recording.Recording
import be.jellepauwels.wtracker.ui.formatDistance
import be.jellepauwels.wtracker.ui.formatDuration
import be.jellepauwels.wtracker.ui.theme.TrackColors
import kotlinx.coroutines.delay

/**
 * Temporary recording controls (the final layout is still open, README "Open punten"):
 * a round record button, or while recording a card with time, distance and Stop.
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
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }

    Card(modifier = modifier) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column {
                Text(
                    text = formatDuration(recording.elapsedMs(now)),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = formatDistance(LocalContext.current, recording.distanceM),
                    fontSize = 20.sp,
                )
            }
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
