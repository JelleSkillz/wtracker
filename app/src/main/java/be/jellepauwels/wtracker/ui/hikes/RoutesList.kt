package be.jellepauwels.wtracker.ui.hikes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.pluralStringResource
import be.jellepauwels.wtracker.route.RouteRepository
import be.jellepauwels.wtracker.route.RouteCoverage
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.data.ImportedRoute
import be.jellepauwels.wtracker.data.WandelDatabase
import be.jellepauwels.wtracker.map.MapColors
import be.jellepauwels.wtracker.route.ShownRoute
import be.jellepauwels.wtracker.ui.formatDistance
import be.jellepauwels.wtracker.ui.formatDuration
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Imported GPX routes. Tap: show on the map. Menu: show, rename, delete. */
@Composable
fun RoutesList(onShowRoute: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { WandelDatabase.get(context).routeDao() }
    val routes by remember { dao.routes() }.collectAsState(initial = null)
    val shown by ShownRoute.route.collectAsState()
    var renaming by remember { mutableStateOf<ImportedRoute?>(null) }
    var deleting by remember { mutableStateOf<ImportedRoute?>(null) }

    val show: (ImportedRoute) -> Unit = { r ->
        scope.launch {
            ShownRoute.show(context, r.id)
            onShowRoute()
        }
    }

    val list = routes ?: return
    if (list.isEmpty()) {
        Text(stringResource(R.string.routes_empty), Modifier.padding(24.dp), style = MaterialTheme.typography.bodyLarge)
    } else {
        val prefs = remember { context.getSharedPreferences("route", android.content.Context.MODE_PRIVATE) }
        var sort by remember { mutableStateOf(RouteSort.entries.getOrElse(prefs.getInt("sort", 0)) { RouteSort.NEWEST }) }
        var query by rememberSaveable { mutableStateOf("") }
        var sortMenu by remember { mutableStateOf(false) }
        // Later copies of the same route; recounted when the list changes.
        val duplicates by produceState(emptyList<ImportedRoute>(), list) { value = RouteRepository.duplicates(context) }
        var confirmCleanup by remember { mutableStateOf(false) }
        // Routes that leave the maps on this phone: id -> missing regions.
        val missingMaps by produceState(emptyMap<Long, String>(), list) {
            value = list.mapNotNull { r ->
                val c = runCatching { RouteCoverage.check(context, r.id) }.getOrNull()
                if (c == null || c.complete) null else r.id to RouteCoverage.describe(context, c)
            }.toMap()
        }

        val needle = query.trim().lowercase()
        val shownList = list
            .filter { needle.isEmpty() || it.name.lowercase().contains(needle) }
            .let { l ->
                when (sort) {
                    RouteSort.NEWEST -> l.sortedByDescending { it.importedAt }
                    RouteSort.NAME -> l.sortedBy { it.name.lowercase() }
                    RouteSort.DISTANCE -> l.sortedBy { it.distanceM }
                }
            }
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.routes_search)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Box {
                    TextButton(onClick = { sortMenu = true }) { Text(stringResource(sort.label)) }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        for (option in RouteSort.entries) {
                            DropdownMenuItem(text = { Text(stringResource(option.label)) }, onClick = {
                                sortMenu = false
                                sort = option
                                prefs.edit().putInt("sort", option.ordinal).apply()
                            })
                        }
                    }
                }
            }
            if (duplicates.isNotEmpty()) {
                ElevatedCard(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
                    Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            pluralStringResource(R.plurals.routes_duplicates, duplicates.size, duplicates.size),
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { confirmCleanup = true }) { Text(stringResource(R.string.routes_cleanup)) }
                    }
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(shownList, key = { it.id }) { r ->
                    RouteItem(
                        route = r,
                        isShown = shown?.route?.id == r.id,
                        missingMap = missingMaps[r.id],
                        onShow = { show(r) },
                        onRename = { renaming = r },
                        onDelete = { deleting = r },
                    )
                }
            }
        }
        if (confirmCleanup) {
            AlertDialog(
                onDismissRequest = { confirmCleanup = false },
                title = { Text(stringResource(R.string.routes_cleanup_title)) },
                text = { Text(pluralStringResource(R.plurals.routes_cleanup_text, duplicates.size, duplicates.size)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmCleanup = false
                        scope.launch { RouteRepository.removeDuplicates(context) }
                    }) { Text(stringResource(R.string.routes_cleanup)) }
                },
                dismissButton = { TextButton(onClick = { confirmCleanup = false }) { Text(stringResource(R.string.action_cancel)) } },
            )
        }
    }

    renaming?.let { r ->
        var name by remember(r.id) { mutableStateOf(r.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.hike_rename)) },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    renaming = null
                    val trimmed = name.trim()
                    if (trimmed.isNotEmpty()) scope.launch {
                        dao.rename(r.id, trimmed)
                        ShownRoute.refresh(context, r.id)
                    }
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    deleting?.let { r ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.route_delete_title)) },
            text = { Text(stringResource(R.string.hike_delete_text, r.name)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch {
                        dao.delete(r.id)
                        ShownRoute.refresh(context, r.id)
                    }
                }) { Text(stringResource(R.string.hike_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun RouteItem(route: ImportedRoute, isShown: Boolean, missingMap: String?, onShow: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    ElevatedCard(onClick = onShow, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    route.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = BLUE,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(formatDistance(context, route.distanceM), fontWeight = FontWeight.SemiBold)
                    Text("↑ ${route.ascentM.roundToInt()} m", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("± ${formatDuration(route.estimatedMs)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (missingMap != null) {
                    Text(
                        stringResource(R.string.coverage_list, missingMap),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (isShown) {
                    Text(
                        stringResource(R.string.route_on_map),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(painterResource(R.drawable.ic_more), stringResource(R.string.action_more))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.route_show)) }, onClick = { menu = false; onShow() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.hike_rename)) }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.hike_delete)) }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}

/** Order of the routes list. */
private enum class RouteSort(val label: Int) {
    NEWEST(R.string.routes_sort_newest),
    NAME(R.string.routes_sort_name),
    DISTANCE(R.string.routes_sort_distance),
}

private val BLUE = Color(android.graphics.Color.parseColor(MapColors.IMPORTED_ROUTE))
