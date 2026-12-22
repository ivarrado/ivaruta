@file:Suppress("UNUSED_PARAMETER")
package androidx.core.view
object WindowCompat {
    class Controla { var isAppearanceLightStatusBars: Boolean = false; set(v) { field = v; compat.App.barraClara(v) } }
    private val uno = Controla()
    fun getInsetsController(w: android.view.Window, v: Any) = uno
}
