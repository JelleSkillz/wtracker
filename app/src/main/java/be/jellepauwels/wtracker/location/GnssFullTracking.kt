package be.jellepauwels.wtracker.location

import android.annotation.SuppressLint
import android.location.GnssMeasurementRequest
import android.location.GnssMeasurementsEvent
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import android.content.Context

/**
 * Asks the GNSS chip for "full tracking" while a hike is recorded.
 *
 * Normally Android lets the chip rest now and then (duty cycling) to save battery, mostly
 * with the screen off. That makes the track less accurate and less even. Since Android 12
 * an app can switch this off for as long as it listens to the raw GNSS measurements.
 * We don't use the measurements themselves; registering is what keeps the chip fully on.
 * Costs a bit more battery, so only while recording.
 */
class GnssFullTracking(private val context: Context) {

    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val callback = object : GnssMeasurementsEvent.Callback() {}
    private var active = false

    @SuppressLint("MissingPermission")
    fun start() {
        if (active || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        active = runCatching {
            locationManager.registerGnssMeasurementsCallback(
                GnssMeasurementRequest.Builder().setFullTracking(true).build(),
                ContextCompat.getMainExecutor(context),
                callback,
            )
        }.getOrDefault(false)
    }

    fun stop() {
        if (!active) return
        active = false
        locationManager.unregisterGnssMeasurementsCallback(callback)
    }
}
