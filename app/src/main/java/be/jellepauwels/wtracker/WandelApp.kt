package be.jellepauwels.wtracker

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import be.jellepauwels.wtracker.ui.help.RecordingHelpScreen
import be.jellepauwels.wtracker.search.LastPosition
import be.jellepauwels.wtracker.search.SearchTarget
import be.jellepauwels.wtracker.ui.search.SearchScreen
import be.jellepauwels.wtracker.ui.hikes.HikeSummaryScreen
import be.jellepauwels.wtracker.ui.hikes.HikesScreen
import be.jellepauwels.wtracker.ui.map.MapScreen
import be.jellepauwels.wtracker.ui.maps.MapsScreen
import be.jellepauwels.wtracker.ui.settings.SettingsScreen
import be.jellepauwels.wtracker.ui.settings.AboutScreen

/** The screens of the app. Kept as a simple enum: no navigation library needed yet. */
enum class Screen { Map, Maps, Settings, RecordingHelp, Hikes, HikeSummary, Search, About }

/**
 * Root composable. The map always stays composed (so it keeps its position);
 * other screens are drawn on top of it. The system back button returns to the map.
 */
@Composable
fun WandelApp() {
    var screen by rememberSaveable { mutableStateOf(Screen.Map) }
    var hikeId by rememberSaveable { mutableLongStateOf(0L) }
    var importFileTrigger by rememberSaveable { mutableIntStateOf(0) }
    // Where Back goes from the summary: the list if it was opened from there, else the map.
    var summaryFromList by rememberSaveable { mutableStateOf(false) }

    MapScreen(
        onOpenMaps = { screen = Screen.Maps },
        onOpenSettings = { screen = Screen.Settings },
        onOpenRecordingHelp = { screen = Screen.RecordingHelp },
        onOpenHikes = { screen = Screen.Hikes },
        onOpenSearch = { screen = Screen.Search },
        onOpenHike = {
            hikeId = it
            summaryFromList = false
            screen = Screen.HikeSummary
        },
        importFileTrigger = importFileTrigger,
    )

    when (screen) {
        Screen.Map -> Unit
        Screen.Maps -> {
            BackHandler { screen = Screen.Map }
            MapsScreen(
                onBack = { screen = Screen.Map },
                onImportLocalFile = {
                    screen = Screen.Map
                    importFileTrigger++
                },
            )
        }
        Screen.Settings -> {
            BackHandler { screen = Screen.Map }
            SettingsScreen(
                onBack = { screen = Screen.Map },
                onOpenMaps = { screen = Screen.Maps },
                onOpenRecordingHelp = { screen = Screen.RecordingHelp },
                onOpenAbout = { screen = Screen.About },
            )
        }
        Screen.RecordingHelp -> {
            BackHandler { screen = Screen.Map }
            RecordingHelpScreen(onBack = { screen = Screen.Map })
        }
        Screen.Hikes -> {
            BackHandler { screen = Screen.Map }
            HikesScreen(
                onBack = { screen = Screen.Map },
                onOpenHike = {
                    hikeId = it
                    summaryFromList = true
                    screen = Screen.HikeSummary
                },
                onShowRoute = { screen = Screen.Map },
            )
        }
        Screen.About -> {
            BackHandler { screen = Screen.Settings }
            AboutScreen(onBack = { screen = Screen.Settings })
        }
        Screen.Search -> {
            BackHandler { screen = Screen.Map }
            SearchScreen(
                near = LastPosition.value,
                onBack = { screen = Screen.Map },
                onSelect = {
                    SearchTarget.choose(it)
                    screen = Screen.Map
                },
            )
        }
        Screen.HikeSummary -> {
            val back = { screen = if (summaryFromList) Screen.Hikes else Screen.Map }
            BackHandler(onBack = back)
            HikeSummaryScreen(hikeId = hikeId, onBack = back)
        }
    }
}
