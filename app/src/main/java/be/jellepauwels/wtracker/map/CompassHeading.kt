package be.jellepauwels.wtracker.map

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Smoothed compass heading (degrees, 0 = north, clockwise) from the rotation vector sensor.
 * No location permission needed.
 *
 * Smoothing: low-pass filter on the sine and cosine of the angle (so 359° -> 1° does not
 * spin the map around), plus a small dead band so the map does not shiver when held still.
 */
class CompassHeading(context: Context, private val onHeading: (Float) -> Unit) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    @Suppress("DEPRECATION")
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private val rotation = FloatArray(9)
    private val remapped = FloatArray(9)
    private val orientation = FloatArray(3)
    private var smoothSin = Float.NaN
    private var smoothCos = Float.NaN
    private var lastSent = Float.NaN

    val isAvailable: Boolean get() = sensor != null

    fun start() {
        sensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
        smoothSin = Float.NaN
        smoothCos = Float.NaN
        lastSent = Float.NaN
    }

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rotation, event.values)
        // Keep the heading correct when the screen is turned to landscape.
        @Suppress("DEPRECATION")
        val (axisX, axisY) = when (windowManager.defaultDisplay.rotation) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }
        SensorManager.remapCoordinateSystem(rotation, axisX, axisY, remapped)
        SensorManager.getOrientation(remapped, orientation)
        val azimuth = orientation[0] // radians, -pi..pi

        val s = sin(azimuth)
        val c = cos(azimuth)
        if (smoothSin.isNaN()) {
            smoothSin = s
            smoothCos = c
        } else {
            smoothSin += SMOOTHING * (s - smoothSin)
            smoothCos += SMOOTHING * (c - smoothCos)
        }
        val degrees = ((Math.toDegrees(atan2(smoothSin, smoothCos).toDouble()) + 360.0) % 360.0).toFloat()

        if (lastSent.isNaN() || angleDifference(degrees, lastSent) >= DEAD_BAND_DEGREES) {
            lastSent = degrees
            onHeading(degrees)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun angleDifference(a: Float, b: Float): Float {
        val d = abs(a - b) % 360f
        return if (d > 180f) 360f - d else d
    }

    private companion object {
        /** 0..1: lower = calmer but slower to follow. */
        const val SMOOTHING = 0.12f

        /** Ignore changes smaller than this. */
        const val DEAD_BAND_DEGREES = 1.0f
    }
}
