package be.jellepauwels.wtracker

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import be.jellepauwels.wtracker.ui.help.RecordingHelpScreen
import be.jellepauwels.wtracker.ui.map.MapScreen
import be.jellepauwels.wtracker.ui.settings.SettingsScreen

/** The screens of the app. Kept as a simple enum: no navigation library needed yet. */
enum class Screen { Map, Settings, RecordingHelp }

/**
 * Root composable. The map always stays composed (so it keeps its position);
 * other screens are drawn on top of it. The system back button returns to the map.
 */
@Composable
fun WandelApp() {
    var screen by rememberSaveable { mutableStateOf(Screen.Map) }

    MapScreen(
        onOpenSettings = { screen = Screen.Settings },
        onOpenRecordingHelp = { screen = Screen.RecordingHelp },
    )

    when (screen) {
        Screen.Map -> Unit
        Screen.Settings -> {
            BackHandler { screen = Screen.Map }
            SettingsScreen(
                onBack = { screen = Screen.Map },
                onOpenRecordingHelp = { screen = Screen.RecordingHelp },
            )
        }
        Screen.RecordingHelp -> {
            BackHandler { screen = Screen.Map }
            RecordingHelpScreen(onBack = { screen = Screen.Map })
        }
    }
}
