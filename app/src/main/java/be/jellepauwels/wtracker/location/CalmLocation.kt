package be.jellepauwels.wtracker.location

import android.location.Location

/**
 * Keeps the location dot calm while standing still: GPS positions wander a few metres
 * (indoors even 10-30 m). A new position is only shown when it clearly differs from the
 * shown one, or when the GPS says we are walking. Accuracy is always updated.
 * Only for display; recording (phase 4/5) uses its own filters.
 */
class CalmLocation {
    private var shown: Location? = null

    fun filter(location: Location): Location {
        val previous = shown
        val moving = location.hasSpeed() && location.speed >= WALKING_SPEED_MS &&
            location.hasAccuracy() && location.accuracy <= GOOD_ACCURACY_M
        val threshold = maxOf(MIN_JUMP_M, if (location.hasAccuracy()) location.accuracy else 0f)
        if (previous == null || moving || previous.distanceTo(location) > threshold) {
            shown = location
            return location
        }
        // Same place: keep the coordinates, but show the newest accuracy.
        return Location(location).apply {
            latitude = previous.latitude
            longitude = previous.longitude
        }
    }

    fun reset() {
        shown = null
    }

    private companion object {
        /** About 3 km/h. */
        const val WALKING_SPEED_MS = 0.8f
        const val GOOD_ACCURACY_M = 20f
        const val MIN_JUMP_M = 5f
    }
}
