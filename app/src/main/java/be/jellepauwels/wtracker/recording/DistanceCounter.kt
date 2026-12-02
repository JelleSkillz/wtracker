package be.jellepauwels.wtracker.recording

import android.location.Location

/**
 * Decides which GPS points count for the distance (simple rules for now; phase 5 adds
 * the full filters in a separate, tested module):
 * - start counting only once a point is accurate enough;
 * - standing still the GPS position wanders around, so a step only counts when the GPS
 *   says we are moving, or when we clearly moved away from the last counted point.
 * Used live while recording and to recalculate a hike that is continued after a crash.
 */
class DistanceCounter {
    var distanceM = 0.0
        private set
    private var anchorLat = Double.NaN
    private var anchorLon = Double.NaN
    private val result = FloatArray(1)

    /** Returns true when the point counts (it is then also drawn on the map). */
    fun add(lat: Double, lon: Double, accuracy: Float, speed: Float?): Boolean {
        if (accuracy > MAX_ACCURACY_M) return false
        if (anchorLat.isNaN()) {
            if (accuracy > START_ACCURACY_M) return false
            setAnchor(lat, lon)
            return true
        }
        Location.distanceBetween(anchorLat, anchorLon, lat, lon, result)
        val step = result[0]
        val moving = speed != null && speed >= MOVING_SPEED_MS
        if (!moving && step <= accuracy) return false
        distanceM += step
        setAnchor(lat, lon)
        return true
    }

    /** After a pause: do not count the distance between the last and the next point. */
    fun newSegment() {
        anchorLat = Double.NaN
        anchorLon = Double.NaN
    }

    private fun setAnchor(lat: Double, lon: Double) {
        anchorLat = lat
        anchorLon = lon
    }

    companion object {
        /** Points less accurate than this do not count. */
        const val MAX_ACCURACY_M = 25f

        /** Distance only starts counting once a point is at least this accurate. */
        const val START_ACCURACY_M = 20f

        /** About 1.8 km/h: below this the GPS says we are standing still. */
        const val MOVING_SPEED_MS = 0.5f
    }
}
