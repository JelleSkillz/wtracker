package be.jellepauwels.wtracker.map

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.Surface
import android.view.WindowManager

/**
 * Smoothed compass heading (degrees, 0 = north, clockwise) from the rotation vector sensor.
 * No location permission needed.
 *
 * Smoothing: [Angles.approach], always the short way round (so 359° -> 1° does not
 * spin the map around). The dead band against shivering is in [WalkingHeading].
 */
class CompassHeading(private val context: Context, private val onHeading: (Float) -> Unit) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private val rotation = FloatArray(9)
    private val remapped = FloatArray(9)
    private val orientation = FloatArray(3)
    private var smoothed = Float.NaN

    val isAvailable: Boolean get() = sensor != null

    fun start() {
        sensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
        smoothed = Float.NaN
    }

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rotation, event.values)
        // Keep the heading correct when the screen is turned to landscape.
        val (axisX, axisY) = when (displayRotation()) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }
        SensorManager.remapCoordinateSystem(rotation, axisX, axisY, remapped)
        SensorManager.getOrientation(remapped, orientation)
        val azimuth = Math.toDegrees(orientation[0].toDouble()).toFloat() // -180..180

        smoothed = if (smoothed.isNaN()) Angles.normalize(azimuth)
        else Angles.approach(smoothed, azimuth, SMOOTHING, SMOOTHING_BIG_TURN)

        onHeading(smoothed)
    }

    private fun displayRotation(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { context.display.rotation }.getOrDefault(Surface.ROTATION_0)
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.rotation
        }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object {
        /** 0..1 per sensor event: lower = calmer but slower to follow. */
        const val SMOOTHING = 0.18f

        /** Used for big turns (60° or more), so the arrow follows quickly when you turn around. */
        const val SMOOTHING_BIG_TURN = 0.8f
    }
}
