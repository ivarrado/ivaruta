@file:Suppress("UNUSED_PARAMETER")
package androidx.core.content.res
object ResourcesCompat { fun getFont(c: android.content.Context, id: Int): android.graphics.Typeface? = android.graphics.Typeface.deBytes(compat.Recursos.bytes(id)) }
