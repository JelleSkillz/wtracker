package be.jellepauwels.wtracker.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ListItem
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.settings.BodySettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/** Settings page. More settings follow in phase 12. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenRecordingHelp: () -> Unit) {
    Scaffold(
        // Block touches so they do not reach the map drawn underneath.
        modifier = Modifier.pointerInput(Unit) {},
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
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
        Column(modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            BodySection()
            HorizontalDivider()
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_open_recording_help)) },
                modifier = Modifier.clickable(onClick = onOpenRecordingHelp),
            )
        }
    }
}

/** Body weight and backpack, for the calorie estimate. */
@Composable
private fun BodySection() {
    val context = LocalContext.current
    var weight by remember { mutableStateOf(BodySettings.weightKg(context)?.let(::formatKg) ?: "") }
    var backpack by remember { mutableStateOf(BodySettings.backpackKg(context)?.let(::formatKg) ?: "") }
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.settings_body_title), style = MaterialTheme.typography.titleMedium)
        KgField(stringResource(R.string.settings_weight), weight) {
            weight = it
            BodySettings.setWeightKg(context, parseKg(it))
        }
        KgField(stringResource(R.string.settings_backpack), backpack) {
            backpack = it
            BodySettings.setBackpackKg(context, parseKg(it))
        }
        Text(
            stringResource(R.string.settings_body_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun KgField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { text -> if (text.length <= 5 && text.all { it.isDigit() || it == ',' || it == '.' }) onChange(text) },
        label = { Text(label) },
        suffix = { Text("kg") },
        singleLine = true,
        isError = value.isNotEmpty() && parseKg(value) == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** A sensible weight in kg, or null (empty or not a number). */
private fun parseKg(text: String): Float? = text.replace(',', '.').toFloatOrNull()?.takeIf { it in 1f..300f }

private fun formatKg(kg: Float): String = if (kg % 1f == 0f) kg.toInt().toString() else kg.toString()
