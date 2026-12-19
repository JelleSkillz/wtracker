package be.jellepauwels.wtracker.map

import android.hardware.SensorManager
import org.maplibre.android.location.CompassEngine
import org.maplibre.android.location.CompassListener
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Feeds our own (smoothed) heading to the MapLibre location dot, so the arrow on the dot
 * shows the same direction that is used to turn the map.
 */
class HeadingCompassEngine : CompassEngine {
    private val listeners = CopyOnWriteArraySet<CompassListener>()
    private var last = 0f

    fun update(heading: Float) {
        last = heading
        listeners.forEach { it.onCompassChanged(heading) }
    }

    override fun addCompassListener(listener: CompassListener) {
        listeners.add(listener)
    }

    override fun removeCompassListener(listener: CompassListener) {
        listeners.remove(listener)
    }

    override fun getLastHeading(): Float = last

    override fun getLastAccuracySensorStatus(): Int = SensorManager.SENSOR_STATUS_ACCURACY_HIGH
}
