package be.jellepauwels.wtracker.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper

/**
 * GPS positions from the Android [LocationManager] (no Google Play Services, works offline).
 * The caller must hold ACCESS_FINE_LOCATION before calling [start].
 */
class LocationTracker(context: Context, private val onLocation: (Location) -> Unit) {

    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val listener = LocationListener { onLocation(it) }
    private var running = false

    @SuppressLint("MissingPermission")
    fun start() {
        if (running) return
        running = true
        // Show the last known position right away, the GPS needs some time for a first fix.
        lastKnown()?.let(onLocation)
        if (locationManager.allProviders.contains(LocationManager.GPS_PROVIDER)) {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER, INTERVAL_MS, 0f, listener, Looper.getMainLooper(),
            )
        }
    }

    fun stop() {
        if (!running) return
        running = false
        locationManager.removeUpdates(listener)
    }

    @SuppressLint("MissingPermission")
    private fun lastKnown(): Location? =
        locationManager.allProviders
            .mapNotNull { runCatching { locationManager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }

    private companion object {
        const val INTERVAL_MS = 1000L
    }
}
