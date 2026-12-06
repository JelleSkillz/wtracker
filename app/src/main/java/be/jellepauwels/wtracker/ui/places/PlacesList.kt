package be.jellepauwels.wtracker.ui.places

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.data.PlaceWithTags
import be.jellepauwels.wtracker.places.PlaceFilter
import be.jellepauwels.wtracker.places.PlaceFocus
import be.jellepauwels.wtracker.places.PlacePhotos
import be.jellepauwels.wtracker.places.PlaceExport
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import be.jellepauwels.wtracker.places.PlaceRepository
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/**
 * Saved places, newest first, with a tag filter on top. Tap: show on the map.
 * "Select" (or a long press) turns on selection: tick places, or "Select all" for all places
 * the filter shows (e.g. all chapels), then share their photos or delete them.
 */
@Composable
fun PlacesList(onShowPlace: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val places by remember { PlaceRepository.all(context) }.collectAsState(initial = null)
    val filter by PlaceFilter.tag.collectAsState()
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(emptySet<Long>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    // Export to a folder: the places waiting for a folder choice, the running export, and its result.
    var exportWaiting by remember { mutableStateOf<List<PlaceWithTags>?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var exportResult by remember { mutableStateOf<Pair<PlaceExport.Result, String>?>(null) }
    fun runExport(folder: android.net.Uri, list: List<PlaceWithTags>) {
        exporting = true
        scope.launch {
            val result = PlaceExport.export(context, folder, list)
            exporting = false
            exportResult = result to PlaceExport.folderName(context, folder)
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val list = exportWaiting
        exportWaiting = null
        if (uri != null) {
            PlaceExport.remember(context, uri)
            if (list != null) runExport(uri, list)
        }
    }
    val all = places ?: return
    if (all.isEmpty()) {
        Text(stringResource(R.string.places_empty), Modifier.padding(24.dp), style = MaterialTheme.typography.bodyLarge)
        return
    }
    val tags = PlaceFilter.tagsOf(all)
    // A filter on a tag that no longer exists shows everything.
    val active = filter?.takeIf { it in tags }
    val shown = PlaceFilter.apply(all, active)
    // Places that are gone (deleted) drop out of the selection.
    val chosen = all.filter { it.place.id in selected }
    val target = if (selecting) chosen else shown
    val withPhoto = target.count { it.place.photo != null }
    val shareTitle = stringResource(R.string.places_share_title)

    Column(Modifier.fillMaxSize()) {
        TagFilterRow(tags, active, PlaceFilter::set, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!selecting) {
                OutlinedButton(onClick = { selecting = true }) { Text(stringResource(R.string.places_select)) }
            } else {
                Text(pluralStringResource(R.plurals.places_selected, chosen.size, chosen.size), fontWeight = FontWeight.SemiBold)
                val allShownSelected = shown.all { it.place.id in selected }
                TextButton(onClick = {
                    val ids = shown.map { it.place.id }.toSet()
                    selected = if (allShownSelected) selected - ids else selected + ids
                }) { Text(stringResource(if (allShownSelected) R.string.places_select_none else R.string.places_select_all)) }
                TextButton(onClick = { confirmDelete = true }, enabled = chosen.isNotEmpty()) {
                    Text(stringResource(R.string.place_delete), color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = {
                    selecting = false
                    selected = emptySet()
                }) { Text(stringResource(R.string.place_cancel)) }
            }
            if (withPhoto > 0) {
                OutlinedButton(onClick = { scope.launch { PlacePhotos.share(context, target, shareTitle) } }) {
                    Icon(painterResource(R.drawable.ic_share), null)
                    Text(stringResource(R.string.places_share_photos, withPhoto), Modifier.padding(start = 8.dp))
                }
                OutlinedButton(enabled = !exporting, onClick = {
                    val folder = PlaceExport.folder(context)
                    if (folder != null) runExport(folder, target) else {
                        exportWaiting = target
                        pickFolder.launch(null)
                    }
                }) {
                    Text(stringResource(if (exporting) R.string.places_exporting else R.string.places_export, withPhoto))
                }
            }
            val exportFolder = remember(exportResult, exporting) { PlaceExport.folder(context) }
            if (exportFolder != null) {
                TextButton(onClick = { openFolder(context, exportFolder) }) { Text(stringResource(R.string.places_open_folder)) }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(shown, key = { it.place.id }) { place ->
                val id = place.place.id
                PlaceItem(
                    place = place,
                    checked = if (selecting) id in selected else null,
                    onClick = {
                        if (selecting) {
                            selected = if (id in selected) selected - id else selected + id
                        } else {
                            PlaceFocus.show(id)
                            onShowPlace()
                        }
                    },
                    onLongClick = {
                        selecting = true
                        selected = selected + id
                    },
                )
            }
        }
    }

    exportResult?.let { (result, folderName) ->
        val list = target
        AlertDialog(
            onDismissRequest = { exportResult = null },
            title = { Text(stringResource(R.string.places_export_done_title)) },
            text = {
                Text(
                    pluralStringResource(R.plurals.places_export_added, result.added, result.added, folderName) +
                        (if (result.skipped > 0) "\n" + pluralStringResource(R.plurals.places_export_skipped, result.skipped, result.skipped) else "") +
                        (if (result.failed > 0) "\n" + pluralStringResource(R.plurals.places_export_failed, result.failed, result.failed) else ""),
                )
            },
            confirmButton = {
                Row {
                    TextButton(onClick = {
                        exportResult = null
                        PlaceExport.folder(context)?.let { openFolder(context, it) }
                    }) { Text(stringResource(R.string.places_open_folder)) }
                    TextButton(onClick = { exportResult = null }) { Text(stringResource(R.string.action_ok)) }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    exportResult = null
                    exportWaiting = list
                    pickFolder.launch(null)
                }) { Text(stringResource(R.string.places_export_other_folder)) }
            },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(pluralStringResource(R.plurals.places_delete_title, chosen.size, chosen.size)) },
            text = { Text(stringResource(R.string.place_delete_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    val toDelete = chosen
                    scope.launch {
                        toDelete.forEach { PlaceRepository.delete(context, it.place) }
                        selected = emptySet()
                        selecting = false
                    }
                }) { Text(stringResource(R.string.place_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.place_cancel)) } },
        )
    }
}

/** Opens the export folder, or says that no app can show it. */
private fun openFolder(context: android.content.Context, folder: android.net.Uri) {
    if (!PlaceExport.open(context, folder)) {
        android.widget.Toast.makeText(context, R.string.places_open_folder_failed, android.widget.Toast.LENGTH_LONG).show()
    }
}

/** One place: photo, name, note, date and tags. [checked] null = no selection running. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaceItem(place: PlaceWithTags, checked: Boolean?, onClick: () -> Unit, onLongClick: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (checked != null) Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
            place.place.photo?.let { photo ->
                Box(Modifier.size(64.dp)) { PlacePhoto(photo, Modifier.size(64.dp), maxHeight = 64, maxSide = 256) }
            }
            Column(Modifier.weight(1f).padding(start = if (place.place.photo != null) 12.dp else 0.dp)) {
                Text(placeTitle(place), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (place.place.note.isNotBlank()) {
                    Text(place.place.note, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                }
                val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(place.place.createdAt))
                Text(
                    (listOf(date) + place.tags).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
