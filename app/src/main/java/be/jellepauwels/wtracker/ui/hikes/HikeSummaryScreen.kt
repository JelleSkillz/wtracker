package be.jellepauwels.wtracker.ui.hikes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedCard
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import be.jellepauwels.wtracker.export.HikeImage
import be.jellepauwels.wtracker.ui.theme.TrackColors
import org.maplibre.android.maps.MapView
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import be.jellepauwels.wtracker.R
import kotlinx.coroutines.delay
import org.maplibre.android.style.layers.Property
import be.jellepauwels.wtracker.data.WandelDatabase
import be.jellepauwels.wtracker.export.GpxExport
import be.jellepauwels.wtracker.map.MapColors
import be.jellepauwels.wtracker.map.MapFiles
import be.jellepauwels.wtracker.map.MapStyle
import be.jellepauwels.wtracker.recording.HikeRepository
import be.jellepauwels.wtracker.recording.HikeSummary
import be.jellepauwels.wtracker.recording.LatLon
import be.jellepauwels.wtracker.ui.formatDistance
import be.jellepauwels.wtracker.ui.formatDuration
import be.jellepauwels.wtracker.ui.formatSpeed
import be.jellepauwels.wtracker.ui.map.ElevationProfile
import be.jellepauwels.wtracker.ui.map.formatMeters
import be.jellepauwels.wtracker.ui.map.rememberMapViewWithLifecycle
import be.jellepauwels.wtracker.ui.map.trackGeoJson
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import kotlin.math.roundToInt

/** Summary of one saved hike: overview map, statistics, elevation profile; rename, share, delete. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HikeSummaryScreen(hikeId: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { WandelDatabase.get(context).hikeDao() }
    val hike by remember(hikeId) { dao.hikeFlow(hikeId) }.collectAsState(initial = null)
    var summary by remember(hikeId) { mutableStateOf<HikeSummary?>(null) }
    var place by remember(hikeId) { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var shareMenu by remember { mutableStateOf(false) }
    // Texture mode: this map lies on top of the main map, two surfaces would fight.
    val mapView = rememberMapViewWithLifecycle(context, textureMode = true)

    // Right after Stop the service is still saving: recalculate once the hike is finished.
    LaunchedEffect(hikeId, hike?.endTime, hike?.kcal) {
        if (hike?.endTime != null) {
            summary = HikeRepository.summary(context, hikeId)
            place = HikePlaceRepository.place(context, hikeId)
        }
    }

    val title = hike?.let { hikeTitle(context, it) } ?: ""
    Scaffold(
        modifier = Modifier.pointerInput(Unit) {},
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (hike != null) {
                        IconButton(onClick = { renaming = true }) {
                            Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.hike_rename))
                        }
                        Box {
                            IconButton(onClick = { shareMenu = true }) {
                                Icon(painterResource(R.drawable.ic_share), stringResource(R.string.action_share))
                            }
                            DropdownMenu(expanded = shareMenu, onDismissRequest = { shareMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.share_image)) },
                                    onClick = {
                                        shareMenu = false
                                        val s = summary ?: return@DropdownMenuItem
                                        val h = hike ?: return@DropdownMenuItem
                                        mapView.getMapAsync { map ->
                                            // No GR paths, node numbers or MTB paths on the shared picture.
                                            val routeLayers = map.style?.layers.orEmpty().filter { it.id.startsWith(MapStyle.ROUTES_LAYER_PREFIX) }
                                            routeLayers.forEach { it.setProperties(PropertyFactory.visibility(Property.NONE)) }
                                            scope.launch {
                                                delay(SNAPSHOT_RENDER_MS) // let the map draw once without them
                                                map.snapshot { bitmap ->
                                                    routeLayers.forEach { it.setProperties(PropertyFactory.visibility(Property.VISIBLE)) }
                                                    scope.launch {
                                                        HikeImage.share(context, s, title, timeRange(context, h), bitmap)
                                                    }
                                                }
                                            }
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.share_gpx)) },
                                    onClick = {
                                        shareMenu = false
                                        scope.launch { GpxExport.share(context, hikeId) }
                                    },
                                )
                            }
                        }
                        IconButton(onClick = { deleting = true }) {
                            Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.hike_delete))
                        }
                    }
                },
            )
        },
    ) { padding ->
        val s = summary
        if (s == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
            OverviewMap(s, mapView, Modifier.fillMaxWidth().height(260.dp))
            val subtitle = listOfNotNull(place, hike?.let { timeRange(context, it) }).joinToString(" · ")
            SummaryStats(
                s,
                subtitle,
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            )
        }
    }

    if (renaming) {
        var name by remember { mutableStateOf(hike?.name ?: "") }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.hike_rename)) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    placeholder = { Text(hike?.let { hikeDate(context, it.startTime) } ?: "") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    renaming = false
                    scope.launch { dao.rename(hikeId, name.trim().ifEmpty { null }) }
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.hike_delete_title)) },
            text = { Text(stringResource(R.string.hike_delete_text, title)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    scope.launch {
                        dao.deleteHike(hikeId)
                        onBack()
                    }
                }) { Text(stringResource(R.string.hike_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun SummaryStats(s: HikeSummary, when_: String, modifier: Modifier) {
    val context = LocalContext.current
    val stats = s.stats
    val elevation = stats.elevation
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(when_, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        // The three numbers that matter most, big.
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 8.dp)) {
                HeroStat(formatDistance(context, stats.distanceM), stringResource(R.string.stat_distance), Modifier.weight(1f))
                HeroStat(formatDuration(stats.totalMs), stringResource(R.string.stat_time), Modifier.weight(1f))
                HeroStat(formatMeters(elevation.ascentM), stringResource(R.string.stat_ascent), Modifier.weight(1f))
            }
        }

        Section(stringResource(R.string.section_pace)) {
            StatRow(stringResource(R.string.stat_moving_time), formatDuration(stats.movingMs))
            StatRow(stringResource(R.string.stat_rests), stringResource(R.string.stat_rests_value, stats.restCount, formatDuration(stats.restMs)))
            StatRow(stringResource(R.string.stat_average), formatSpeed(context, stats.averageKmh))
            StatRow(stringResource(R.string.stat_walking_average), formatSpeed(context, stats.walkingAverageKmh))
        }

        Section(stringResource(R.string.section_elevation)) {
            if (s.profile.size >= 2) {
                ElevationProfile(s.profile, Modifier.padding(bottom = 8.dp), height = 120.dp, showPosition = false)
            }
            StatRow(stringResource(R.string.stat_ascent), formatMeters(elevation.ascentM))
            StatRow(stringResource(R.string.stat_descent), formatMeters(elevation.descentM))
            StatRow(stringResource(R.string.stat_highest), elevation.maxM?.let(::formatMeters) ?: "–")
            StatRow(stringResource(R.string.stat_lowest), elevation.minM?.let(::formatMeters) ?: "–")
        }

        stats.kcal?.let { kcal ->
            Section(stringResource(R.string.section_energy)) {
                StatRow(stringResource(R.string.stat_kcal), stringResource(R.string.stat_kcal_value, kcal.roundToInt()))
            }
        }

        if (s.ignoredM >= 10) {
            Text(
                stringResource(R.string.hike_ignored, formatDistance(context, s.ignoredM)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HeroStat(value: String, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TrackColors.recorded, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

/** Label left, value right. */
@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
}

/** "wo 3 dec. 2026, 14:05 – 16:30". */
private fun timeRange(context: android.content.Context, hike: be.jellepauwels.wtracker.data.Hike): String =
    DateUtils.formatDateRange(
        context, hike.startTime, hike.endTime ?: hike.startTime,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME or
            DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL,
    )

/** The hike on the map: route pink, ignored stretches grey dashed, start green and end red. */
@Composable
private fun OverviewMap(s: HikeSummary, mapView: MapView, modifier: Modifier) {
    val context = LocalContext.current
    LaunchedEffect(s) {
        val json = MapStyle.build(context, MapFiles.imported(context))
        mapView.getMapAsync { map ->
            val heritageIcon = ContextCompat.getDrawable(context, R.drawable.ic_heritage)!!.toBitmap()
            map.setStyle(Style.Builder().fromJson(json).withImage(MapStyle.HERITAGE_ICON, heritageIcon)) { style ->
                style.getSourceAs<GeoJsonSource>(MapStyle.RECORDED_TRACK_SOURCE)?.setGeoJson(trackGeoJson(s.track))
                style.addSource(GeoJsonSource(IGNORED_SOURCE, trackGeoJson(s.ignoredStretches)))
                style.addLayerBelow(
                    LineLayer(IGNORED_SOURCE, IGNORED_SOURCE).withProperties(
                        PropertyFactory.lineColor(MapColors.IGNORED_TRACK),
                        PropertyFactory.lineWidth(4f),
                        PropertyFactory.lineDasharray(arrayOf(1.5f, 1.5f)),
                    ),
                    MapStyle.RECORDED_TRACK_SOURCE,
                )
                val counted = s.track.flatten()
                if (counted.isNotEmpty()) {
                    style.addSource(GeoJsonSource(ENDS_SOURCE, endsGeoJson(counted.first(), counted.last())))
                    style.addLayer(
                        CircleLayer(ENDS_SOURCE, ENDS_SOURCE).withProperties(
                            PropertyFactory.circleRadius(7f),
                            PropertyFactory.circleColor(
                                org.maplibre.android.style.expressions.Expression.get("color"),
                            ),
                            PropertyFactory.circleStrokeColor("#FFFFFF"),
                            PropertyFactory.circleStrokeWidth(2f),
                        ),
                    )
                }
                val all = (counted + s.ignoredStretches.flatten()).map { LatLng(it.lat, it.lon) }
                when {
                    all.size >= 2 && LatLngBounds.Builder().includes(all).build().let {
                        it.latitudeSpan > 0 || it.longitudeSpan > 0
                    } -> map.moveCamera(
                        CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(all).build(), 60),
                    )
                    all.isNotEmpty() -> map.moveCamera(CameraUpdateFactory.newLatLngZoom(all.first(), 15.0))
                }
            }
        }
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
    }
}

private fun endsGeoJson(start: LatLon, end: LatLon): String {
    fun point(p: LatLon, color: String) =
        """{"type":"Feature","properties":{"color":"$color"},"geometry":{"type":"Point","coordinates":[${p.lon},${p.lat}]}}"""
    return """{"type":"FeatureCollection","features":[${point(start, MapColors.START)},${point(end, MapColors.END)}]}"""
}

private const val IGNORED_SOURCE = "ignored-stretches"
private const val ENDS_SOURCE = "hike-ends"

private const val SNAPSHOT_RENDER_MS = 200L
