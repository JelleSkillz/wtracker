package be.jellepauwels.wtracker.ui.places

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import be.jellepauwels.wtracker.places.PlacePhotos
import java.io.File
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.data.PlaceWithTags
import be.jellepauwels.wtracker.places.PlaceRepository
import kotlinx.coroutines.launch

/** Where a new place goes: the position at the moment of the long press. */
data class NewPlace(val lat: Double, val lon: Double)

/**
 * "Save this place": name and note for a [newPlace], or changes to an [existing] place.
 * Exactly one of the two is set.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceSheet(newPlace: NewPlace?, existing: PlaceWithTags?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(existing?.place?.name ?: "") }
    var note by rememberSaveable { mutableStateOf(existing?.place?.note ?: "") }
    var saving by remember { mutableStateOf(false) }
    // The photo shown in the sheet: stored at once, deleted again when the sheet closes without saving.
    val originalPhoto = existing?.place?.photo
    var photo by rememberSaveable { mutableStateOf(originalPhoto) }
    var tags by rememberSaveable { mutableStateOf(existing?.tags ?: emptyList()) }
    // Text in the tag field that was not confirmed with Enter yet: it still counts as a tag when saving.
    var typedTag by rememberSaveable { mutableStateOf("") }
    fun tagsToSave() = (tags + listOfNotNull(be.jellepauwels.wtracker.places.Tags.normalize(typedTag))).distinct()
    var photoBusy by remember { mutableStateOf(false) }
    var cameraFile by rememberSaveable { mutableStateOf<String?>(null) }

    fun usePhoto(name: String?) {
        photoBusy = false
        if (name == null) {
            Toast.makeText(context, R.string.place_photo_failed, Toast.LENGTH_SHORT).show()
            return
        }
        if (photo != originalPhoto) PlacePhotos.delete(context, photo)
        photo = name
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = cameraFile?.let(::File)
        if (ok && file != null) {
            photoBusy = true
            scope.launch { usePhoto(PlacePhotos.fromCamera(context, file)) }
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            photoBusy = true
            scope.launch { usePhoto(PlacePhotos.fromGallery(context, uri)) }
        }
    }
    val cancel: () -> Unit = {
        if (!saving && photo != originalPhoto) PlacePhotos.delete(context, photo)
        onDismiss()
    }


    val save: () -> Unit = save@{
        if (saving) return@save
        saving = true
        scope.launch {
            if (existing != null) {
                PlaceRepository.update(context, existing.place.copy(name = name, note = note, photo = photo), tagsToSave())
                if (photo != originalPhoto) PlacePhotos.delete(context, originalPhoto)
            } else if (newPlace != null) {
                PlaceRepository.add(context, newPlace.lat, newPlace.lon, name, note, photo = photo, tags = tagsToSave())
                Toast.makeText(context, R.string.place_saved, Toast.LENGTH_SHORT).show()
            }
            onDismiss()
        }
    }

    ModalBottomSheet(onDismissRequest = cancel, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(if (existing != null) R.string.place_edit_title else R.string.place_save_title),
                style = MaterialTheme.typography.titleLarge,
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.place_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text(stringResource(R.string.place_note)) },
                minLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            photo?.let { PlacePhoto(it, Modifier.fillMaxWidth()) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !photoBusy,
                    onClick = {
                        val (file, uri) = PlacePhotos.cameraTarget(context)
                        cameraFile = file.path
                        camera.launch(uri)
                    },
                ) { Text(stringResource(R.string.place_photo_camera)) }
                OutlinedButton(
                    enabled = !photoBusy,
                    onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                ) { Text(stringResource(R.string.place_photo_gallery)) }
                if (photo != null) {
                    TextButton(
                        enabled = !photoBusy,
                        onClick = {
                            if (photo != originalPhoto) PlacePhotos.delete(context, photo)
                            photo = null
                        },
                    ) { Text(stringResource(R.string.place_photo_remove)) }
                }
            }
            TagEditor(tags, onChange = { tags = it }, typed = typedTag, onTypedChange = { typedTag = it }, modifier = Modifier.fillMaxWidth())
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = cancel) { Text(stringResource(R.string.place_cancel)) }
                Button(onClick = save, enabled = !saving && !photoBusy) { Text(stringResource(R.string.place_save)) }
            }
        }
    }
}
