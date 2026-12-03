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
import be.jellepauwels.wtracker.settings.AppSettings
import be.jellepauwels.wtracker.settings.AppLanguage
import be.jellepauwels.wtracker.settings.StartOrientation
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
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

/** Settings page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenRecordingHelp: () -> Unit, onOpenAbout: () -> Unit) {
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
            GeneralSection()
            HorizontalDivider()
            ShowOnScreenSection()
            HorizontalDivider()
            RecordingSection()
            HorizontalDivider()
            BodySection()
            HorizontalDivider()
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_open_recording_help)) },
                modifier = Modifier.clickable(onClick = onOpenRecordingHelp),
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.about_title)) },
                modifier = Modifier.clickable(onClick = onOpenAbout),
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** A choice from a few options, as a row of radio buttons. */
@Composable
private fun <T> Choice(label: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for ((value, text) in options) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = value == selected, role = Role.RadioButton, onClick = { onSelect(value) }),
            ) {
                RadioButton(selected = value == selected, onClick = null)
                Spacer(Modifier.width(8.dp))
                Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 10.dp))
            }
        }
    }
}

@Composable
private fun SwitchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit, note: String? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge)
            note?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Language and the map orientation at start. */
@Composable
private fun GeneralSection() {
    val context = LocalContext.current
    val settings by AppSettings.flow(context).collectAsState()
    val s = settings ?: return
    SectionTitle(stringResource(R.string.settings_general))
    if (AppSettings.languageSupported) {
        var language by remember { mutableStateOf(AppSettings.language(context)) }
        Choice(
            stringResource(R.string.settings_language),
            listOf(
                AppLanguage.System to stringResource(R.string.settings_language_system),
                AppLanguage.Dutch to "Nederlands",
                AppLanguage.English to "English",
            ),
            language,
        ) {
            language = it
            AppSettings.setLanguage(context, it)
        }
    }
    Choice(
        stringResource(R.string.settings_start_orientation),
        listOf(
            StartOrientation.Last to stringResource(R.string.settings_orientation_last),
            StartOrientation.NorthUp to stringResource(R.string.settings_orientation_north),
            StartOrientation.HeadingUp to stringResource(R.string.settings_orientation_heading),
        ),
        s.startOrientation,
    ) { v -> AppSettings.update(context) { it.copy(startOrientation = v) } }
}

/** What is drawn on top of the map. */
@Composable
private fun ShowOnScreenSection() {
    val context = LocalContext.current
    val settings by AppSettings.flow(context).collectAsState()
    val s = settings ?: return
    SectionTitle(stringResource(R.string.settings_show_on_screen))
    SwitchRow(stringResource(R.string.settings_show_elevation), s.showElevation, { v -> AppSettings.update(context) { it.copy(showElevation = v) } })
    SwitchRow(stringResource(R.string.settings_show_gps), s.showGps, { v -> AppSettings.update(context) { it.copy(showGps = v) } })
    SwitchRow(stringResource(R.string.settings_show_scale), s.showScale, { v -> AppSettings.update(context) { it.copy(showScale = v) } })
}

/** GPS interval and screen on while recording. */
@Composable
private fun RecordingSection() {
    val context = LocalContext.current
    val settings by AppSettings.flow(context).collectAsState()
    val s = settings ?: return
    SectionTitle(stringResource(R.string.settings_recording))
    Choice(
        stringResource(R.string.settings_gps_interval),
        AppSettings.GPS_INTERVALS.map { it to pluralStringResource(R.plurals.settings_seconds, it, it) },
        s.gpsIntervalS,
    ) { v -> AppSettings.update(context) { it.copy(gpsIntervalS = v) } }
    Text(
        stringResource(R.string.settings_gps_interval_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
    SwitchRow(
        stringResource(R.string.settings_keep_screen_on),
        s.keepScreenOn,
        { v -> AppSettings.update(context) { it.copy(keepScreenOn = v) } },
        note = stringResource(R.string.settings_keep_screen_on_note),
    )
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
