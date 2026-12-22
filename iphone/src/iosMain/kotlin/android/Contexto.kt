@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@file:Suppress("UNUSED_PARAMETER", "unused", "PropertyName")
package android.content

import android.content.pm.PackageManager
import android.content.res.Resources
import android.net.Uri
import compat.Cerrojo
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import kotlin.reflect.KClass
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask

/** El «contexto» de Android: carpetas, preferencias y servicios del móvil. En el iPhone solo hay uno, la propia app. */
open class Context {
    open val applicationContext: Context get() = android.app.Application.actual
    val packageName: String get() = platform.Foundation.NSBundle.mainBundle.bundleIdentifier ?: "app.ivaruta"
    val resources: Resources get() = Resources.getSystem()
    val assets: Assets get() = Assets
    val contentResolver: ContentResolver get() = ContentResolver
    val packageManager: PackageManager get() = PackageManager
    val filesDir: File get() = Carpetas.datos
    val cacheDir: File get() = Carpetas.cache
    fun getString(id: Int): String = compat.Recursos.texto(id)
    fun getSharedPreferences(n: String, modo: Int): SharedPreferences = SharedPreferences.de(n)
    fun getSystemService(n: String): Any? = compat.Servicios.de(n)
    fun <T : Any> getSystemService(c: KClass<T>): T { @Suppress("UNCHECKED_CAST") return compat.Servicios.de(c) as T }
    fun startActivity(i: Intent) = compat.Abre.actividad(i)
    fun startService(i: Intent) = android.app.Service.arranca(i)
    companion object { const val MODE_PRIVATE = 0; const val LOCATION_SERVICE = "location"; const val SENSOR_SERVICE = "sensor"; const val VIBRATOR_SERVICE = "vibrator"; const val VIBRATOR_MANAGER_SERVICE = "vibrator_manager" }
}

private object Carpetas {
    private fun una(d: ULong): String = (NSSearchPathForDirectoriesInDomains(d, NSUserDomainMask, true).first() as String)
    /** Dentro de la copia de seguridad de iCloud, menos lo que se puede volver a bajar */
    val datos: File by lazy { File(una(NSApplicationSupportDirectory)).also { it.mkdirs(); listOf("terreno", "teselas").forEach { n -> File(it, n).let { c -> c.mkdirs(); sinCopia(c.path) } } } }
    val cache: File by lazy { File(una(NSCachesDirectory)).also { it.mkdirs() } }
    private fun sinCopia(p: String) { NSURL.fileURLWithPath(p).setResourceValue(true, NSURLIsExcludedFromBackupKey, null) }
}

object Assets { fun open(n: String): InputStream = File(compat.rutaDentro("assets", n)).let { if (!it.exists()) throw FileNotFoundException(n); it.inputStream() } }

object ContentResolver {
    /** Un archivo elegido en «Archivos» o que manda otra app: hay que pedir permiso para leerlo y soltarlo al acabar. */
    fun openInputStream(u: Uri): InputStream? {
        val url = u.ns ?: return null; val p = url.startAccessingSecurityScopedResource()
        try { return File(url.path ?: return null).takeIf { it.exists() }?.inputStream() } finally { if (p) url.stopAccessingSecurityScopedResource() }
    }
    fun query(u: Uri, c: Array<String>, a: String?, b: Array<String>?, o: String?): Cursor? = null
}
class Cursor : AutoCloseable { fun moveToFirst() = false; fun getString(i: Int): String? = null; override fun close() {} }

/** Preferencias guardadas en el móvil, cada grupo en su sitio. */
class SharedPreferences private constructor(nombre: String) {
    private val d = NSUserDefaults(suiteName = "ivaruta.$nombre"); private val l = Cerrojo()
    /** Lo guardado se tiene en memoria para no preguntar cada vez al sistema */
    private val m: HashMap<String, Any> = HashMap<String, Any>().also { r -> d.dictionaryForKey(CLAVE)?.forEach { (k, v) -> if (k is String && v is String) lee(v)?.let { r[k] = it } } }
    private fun lee(v: String): Any? { val t = v.drop(1); return when (v.firstOrNull()) { 's' -> t; 'i' -> t.toIntOrNull(); 'l' -> t.toLongOrNull(); 'b' -> t == "1"; 'f' -> t.toFloatOrNull(); 'c' -> if (t.isEmpty()) emptySet<String>() else t.split('\u0002').map { it.drop(1) }.toSet(); else -> null } }
    private fun escribe(v: Any): String = when (v) { is String -> "s$v"; is Int -> "i$v"; is Long -> "l$v"; is Boolean -> if (v) "b1" else "b0"; is Float -> "f$v"; is Set<*> -> "c" + v.joinToString("\u0002") { ".$it" }; else -> error("Preferencia de un tipo raro") }
    val all: Map<String, Any?> get() = l.con { HashMap(m) }
    fun contains(k: String) = l.con { k in m }
    fun getString(k: String, x: String?): String? = l.con { m[k] as? String } ?: x
    fun getInt(k: String, x: Int): Int = l.con { m[k] as? Int } ?: x
    fun getLong(k: String, x: Long): Long = l.con { m[k] as? Long } ?: x
    fun getFloat(k: String, x: Float): Float = l.con { m[k] as? Float } ?: x
    fun getBoolean(k: String, x: Boolean): Boolean = l.con { m[k] as? Boolean } ?: x
    @Suppress("UNCHECKED_CAST") fun getStringSet(k: String, x: Set<String>?): Set<String>? = l.con { m[k] as? Set<String> } ?: x
    fun edit() = Editor()
    inner class Editor {
        private val n = LinkedHashMap<String, Any?>(); private var todo = false
        private fun pon(k: String, v: Any?): Editor { n[k] = v; return this }
        fun putString(k: String, v: String?) = pon(k, v); fun putInt(k: String, v: Int) = pon(k, v); fun putLong(k: String, v: Long) = pon(k, v); fun putFloat(k: String, v: Float) = pon(k, v)
        fun putBoolean(k: String, v: Boolean) = pon(k, v); fun putStringSet(k: String, v: Set<String>?) = pon(k, v?.toSet()); fun remove(k: String) = pon(k, null)
        fun clear(): Editor { todo = true; return this }
        fun apply() { l.con { if (todo) m.clear(); n.forEach { (k, v) -> if (v == null) m.remove(k) else m[k] = v }; d.setObject(m.entries.associate<Map.Entry<String, Any>, Any?, Any?> { it.key to escribe(it.value) }, CLAVE) } }
        fun commit(): Boolean { apply(); return true }
    }
    companion object {
        private const val CLAVE = "v"; private val l = Cerrojo(); private val todas = HashMap<String, SharedPreferences>()
        internal fun de(n: String) = l.con { todas.getOrPut(n) { SharedPreferences(n) } }
    }
}

class ClipData private constructor(internal val texto: String?) { companion object { fun newPlainText(e: String, t: CharSequence) = ClipData(t.toString()); fun newRawUri(e: String, u: Uri) = ClipData(null) } }
class ClipboardManager { fun setPrimaryClip(c: ClipData) { c.texto?.let { platform.UIKit.UIPasteboard.generalPasteboard.string = it } } }

/** Un encargo para otra app o para otra parte de esta. */
open class Intent(var action: String? = null, var data: Uri? = null) {
    internal var clase: KClass<*>? = null; internal var titulo: String? = null; internal var dentro: Intent? = null
    internal val extras = HashMap<String, Any?>()
    var type: String? = null; var clipData: ClipData? = null
    constructor(c: Context, k: KClass<*>) : this() { clase = k }
    fun setAction(a: String): Intent { action = a; return this }
    fun setType(t: String): Intent { type = t; return this }
    fun setPackage(p: String): Intent = this
    fun addFlags(f: Int): Intent = this
    fun addCategory(c: String): Intent { if (c == CATEGORY_BROWSABLE) navegador = true; return this }
    /** Se quiere el navegador y no la app de esa web */
    internal var navegador = false
    fun putExtra(k: String, v: Any?): Intent { extras[k] = v; return this }
    fun getStringExtra(k: String) = extras[k] as? String
    companion object {
        const val ACTION_SEND = "SEND"; const val ACTION_SEND_MULTIPLE = "SEND_MULTIPLE"; const val ACTION_VIEW = "VIEW"; const val ACTION_DIAL = "DIAL"
        const val EXTRA_TEXT = "TEXT"; const val EXTRA_STREAM = "STREAM"; const val EXTRA_SUBJECT = "SUBJECT"; const val CATEGORY_BROWSABLE = "NAVEGADOR"; const val URI_INTENT_SCHEME = 1
        const val FLAG_GRANT_READ_URI_PERMISSION = 0; const val FLAG_ACTIVITY_NEW_TASK = 0; const val FLAG_ACTIVITY_SINGLE_TOP = 0
        /** «intent://…;S.browser_fallback_url=…;end»: solo interesa la dirección de reserva */
        fun parseUri(u: String, f: Int) = Intent().apply { u.substringAfter("#Intent;", "").split(';').filter { it.startsWith("S.") }.forEach { extras[it.drop(2).substringBefore('=')] = Uri.decode(it.substringAfter('=')) } }
        fun createChooser(i: Intent, t: CharSequence?) = Intent().apply { dentro = i; titulo = t?.toString() }
    }
}
