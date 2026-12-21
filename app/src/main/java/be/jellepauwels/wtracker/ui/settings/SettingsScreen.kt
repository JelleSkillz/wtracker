package be.jellepauwels.wtracker.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import be.jellepauwels.wtracker.R
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.DisposableEffect
import androidx.core.content.ContextCompat
import be.jellepauwels.wtracker.location.GnssInfo
import be.jellepauwels.wtracker.ui.GpsLevel
import kotlin.math.roundToInt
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
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenMaps: () -> Unit,
    onOpenRecordingHelp: () -> Unit,
    onOpenAbout: () -> Unit,
) {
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
            GpsSection()
            HorizontalDivider()
            ListItem(
                modifier = Modifier.clickable(onClick = onOpenMaps),
                content = { Text(stringResource(R.string.maps_title)) },
            )
            HorizontalDivider()
            GeneralSection()
            HorizontalDivider()
            ShowOnScreenSection()
            HorizontalDivider()
            RecordingSection()
            HorizontalDivider()
            BodySection()
            HorizontalDivider()
            ListItem(
                modifier = Modifier.clickable(onClick = onOpenRecordingHelp),
                content = { Text(stringResource(R.string.action_open_recording_help)) },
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

/** Live GPS reception: quality, accuracy, satellites and L5 band, while this page is open. */
@SuppressLint("MissingPermission")
@Composable
private fun GpsSection() {
    val context = LocalContext.current
    val hasPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    var accuracy by remember { mutableStateOf<Float?>(null) }
    val gnssInfo = remember { GnssInfo(context) }
    val gnss by gnssInfo.quality.collectAsState()
    DisposableEffect(hasPermission) {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val listener = LocationListener { location -> accuracy = location.takeIf { it.hasAccuracy() }?.accuracy }
        if (hasPermission) {
            runCatching {
                manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
            }
            gnssInfo.start()
        }
        onDispose {
            manager.removeUpdates(listener)
            gnssInfo.stop()
        }
    }
    val level = GpsLevel.of(accuracy)
    SectionTitle(stringResource(R.string.settings_gps))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Icon(painterResource(R.drawable.ic_satellite), null, tint = level.color, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Text(stringResource(level.label), style = MaterialTheme.typography.titleMedium, color = level.color)
    }
    val none = "–"
    InfoRow(stringResource(R.string.settings_gps_accuracy), accuracy?.let { stringResource(R.string.gps_accuracy, it.roundToInt()) } ?: none)
    InfoRow(stringResource(R.string.settings_gps_used), gnss?.used?.toString() ?: none)
    InfoRow(stringResource(R.string.settings_gps_visible), gnss?.visible?.toString() ?: none)
    InfoRow(
        stringResource(R.string.settings_gps_dual),
        gnss?.let { stringResource(if (it.dualFrequency) R.string.yes else R.string.no) } ?: none,
    )
    Text(
        stringResource(R.string.settings_gps_note, GpsLevel.GOOD_M.toInt(), GpsLevel.FAIR_M.toInt()),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge)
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
