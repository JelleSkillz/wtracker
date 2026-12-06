package be.jellepauwels.wtracker.ui.places

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.data.WandelDatabase
import be.jellepauwels.wtracker.places.HiddenTags
import be.jellepauwels.wtracker.places.Tags

/**
 * The tags of a place: the chosen ones (tap x to remove), a field to add one,
 * and suggestions from earlier tags (tap to add; x or long press takes it out of the suggestions).
 */
@Composable
fun TagEditor(tags: List<String>, onChange: (List<String>) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var typed by rememberSaveable { mutableStateOf("") }
    var hidden by remember { mutableStateOf(HiddenTags.load(context)) }
    val used by produceState(emptyList<String>()) { value = WandelDatabase.get(context).placeDao().usedTags() }
    val suggestions = Tags.suggestions(used, hidden, tags, typed)

    fun add(tag: String?) {
        if (tag == null) return
        if (tag !in tags) onChange(tags + tag)
        if (tag in hidden) {
            HiddenTags.show(context, tag)
            hidden = hidden - tag
        }
        typed = ""
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.place_tags), style = MaterialTheme.typography.titleSmall)
        if (tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (tag in tags) {
                    TagChip(
                        tag = tag,
                        selected = true,
                        removeLabel = stringResource(R.string.place_tag_remove, tag),
                        onRemove = { onChange(tags - tag) },
                    )
                }
            }
        }
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            label = { Text(stringResource(R.string.place_tag_add)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add(Tags.normalize(typed)) }),
            modifier = Modifier.fillMaxWidth(),
        )
        if (suggestions.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (tag in suggestions) {
                    val hide = {
                        HiddenTags.hide(context, tag)
                        hidden = hidden + tag
                    }
                    TagChip(
                        tag = tag,
                        selected = false,
                        removeLabel = stringResource(R.string.place_tag_hide, tag),
                        onClick = { add(tag) },
                        onLongClick = hide,
                        onRemove = hide,
                    )
                }
            }
        }
    }
}

/** A small rounded tag with an x. [selected] tags are filled. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TagChip(
    tag: String,
    selected: Boolean,
    removeLabel: String?,
    onRemove: (() -> Unit)?,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(8.dp)
    Surface(
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        border = if (selected) null else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .clip(shape)
            .combinedClickable(
                enabled = onClick != null || onLongClick != null,
                onClick = { onClick?.invoke() },
                onLongClick = onLongClick?.let { long ->
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        long()
                    }
                },
            ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                tag,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(start = 12.dp, end = if (onRemove == null) 12.dp else 0.dp, top = 6.dp, bottom = 6.dp),
            )
            if (onRemove != null) {
                IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                    Icon(painterResource(R.drawable.ic_close), removeLabel, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
