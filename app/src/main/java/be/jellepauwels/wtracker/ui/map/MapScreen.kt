package be.jellepauwels.wtracker.ui.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.content.ContextCompat
import android.os.Build
import be.jellepauwels.wtracker.recording.RecordingService
import be.jellepauwels.wtracker.recording.RecordingState
import be.jellepauwels.wtracker.recording.Heights
import be.jellepauwels.wtracker.recording.HikeRepository
import be.jellepauwels.wtracker.recording.InterruptedHike
import be.jellepauwels.wtracker.recording.BatteryCheck
import be.jellepauwels.wtracker.recording.Recording
import be.jellepauwels.wtracker.export.GpxExport
import be.jellepauwels.wtracker.ui.formatDistance
import be.jellepauwels.wtracker.ui.formatDuration
import be.jellepauwels.wtracker.data.Hike
import android.text.format.DateUtils
import be.jellepauwels.wtracker.location.CalmLocation
import be.jellepauwels.wtracker.location.LocationTracker
import be.jellepauwels.wtracker.location.GnssInfo
import be.jellepauwels.wtracker.map.HeadingCompassEngine
import be.jellepauwels.wtracker.map.WalkingHeading
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.LocationComponentOptions
import org.maplibre.android.location.OnCameraTrackingChangedListener
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Surface
import be.jellepauwels.wtracker.ui.places.NewPlace
import be.jellepauwels.wtracker.ui.places.PlaceSheet
import be.jellepauwels.wtracker.route.RouteCoverage
import be.jellepauwels.wtracker.ui.places.PlaceDetailsSheet
import be.jellepauwels.wtracker.data.PlaceWithTags
import be.jellepauwels.wtracker.places.PlaceRepository
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.IconButton
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import be.jellepauwels.wtracker.ui.theme.TrackColors
import be.jellepauwels.wtracker.ui.GpsLevel
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.rotate
import kotlin.math.abs
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import be.jellepauwels.wtracker.R
import androidx.compose.ui.platform.LocalView
import be.jellepauwels.wtracker.settings.StartOrientation
import be.jellepauwels.wtracker.settings.AppSettings
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import be.jellepauwels.wtracker.search.LastPosition
import be.jellepauwels.wtracker.search.SearchTarget
import org.maplibre.android.geometry.LatLngBounds
import be.jellepauwels.wtracker.map.MapColors
import be.jellepauwels.wtracker.route.IncomingGpx
import be.jellepauwels.wtracker.route.RoutePoint
import be.jellepauwels.wtracker.route.LoadedRoute
import be.jellepauwels.wtracker.route.RouteMath
import be.jellepauwels.wtracker.route.RouteProgress
import be.jellepauwels.wtracker.route.RouteRepository
import be.jellepauwels.wtracker.route.ShownRoute
import android.graphics.RectF
import be.jellepauwels.wtracker.map.CompassHeading
import be.jellepauwels.wtracker.map.MapFiles
import be.jellepauwels.wtracker.map.MapOrientation
import be.jellepauwels.wtracker.map.MapOrientationStore
import be.jellepauwels.wtracker.map.MapStyle
import be.jellepauwels.wtracker.map.MapLayersStore
import kotlinx.coroutines.launch
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import be.jellepauwels.wtracker.terrain.TerrainElevation
import android.location.Location
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.gestures.RotateGestureDetector
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.maps.MapLibreMapOptions
import be.jellepauwels.wtracker.recording.LatLon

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
fun MapScreen(
    onOpenSettings: () -> Unit,
    onOpenRecordingHelp: () -> Unit,
    onOpenHikes: () -> Unit,
    onOpenHike: (Long) -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mapView = rememberMapViewWithLifecycle(context)

    var mapFiles by remember { mutableStateOf(MapFiles.imported(context)) }
    var layers by remember { mutableStateOf(MapLayersStore.load(context)) }
    var showLayers by remember { mutableStateOf(false) }
    // "Save this place" after a long press on the location button (v2).
    var newPlace by remember { mutableStateOf<NewPlace?>(null) }
    // After a GPX import: the regions on the route without map (null = nothing to say).
    var coverageWarning by remember { mutableStateOf<String?>(null) }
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
    val terrain = remember(mapFiles) { TerrainElevation(mapFiles.terrains) }
    DisposableEffect(terrain) { onDispose { terrain.close() } }
    LaunchedEffect(lastLocation, terrain) {
        val location = lastLocation
        elevation = if (location == null || !terrain.available) null
        else withContext(Dispatchers.Default) { terrain.elevationAt(location.latitude, location.longitude) }
    }

    // GPS positions go to the location dot and to the walking direction.
    val tracker = remember {
        val calm = CalmLocation()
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
        onDispose { compass.stop() }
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
        }
    }

    // (Re)load the style whenever the list of map files changes.
    // The location dot is set up once, on the first style; MapLibre keeps it on later styles.
    // Points recorded before phase 7 (or before the elevation data) get their height.
    LaunchedEffect(mapFiles) {
        withContext(Dispatchers.IO) { runCatching { Heights.backfill(context) } }
        // New map files: the map check of the routes has to be redone.
        be.jellepauwels.wtracker.route.RouteFactsRepository.forget()
        runCatching { HikeRepository.backfillSummaries(context) }
    }
    LaunchedEffect(mapFiles) {
        val json = MapStyle.build(context, mapFiles)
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
    // Where I am on the shown route: a point on the route, and a dashed line to it when I am beside it.
    val routeProgress = remember(shownRoute, lastLocation) {
        val route = shownRoute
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
    LaunchedEffect(shownRoute, styleVersion) {
        val style = mapRef?.style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        style.getSourceAs<GeoJsonSource>(MapStyle.IMPORTED_ROUTE_SOURCE)?.setGeoJson(routeGeoJson(shownRoute))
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
        style.getSourceAs<GeoJsonSource>(MapStyle.RECORDED_TRACK_SOURCE)?.setGeoJson(trackGeoJson(track))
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
                    mapFiles = MapFiles.imported(context)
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


        shownRoute?.let { route ->
            RouteBar(
                route = route,
                progress = routeProgress,
                onHide = { ShownRoute.hide(context) },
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
                val component = mapRef?.locationComponent
                when {
                    !hasLocation -> showRationale = true
                    component == null || !component.isLocationComponentActivated -> Unit
                    else -> {
                        val map = mapRef ?: return@LocationButton
                        val location = component.lastKnownLocation
                        if (location == null) {
                            Toast.makeText(context, R.string.location_waiting, Toast.LENGTH_SHORT).show()
                        }
                        val mode = if (orientation == MapOrientation.HeadingUp) CameraMode.TRACKING_COMPASS
                        else CameraMode.TRACKING
                        val camera = map.cameraPosition
                        val zoom = camera.zoom
                        val target = location?.let { LatLng(it.latitude, it.longitude) }
                        val distance = target?.let { camera.target?.distanceTo(it) } ?: 0.0
                        if (target != null && distance > FLY_MIN_DISTANCE_M) {
                            // Far away: fly there (zoom out, move, zoom in), then start following.
                            val duration = (FLY_MIN_MS + distance / 1000 * FLY_MS_PER_KM)
                                .toLong().coerceAtMost(FLY_MAX_MS)
                            map.animateCamera(
                                CameraUpdateFactory.newCameraPosition(
                                    CameraPosition.Builder()
                                        .target(target)
                                        .zoom(maxOf(zoom, FOLLOW_ZOOM))
                                        .bearing(if (mode == CameraMode.TRACKING) 0.0 else camera.bearing)
                                        .build(),
                                ),
                                duration.toInt(),
                                object : MapLibreMap.CancelableCallback {
                                    override fun onFinish() = component.setCameraMode(mode)
                                    override fun onCancel() = Unit
                                },
                            )
                        } else {
                            component.setCameraMode(
                                mode,
                                CENTER_ANIMATION_MS,
                                if (zoom < MIN_FOLLOW_ZOOM) FOLLOW_ZOOM else null,
                                null,
                                null,
                                null,
                            )
                        }
                    }
                }
            },
        )
        }
        }

        val progress = importProgress
        if (progress != null) {
            ImportProgressCard(progress, Modifier.align(Alignment.Center))
        } else if (mapFiles.basemaps.isEmpty()) {
            Card(modifier = Modifier.align(Alignment.Center).padding(32.dp)) {
                Text(
                    text = stringResource(R.string.map_empty_hint),
                    modifier = Modifier.padding(16.dp),
                )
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

    coverageWarning?.let { text ->
        AlertDialog(
            onDismissRequest = { coverageWarning = null },
            title = { Text(stringResource(R.string.coverage_title)) },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { coverageWarning = null }) { Text(stringResource(R.string.action_ok)) } },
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
            hasRelief = mapFiles.terrains.isNotEmpty(),
            hasContours = mapFiles.contours.isNotEmpty(),
            hasRoutes = mapFiles.routes.isNotEmpty(),
            placeTags = be.jellepauwels.wtracker.places.PlaceFilter.tagsOf(places),
            onChange = {
                layers = it
                MapLayersStore.save(context, it)
            },
            onDismiss = { showLayers = false },
        )
    }

    if (batteryWarning && recording != null) {
        AlertDialog(
            onDismissRequest = { batteryWarning = false },
            title = { Text(stringResource(R.string.battery_warning_title)) },
            text = { Text(stringResource(R.string.battery_warning_text)) },
            confirmButton = {
                TextButton(onClick = {
                    batteryWarning = false
                    onOpenRecordingHelp()
                }) { Text(stringResource(R.string.battery_warning_fix)) }
            },
            dismissButton = {
                TextButton(onClick = { batteryWarning = false }) { Text(stringResource(R.string.action_later)) }
            },
        )
    }

    interrupted?.let { hike ->
        val started = DateUtils.formatDateTime(
            context, hike.startTime,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY,
        )
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.interrupted_title)) },
            text = { Text(stringResource(R.string.interrupted_text, started)) },
            confirmButton = {
                TextButton(onClick = {
                    interrupted = null
                    if (hasLocation) {
                        RecordingService.continueHike(context, hike.id)
                    } else {
                        Toast.makeText(context, R.string.recording_needs_location, Toast.LENGTH_LONG).show()
                        scope.launch { InterruptedHike.finish(context, hike) }
                    }
                }) { Text(stringResource(R.string.recording_continue)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    interrupted = null
                    scope.launch { InterruptedHike.finish(context, hike) }
                }) { Text(stringResource(R.string.interrupted_save)) }
            },
        )
    }

    if (showRationale && !hasLocation && interrupted == null) {
        AlertDialog(
            onDismissRequest = { showRationale = false },
            title = { Text(stringResource(R.string.location_rationale_title)) },
            text = { Text(stringResource(R.string.location_rationale_text)) },
            confirmButton = {
                TextButton(onClick = {
                    showRationale = false
                    permissionLauncher.launch(LOCATION_PERMISSIONS)
                }) { Text(stringResource(R.string.location_allow)) }
            },
            dismissButton = {
                TextButton(onClick = { showRationale = false }) {
                    Text(stringResource(R.string.location_not_now))
                }
            },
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

/** Shows or hides the location dot (blue dot, accuracy circle and heading arrow). */
@SuppressLint("MissingPermission")
private fun updateLocationDot(map: MapLibreMap, visible: Boolean) {
    val component = map.locationComponent
    if (!component.isLocationComponentActivated) return
    component.isLocationComponentEnabled = visible
    if (visible) component.renderMode = RenderMode.COMPASS
}

/**
 * Shows the map orientation. The needle always points to north on the map.
 * Filled (primary colour) while the map turns with the walking direction.
 */
@Composable
private fun OrientationButton(orientation: MapOrientation, bearing: Float, onClick: () -> Unit) {
    val following = orientation == MapOrientation.HeadingUp
    SmallFloatingActionButton(
        onClick = onClick,
        containerColor = if (following) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.primaryContainer,
    ) {
        // Needle (and the "N" in north-up mode) turn together, so they keep pointing north.
        Box(modifier = Modifier.size(32.dp).rotate(-bearing)) {
            if (!following) {
                Text(
                    text = stringResource(R.string.compass_north),
                    fontSize = 9.sp,
                    lineHeight = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_compass_needle),
                contentDescription = stringResource(
                    if (following) R.string.orientation_heading_up else R.string.orientation_north_up,
                ),
                tint = Color.Unspecified,
                modifier = Modifier
                    .align(if (following) Alignment.Center else Alignment.BottomCenter)
                    .size(if (following) 24.dp else 20.dp),
            )
        }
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
internal fun rememberMapViewWithLifecycle(context: Context, textureMode: Boolean = false): MapView {
    val mapView = remember {
        val options = MapLibreMapOptions.createFromAttributes(context).textureMode(textureMode)
        MapView(context, options).apply {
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
    val tickContext = androidx.compose.ui.platform.LocalContext.current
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
        Box(contentAlignment = Alignment.Center) { Icon(
            painter = painterResource(R.drawable.ic_my_location),
            contentDescription = stringResource(
                if (following) R.string.location_following else R.string.location_center,
            ),
        ) }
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

private const val CENTER_ANIMATION_MS = 750L
private const val MIN_FOLLOW_ZOOM = 14.0
private const val FOLLOW_ZOOM = 16.0

/** Further than this, the button flies to my position instead of sliding. */
private const val FLY_MIN_DISTANCE_M = 1000.0
private const val FLY_MIN_MS = 1500.0
private const val FLY_MS_PER_KM = 15.0
private const val FLY_MAX_MS = 3500L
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
private suspend fun importGpx(context: Context, uri: Uri, onMissingMap: (String) -> Unit) {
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
    if (!coverage.complete) onMissingMap(context.getString(R.string.coverage_text, RouteCoverage.describe(context, coverage)))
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

/** The recorded track as GeoJSON: one MultiLineString, one line per segment. */
internal fun trackGeoJson(segments: List<List<LatLon>>): String {
    val lines = segments.filter { it.size >= 2 }.joinToString(",") { segment ->
        segment.joinToString(",", "[", "]") { "[${it.lon},${it.lat}]" }
    }
    return """{"type":"Feature","properties":{},"geometry":{"type":"MultiLineString","coordinates":[$lines]}}"""
}
