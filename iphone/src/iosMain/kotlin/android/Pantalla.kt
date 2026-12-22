@file:Suppress("UNUSED_PARAMETER", "unused")
package android.view

object HapticFeedbackConstants { const val LONG_PRESS = 0 }
class MotionEvent internal constructor(val actionMasked: Int) { companion object { const val ACTION_DOWN = 0; const val ACTION_UP = 1; const val ACTION_MOVE = 2 } }
class WindowManager { object LayoutParams { const val FLAG_KEEP_SCREEN_ON = 128 } }
/** La ventana de la app: dejar la pantalla encendida y el color de la hora y la batería. */
class Window {
    val decorView = Any()
    fun addFlags(f: Int) { platform.UIKit.UIApplication.sharedApplication.idleTimerDisabled = true }
    fun clearFlags(f: Int) { platform.UIKit.UIApplication.sharedApplication.idleTimerDisabled = false }
}
