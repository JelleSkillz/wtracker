package be.jellepauwels.wtracker.ui.map

import android.annotation.SuppressLint
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import be.jellepauwels.wtracker.R
import be.jellepauwels.wtracker.map.MapOrientation
import be.jellepauwels.wtracker.recording.LatLon
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView

/** Initial camera: centre of Belgium. */
private val START_POSITION = CameraPosition.Builder()
    .target(LatLng(50.64, 4.67))
    .zoom(6.5)
    .build()

/** Creates a [MapView] and forwards the Compose lifecycle to it. */
@Composable
internal fun rememberMapViewWithLifecycle(context: Context, textureMode: Boolean = false): MapView {
    val mapView = remember {
        val options = org.maplibre.android.maps.MapLibreMapOptions.createFromAttributes(context)
            .textureMode(textureMode)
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

/** Shows or hides the location dot (blue dot, accuracy circle and heading arrow). */
@SuppressLint("MissingPermission")
internal fun updateLocationDot(map: MapLibreMap, visible: Boolean) {
    val component = map.locationComponent
    if (!component.isLocationComponentActivated) return
    component.isLocationComponentEnabled = visible
    if (visible) component.renderMode = RenderMode.COMPASS
}

/** Flies or slides the camera to the last known position and starts following it. */
@SuppressLint("MissingPermission")
internal fun followUserLocation(map: MapLibreMap, orientation: MapOrientation, context: Context) {
    val component = map.locationComponent
    if (!component.isLocationComponentActivated) return
    val location = component.lastKnownLocation
    if (location == null) {
        Toast.makeText(context, R.string.location_waiting, Toast.LENGTH_SHORT).show()
    }
    val mode = if (orientation == MapOrientation.HeadingUp) CameraMode.TRACKING_COMPASS else CameraMode.TRACKING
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

/** The recorded track as GeoJSON: one MultiLineString, one line per segment. */
internal fun trackGeoJson(segments: List<List<LatLon>>): String {
    var totalPoints = 0
    for (segment in segments) if (segment.size >= 2) totalPoints += segment.size
    return buildString(totalPoints * 24 + 96) {
        append("""{"type":"Feature","properties":{},"geometry":{"type":"MultiLineString","coordinates":[""")
        var firstSegment = true
        for (segment in segments) {
            if (segment.size < 2) continue
            if (!firstSegment) append(',')
            firstSegment = false
            append('[')
            for (i in segment.indices) {
                if (i > 0) append(',')
                val p = segment[i]
                append('[').append(p.lon).append(',').append(p.lat).append(']')
            }
            append(']')
        }
        append("]}}")
    }
}

private const val CENTER_ANIMATION_MS = 750L
private const val MIN_FOLLOW_ZOOM = 14.0
private const val FOLLOW_ZOOM = 16.0

/** Further than this, the button flies to my position instead of sliding. */
private const val FLY_MIN_DISTANCE_M = 1000.0
private const val FLY_MIN_MS = 1500.0
private const val FLY_MS_PER_KM = 15.0
private const val FLY_MAX_MS = 3500L
