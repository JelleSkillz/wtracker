package be.jellepauwels.wtracker.ui.help

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.recording.BatteryCheck
import be.jellepauwels.wtracker.ui.theme.StatusOkContainer

private const val DONT_KILL_MY_APP = "https://dontkillmyapp.com/xiaomi"

/** "Recording stops by itself?": battery status and the Xiaomi / HyperOS settings to check. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordingHelpScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    // Checked again when coming back from the system settings.
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    var unrestricted by remember { mutableStateOf(BatteryCheck.isUnrestricted(context)) }
    LaunchedEffect(lifecycleState) {
        if (lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) unrestricted = BatteryCheck.isUnrestricted(context)
    }

    Scaffold(
        modifier = Modifier.pointerInput(Unit) {},
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.help_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (unrestricted) StatusOkContainer
                    else MaterialTheme.colorScheme.errorContainer,
                ),
            ) {
                Text(
                    text = stringResource(if (unrestricted) R.string.help_battery_ok else R.string.help_battery_limited),
                    modifier = Modifier.padding(16.dp),
                )
            }
            Text(stringResource(R.string.help_intro), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.help_steps), style = MaterialTheme.typography.bodyLarge)
            Button(onClick = { BatteryCheck.openAppSettings(context) }) {
                Text(stringResource(R.string.help_open_settings))
            }
            Text(stringResource(R.string.help_recents), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.help_after_update), style = MaterialTheme.typography.bodyLarge)
            OutlinedButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DONT_KILL_MY_APP))) }
            }) {
                Text(stringResource(R.string.help_more_info))
            }
        }
    }
}
