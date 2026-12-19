package be.jellepauwels.wtracker.ui.map

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.data.Hike
import be.jellepauwels.wtracker.export.GpxExport
import be.jellepauwels.wtracker.location.CalmLocation
import be.jellepauwels.wtracker.location.GnssInfo
import be.jellepauwels.wtracker.location.LocationTracker
import be.jellepauwels.wtracker.map.CompassHeading
import be.jellepauwels.wtracker.map.HeadingCompassEngine
import be.jellepauwels.wtracker.map.MapFiles
import be.jellepauwels.wtracker.map.MapLayersStore
import be.jellepauwels.wtracker.map.MapOrientation
import be.jellepauwels.wtracker.map.MapOrientationStore
import be.jellepauwels.wtracker.map.MapStyle
import be.jellepauwels.wtracker.map.WalkingHeading
import be.jellepauwels.wtracker.recording.BatteryCheck
import be.jellepauwels.wtracker.recording.InterruptedHike
import be.jellepauwels.wtracker.recording.Recording
import be.jellepauwels.wtracker.recording.RecordingService
import be.jellepauwels.wtracker.recording.RecordingState
import be.jellepauwels.wtracker.terrain.TerrainElevation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.gestures.RotateGestureDetector
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.LocationComponentOptions
import org.maplibre.android.location.OnCameraTrackingChangedListener
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import kotlin.math.abs

/**
 * Full-screen offline map with temporary buttons (import map files, settings).
 * The final controls and layout are still to be decided (README "Open punten").
 */
@Composable
fun MapScreen(onOpenSettings: () -> Unit, onOpenRecordingHelp: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mapView = rememberMapViewWithLifecycle(context)

    var mapFiles by remember { mutableStateOf<MapFiles.Imported?>(null) }
    LaunchedEffect(Unit) {
        mapFiles = withContext(Dispatchers.IO) { MapFiles.imported(context) }
    }
    var layers by remember { mutableStateOf(MapLayersStore.load(context)) }
    var showLayers by remember { mutableStateOf(false) }
    // null = no import running; -1 = running, size unknown; 0..1 = progress
    var importProgress by remember { mutableStateOf<Float?>(null) }

    var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var bearing by remember { mutableFloatStateOf(0f) }
    var metersPerPixel by remember { mutableDoubleStateOf(0.0) }
    var orientation by remember { mutableStateOf(MapOrientationStore.load(context)) }
    // True while the camera follows my position ("Volg mij").
    var following by remember { mutableStateOf(false) }
    val setOrientation: (MapOrientation) -> Unit = {
        orientation = it
        MapOrientationStore.save(context, it)
    }

    // Location permission. Checked again when the app comes back (user may have changed it).
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val resumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    var hasLocation by remember { mutableStateOf(hasLocationPermission(context)) }
    LaunchedEffect(resumed) { hasLocation = hasLocationPermission(context) }
    var showRationale by rememberSaveable { mutableStateOf(!hasLocation) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        hasLocation = result.values.any { it }
        if (!hasLocation) Toast.makeText(context, R.string.location_denied, Toast.LENGTH_LONG).show()
    }

    // Recording. The notification permission (Android 13+) is asked when starting;
    // recording also works without it, the notification is then just not visible.
    val recording by RecordingState.recording.collectAsState()
    val track by RecordingState.track.collectAsState()
    // The hike that was just stopped, for the "saved" dialog with GPX sharing.
    var stopped by remember { mutableStateOf<Recording?>(null) }

    // A hike that was still recording when the app stopped: offer to continue or save it.
    var interrupted by remember { mutableStateOf<Hike?>(null) }
    LaunchedEffect(Unit) { interrupted = InterruptedHike.find(context) }

    // While recording, the statistics card covers the bottom: lift the other bottom items above it.
    var controlsHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val bottomLift = if (recording != null) with(density) { controlsHeight.toDp() } + 8.dp else 0.dp

    // Counts style loads, so the track is drawn again on a new style.
    var styleVersion by remember { mutableIntStateOf(0) }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { RecordingService.start(context) }
    // Warn once per app start when battery optimisation may stop the recording.
    var batteryWarning by remember { mutableStateOf(false) }
    var batteryWarned by remember { mutableStateOf(false) }
    val startRecording = {
        if (!batteryWarned && !BatteryCheck.isUnrestricted(context)) {
            batteryWarned = true
            batteryWarning = true
        }
        when {
            !hasLocation -> {
                Toast.makeText(context, R.string.recording_needs_location, Toast.LENGTH_LONG).show()
                showRationale = true
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED ->
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> RecordingService.start(context)
        }
    }

    // Direction of the arrow on the location dot and of the map in "heading up" mode:
    // GPS course while walking, compass while standing still.
    val compassEngine = remember { HeadingCompassEngine() }
    val walkingHeading = remember {
        WalkingHeading { heading ->
            compassEngine.update(heading)
            // While following, MapLibre turns the map itself (CameraMode.TRACKING_COMPASS);
            // moving the camera here would stop following.
            if (orientation == MapOrientation.HeadingUp && !following) {
                mapRef?.moveCamera(CameraUpdateFactory.bearingTo(heading.toDouble()))
            }
        }
    }
    val compass = remember { CompassHeading(context) { walkingHeading.onCompass(it) } }

    // Height of my position, looked up in the elevation data (terrain*.pmtiles).
    var lastLocation by remember { mutableStateOf<Location?>(null) }
    val gnssInfo = remember { GnssInfo(context) }
    val gnss by gnssInfo.quality.collectAsState()
    var elevation by remember { mutableStateOf<Double?>(null) }
    var terrain by remember { mutableStateOf<TerrainElevation?>(null) }
    LaunchedEffect(mapFiles) {
        val files = mapFiles ?: return@LaunchedEffect
        var loaded: TerrainElevation? = null
        try {
            loaded = withContext(Dispatchers.IO) { TerrainElevation(files.terrains) }
            terrain = loaded
            kotlinx.coroutines.awaitCancellation()
        } finally {
            if (terrain === loaded) terrain = null
            loaded?.close()
        }
    }
    LaunchedEffect(lastLocation, terrain) {
        val location = lastLocation
        val reader = terrain
        elevation = if (location == null || reader == null || !reader.available) null
        else withContext(Dispatchers.IO) { reader.elevationAt(location.latitude, location.longitude) }
    }

    // GPS positions go to the location dot and to the walking direction.
    val calm = remember { CalmLocation() }
    val tracker = remember {
        LocationTracker(context) { location ->
            walkingHeading.onLocation(location)
            lastLocation = location
            mapRef?.locationComponent
                ?.takeIf { it.isLocationComponentActivated }
                ?.forceLocationUpdate(calm.filter(location))
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { map ->
            mapRef = map
            val onCamera = {
                val camera = map.cameraPosition
                bearing = camera.bearing.toFloat()
                // In screen pixels; the scale bar converts to dp.
                metersPerPixel = map.projection.getMetersPerPixelAtLatitude(camera.target?.latitude ?: 0.0) /
                    mapView.pixelRatio
            }
            onCamera()
            map.addOnCameraMoveListener { onCamera() }
            map.addOnCameraIdleListener { onCamera() }
            // Turning the map by hand stops following the compass.
            map.addOnRotateListener(object : MapLibreMap.OnRotateListener {
                override fun onRotateBegin(detector: RotateGestureDetector) {
                    if (orientation == MapOrientation.HeadingUp) setOrientation(MapOrientation.NorthUp)
                }
                override fun onRotate(detector: RotateGestureDetector) = Unit
                override fun onRotateEnd(detector: RotateGestureDetector) = Unit
            })
        }
    }

    // Sensors and GPS only run while the app is visible.
    val compassActive = resumed && (orientation == MapOrientation.HeadingUp || hasLocation)
    DisposableEffect(compassActive) {
        if (compassActive) compass.start()
        onDispose {
            compass.stop()
            walkingHeading.reset()
        }
    }
    val gpsActive = resumed && hasLocation
    DisposableEffect(gpsActive) {
        if (gpsActive) {
            tracker.start()
            gnssInfo.start()
        }
        onDispose {
            tracker.stop()
            gnssInfo.stop()
            calm.reset()
        }
    }

    // (Re)load the style whenever the list of map files changes.
    // The location dot is set up once, on the first style; MapLibre keeps it on later styles.
    LaunchedEffect(mapFiles) {
        val files = mapFiles ?: return@LaunchedEffect
        val json = withContext(Dispatchers.IO) { MapStyle.build(context, files) }
        mapView.getMapAsync { map ->
            val heritageIcon = ContextCompat.getDrawable(context, R.drawable.ic_heritage)!!.toBitmap()
            map.setStyle(Style.Builder().fromJson(json).withImage(MapStyle.HERITAGE_ICON, heritageIcon)) { style ->
                val component = map.locationComponent
                if (!component.isLocationComponentActivated) {
                    component.activateLocationComponent(
                        LocationComponentActivationOptions.builder(context, style)
                            .useDefaultLocationEngine(false)
                            // We smooth the heading ourselves; MapLibre's extra animation only adds delay.
                            .locationComponentOptions(
                                LocationComponentOptions.builder(context).compassAnimationEnabled(false).build(),
                            )
                            .build(),
                    )
                    component.setCompassEngine(compassEngine)
                    // MapLibre stops tracking by itself when the map is moved by hand.
                    component.addOnCameraTrackingChangedListener(object : OnCameraTrackingChangedListener {
                        override fun onCameraTrackingDismissed() { following = false }
                        override fun onCameraTrackingChanged(mode: Int) {
                            following = mode != CameraMode.NONE
                        }
                    })
                }
                updateLocationDot(map, hasLocation)
                styleVersion++
            }
        }
    }
    // Relief and contour lines on or off (layers menu).
    LaunchedEffect(layers, styleVersion) {
        val style = mapRef?.style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        layers.applyTo(style)
    }
    // Recorded track in pink.
    LaunchedEffect(track, styleVersion) {
        val style = mapRef?.style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        val geoJson = withContext(Dispatchers.Default) { trackGeoJson(track) }
        style.getSourceAs<GeoJsonSource>(MapStyle.RECORDED_TRACK_SOURCE)?.setGeoJson(geoJson)
    }
    LaunchedEffect(hasLocation, mapRef) { mapRef?.let { updateLocationDot(it, hasLocation) } }

    // "Volg mij": keep the camera mode in line with the map orientation.
    // Heading up: MapLibre turns the map with the walking direction, and my position sits
    // below the middle so more of what lies ahead is visible.
    LaunchedEffect(following, orientation, mapRef) {
        val map = mapRef ?: return@LaunchedEffect
        val component = map.locationComponent
        if (!following || !component.isLocationComponentActivated) return@LaunchedEffect
        val headingUp = orientation == MapOrientation.HeadingUp
        val mode = if (headingUp) CameraMode.TRACKING_COMPASS else CameraMode.TRACKING
        if (component.cameraMode != mode) {
            component.setCameraMode(mode, ORIENTATION_ANIMATION_MS, null, if (headingUp) null else 0.0, null, null)
        }
        val top = if (headingUp) mapView.height * AHEAD_FRACTION else 0.0
        component.paddingWhileTracking(doubleArrayOf(0.0, top, 0.0, 0.0), ORIENTATION_ANIMATION_MS)
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        importProgress = -1f
        scope.launch {
            val result = MapFiles.import(context, uri) { p -> importProgress = p }
            importProgress = null
            val message = when (result) {
                is MapFiles.ImportResult.Success -> {
                    mapFiles = withContext(Dispatchers.IO) { MapFiles.imported(context) }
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

        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .safeDrawingPadding()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SmallFloatingActionButton(onClick = onOpenSettings) {
                Icon(
                    painter = painterResource(R.drawable.ic_settings),
                    contentDescription = stringResource(R.string.action_open_settings),
                )
            }
            OrientationButton(
                orientation = orientation,
                bearing = bearing,
                onClick = {
                    val next = when {
                        orientation == MapOrientation.HeadingUp -> MapOrientation.NorthUp
                        abs(bearing) > 0.5f && abs(bearing - 360f) > 0.5f -> MapOrientation.NorthUp
                        else -> MapOrientation.HeadingUp
                    }
                    if (next == MapOrientation.HeadingUp && !compass.isAvailable) {
                        Toast.makeText(context, R.string.orientation_no_compass, Toast.LENGTH_SHORT).show()
                    } else {
                        setOrientation(next)
                        // While following, the camera-mode effect above turns the map.
                        if (next == MapOrientation.NorthUp && !following) {
                            mapRef?.animateCamera(CameraUpdateFactory.bearingTo(0.0), 300)
                        }
                    }
                },
            )
            SmallFloatingActionButton(onClick = { showLayers = true }) {
                Icon(
                    painter = painterResource(R.drawable.ic_layers),
                    contentDescription = stringResource(R.string.action_layers),
                )
            }
        }

        RecordingControls(
            recording = recording,
            onStart = startRecording,
            onStop = {
                recording?.let { stopped = it.copy(runningSince = null, elapsedBeforeMs = it.elapsedMs()) }
                RecordingService.stop(context)
            },
            onPauseResume = {
                if (recording?.paused == true) RecordingService.resume(context) else RecordingService.pause(context)
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(bottom = if (recording != null) 8.dp else 16.dp)
                .onSizeChanged { controlsHeight = it.height },
        )

        LocationButton(
            following = following,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .safeDrawingPadding()
                .padding(bottom = bottomLift)
                .padding(12.dp),
            onClick = {
                if (!hasLocation) showRationale = true
                else mapRef?.let { followUserLocation(it, orientation, context) }
            },
        )

        val progress = importProgress
        if (progress != null) {
            ImportProgressCard(progress, Modifier.align(Alignment.Center))
        } else if (mapFiles?.basemaps?.isEmpty() == true) {
            Card(modifier = Modifier.align(Alignment.Center).padding(32.dp)) {
                Text(
                    text = stringResource(R.string.map_empty_hint),
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        MapStatusOverlay(
            accuracyM = lastLocation?.takeIf { it.hasAccuracy() }?.accuracy,
            gnss = gnss,
            elevationM = elevation,
            metersPerPixel = metersPerPixel,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .safeDrawingPadding()
                .padding(bottom = bottomLift)
                .padding(6.dp),
        )
    }

    if (showLayers) {
        LayersSheet(
            layers = layers,
            hasRelief = mapFiles?.terrains?.isNotEmpty() == true,
            hasContours = mapFiles?.contours?.isNotEmpty() == true,
            onChange = {
                layers = it
                MapLayersStore.save(context, it)
            },
            onDismiss = { showLayers = false },
        )
    }

    if (batteryWarning && recording != null) {
        BatteryWarningDialog(
            onFix = {
                batteryWarning = false
                onOpenRecordingHelp()
            },
            onDismiss = { batteryWarning = false },
        )
    }

    stopped?.let { hike ->
        StoppedHikeDialog(
            hike = hike,
            onShareGpx = {
                stopped = null
                scope.launch { GpxExport.share(context, hike.hikeId) }
            },
            onDismiss = { stopped = null },
        )
    }

    interrupted?.let { hike ->
        InterruptedHikeDialog(
            hike = hike,
            onContinue = {
                interrupted = null
                if (hasLocation) {
                    RecordingService.continueHike(context, hike.id)
                } else {
                    Toast.makeText(context, R.string.recording_needs_location, Toast.LENGTH_LONG).show()
                    scope.launch { InterruptedHike.finish(context, hike) }
                }
            },
            onSave = {
                interrupted = null
                scope.launch { InterruptedHike.finish(context, hike) }
            },
        )
    }

    if (showRationale && !hasLocation && interrupted == null) {
        LocationRationaleDialog(
            onAllow = {
                showRationale = false
                permissionLauncher.launch(LOCATION_PERMISSIONS)
            },
            onDismiss = { showRationale = false },
        )
    }
}

private val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

private fun hasLocationPermission(context: Context): Boolean =
    LOCATION_PERMISSIONS.any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

private const val ORIENTATION_ANIMATION_MS = 300L

/** Top padding as part of the map height: 0.4 puts my position 20 % below the middle. */
private const val AHEAD_FRACTION = 0.4
