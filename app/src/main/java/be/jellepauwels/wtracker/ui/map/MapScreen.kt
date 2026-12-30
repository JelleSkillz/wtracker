package be.jellepauwels.wtracker.ui.map

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.net.Uri
import android.os.Build
import android.graphics.RectF
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.app.Activity
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.data.Hike
import be.jellepauwels.wtracker.data.PlaceWithTags
import be.jellepauwels.wtracker.location.CalmLocation
import be.jellepauwels.wtracker.location.GnssInfo
import be.jellepauwels.wtracker.location.LocationTracker
import be.jellepauwels.wtracker.map.CompassHeading
import be.jellepauwels.wtracker.map.HeadingCompassEngine
import be.jellepauwels.wtracker.map.MapColors
import be.jellepauwels.wtracker.map.MapFiles
import be.jellepauwels.wtracker.map.MapLayersStore
import be.jellepauwels.wtracker.map.MapOrientation
import be.jellepauwels.wtracker.map.MapOrientationStore
import be.jellepauwels.wtracker.map.MapStyle
import be.jellepauwels.wtracker.map.WalkingHeading
import be.jellepauwels.wtracker.places.PlaceRepository
import be.jellepauwels.wtracker.recording.BatteryCheck
import be.jellepauwels.wtracker.recording.Heights
import be.jellepauwels.wtracker.recording.HikeRepository
import be.jellepauwels.wtracker.recording.InterruptedHike
import be.jellepauwels.wtracker.recording.Recording
import be.jellepauwels.wtracker.recording.RecordingService
import be.jellepauwels.wtracker.recording.RecordingState
import be.jellepauwels.wtracker.route.IncomingGpx
import be.jellepauwels.wtracker.route.LoadedRoute
import be.jellepauwels.wtracker.route.RouteCoverage
import be.jellepauwels.wtracker.route.RouteMath
import be.jellepauwels.wtracker.route.RoutePoint
import be.jellepauwels.wtracker.route.RouteProgress
import be.jellepauwels.wtracker.route.RouteRepository
import be.jellepauwels.wtracker.route.ShownRoute
import be.jellepauwels.wtracker.search.LastPosition
import be.jellepauwels.wtracker.search.SearchTarget
import be.jellepauwels.wtracker.settings.AppSettings
import be.jellepauwels.wtracker.settings.StartOrientation
import be.jellepauwels.wtracker.terrain.TerrainElevation
import be.jellepauwels.wtracker.ui.GpsLevel
import be.jellepauwels.wtracker.ui.places.NewPlace
import be.jellepauwels.wtracker.ui.places.PlaceDetailsSheet
import be.jellepauwels.wtracker.ui.places.PlaceSheet
import be.jellepauwels.wtracker.ui.theme.TrackColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.gestures.RotateGestureDetector
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.LocationComponentOptions
import org.maplibre.android.location.OnCameraTrackingChangedListener
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.sources.GeoJsonSource
import kotlin.math.abs
import kotlin.math.roundToInt

private const val MIN_DOWNLOAD_PROMPT_ZOOM = 9.0

/**
 * Full-screen offline map with temporary buttons (import map files, settings).
 * The final controls and layout are still to be decided (README "Open punten").
 */
@Composable
fun MapScreen(
    onOpenMaps: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRecordingHelp: () -> Unit,
    onOpenHikes: () -> Unit,
    onOpenHike: (Long) -> Unit,
    onOpenSearch: () -> Unit,
    importFileTrigger: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mapView = rememberMapViewWithLifecycle(context)

    val mapFileChanges by MapFiles.changes.collectAsState()
    var mapFiles by remember { mutableStateOf<MapFiles.Imported?>(null) }
    LaunchedEffect(mapFileChanges) {
        mapFiles = withContext(Dispatchers.IO) { MapFiles.imported(context) }
    }
    var layers by remember { mutableStateOf(MapLayersStore.load(context)) }
    var showLayers by remember { mutableStateOf(false) }
    // "Save this place" after a long press on the location button (v2).
    var newPlace by remember { mutableStateOf<NewPlace?>(null) }
    // After a GPX import: the regions on the route without map (null = nothing to say).
    var coverageWarning by remember { mutableStateOf<CoverageWarning?>(null) }
    // When zoomed in on an area without base map: offer to download that region.
    var cameraIdleTarget by remember { mutableStateOf<Triple<Double, Double, Double>?>(null) }
    var locationMissingRegion by remember { mutableStateOf<be.jellepauwels.wtracker.route.Region?>(null) }
    var missingRegionPrompt by remember { mutableStateOf<be.jellepauwels.wtracker.route.Region?>(null) }
    var dismissedRegionIds by remember { mutableStateOf(emptySet<String>()) }
    val downloadStates by be.jellepauwels.wtracker.map.RegionDownloader.states.collectAsState()
    // Saved places on the map; the tapped one (details) and the one being edited.
    val places by remember { PlaceRepository.all(context) }.collectAsState(initial = emptyList())
    var tappedPlaceId by remember { mutableStateOf<Long?>(null) }
    var editedPlace by remember { mutableStateOf<PlaceWithTags?>(null) }
    val placeFilter by be.jellepauwels.wtracker.places.PlaceFilter.tag.collectAsState()
    val placeFocus by be.jellepauwels.wtracker.places.PlaceFocus.request.collectAsState()
    // The imported route on the map (phase 10) and where I am on it.
    val shownRoute by ShownRoute.route.collectAsState()
    val routeFitRequests by ShownRoute.fitRequests.collectAsState()
    val incomingGpx by IncomingGpx.uri.collectAsState()
    val searchTarget by SearchTarget.target.collectAsState()
    val searchChoices by SearchTarget.choices.collectAsState()
    // Hiking routes under the finger after a tap on the map (null = nothing shown).
    var tappedRoutes by remember { mutableStateOf<List<RouteInfo>?>(null) }
    // null = no import running; -1 = running, size unknown; 0..1 = progress
    var importProgress by remember { mutableStateOf<Float?>(null) }

    var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var bearing by remember { mutableFloatStateOf(0f) }
    var metersPerPixel by remember { mutableDoubleStateOf(0.0) }
    var orientation by remember {
        mutableStateOf(
            when (AppSettings.get(context).startOrientation) {
                StartOrientation.Last -> MapOrientationStore.load(context)
                StartOrientation.NorthUp -> MapOrientation.NorthUp
                StartOrientation.HeadingUp -> MapOrientation.HeadingUp
            },
        )
    }
    val settings by AppSettings.flow(context).collectAsState()
    // True while the camera follows my position ("Volg mij").
    var following by remember { mutableStateOf(false) }
    var lastOrientationTap by remember { mutableLongStateOf(0L) }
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
    var fullscreen by rememberSaveable { mutableStateOf(false) }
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
            LastPosition.value = location.latitude to location.longitude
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
            map.addOnCameraIdleListener {
                onCamera()
                val cam = map.cameraPosition
                val t = cam.target
                if (t != null) cameraIdleTarget = Triple(t.latitude, t.longitude, cam.zoom)
            }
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

    LaunchedEffect(lastLocation, mapFiles, downloadStates) {
        val loc = lastLocation
        if (loc == null) {
            locationMissingRegion = null
            return@LaunchedEffect
        }
        val missing = runCatching { RouteCoverage.missingRegionAt(context, loc.latitude, loc.longitude) }.getOrNull()
        locationMissingRegion = missing?.takeIf { !downloadStates.containsKey(it.id) }
    }

    LaunchedEffect(cameraIdleTarget, locationMissingRegion, mapFiles, downloadStates, dismissedRegionIds) {
        // When no maps are installed at all, the center card already offers the current location's map.
        val hasBasemaps = mapFiles?.basemaps?.isNotEmpty() == true
        val fromLocation = locationMissingRegion?.takeIf { hasBasemaps && it.id !in dismissedRegionIds }
        if (fromLocation != null) {
            missingRegionPrompt = fromLocation
            return@LaunchedEffect
        }
        val target = cameraIdleTarget
        if (target == null || target.third < MIN_DOWNLOAD_PROMPT_ZOOM) {
            missingRegionPrompt = null
            return@LaunchedEffect
        }
        val missing = runCatching { RouteCoverage.missingRegionAt(context, target.first, target.second) }.getOrNull()
        missingRegionPrompt = missing?.takeIf { it.id !in dismissedRegionIds && !downloadStates.containsKey(it.id) }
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
    // Points recorded before phase 7 (or before the elevation data) get their height.
    LaunchedEffect(mapFiles) {
        withContext(Dispatchers.IO) { runCatching { Heights.backfill(context) } }
        // New map files: the map check of the routes and municipality labels have to be redone.
        be.jellepauwels.wtracker.route.RouteFactsRepository.forget()
        be.jellepauwels.wtracker.ui.hikes.HikePlaceRepository.forget()
        runCatching { HikeRepository.backfillSummaries(context) }
    }
    LaunchedEffect(mapFiles) {
        val files = mapFiles ?: return@LaunchedEffect
        val json = withContext(Dispatchers.IO) { MapStyle.build(context, files) }
        mapView.getMapAsync { map ->
            val heritageIcon = ContextCompat.getDrawable(context, R.drawable.ic_heritage)!!.toBitmap()
            val arrowIcon = ContextCompat.getDrawable(context, R.drawable.ic_route_arrow)!!.toBitmap()
            val placeIcon = ContextCompat.getDrawable(context, R.drawable.ic_place_pin)!!.toBitmap()
            val placePhotoIcon = ContextCompat.getDrawable(context, R.drawable.ic_place_photo_pin)!!.toBitmap()
            map.setStyle(
                Style.Builder().fromJson(json)
                    .withImage(MapStyle.HERITAGE_ICON, heritageIcon)
                    .withImage(MapStyle.ROUTE_ARROW_ICON, arrowIcon)
                    .withImage(MapStyle.PLACE_ICON, placeIcon)
                    .withImage(MapStyle.PLACE_PHOTO_ICON, placePhotoIcon),
            ) { style ->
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
    // Tap on a GR path: show its number and name.
    DisposableEffect(mapRef) {
        val map = mapRef ?: return@DisposableEffect onDispose {}
        val radius = 16 * context.resources.displayMetrics.density
        val listener = MapLibreMap.OnMapClickListener { latLng ->
            val p = map.projection.toScreenLocation(latLng)
            // A saved place under the finger: show its details.
            val placeHit = map.queryRenderedFeatures(
                RectF(p.x - radius, p.y - radius * 2, p.x + radius, p.y + radius / 2), MapStyle.PLACES_LAYER,
            ).firstOrNull()?.getNumberProperty("id")?.toLong()
            if (placeHit != null) {
                tappedPlaceId = placeHit
                return@OnMapClickListener true
            }
            val ids = map.style?.layers.orEmpty().map { it.id }.filter { it.startsWith(MapStyle.GR_LAYER) }
            SearchTarget.clear()
            tappedRoutes = if (ids.isEmpty()) null else map
                .queryRenderedFeatures(RectF(p.x - radius, p.y - radius, p.x + radius, p.y + radius), *ids.toTypedArray())
                .map {
                        fun text(key: String) = it.getProperty(key)?.takeIf { p -> !p.isJsonNull }?.asString
                        RouteInfo(text("ref"), text("name"), text("network"), text("osm_id"), text("website"), text("wikipedia"))
                    }
                .distinct()
                .take(4)
                .ifEmpty { null }
            tappedRoutes != null
        }
        map.addOnMapClickListener(listener)
        // Long press on the map: full screen (only the map).
        val longClick = MapLibreMap.OnMapLongClickListener {
            fullscreen = true
            true
        }
        map.addOnMapLongClickListener(longClick)
        onDispose {
            map.removeOnMapClickListener(listener)
            map.removeOnMapLongClickListener(longClick)
        }
    }
    // Relief and contour lines on or off (layers menu).
    LaunchedEffect(layers, styleVersion) {
        val style = mapRef?.style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        layers.applyTo(style)
    }
    // Screen stays on during a recording, if chosen in the settings.
    val view = LocalView.current
    // Full screen: also hide the status bar and the navigation bar (a swipe from the edge shows them briefly).
    DisposableEffect(fullscreen) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (fullscreen) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    BackHandler(enabled = fullscreen) { fullscreen = false }
    val keepOn = recording != null && settings?.keepScreenOn == true
    DisposableEffect(keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }
    // Imported route in dark blue, with start and end points.
    LaunchedEffect(Unit) { ShownRoute.restore(context) }
    // Direction of the shown route: automatically flipped when walking it in reverse,
    // with an optional manual override from the route bar.
    val shownRouteId = shownRoute?.route?.id
    var manualReversed by remember(shownRouteId) { mutableStateOf<Boolean?>(null) }
    var autoReversed by remember(shownRouteId) { mutableStateOf(false) }
    var liveTrail by remember(shownRouteId) { mutableStateOf<List<Pair<Double, Double>>>(emptyList()) }
    LaunchedEffect(shownRouteId, lastLocation) {
        val loc = lastLocation ?: return@LaunchedEffect
        if (shownRouteId == null) return@LaunchedEffect
        val prev = liveTrail.lastOrNull()
        if (prev == null || RouteMath.distance(prev.first, prev.second, loc.latitude, loc.longitude) >= 15.0) {
            liveTrail = (liveTrail + (loc.latitude to loc.longitude)).takeLast(200)
        }
    }
    LaunchedEffect(shownRoute, track, liveTrail) {
        val route = shownRoute ?: return@LaunchedEffect
        val recorded = track.flatten().map { it.lat to it.lon }
        val walked = if (recorded.size >= 2) recorded else liveTrail
        if (walked.size < 2) return@LaunchedEffect
        autoReversed = withContext(Dispatchers.Default) {
            RouteMath.isReversed(route.points, walked, autoReversed)
        }
    }
    val routeReversed = manualReversed ?: autoReversed
    val displayRoute = remember(shownRoute, routeReversed) {
        shownRoute?.let { if (routeReversed) it.reversed() else it }
    }
    // Where I am on the shown route: a point on the route, and a dashed line to it when I am beside it.
    val routeProgress = remember(displayRoute, lastLocation) {
        val route = displayRoute
        val location = lastLocation
        if (route == null || location == null) null
        else RouteMath.progress(route.points, location.latitude, location.longitude)
    }
    LaunchedEffect(routeProgress, styleVersion) {
        val style = mapRef?.style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        val location = lastLocation
        style.getSourceAs<GeoJsonSource>(MapStyle.ROUTE_POSITION_SOURCE)
            ?.setGeoJson(routePositionGeoJson(routeProgress, location))
    }
    LaunchedEffect(displayRoute, styleVersion) {
        val style = mapRef?.style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        style.getSourceAs<GeoJsonSource>(MapStyle.IMPORTED_ROUTE_SOURCE)?.setGeoJson(routeGeoJson(displayRoute))
    }
    // After choosing a route: show all of it.
    LaunchedEffect(routeFitRequests, mapRef) {
        val map = mapRef ?: return@LaunchedEffect
        val points = shownRoute?.points ?: return@LaunchedEffect
        if (routeFitRequests == 0 || points.size < 2) return@LaunchedEffect
        following = false
        if (map.locationComponent.isLocationComponentActivated) map.locationComponent.cameraMode = CameraMode.NONE
        val bounds = LatLngBounds.Builder().includes(points.map { LatLng(it.lat, it.lon) }).build()
        val pad = (64 * context.resources.displayMetrics.density).toInt()
        map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, pad, pad * 3, pad, pad * 3), 800)
    }
    // A GPX file opened from another app ("Openen met" / share).
    LaunchedEffect(incomingGpx) {
        val uri = incomingGpx ?: return@LaunchedEffect
        // Import outside this effect: consume() changes its key, which would cancel the import.
        scope.launch { importGpx(context, uri) { coverageWarning = it } }
        IncomingGpx.consume()
    }
    // Search result: pin (places) or glow (routes), and move the map there.
    LaunchedEffect(searchTarget, styleVersion) {
        val style = mapRef?.style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        val t = searchTarget
        val pin = if (t == null || t.kind == "route") """{"type":"FeatureCollection","features":[]}"""
        else """{"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":[${t.lon},${t.lat}]}}"""
        style.getSourceAs<GeoJsonSource>(MapStyle.SEARCH_PIN_SOURCE)?.setGeoJson(pin)
        val ref = t?.takeIf { it.kind == "route" }?.let { it.ref ?: it.name } ?: ""
        for (layer in style.layers) {
            if (layer.id.startsWith(MapStyle.SEARCH_HIGHLIGHT_LAYER) && layer is LineLayer) {
                layer.setFilter(Expression.eq(Expression.get("ref"), Expression.literal(ref)))
            }
        }
    }
    LaunchedEffect(searchChoices, mapRef) {
        val map = mapRef ?: return@LaunchedEffect
        val t = searchTarget ?: return@LaunchedEffect
        following = false
        if (map.locationComponent.isLocationComponentActivated) map.locationComponent.cameraMode = CameraMode.NONE
        val b = t.bbox
        val pad = (48 * context.resources.displayMetrics.density).toInt()
        val update = if (b != null && (b[2] - b[0] > 0.002 || b[3] - b[1] > 0.002)) {
            CameraUpdateFactory.newLatLngBounds(LatLngBounds.from(b[2], b[3], b[0], b[1]), pad, pad * 3, pad, pad * 3)
        } else {
            CameraUpdateFactory.newLatLngZoom(LatLng(t.lat, t.lon), zoomFor(t.kind))
        }
        map.animateCamera(update, 1200)
    }
    // Saved places (v2).
    LaunchedEffect(places, placeFilter, styleVersion) {
        val style = mapRef?.style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        style.getSourceAs<GeoJsonSource>(MapStyle.PLACES_SOURCE)?.setGeoJson(placesGeoJson(be.jellepauwels.wtracker.places.PlaceFilter.apply(places, placeFilter?.takeIf { f -> places.any { f in it.tags } })))
    }
    // A place picked in the list: move there, make sure it is visible, and show its details.
    LaunchedEffect(placeFocus, mapRef, places) {
        val map = mapRef ?: return@LaunchedEffect
        val id = placeFocus ?: return@LaunchedEffect
        val place = places.firstOrNull { it.place.id == id } ?: return@LaunchedEffect
        be.jellepauwels.wtracker.places.PlaceFocus.consume()
        if (!layers.places) {
            layers = layers.copy(places = true)
            MapLayersStore.save(context, layers)
        }
        following = false
        if (map.locationComponent.isLocationComponentActivated) map.locationComponent.cameraMode = CameraMode.NONE
        val zoom = maxOf(map.cameraPosition.zoom, 16.0)
        map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(place.place.lat, place.place.lon), zoom), 1000)
        tappedPlaceId = id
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
        if (RouteRepository.isGpxName(RouteRepository.displayName(context, uri))) {
            scope.launch { importGpx(context, uri) { coverageWarning = it } }
            return@rememberLauncherForActivityResult
        }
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

        if (fullscreen) {
            FullscreenOverlay(
                recording = recording,
                onClose = { fullscreen = false },
            )
            tappedRoutes?.let { routes ->
                RouteCard(
                    routes = routes,
                    onClose = { tappedRoutes = null },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .safeDrawingPadding()
                        .padding(start = 56.dp, end = 56.dp, top = 12.dp),
                )
            }
        } else {

        LaunchedEffect(importFileTrigger) {
            if (importFileTrigger > 0 && importProgress == null) picker.launch(arrayOf("*/*"))
        }

        missingRegionPrompt?.let { region ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                shadowElevation = 4.dp,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(top = 12.dp, start = 64.dp, end = 64.dp),
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.map_missing_region, RouteCoverage.regionDisplayName(context, region)),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    TextButton(
                        onClick = {
                            missingRegionPrompt = null
                            scope.launch {
                                val catalog = be.jellepauwels.wtracker.map.RegionCatalog.loadCached(context)
                                    ?: be.jellepauwels.wtracker.map.RegionCatalog.fetch(context).getOrNull()
                                if (catalog != null) {
                                    val match = RouteCoverage.matchCatalogRegions(listOf(region.id), catalog).firstOrNull()
                                    if (match != null) {
                                        be.jellepauwels.wtracker.map.RegionDownloader.start(context, match, catalog.version)
                                    }
                                }
                            }
                            onOpenMaps()
                        },
                    ) {
                        Text(stringResource(R.string.maps_download))
                    }
                    IconButton(
                        onClick = {
                            dismissedRegionIds = dismissedRegionIds + region.id
                            missingRegionPrompt = null
                        },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.action_cancel),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        SmallFloatingActionButton(
            onClick = onOpenMaps,
            modifier = Modifier
                .align(Alignment.TopStart)
                .safeDrawingPadding()
                .padding(12.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_map_import),
                contentDescription = stringResource(R.string.maps_title),
            )
        }

        SmallFloatingActionButton(
            onClick = onOpenSearch,
            modifier = Modifier
                .align(Alignment.TopStart)
                .safeDrawingPadding()
                .padding(start = 12.dp, top = 116.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = stringResource(R.string.action_search),
            )
        }

        SmallFloatingActionButton(
            onClick = onOpenHikes,
            modifier = Modifier
                .align(Alignment.TopStart)
                .safeDrawingPadding()
                .padding(start = 12.dp, top = 64.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_list),
                contentDescription = stringResource(R.string.hikes_title),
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
                onClick = click@{
                    // Ignore taps while the map is still turning from the previous tap:
                    // quick taps used to leave the button and the map out of step.
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastOrientationTap < ORIENTATION_TAP_GAP_MS) return@click
                    lastOrientationTap = now
                    val next = when {
                        orientation == MapOrientation.HeadingUp -> MapOrientation.NorthUp
                        abs(bearing) > 0.5f && abs(bearing - 360f) > 0.5f -> MapOrientation.NorthUp
                        else -> MapOrientation.HeadingUp
                    }
                    if (next == MapOrientation.HeadingUp && !compass.isAvailable) {
                        Toast.makeText(context, R.string.orientation_no_compass, Toast.LENGTH_SHORT).show()
                        return@click
                    }
                    setOrientation(next)
                    if (next == MapOrientation.NorthUp) {
                        // Always turn the map back to north, also when the orientation was
                        // already "north up" (then the camera-mode effect does not run again).
                        val map = mapRef ?: return@click
                        val component = map.locationComponent
                        if (following && component.isLocationComponentActivated) {
                            component.setCameraMode(CameraMode.TRACKING, ORIENTATION_ANIMATION_MS, null, 0.0, null, null)
                        } else {
                            map.animateCamera(CameraUpdateFactory.bearingTo(0.0), ORIENTATION_ANIMATION_MS.toInt())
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

        displayRoute?.let { route ->
            RouteBar(
                route = route,
                progress = routeProgress,
                onHide = { ShownRoute.hide(context) },
                onReverse = { manualReversed = !routeReversed },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(start = 68.dp, end = 68.dp, top = 12.dp),
            )
        }

        tappedRoutes?.let { routes ->
            RouteCard(
                routes = routes,
                onClose = { tappedRoutes = null },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(start = 68.dp, end = 68.dp, top = 12.dp),
            )
        }

        val remainingEstimateMs = remember(displayRoute, routeProgress, recording) {
            val route = displayRoute
            val progress = routeProgress
            val rec = recording
            if (route == null || progress == null || rec == null || progress.offRouteM > RouteMath.SHOW_POSITION_M) null
            else RouteMath.remainingEstimateMs(
                totalDistanceM = route.stats.distanceM,
                doneM = progress.doneM,
                profile = route.stats.profile,
                walkedDistanceM = rec.distanceM,
                walkingAverageKmh = rec.stats.walkingAverageKmh,
            ).takeIf { it > 0L }
        }
        if (recording != null) RecordingControls(
            recording = recording,
            onStart = startRecording,
            onStop = {
                val id = recording?.hikeId
                RecordingService.stop(context)
                if (id != null) onOpenHike(id)
            },
            onPauseResume = {
                if (recording?.paused == true) RecordingService.resume(context) else RecordingService.pause(context)
            },
            remainingEstimateMs = remainingEstimateMs,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(bottom = if (recording != null) 8.dp else 16.dp)
                .onSizeChanged { controlsHeight = it.height },
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .safeDrawingPadding()
                .padding(bottom = bottomLift)
                .padding(12.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
        val accuracy = lastLocation?.takeIf { it.hasAccuracy() }?.accuracy
        if (settings?.showGps != false && hasLocation) GpsIcon(GpsLevel.of(accuracy), onClick = onOpenSettings)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (recording == null) {
            SmallFloatingActionButton(
                onClick = startRecording,
                containerColor = TrackColors.recorded,
                contentColor = Color.White,
            ) {
                Icon(painterResource(R.drawable.ic_record), stringResource(R.string.recording_start))
            }
        }
        LocationButton(
            following = following,
            onLongClick = {
                val location = lastLocation
                when {
                    !hasLocation -> showRationale = true
                    location == null -> Toast.makeText(context, R.string.location_waiting, Toast.LENGTH_SHORT).show()
                    else -> newPlace = NewPlace(location.latitude, location.longitude)
                }
            },
            onClick = {
                if (!hasLocation) showRationale = true
                else mapRef?.let { followUserLocation(it, orientation, context) }
            },
        )
        }
        }

        val progress = importProgress
        if (progress != null) {
            ImportProgressCard(progress, Modifier.align(Alignment.Center))
        } else if (mapFiles?.basemaps?.isEmpty() == true) {
            val hereRegion = locationMissingRegion
            Card(modifier = Modifier.align(Alignment.Center).padding(32.dp)) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (hereRegion != null) {
                        val regionName = RouteCoverage.regionDisplayName(context, hereRegion)
                        Text(text = stringResource(R.string.map_empty_location_hint, regionName))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    scope.launch {
                                        val catalog = be.jellepauwels.wtracker.map.RegionCatalog.loadCached(context)
                                            ?: be.jellepauwels.wtracker.map.RegionCatalog.fetch(context).getOrNull()
                                        if (catalog != null) {
                                            val match = RouteCoverage.matchCatalogRegions(listOf(hereRegion.id), catalog).firstOrNull()
                                            if (match != null) {
                                                be.jellepauwels.wtracker.map.RegionDownloader.start(context, match, catalog.version)
                                            }
                                        }
                                    }
                                    onOpenMaps()
                                },
                            ) {
                                Text(stringResource(R.string.map_empty_download_region, regionName))
                            }
                            TextButton(onClick = onOpenMaps) {
                                Text(stringResource(R.string.map_empty_open_maps))
                            }
                        }
                    } else {
                        Text(text = stringResource(R.string.map_empty_hint))
                        FilledTonalButton(onClick = onOpenMaps) {
                            Text(stringResource(R.string.coverage_download_maps))
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .safeDrawingPadding()
                .padding(bottom = bottomLift)
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            elevation?.takeIf { settings?.showElevation != false }?.let { height ->
                Text(
                    text = stringResource(R.string.current_elevation, height.roundToInt()),
                    fontSize = 13.sp,
                    color = Color(0xFF333333),
                    modifier = Modifier
                        .background(Color(0xB3FFFFFF), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (settings?.showScale != false) ScaleBar(metersPerPixel)
            Text(
                text = stringResource(R.string.map_attribution),
                fontSize = 10.sp,
                color = Color(0xFF444444),
                modifier = Modifier
                    .background(Color(0xB3FFFFFF), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        }
    }

    coverageWarning?.let { warning ->
        AlertDialog(
            onDismissRequest = { coverageWarning = null },
            title = { Text(stringResource(R.string.coverage_title)) },
            text = { Text(warning.text) },
            confirmButton = {
                TextButton(onClick = {
                    coverageWarning = null
                    scope.launch {
                        val catalog = be.jellepauwels.wtracker.map.RegionCatalog.loadCached(context)
                            ?: be.jellepauwels.wtracker.map.RegionCatalog.fetch(context).getOrNull()
                        if (catalog != null) {
                            val toDownload = RouteCoverage.matchCatalogRegions(warning.missingRegionIds, catalog)
                            for (region in toDownload) {
                                be.jellepauwels.wtracker.map.RegionDownloader.start(context, region, catalog.version)
                            }
                        }
                    }
                    onOpenMaps()
                }) {
                    Text(stringResource(R.string.coverage_download_maps))
                }
            },
            dismissButton = {
                TextButton(onClick = { coverageWarning = null }) {
                    Text(stringResource(R.string.action_ok))
                }
            },
        )
    }
    newPlace?.let { place -> PlaceSheet(newPlace = place, existing = null, onDismiss = { newPlace = null }) }
    tappedPlaceId?.let { id -> places.firstOrNull { it.place.id == id } }?.let { place ->
        PlaceDetailsSheet(
            place = place,
            onEdit = {
                tappedPlaceId = null
                editedPlace = place
            },
            onDismiss = { tappedPlaceId = null },
        )
    }
    editedPlace?.let { place -> PlaceSheet(newPlace = null, existing = place, onDismiss = { editedPlace = null }) }
    if (showLayers) {
        LayersSheet(
            layers = layers,
            hasRelief = mapFiles?.terrains?.isNotEmpty() == true,
            hasContours = mapFiles?.contours?.isNotEmpty() == true,
            hasRoutes = mapFiles?.routes?.isNotEmpty() == true,
            placeTags = be.jellepauwels.wtracker.places.PlaceFilter.tagsOf(places),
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

/**
 * Full screen: only the map, a subtle cross at the top right to close it, the map credits,
 * and while recording a narrow bar with time and distance.
 */
@Composable
private fun BoxScope.FullscreenOverlay(recording: Recording?, onClose: () -> Unit) {
    IconButton(
        onClick = onClose,
        modifier = Modifier
            .align(Alignment.TopEnd)
            .safeDrawingPadding()
            .padding(8.dp)
            .size(36.dp)
            .background(Color(0x66FFFFFF), CircleShape),
    ) {
        Icon(
            painterResource(R.drawable.ic_close),
            stringResource(R.string.fullscreen_close),
            tint = Color(0x99333333),
            modifier = Modifier.size(20.dp),
        )
    }
    Column(
        modifier = Modifier.align(Alignment.BottomStart).safeDrawingPadding().padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (recording != null) RecordingStrip(recording)
        Text(
            text = stringResource(R.string.map_attribution),
            fontSize = 10.sp,
            color = Color(0xFF444444),
            modifier = Modifier
                .background(Color(0xB3FFFFFF), RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp),
        )
    }
}

/** GPS quality as one satellite icon that turns from red (weak) to green (good). Tap: full info in Settings. */
@Composable
private fun GpsIcon(level: GpsLevel, onClick: () -> Unit) {
    SmallFloatingActionButton(
        onClick = onClick,
        containerColor = Color.White,
        contentColor = level.color,
    ) {
        Icon(painterResource(R.drawable.ic_satellite), stringResource(level.label))
    }
}

/**
 * Centre on my position and follow me. Filled (primary colour) while the map follows.
 * Long press: save this place (v2). Looks like the other small buttons, but also takes a long press.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocationButton(following: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    val tickContext = LocalContext.current
    val longPressLabel = stringResource(R.string.location_long_press)
    Surface(
        modifier = modifier
            .size(40.dp)
            .clip(FloatingActionButtonDefaults.smallShape)
            .combinedClickable(
                onClick = onClick,
                onLongClickLabel = longPressLabel,
                onLongClick = {
                    be.jellepauwels.wtracker.ui.longPressTick(tickContext)
                    onLongClick()
                },
            ),
        shape = FloatingActionButtonDefaults.smallShape,
        color = if (following) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.primaryContainer,
        contentColor = if (following) MaterialTheme.colorScheme.onPrimary
        else MaterialTheme.colorScheme.onPrimaryContainer,
        shadowElevation = 6.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(R.drawable.ic_my_location),
                contentDescription = stringResource(
                    if (following) R.string.location_following else R.string.location_center,
                ),
            )
        }
    }
}

/** Saved places as GeoJSON points, with the icon (with or without photo) and the name. */
private fun placesGeoJson(places: List<PlaceWithTags>): String {
    val features = JSONArray()
    for (p in places) {
        features.put(
            JSONObject()
                .put("type", "Feature")
                .put("properties", JSONObject()
                    .put("id", p.place.id)
                    .put("name", p.place.name)
                    .put("icon", if (p.place.photo != null) MapStyle.PLACE_PHOTO_ICON else MapStyle.PLACE_ICON))
                .put("geometry", JSONObject()
                    .put("type", "Point")
                    .put("coordinates", JSONArray().put(p.place.lon).put(p.place.lat))),
        )
    }
    return JSONObject().put("type", "FeatureCollection").put("features", features).toString()
}

private const val ORIENTATION_ANIMATION_MS = 300L
private const val ORIENTATION_TAP_GAP_MS = 400L

/** Top padding as part of the map height: 0.4 puts my position 20 % below the middle. */
private const val AHEAD_FRACTION = 0.4

/** Zoom level for a search result without an area. */
private fun zoomFor(kind: String): Double = when (kind) {
    "city" -> 12.0
    "town", "municipality" -> 13.0
    "village", "suburb" -> 14.0
    else -> 15.0
}

/** Imports a GPX file, shows it on the map and says how it went. */
private data class CoverageWarning(
    val text: String,
    val missingRegionIds: List<String>,
)

private suspend fun importGpx(context: Context, uri: Uri, onMissingMap: (CoverageWarning) -> Unit) {
    val result = RouteRepository.import(context, uri)
    val message = when (result) {
        is RouteRepository.ImportResult.Success -> {
            ShownRoute.show(context, result.id)
            context.getString(R.string.route_imported, result.name)
        }
        is RouteRepository.ImportResult.AlreadyThere -> {
            ShownRoute.show(context, result.id)
            context.getString(R.string.route_already_there, result.name)
        }
        RouteRepository.ImportResult.NotGpx -> context.getString(R.string.route_not_gpx)
        is RouteRepository.ImportResult.Failed ->
            context.getString(R.string.import_failed, result.error.localizedMessage ?: "")
    }
    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    // Does the route lie on the maps on this phone? If not, say which regions are missing.
    val routeId = when (result) {
        is RouteRepository.ImportResult.Success -> result.id
        is RouteRepository.ImportResult.AlreadyThere -> result.id
        else -> return
    }
    val coverage = runCatching { RouteCoverage.check(context, routeId) }.getOrNull() ?: return
    if (!coverage.complete) {
        onMissingMap(
            CoverageWarning(
                text = context.getString(R.string.coverage_text, RouteCoverage.describe(context, coverage)),
                missingRegionIds = coverage.regions.mapNotNull { it.first?.id }.distinct(),
            ),
        )
    }
}

/** The shown route as GeoJSON: the line plus a start (green) and end (red) point. */
private fun routeGeoJson(route: LoadedRoute?): String {
    val points = route?.points.orEmpty()
    if (points.size < 2) return """{"type":"FeatureCollection","features":[]}"""
    val lines = RouteMath.parts(points).joinToString(",", "[", "]") { part ->
        part.joinToString(",", "[", "]") { "[${it.lon},${it.lat}]" }
    }
    fun point(p: RoutePoint, color: String, extra: String = "") =
        """{"type":"Feature","properties":{"color":"$color"$extra},"geometry":{"type":"Point","coordinates":[${p.lon},${p.lat}]}}"""
    // The start goes last, so it lies on top of the end point on a loop; it carries the walking direction.
    val bearing = RouteMath.startBearing(points)?.let { ""","start":true,"bearing":$it""" } ?: ""","start":true"""
    return """{"type":"FeatureCollection","features":[""" +
        """{"type":"Feature","properties":{},"geometry":{"type":"MultiLineString","coordinates":$lines}},""" +
        point(points.last(), MapColors.END) + "," + point(points.first(), MapColors.START, bearing) + "]}"
}

/** "You are here" on the route (within [RouteMath.SHOW_POSITION_M]), with a dashed line from me when off the route. */
private fun routePositionGeoJson(progress: RouteProgress?, me: Location?): String {
    if (progress == null || me == null || progress.offRouteM > RouteMath.SHOW_POSITION_M) {
        return """{"type":"FeatureCollection","features":[]}"""
    }
    val point = """{"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":[${progress.lon},${progress.lat}]}}"""
    val line = if (progress.onRoute) "" else
        """,{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[[${me.longitude},${me.latitude}],[${progress.lon},${progress.lat}]]}}"""
    return """{"type":"FeatureCollection","features":[$point$line]}"""
}
