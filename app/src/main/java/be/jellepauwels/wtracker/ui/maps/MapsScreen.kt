package be.jellepauwels.wtracker.ui.maps

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.map.CatalogRegion
import be.jellepauwels.wtracker.map.DownloadError
import be.jellepauwels.wtracker.map.DownloadState
import be.jellepauwels.wtracker.map.InstalledRegion
import be.jellepauwels.wtracker.map.MapCatalog
import be.jellepauwels.wtracker.map.MapFiles
import be.jellepauwels.wtracker.map.RegionCatalog
import be.jellepauwels.wtracker.map.RegionDownloader
import be.jellepauwels.wtracker.map.RegionStatus
import be.jellepauwels.wtracker.map.regionStatus
import be.jellepauwels.wtracker.route.RouteCoverage
import be.jellepauwels.wtracker.route.RouteFactsRepository
import be.jellepauwels.wtracker.search.LastPosition
import be.jellepauwels.wtracker.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Regional map manager: country -> region tree with download, update, cancel and delete. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapsScreen(
    onBack: () -> Unit,
    onImportLocalFile: () -> Unit,
) {
    val context = LocalContext.current
    val settings by remember { AppSettings.flow(context) }.collectAsState()
    val wifiOnly = settings?.mapsWifiOnly ?: true
    val downloadStates by RegionDownloader.states.collectAsState()
    val fileChanges by MapFiles.changes.collectAsState()

    var catalog by remember { mutableStateOf<MapCatalog?>(null) }
    var loading by remember { mutableStateOf(true) }
    var fetchFailed by remember { mutableStateOf(false) }
    var refreshTrigger by remember { mutableIntStateOf(0) }
    var installed by remember { mutableStateOf<Map<String, InstalledRegion>>(emptyMap()) }
    var freeBytes by remember { mutableStateOf(0L) }
    var deletingRegion by remember { mutableStateOf<CatalogRegion?>(null) }
    var hereRegionId by remember { mutableStateOf<String?>(null) }
    val expandedCountries = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(Unit) {
        val pos = LastPosition.value ?: return@LaunchedEffect
        hereRegionId = runCatching { RouteCoverage.regionAt(context, pos.first, pos.second)?.id }.getOrNull()
    }

    LaunchedEffect(fileChanges) {
        withContext(Dispatchers.IO) {
            installed = RegionCatalog.installed(context)
            freeBytes = MapFiles.folder(context).usableSpace
        }
    }

    LaunchedEffect(refreshTrigger) {
        loading = true
        fetchFailed = false
        val cached = RegionCatalog.loadCached(context)
        if (cached != null && catalog == null) catalog = cached
        val fetched = RegionCatalog.fetch(context)
        fetched.onSuccess {
            catalog = it
            fetchFailed = false
        }.onFailure {
            fetchFailed = true
        }
        loading = false
    }

    val languageTag = Locale.getDefault().toLanguageTag()

    Scaffold(
        modifier = Modifier.pointerInput(Unit) {},
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.maps_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = onImportLocalFile) {
                        Icon(
                            painterResource(R.drawable.ic_map_import),
                            stringResource(R.string.maps_import_file),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            WifiAndStorageHeader(
                wifiOnly = wifiOnly,
                freeBytes = freeBytes,
                onWifiOnlyChange = { enabled -> AppSettings.update(context) { it.copy(mapsWifiOnly = enabled) } },
            )
            HorizontalDivider()

            val currentCatalog = catalog
            when {
                loading && currentCatalog == null -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator()
                            Text(stringResource(R.string.maps_catalog_loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                currentCatalog == null -> {
                    CatalogMessage(
                        text = stringResource(R.string.maps_catalog_error),
                        onRetry = { refreshTrigger++ },
                    )
                }
                currentCatalog.regions.isEmpty() -> {
                    CatalogMessage(
                        text = stringResource(R.string.maps_catalog_empty),
                        onRetry = { refreshTrigger++ },
                    )
                }
                else -> {
                    val grouped = remember(currentCatalog, languageTag) {
                        currentCatalog.regions
                            .groupBy { it.country }
                            .entries
                            .map { (countryKey, regions) ->
                                countryLabel(context, countryKey) to
                                    regions.sortedBy { it.displayName(languageTag).lowercase() }
                            }
                            .sortedBy { it.first.lowercase() }
                    }
                    val hereRegion = remember(currentCatalog, hereRegionId) {
                        hereRegionId?.let { id -> currentCatalog.regions.firstOrNull { it.id == id } }
                    }
                    val hereStatus = hereRegion?.let { regionStatus(it, currentCatalog.version, installed[it.id]) }
                    val showHereSuggestion = hereRegion != null && (
                        hereStatus != RegionStatus.Installed || downloadStates.containsKey(hereRegion.id)
                    )

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (fetchFailed) {
                            item(key = "offline-banner") {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            stringResource(R.string.maps_catalog_offline),
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(onClick = { refreshTrigger++ }) {
                                            Text(stringResource(R.string.maps_retry))
                                        }
                                    }
                                }
                            }
                        }

                        if (showHereSuggestion && hereRegion != null && hereStatus != null) {
                            item(key = "here-header") {
                                Text(
                                    stringResource(R.string.maps_here_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                            }
                            item(key = "here-region") {
                                RegionCard(
                                    region = hereRegion,
                                    languageTag = languageTag,
                                    status = hereStatus,
                                    downloadState = downloadStates[hereRegion.id],
                                    onDownload = {
                                        RegionDownloader.start(context, hereRegion, currentCatalog.version)
                                    },
                                    onCancel = { RegionDownloader.cancel(hereRegion.id) },
                                    onDelete = { deletingRegion = hereRegion },
                                )
                            }
                        }

                        for ((countryName, regions) in grouped) {
                            val installedCount = regions.count { installed.containsKey(it.id) }
                            val defaultExpanded = grouped.size <= 4 || installedCount > 0 ||
                                (hereRegion != null && regions.any { it.id == hereRegion.id })
                            val isExpanded = expandedCountries[countryName] ?: defaultExpanded

                            item(key = "country-$countryName") {
                                CountryHeader(
                                    name = countryName,
                                    installedCount = installedCount,
                                    totalCount = regions.size,
                                    expanded = isExpanded,
                                    onToggle = { expandedCountries[countryName] = !isExpanded },
                                )
                            }

                            if (isExpanded) {
                                val activeIds = regions.map { it.id }.filter { id ->
                                    val st = downloadStates[id]
                                    st is DownloadState.Queued || st is DownloadState.Downloading || st is DownloadState.Verifying
                                }
                                val pendingRegions = regions.filter { r ->
                                    val st = regionStatus(r, currentCatalog.version, installed[r.id])
                                    (st == RegionStatus.NotInstalled || st == RegionStatus.UpdateAvailable) &&
                                        r.id !in activeIds
                                }
                                if (regions.size > 1 && (activeIds.isNotEmpty() || pendingRegions.size > 1)) {
                                    item(key = "country-actions-$countryName") {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            if (pendingRegions.isNotEmpty()) {
                                                val totalSize = Formatter.formatShortFileSize(
                                                    context,
                                                    pendingRegions.sumOf { it.size },
                                                )
                                                val label = if (installedCount == 0 && activeIds.isEmpty()) {
                                                    stringResource(R.string.maps_download_all_country, pendingRegions.size, totalSize)
                                                } else {
                                                    stringResource(R.string.maps_download_remaining_country, pendingRegions.size, totalSize)
                                                }
                                                FilledTonalButton(
                                                    onClick = {
                                                        RegionDownloader.startAll(context, pendingRegions, currentCatalog.version)
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                ) {
                                                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                            if (activeIds.isNotEmpty()) {
                                                OutlinedButton(
                                                    onClick = { RegionDownloader.cancelAll(activeIds) },
                                                ) {
                                                    Text(stringResource(R.string.maps_cancel_all_country, activeIds.size))
                                                }
                                            }
                                        }
                                    }
                                }

                                items(regions, key = { it.id }) { region ->
                                    RegionCard(
                                        region = region,
                                        languageTag = languageTag,
                                        status = regionStatus(region, currentCatalog.version, installed[region.id]),
                                        downloadState = downloadStates[region.id],
                                        onDownload = {
                                            RegionDownloader.start(context, region, currentCatalog.version)
                                        },
                                        onCancel = { RegionDownloader.cancel(region.id) },
                                        onDelete = { deletingRegion = region },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    deletingRegion?.let { region ->
        val name = region.displayName(languageTag)
        val sizeText = Formatter.formatShortFileSize(context, region.size)
        AlertDialog(
            onDismissRequest = { deletingRegion = null },
            title = { Text(stringResource(R.string.maps_delete_title)) },
            text = { Text(stringResource(R.string.maps_delete_text, name, sizeText)) },
            confirmButton = {
                TextButton(onClick = {
                    deletingRegion = null
                    RegionDownloader.cancel(region.id)
                    RegionCatalog.deleteRegion(context, region.id, region)
                }) {
                    Text(stringResource(R.string.maps_delete_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingRegion = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun WifiAndStorageHeader(
    wifiOnly: Boolean,
    freeBytes: Long,
    onWifiOnlyChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = wifiOnly, role = Role.Switch, onValueChange = onWifiOnlyChange),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.maps_wifi_only), style = MaterialTheme.typography.bodyLarge)
                if (freeBytes > 0L) {
                    Text(
                        stringResource(R.string.maps_free_space, Formatter.formatShortFileSize(context, freeBytes)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Switch(checked = wifiOnly, onCheckedChange = null)
        }
    }
}

@Composable
private fun CountryHeader(
    name: String,
    installedCount: Int,
    totalCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (expanded) "▾" else "▸",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(20.dp),
        )
        Text(
            name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        Text(
            stringResource(R.string.maps_country_count, installedCount, totalCount),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RegionCard(
    region: CatalogRegion,
    languageTag: String,
    status: RegionStatus,
    downloadState: DownloadState?,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val sizeText = Formatter.formatShortFileSize(context, region.size)

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        region.displayName(languageTag),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = when (status) {
                        RegionStatus.NotInstalled -> sizeText
                        RegionStatus.Installed -> "$sizeText · ${stringResource(R.string.maps_downloaded)}"
                        RegionStatus.UpdateAvailable -> "$sizeText · ${stringResource(R.string.maps_update_available)}"
                    }
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (status == RegionStatus.UpdateAvailable) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }

                when (downloadState) {
                    DownloadState.Queued, is DownloadState.Downloading, DownloadState.Verifying -> {
                        IconButton(onClick = onCancel) {
                            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_cancel))
                        }
                    }
                    else -> {
                        if (status == RegionStatus.Installed || status == RegionStatus.UpdateAvailable) {
                            IconButton(onClick = onDelete) {
                                Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.maps_delete_confirm))
                            }
                        }
                        if (status == RegionStatus.NotInstalled || status == RegionStatus.UpdateAvailable) {
                            Spacer(Modifier.width(4.dp))
                            FilledTonalButton(onClick = onDownload) {
                                Text(
                                    stringResource(
                                        if (status == RegionStatus.UpdateAvailable) R.string.maps_update else R.string.maps_download,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            when (downloadState) {
                DownloadState.Queued -> {
                    Text(
                        stringResource(R.string.maps_queued),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                is DownloadState.Downloading -> {
                    val p = downloadState.progress
                    if (p >= 0f) {
                        LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Text(
                        stringResource(
                            R.string.maps_progress,
                            Formatter.formatShortFileSize(context, downloadState.downloadedBytes),
                            Formatter.formatShortFileSize(context, downloadState.totalBytes),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DownloadState.Verifying -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        stringResource(R.string.maps_verifying),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                is DownloadState.Failed -> {
                    val errorText = when (val err = downloadState.error) {
                        DownloadError.WifiRequired -> stringResource(R.string.maps_error_wifi)
                        is DownloadError.NotEnoughSpace -> stringResource(
                            R.string.maps_error_space,
                            Formatter.formatShortFileSize(context, err.neededBytes),
                            Formatter.formatShortFileSize(context, err.availableBytes),
                        )
                        DownloadError.ChecksumMismatch -> stringResource(R.string.maps_error_checksum)
                        is DownloadError.Network -> stringResource(R.string.maps_error_network)
                    }
                    Text(
                        errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                null -> Unit
            }
        }
    }
}

@Composable
private fun CatalogMessage(text: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.padding(top = 16.dp))
        OutlinedButton(onClick = onRetry) {
            Text(stringResource(R.string.maps_retry))
        }
    }
}

private fun countryLabel(context: Context, key: String): String =
    RouteFactsRepository.countryName(context, key.lowercase()).takeIf { it != key.lowercase() } ?: key
