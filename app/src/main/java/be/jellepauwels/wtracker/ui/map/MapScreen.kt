package be.jellepauwels.wtracker.ui.map

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.map.MapFiles
import be.jellepauwels.wtracker.map.MapStyle
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/** Initial camera: centre of Belgium. */
private val START_POSITION = CameraPosition.Builder()
    .target(LatLng(50.64, 4.67))
    .zoom(6.5)
    .build()

/**
 * Full-screen offline map with temporary buttons (import map files, settings).
 * The final controls and layout are still to be decided (README "Open punten").
 */
@Composable
fun MapScreen(onOpenSettings: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mapView = rememberMapViewWithLifecycle(context)

    var basemaps by remember { mutableStateOf(MapFiles.basemaps(context)) }
    // null = no import running; -1 = running, size unknown; 0..1 = progress
    var importProgress by remember { mutableStateOf<Float?>(null) }

    // (Re)load the style whenever the list of map files changes.
    LaunchedEffect(basemaps) {
        val json = MapStyle.build(context, basemaps)
        mapView.getMapAsync { map -> map.setStyle(Style.Builder().fromJson(json)) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        importProgress = -1f
        scope.launch {
            val result = MapFiles.import(context, uri) { p -> importProgress = p }
            importProgress = null
            val message = when (result) {
                is MapFiles.ImportResult.Success -> {
                    basemaps = MapFiles.basemaps(context)
                    context.getString(R.string.import_done, result.file.name)
                }
                MapFiles.ImportResult.NotPmtiles -> context.getString(R.string.import_not_pmtiles)
                MapFiles.ImportResult.NotEnoughSpace -> context.getString(R.string.import_no_space)
                is MapFiles.ImportResult.Failed ->
                    context.getString(R.string.import_failed, result.error.localizedMessage ?: "")
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize(),
        )

        SmallFloatingActionButton(
            onClick = { if (importProgress == null) picker.launch(arrayOf("*/*")) },
            modifier = Modifier
                .align(Alignment.TopStart)
                .safeDrawingPadding()
                .padding(12.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_map_import),
                contentDescription = stringResource(R.string.action_import_maps),
            )
        }

        SmallFloatingActionButton(
            onClick = onOpenSettings,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .safeDrawingPadding()
                .padding(12.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_settings),
                contentDescription = stringResource(R.string.action_open_settings),
            )
        }

        val progress = importProgress
        if (progress != null) {
            ImportProgressCard(progress, Modifier.align(Alignment.Center))
        } else if (basemaps.isEmpty()) {
            Card(modifier = Modifier.align(Alignment.Center).padding(32.dp)) {
                Text(
                    text = stringResource(R.string.map_empty_hint),
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        Text(
            text = stringResource(R.string.map_attribution),
            fontSize = 10.sp,
            color = Color(0xFF444444),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .safeDrawingPadding()
                .padding(6.dp)
                .background(Color(0xB3FFFFFF), RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun ImportProgressCard(progress: Float, modifier: Modifier = Modifier) {
    Card(modifier = modifier.padding(32.dp)) {
        Column(modifier = Modifier.padding(16.dp).width(240.dp)) {
            if (progress < 0f) {
                Text(stringResource(R.string.import_busy), style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(modifier = Modifier.padding(top = 12.dp))
            } else {
                Text(
                    stringResource(R.string.import_progress, (progress * 100).toInt()),
                    style = MaterialTheme.typography.bodyMedium,
                )
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
}

/** Creates a [MapView] and forwards the Compose lifecycle to it. */
@Composable
private fun rememberMapViewWithLifecycle(context: Context): MapView {
    val mapView = remember {
        MapView(context).apply {
            onCreate(Bundle())
            getMapAsync { map ->
                map.cameraPosition = START_POSITION
                // Our own attribution text is drawn by Compose (bottom left).
                map.uiSettings.isLogoEnabled = false
                map.uiSettings.isAttributionEnabled = false
            }
        }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }
    return mapView
}
