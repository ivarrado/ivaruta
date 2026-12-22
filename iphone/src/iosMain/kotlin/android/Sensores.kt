@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@file:Suppress("UNUSED_PARAMETER", "unused")
package android.hardware

import kotlinx.cinterop.useContents
import platform.CoreMotion.CMAltimeter
import platform.CoreMotion.CMAttitudeReferenceFrameXTrueNorthZVertical
import platform.CoreMotion.CMAttitudeReferenceFrameXMagneticNorthZVertical
import platform.CoreMotion.CMMagneticFieldCalibrationAccuracyMedium
import platform.CoreMotion.CMMotionManager
import platform.Foundation.NSOperationQueue

class Sensor internal constructor(val type: Int) { companion object { const val TYPE_PRESSURE = 6; const val TYPE_ROTATION_VECTOR = 11 } }
class SensorEvent internal constructor(val sensor: Sensor, val values: FloatArray)
interface SensorEventListener { fun onSensorChanged(e: SensorEvent); fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) }

/** Barómetro y brújula del iPhone con la forma de los de Android. */
class SensorManager {
    private val mov by lazy { CMMotionManager() }; private val baro by lazy { CMAltimeter() }
    private val oyen = ArrayList<Pair<SensorEventListener, Sensor>>()
    fun getDefaultSensor(t: Int): Sensor? = when (t) {
        Sensor.TYPE_PRESSURE -> if (CMAltimeter.isRelativeAltitudeAvailable()) Sensor(t) else null
        Sensor.TYPE_ROTATION_VECTOR -> if (mov.deviceMotionAvailable && (CMMotionManager.availableAttitudeReferenceFrames() and CMAttitudeReferenceFrameXMagneticNorthZVertical) != 0uL) Sensor(t) else null
        else -> null
    }
    fun registerListener(o: SensorEventListener, s: Sensor, cada: Int): Boolean {
        oyen += o to s
        if (s.type == Sensor.TYPE_PRESSURE) baro.startRelativeAltitudeUpdatesToQueue(NSOperationQueue.mainQueue) { d, _ -> d?.pressure?.doubleValue?.let { o.onSensorChanged(SensorEvent(s, floatArrayOf((it * 10).toFloat()))) } }
        else {
            val real = (CMMotionManager.availableAttitudeReferenceFrames() and CMAttitudeReferenceFrameXTrueNorthZVertical) != 0uL
            mov.deviceMotionUpdateInterval = 1.0 / 30; var buena: Boolean? = null
            mov.startDeviceMotionUpdatesUsingReferenceFrame(if (real) CMAttitudeReferenceFrameXTrueNorthZVertical else CMAttitudeReferenceFrameXMagneticNorthZVertical, NSOperationQueue.mainQueue) { d, _ ->
                if (d == null) return@startDeviceMotionUpdatesUsingReferenceFrame
                val b = d.magneticField.useContents { accuracy } >= CMMagneticFieldCalibrationAccuracyMedium
                if (b != buena) { buena = b; o.onAccuracyChanged(s, if (b) SENSOR_STATUS_ACCURACY_HIGH else SENSOR_STATUS_ACCURACY_LOW) }
                /*
                 * iOS: ejes del mundo X = norte, Y = oeste, Z = arriba. La matriz pasa del mundo al móvil (v_móvil = R · v_mundo),
                 * así que cada columna suya es un eje del mundo visto desde el móvil. Android la quiere al revés, del móvil al
                 * mundo y con los ejes este, norte y arriba: sus filas son este (= −oeste), norte y arriba en ejes del móvil.
                 */
                d.attitude.rotationMatrix.useContents {
                    o.onSensorChanged(SensorEvent(s, floatArrayOf(-m12.toFloat(), -m22.toFloat(), -m32.toFloat(), m11.toFloat(), m21.toFloat(), m31.toFloat(), m13.toFloat(), m23.toFloat(), m33.toFloat())))
                }
            }
        }
        return true
    }
    fun unregisterListener(o: SensorEventListener) {
        val s = oyen.filter { it.first === o }; oyen.removeAll(s)
        s.forEach { (_, q) -> if (oyen.none { it.second.type == q.type }) { if (q.type == Sensor.TYPE_PRESSURE) baro.stopRelativeAltitudeUpdates() else mov.stopDeviceMotionUpdates() } }
    }
    companion object {
        const val SENSOR_DELAY_UI = 2; const val SENSOR_STATUS_ACCURACY_LOW = 1; const val SENSOR_STATUS_ACCURACY_MEDIUM = 2; const val SENSOR_STATUS_ACCURACY_HIGH = 3
        fun getRotationMatrixFromVector(m: FloatArray, v: FloatArray) { v.copyInto(m) }
    }
}
/** iOS ya da el rumbo respecto al norte verdadero: no hay que corregir nada. */
class GeomagneticField(a: Float, b: Float, c: Float, t: Long) { val declination = 0f }
