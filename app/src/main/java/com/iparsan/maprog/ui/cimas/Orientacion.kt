package com.iparsan.maprog.ui.cimas

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** Hacia dónde apunta la cámara trasera: rumbo respecto al norte verdadero e inclinación sobre la horizontal, en grados. */
data class Orientacion(val azimut: Double, val inclinacion: Double, val precisa: Boolean)

/** null si el móvil no tiene brújula o si [activa] es false. */
@Composable
fun orientacion(activa: Boolean, lat: Double?, lon: Double?): Orientacion? {
    val ctx = LocalContext.current
    var o by remember { mutableStateOf<Orientacion?>(null) }
    DisposableEffect(activa, lat, lon) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (!activa || sensor == null) { o = null; return@DisposableEffect onDispose {} }
        // La brújula marca el norte magnético: en España la diferencia es de uno o dos grados
        val declinacion = if (lat != null && lon != null) GeomagneticField(lat.toFloat(), lon.toFloat(), 0f, System.currentTimeMillis()).declination.toDouble() else 0.0
        var x = 0.0; var y = 0.0; var inc = 0.0; var hay = false; var precisa = true
        val m = FloatArray(9)
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(m, e.values)
                // Dirección de la cámara trasera (eje -Z del móvil) en coordenadas este, norte, arriba
                val este = -m[2].toDouble(); val norte = -m[5].toDouble(); val arriba = -m[8].toDouble()
                val az = Math.atan2(este, norte); val i = Math.toDegrees(Math.asin(arriba.coerceIn(-1.0, 1.0)))
                // Media suavizada: sin ella los nombres tiemblan
                val k = if (hay) 0.12 else 1.0
                x += (Math.cos(az) - x) * k; y += (Math.sin(az) - y) * k; inc += (i - inc) * k; hay = true
                o = Orientacion((Math.toDegrees(Math.atan2(y, x)) + declinacion + 360) % 360, inc, precisa)
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) { precisa = a >= SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM }
        }
        sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(l) }
    }
    return o
}
