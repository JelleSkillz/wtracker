package be.jellepauwels.wtracker.ui.map

import android.text.format.DateUtils
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.data.Hike
import be.jellepauwels.wtracker.recording.Recording
import be.jellepauwels.wtracker.ui.formatDistance
import be.jellepauwels.wtracker.ui.formatDuration

@Composable
internal fun BatteryWarningDialog(onFix: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.battery_warning_title)) },
        text = { Text(stringResource(R.string.battery_warning_text)) },
        confirmButton = {
            TextButton(onClick = onFix) { Text(stringResource(R.string.battery_warning_fix)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_later)) }
        },
    )
}

@Composable
internal fun StoppedHikeDialog(
    hike: Recording,
    onShareGpx: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.stopped_title)) },
        text = {
            Text(
                stringResource(
                    R.string.stopped_text,
                    formatDistance(context, hike.distanceM),
                    formatDuration(hike.elapsedMs()),
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onShareGpx) { Text(stringResource(R.string.gpx_share)) }
        },
    )
}

@Composable
internal fun InterruptedHikeDialog(
    hike: Hike,
    onContinue: () -> Unit,
    onSave: () -> Unit,
) {
    val context = LocalContext.current
    val started = DateUtils.formatDateTime(
        context,
        hike.startTime,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY,
    )
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.interrupted_title)) },
        text = { Text(stringResource(R.string.interrupted_text, started)) },
        confirmButton = {
            TextButton(onClick = onContinue) { Text(stringResource(R.string.recording_continue)) }
        },
        dismissButton = {
            TextButton(onClick = onSave) { Text(stringResource(R.string.interrupted_save)) }
        },
    )
}

@Composable
internal fun LocationRationaleDialog(onAllow: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.location_rationale_title)) },
        text = { Text(stringResource(R.string.location_rationale_text)) },
        confirmButton = {
            TextButton(onClick = onAllow) { Text(stringResource(R.string.location_allow)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.location_not_now)) }
        },
    )
}
