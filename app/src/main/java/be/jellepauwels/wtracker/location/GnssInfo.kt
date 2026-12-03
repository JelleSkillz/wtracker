package be.jellepauwels.wtracker.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.GnssStatus
import android.location.LocationManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/** How good the GPS reception is right now: satellites used and whether the L5 band helps. */
data class GnssQuality(val used: Int, val visible: Int, val dualFrequency: Boolean)

/** Listens to the satellite status while the map is open. */
class GnssInfo(private val context: Context) {

    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val _quality = MutableStateFlow<GnssQuality?>(null)
    val quality: StateFlow<GnssQuality?> = _quality.asStateFlow()

    private val callback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            var used = 0
            var l5 = false
            for (i in 0 until status.satelliteCount) {
                if (!status.usedInFix(i)) continue
                used++
                // L5 / E5a / B2a are all around 1176 MHz (L1 is around 1575 MHz).
                if (status.hasCarrierFrequencyHz(i) && abs(status.getCarrierFrequencyHz(i) - L5_HZ) < BAND_HZ) l5 = true
            }
            _quality.value = GnssQuality(used, status.satelliteCount, l5)
        }

        override fun onStopped() {
            _quality.value = null
        }
    }
    private var running = false

    @SuppressLint("MissingPermission")
    fun start() {
        if (running) return
        running = runCatching {
            locationManager.registerGnssStatusCallback(ContextCompat.getMainExecutor(context), callback)
        }.getOrDefault(false)
    }

    fun stop() {
        if (!running) return
        running = false
        locationManager.unregisterGnssStatusCallback(callback)
        _quality.value = null
    }

    private companion object {
        const val L5_HZ = 1_176_450_000f
        const val BAND_HZ = 20_000_000f
    }
}
