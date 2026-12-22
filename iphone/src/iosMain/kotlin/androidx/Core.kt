@file:Suppress("UNUSED_PARAMETER", "unused")
package androidx.core.content

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.File
import kotlin.reflect.KClass

object ContextCompat {
    fun checkSelfPermission(c: Context, p: String): Int = if (compat.Permisos.tiene(p)) android.content.pm.PackageManager.PERMISSION_GRANTED else android.content.pm.PackageManager.PERMISSION_DENIED
    fun getDrawable(c: Context, id: Int): android.graphics.drawable.Drawable? = compat.DibujoVector(compat.Recursos.vector(id))
    fun getColor(c: Context, id: Int): Int = compat.Recursos.color(id)
    fun startForegroundService(c: Context, i: Intent) { c.startService(i) }
}
object FileProvider { fun getUriForFile(c: Context, a: String, f: File): Uri = Uri.fromFile(f) }
object IntentCompat {
    @Suppress("UNCHECKED_CAST") fun <T : Any> getParcelableExtra(i: Intent, k: String, c: KClass<T>): T? = i.extras[k] as? T
    @Suppress("UNCHECKED_CAST") fun <T : Any> getParcelableArrayListExtra(i: Intent, k: String, c: KClass<T>): ArrayList<T>? = i.extras[k] as? ArrayList<T>
}
