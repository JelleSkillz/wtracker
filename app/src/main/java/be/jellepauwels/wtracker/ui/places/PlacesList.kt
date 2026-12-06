package be.jellepauwels.wtracker.ui.places

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.data.PlaceWithTags
import be.jellepauwels.wtracker.places.PlaceFilter
import be.jellepauwels.wtracker.places.PlacePhotos
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.launch
import be.jellepauwels.wtracker.places.PlaceFocus
import be.jellepauwels.wtracker.places.PlaceRepository
import java.text.DateFormat
import java.util.Date

/** Saved places, newest first, with a tag filter on top. Tap: show on the map. */
@Composable
fun PlacesList(onShowPlace: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val places by remember { PlaceRepository.all(context) }.collectAsState(initial = null)
    val filter by PlaceFilter.tag.collectAsState()
    val all = places ?: return
    if (all.isEmpty()) {
        Text(stringResource(R.string.places_empty), Modifier.padding(24.dp), style = MaterialTheme.typography.bodyLarge)
        return
    }
    val tags = PlaceFilter.tagsOf(all)
    // A filter on a tag that no longer exists shows everything.
    val active = filter?.takeIf { it in tags }
    val shown = PlaceFilter.apply(all, active)
    Column(Modifier.fillMaxSize()) {
        TagFilterRow(tags, active, PlaceFilter::set, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
        val withPhoto = shown.count { it.place.photo != null }
        if (withPhoto > 0) {
            val title = stringResource(R.string.places_share_title)
            OutlinedButton(
                onClick = { scope.launch { PlacePhotos.share(context, shown, title) } },
                modifier = Modifier.padding(start = 16.dp, top = 8.dp),
            ) {
                Icon(painterResource(R.drawable.ic_share), null)
                Text(stringResource(R.string.places_share_photos, withPhoto), Modifier.padding(start = 8.dp))
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(shown, key = { it.place.id }) { place ->
                PlaceItem(place, onClick = {
                    PlaceFocus.show(place.place.id)
                    onShowPlace()
                })
            }
        }
    }
}

@Composable
private fun PlaceItem(place: PlaceWithTags, onClick: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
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
