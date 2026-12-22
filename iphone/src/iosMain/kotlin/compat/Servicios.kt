@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package compat

import android.app.NotificationManager
import android.content.ClipboardManager
import android.content.Context
import android.hardware.SensorManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.os.BatteryManager
import android.os.PowerManager
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.reflect.KClass

/** Los servicios del móvil: uno de cada, creados cuando hacen falta. */
object Servicios {
    val gps by lazy { LocationManager() }
    private val sensores by lazy { SensorManager() }; private val vibra by lazy { Vibrator() }; private val bateria by lazy { BatteryManager() }
    private val red by lazy { ConnectivityManager() }; private val avisos by lazy { NotificationManager() }; private val energia by lazy { PowerManager() }
    private val sonido by lazy { AudioManager() }; private val copia by lazy { ClipboardManager() }
    fun de(n: String): Any? = when (n) { Context.LOCATION_SERVICE -> gps; Context.SENSOR_SERVICE -> sensores; Context.VIBRATOR_SERVICE -> vibra; Context.VIBRATOR_MANAGER_SERVICE -> VibratorManager(vibra); else -> null }
    fun de(c: KClass<*>): Any = when (c) {
        LocationManager::class -> gps; SensorManager::class -> sensores; Vibrator::class -> vibra; BatteryManager::class -> bateria; ConnectivityManager::class -> red
        NotificationManager::class -> avisos; PowerManager::class -> energia; AudioManager::class -> sonido; ClipboardManager::class -> copia; else -> error("Falta el servicio ${c.simpleName}")
    }
}
