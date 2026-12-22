@file:Suppress("UNUSED_PARAMETER")
package android.widget

import android.content.Context

/** Mensaje breve abajo de la pantalla. Lo pinta [compat.Mensajes] con el aspecto que tiene en Android. */
class Toast private constructor(private val t: String, private val ms: Long) {
    fun show() = compat.Mensajes.pon(t, ms)
    companion object { const val LENGTH_SHORT = 0; const val LENGTH_LONG = 1; fun makeText(c: Context, t: CharSequence?, d: Int) = Toast(t?.toString().orEmpty(), if (d == LENGTH_LONG) 3500 else 2000) }
}
