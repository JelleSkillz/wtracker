package be.jellepauwels.wtracker.ui.places

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.data.PlaceWithTags
import be.jellepauwels.wtracker.places.PlaceRepository
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

/** Name shown for a place: its own name, or "Point" with the date when it has none. */
@Composable
fun placeTitle(place: PlaceWithTags): String =
    place.place.name.ifBlank {
        stringResource(R.string.place_unnamed, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(place.place.createdAt)))
    }

/** A tapped place: photo, name, note, tags, date and height, with Edit and Delete. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceDetailsSheet(place: PlaceWithTags, onEdit: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(placeTitle(place), style = MaterialTheme.typography.titleLarge)
            place.place.photo?.let { PlacePhoto(it, Modifier.fillMaxWidth(), maxHeight = 360, maxSide = 1600) }
            if (place.place.note.isNotBlank()) Text(place.place.note, style = MaterialTheme.typography.bodyLarge)
            if (place.tags.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (tag in place.tags) TagChip(tag, selected = true, removeLabel = null, onRemove = null)
                }
            }
            val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(place.place.createdAt))
            val height = place.place.elevation?.let { stringResource(R.string.place_height, it.roundToInt()) }
            Text(
                listOfNotNull(date, height).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onEdit) {
                    Icon(painterResource(R.drawable.ic_edit), null)
                    Text(stringResource(R.string.place_edit), Modifier.padding(start = 8.dp))
                }
                OutlinedButton(onClick = { confirmDelete = true }) {
                    Icon(painterResource(R.drawable.ic_delete), null)
                    Text(stringResource(R.string.place_delete), Modifier.padding(start = 8.dp))
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.place_delete_title)) },
            text = { Text(stringResource(R.string.place_delete_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        PlaceRepository.delete(context, place.place)
                        onDismiss()
                    }
                }) { Text(stringResource(R.string.place_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.place_cancel)) } },
        )
    }
}
