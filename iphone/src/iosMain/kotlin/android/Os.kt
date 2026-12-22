@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@file:Suppress("UNUSED_PARAMETER", "unused", "ClassName")
package android.os

import platform.UIKit.UIDevice
import platform.UIKit.UIDeviceBatteryState

class Bundle
interface IBinder
class Looper private constructor() { companion object { private val l = Looper(); fun getMainLooper() = l } }
class Handler(l: Looper) { fun post(f: () -> Unit): Boolean { platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) { f() }; return true } }
object Build { object VERSION { const val SDK_INT = 34 }; object VERSION_CODES { const val Q = 29; const val S = 31 }; const val MANUFACTURER = "Apple" }

class PowerManager {
    /** iOS no pone a dormir una app que está usando el GPS en segundo plano: no hace falta ningún permiso aparte */
    fun isIgnoringBatteryOptimizations(p: String) = true
    fun newWakeLock(n: Int, t: String) = WakeLock()
    class WakeLock { fun setReferenceCounted(si: Boolean) {}; fun acquire(ms: Long) {}; fun release() {}; val isHeld get() = false }
    companion object { const val PARTIAL_WAKE_LOCK = 1 }
}

class BatteryManager {
    init { UIDevice.currentDevice.batteryMonitoringEnabled = true }
    fun getIntProperty(n: Int): Int = (UIDevice.currentDevice.batteryLevel * 100).toInt()
    val isCharging: Boolean get() = UIDevice.currentDevice.batteryState.let { it == UIDeviceBatteryState.UIDeviceBatteryStateCharging || it == UIDeviceBatteryState.UIDeviceBatteryStateFull }
    companion object { const val BATTERY_PROPERTY_CAPACITY = 4 }
}

class VibratorManager(val defaultVibrator: Vibrator)
class VibrationEffect private constructor(internal val p: LongArray) { companion object { fun createWaveform(p: LongArray, r: Int) = VibrationEffect(p) } }
class Vibrator {
    /** iOS vibra siempre lo mismo (0,4 s): se da un golpe por cada tramo del patrón, así «fuera de la ruta» sigue siendo largo y «has vuelto», corto. */
    fun vibrate(e: VibrationEffect) {
        var t = 0L
        e.p.forEachIndexed { i, ms -> if (i % 2 == 1) { val k = t; compat.luego(k) { platform.AudioToolbox.AudioServicesPlaySystemSound(platform.AudioToolbox.kSystemSoundID_Vibrate) }; t += maxOf(ms, 450) } else t += ms }
    }
}
