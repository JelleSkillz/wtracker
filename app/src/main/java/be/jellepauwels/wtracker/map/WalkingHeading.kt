package be.jellepauwels.wtracker.map

import android.location.Location
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Direction for "heading up" and for the arrow on the location dot:
 * while walking the GPS course (the way you actually move), while standing still the
 * compass (the way the phone points).
 *
 * Updated on every compass event. The once-per-second GPS course, and switching between
 * GPS and compass, are eased so the map does not jump. A small dead band keeps the map
 * from shivering when held still.
 */
class WalkingHeading(private val onHeading: (Float) -> Unit) {

    private var gpsBearing = Float.NaN
    private var gpsTime = 0L
    private var walking = false
    private var output = Float.NaN
    private var lastSent = Float.NaN

    private val usesGps: Boolean
        get() = walking && SystemClock.elapsedRealtime() - gpsTime < GPS_TIMEOUT_MS

    fun onLocation(location: Location) {
        val speed = if (location.hasSpeed()) location.speed else 0f
        val goodFix = location.hasBearing() &&
            location.hasAccuracy() && location.accuracy <= MAX_ACCURACY_M
        // Hysteresis: start walking above WALK_START, stop below WALK_STOP.
        walking = goodFix && speed >= (if (walking) WALK_STOP_MS else WALK_START_MS)
        if (walking) {
            gpsBearing = location.bearing
            gpsTime = SystemClock.elapsedRealtime()
        }
    }

    /** [compass] is already smoothed by [CompassHeading]. */
    fun onCompass(compass: Float) {
        output = when {
            output.isNaN() -> compass
            usesGps -> ease(output, gpsBearing)
            // Back on the compass: ease over, then follow it directly.
            difference(output, compass) > SNAP_DEGREES -> ease(output, compass)
            else -> compass
        }
        if (lastSent.isNaN() || difference(output, lastSent) >= DEAD_BAND_DEGREES) {
            lastSent = output
            onHeading(output)
        }
    }

    fun reset() {
        output = Float.NaN
        lastSent = Float.NaN
    }

    /** Moves [from] a step towards [to], the short way round. */
    private fun ease(from: Float, to: Float): Float {
        val a = Math.toRadians(from.toDouble())
        val b = Math.toRadians(to.toDouble())
        val s = sin(a) + EASING * (sin(b) - sin(a))
        val c = cos(a) + EASING * (cos(b) - cos(a))
        return ((Math.toDegrees(atan2(s, c)) + 360.0) % 360.0).toFloat()
    }

    private fun difference(a: Float, b: Float): Float {
        val d = abs(a - b) % 360f
        return if (d > 180f) 360f - d else d
    }

    private companion object {
        /** About 3 km/h. */
        const val WALK_START_MS = 0.8f
        /** About 1.8 km/h. */
        const val WALK_STOP_MS = 0.5f
        const val MAX_ACCURACY_M = 25f
        /** Without a fresh GPS course for this long, fall back to the compass. */
        const val GPS_TIMEOUT_MS = 3000L
        /** Per compass event (about 15 per second). */
        const val EASING = 0.12f
        const val SNAP_DEGREES = 2f
        const val DEAD_BAND_DEGREES = 1f
    }
}
