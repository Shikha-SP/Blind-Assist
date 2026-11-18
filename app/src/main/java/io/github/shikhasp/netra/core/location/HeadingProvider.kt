package io.github.shikhasp.netra.core.location

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.util.Log
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private const val TAG = "HeadingProvider"

/**
 * Which way the user is actually facing, in degrees clockwise from **true**
 * north.
 *
 * This is the piece pedestrian guidance cannot work without. "Turn left onto
 * Thamel Marg" is unusable to someone who cannot see, because the instruction is
 * relative to a direction of travel the app never knew. With a heading, the app
 * can say "the turn is on your right" and tell the user when they are facing
 * the wrong way before they start walking.
 *
 * Two sources, in order of preference:
 *  1. The rotation-vector sensor — works standing still, which matters because
 *     that is exactly when someone needs to be told which way to face.
 *  2. GPS course — only valid while moving at a reasonable speed, but immune to
 *     magnetic interference.
 */
class HeadingProvider(context: Context) : SensorEventListener {

    private val appContext = context.applicationContext
    private val sensorManager =
        appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private val rotationSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    /** True when this device can report a heading while standing still. */
    val hasCompass: Boolean get() = rotationSensor != null

    private val rotationMatrix = FloatArray(9)
    private val orientation = FloatArray(3)

    /** Magnetic-to-true-north correction for the user's part of the world. */
    @Volatile
    private var declination: Float = 0f

    /**
     * Smoothed compass heading, or null until the first reading arrives.
     *
     * Kept as a unit vector internally: averaging raw degrees makes a heading
     * oscillating around north average to *south*, which would point a blind
     * walker backwards.
     */
    @Volatile
    var compassHeading: Double? = null
        private set

    private var smoothedSin = 0.0
    private var smoothedCos = 0.0
    private var haveSample = false

    /** Heading from GPS course, valid only while genuinely moving. */
    @Volatile
    private var gpsHeading: Double? = null

    /** Accuracy reported for the magnetic field; low values mean "recalibrate". */
    @Volatile
    var compassAccuracy: Int = SensorManager.SENSOR_STATUS_UNRELIABLE
        private set

    /** True when the compass is too disturbed to guide someone with. */
    val needsCalibration: Boolean
        get() = hasCompass && compassAccuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW

    private var listening = false

    fun start() {
        val sensor = rotationSensor ?: run {
            Log.w(TAG, "No rotation-vector sensor; falling back to GPS course only")
            return
        }
        if (listening) return
        sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
        listening = true
    }

    fun stop() {
        if (!listening) return
        sensorManager?.unregisterListener(this)
        listening = false
    }

    /**
     * Feeds in a location so the magnetic declination stays right and the GPS
     * course can be used as a fallback heading.
     */
    fun onLocation(location: Location) {
        declination = try {
            GeomagneticField(
                location.latitude.toFloat(),
                location.longitude.toFloat(),
                location.altitude.toFloat(),
                System.currentTimeMillis()
            ).declination
        } catch (t: Throwable) {
            Log.w(TAG, "Could not compute declination", t)
            0f
        }

        // Below walking pace the reported bearing is mostly GPS noise.
        gpsHeading = if (location.hasBearing() && location.hasSpeed() &&
            location.speed >= MIN_SPEED_FOR_BEARING
        ) {
            location.bearing.toDouble()
        } else {
            null
        }
    }

    /**
     * Best available heading, or null if the device cannot tell.
     *
     * Prefers the compass, because it works while the user is standing still
     * deciding which way to set off.
     */
    fun heading(): Double? = compassHeading ?: gpsHeading

    override fun onSensorChanged(event: SensorEvent?) {
        val values = event?.values ?: return
        if (event.sensor?.type != Sensor.TYPE_ROTATION_VECTOR) return

        try {
            SensorManager.getRotationMatrixFromVector(rotationMatrix, values)
        } catch (t: Throwable) {
            // Some devices hand back a vector of the wrong length.
            Log.w(TAG, "Bad rotation vector", t)
            return
        }
        SensorManager.getOrientation(rotationMatrix, orientation)

        val magneticDegrees = Math.toDegrees(orientation[0].toDouble())
        val trueDegrees = (magneticDegrees + declination + 360.0) % 360.0

        val radians = Math.toRadians(trueDegrees)
        val sample = sin(radians) to cos(radians)
        if (!haveSample) {
            smoothedSin = sample.first
            smoothedCos = sample.second
            haveSample = true
        } else {
            // Exponential smoothing on the unit circle, so wrap-around at north
            // cannot produce a nonsense average.
            smoothedSin += SMOOTHING * (sample.first - smoothedSin)
            smoothedCos += SMOOTHING * (sample.second - smoothedCos)
        }
        compassHeading = (Math.toDegrees(atan2(smoothedSin, smoothedCos)) + 360.0) % 360.0
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (sensor?.type == Sensor.TYPE_ROTATION_VECTOR) {
            compassAccuracy = accuracy
        }
    }

    private companion object {
        /** Roughly 1.8 km/h — below this a GPS bearing is noise, not direction. */
        const val MIN_SPEED_FOR_BEARING = 0.5f

        /**
         * Smoothing factor. High enough to follow a real turn within about a
         * second, low enough that hand-shake does not make the guidance chatter.
         */
        const val SMOOTHING = 0.25
    }
}

/** True when two headings differ by more than [toleranceDegrees]. */
fun headingsDiffer(a: Double, b: Double, toleranceDegrees: Double): Boolean {
    val delta = abs(((a - b) + 540.0) % 360.0 - 180.0)
    return delta > toleranceDegrees
}
