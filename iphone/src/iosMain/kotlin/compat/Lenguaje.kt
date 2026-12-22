@file:Suppress("FunctionName", "UNUSED_PARAMETER", "NOTHING_TO_INLINE")

/**
 * Lo que en Android viene «de serie» con Java y en el iPhone no existe.
 * Cada archivo de la app lo importa solo (lo añade build.gradle.kts al copiarlo), así el código de Android
 * se usa tal cual y las dos apps hacen exactamente las mismas cuentas.
 */
package compat

import java.util.Locale
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO as IOReal
import platform.Foundation.NSDate
import platform.Foundation.NSRecursiveLock
import platform.Foundation.timeIntervalSince1970
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.round
import kotlin.reflect.KClass
import androidx.savedstate.SavedState
import androidx.savedstate.read

typealias Volatile = kotlin.concurrent.Volatile

open class SecurityException(m: String? = null) : RuntimeException(m)
open class InterruptedException(m: String? = null) : Exception(m)

object System {
    fun currentTimeMillis(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()
    fun nanoTime(): Long = kotlin.time.TimeSource.Monotonic.let { (it.markNow() - INICIO).inWholeNanoseconds }
    private val INICIO = kotlin.time.TimeSource.Monotonic.markNow()
}

object Math {
    const val PI = kotlin.math.PI
    const val E = kotlin.math.E
    fun toRadians(d: Double) = d / 180.0 * kotlin.math.PI
    fun toDegrees(r: Double) = r * 180.0 / kotlin.math.PI
    fun sin(x: Double) = kotlin.math.sin(x)
    fun cos(x: Double) = kotlin.math.cos(x)
    fun tan(x: Double) = kotlin.math.tan(x)
    fun asin(x: Double) = kotlin.math.asin(x)
    fun acos(x: Double) = kotlin.math.acos(x)
    fun atan(x: Double) = kotlin.math.atan(x)
    fun atan2(y: Double, x: Double) = kotlin.math.atan2(y, x)
    fun sinh(x: Double) = kotlin.math.sinh(x)
    fun cosh(x: Double) = kotlin.math.cosh(x)
    fun tanh(x: Double) = kotlin.math.tanh(x)
    fun sqrt(x: Double) = kotlin.math.sqrt(x)
    fun hypot(x: Double, y: Double) = kotlin.math.hypot(x, y)
    fun exp(x: Double) = kotlin.math.exp(x)
    fun log(x: Double) = kotlin.math.ln(x)
    fun log10(x: Double) = kotlin.math.log10(x)
    fun pow(a: Double, b: Double) = a.pow(b)
    fun floor(x: Double) = kotlin.math.floor(x)
    fun ceil(x: Double) = kotlin.math.ceil(x)
    fun abs(x: Double) = kotlin.math.abs(x)
    fun abs(x: Float) = kotlin.math.abs(x)
    fun abs(x: Int) = kotlin.math.abs(x)
    fun abs(x: Long) = kotlin.math.abs(x)
    fun max(a: Int, b: Int) = maxOf(a, b)
    fun max(a: Double, b: Double) = maxOf(a, b)
    fun max(a: Float, b: Float) = maxOf(a, b)
    fun min(a: Int, b: Int) = minOf(a, b)
    fun min(a: Double, b: Double) = minOf(a, b)
    fun min(a: Float, b: Float) = minOf(a, b)
    /** Como en Java: las mitades, hacia arriba. */
    fun round(x: Double): Long = if (x.isNaN()) 0L else kotlin.math.floor(x + 0.5).toLong()
    fun round(x: Float): Int = if (x.isNaN()) 0 else kotlin.math.floor(x + 0.5f).toInt()
    fun floorMod(a: Int, b: Int) = a.mod(b)
}

// ---- Clases ----
/** En Android `Cosa::class.java`; aquí basta con la clase de Kotlin. */
val <T : Any> KClass<T>.java: KClass<T> get() = this

/** En Java son funciones «getX», que Kotlin enseña como propiedades. */
val android.graphics.drawable.Drawable.intrinsicWidth: Int get() = getIntrinsicWidth()
val android.graphics.drawable.Drawable.intrinsicHeight: Int get() = getIntrinsicHeight()

// ---- Lo que llega a cada pantalla al navegar ----
fun SavedState.getString(k: String): String? = read { getStringOrNull(k) }
fun SavedState.getFloat(k: String): Float = read { getFloat(k) }
fun SavedState.getLong(k: String): Long = read { getLong(k) }

/** Mapa que recuerda el orden y, con [porUso], pone al final lo último que se ha mirado; [removeEldestEntry] decide si sobra el más viejo. */
open class LinkedHashMap<K, V>(n: Int = 16, carga: Float = 0.75f, private val porUso: Boolean = false) : AbstractMutableMap<K, V>() {
    private val m = kotlin.collections.LinkedHashMap<K, V>()
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> get() = m.entries
    override val keys: MutableSet<K> get() = m.keys
    override val values: MutableCollection<V> get() = m.values
    override val size: Int get() = m.size
    override fun containsKey(key: K) = m.containsKey(key)
    override fun get(key: K): V? { if (!porUso) return m[key]; if (key !in m) return null; @Suppress("UNCHECKED_CAST") val v = m.remove(key) as V; m[key] = v; return v }
    override fun put(key: K, value: V): V? { val a = m.put(key, value); if (a == null && removeEldestEntry(m.entries.first())) m.remove(m.keys.first()); return a }
    override fun remove(key: K): V? = m.remove(key)
    override fun clear() = m.clear()
    protected open fun removeEldestEntry(e: MutableMap.MutableEntry<K, V>?): Boolean = false
}

// ---- Hilos ----
class Cerrojo { private val l = NSRecursiveLock(); fun <T> con(f: () -> T): T { l.lock(); try { return f() } finally { l.unlock() } } }
private val cerrojoGlobal = Cerrojo()
/** Un solo cerrojo para toda la app: los bloques que protege son cortos y así no hay que guardar uno por objeto. */
fun <T> synchronized(@Suppress("UNUSED_PARAMETER") o: Any, f: () -> T): T = cerrojoGlobal.con(f)

val Dispatchers.IO: CoroutineDispatcher get() = Dispatchers.IOReal

class Thread(private val r: () -> Unit, val name: String = "") { var isDaemon = false; internal fun corre() = r() }

// ---- Texto ----
object Charsets { val UTF_8 = "UTF-8"; val ISO_8859_1 = "ISO-8859-1" }
fun String(b: ByteArray, @Suppress("UNUSED_PARAMETER") cs: String = Charsets.UTF_8): String = b.decodeToString()
fun String(b: ByteArray, desde: Int, n: Int, @Suppress("UNUSED_PARAMETER") cs: String): String = b.decodeToString(desde, desde + n)
fun String.toByteArray(@Suppress("UNUSED_PARAMETER") cs: String = Charsets.UTF_8): ByteArray = encodeToByteArray()

fun String.Companion.format(l: Locale?, f: String, vararg a: Any?): String = formatea(l ?: Locale.US, f, a)
fun String.Companion.format(f: String, vararg a: Any?): String = formatea(Locale.getDefault(), f, a)
fun String.format(l: Locale?, vararg a: Any?): String = formatea(l ?: Locale.US, this, a)
fun String.format(vararg a: Any?): String = formatea(Locale.getDefault(), this, a)

private val HUECO = Regex("%(\\d+\\$)?([-#+ 0,(]*)(\\d+)?(\\.\\d+)?([a-zA-Z%])")

/** Lo que hace java.util.Formatter con los formatos que usa la app: %d %s %f %c %x, con ancho, ceros, miles y decimales. */
private fun formatea(l: Locale, f: String, a: Array<out Any?>): String {
    var n = 0
    return HUECO.replace(f) { m ->
        val (idx, flags, ancho, prec, conv) = m.destructured
        if (conv == "%") return@replace "%"
        if (conv == "n") return@replace "\n"
        val v = a[if (idx.isNotEmpty()) idx.dropLast(1).toInt() - 1 else n++]
        val p = prec.drop(1).toIntOrNull()
        var neg = false
        var s = when (conv) {
            "d" -> { val x = (v as Number).toLong(); neg = x < 0; val t = (if (neg) x.toString().drop(1) else x.toString()); if (',' in flags) miles(t, l) else t }
            "f" -> {
                val x = (v as Number).toDouble()
                if (x.isNaN() || x.isInfinite()) x.toString() else { neg = x < 0 || (x == 0.0 && 1 / x < 0); decimales(abs(x), p ?: 6).let { t -> val e = t.substringBefore('.'); val d = t.substringAfter('.', ""); (if (',' in flags) miles(e, l) else e) + if (d.isEmpty()) "" else l.coma + d } }
            }
            "x", "X" -> { val t = when (v) { is Int -> v.toUInt().toString(16); is Byte -> v.toUByte().toString(16); else -> (v as Number).toLong().toULong().toString(16) }; if (conv == "X") t.uppercase() else t }
            "c" -> v.toString()
            "b" -> v.toString()
            "s", "S" -> v.toString().let { if (p != null) it.take(p) else it }.let { if (conv == "S") it.uppercase() else it }
            else -> error("Formato no admitido: ${m.value}")
        }
        val signo = if (neg) "-" else if ('+' in flags && conv in "df") "+" else ""
        val w = ancho.toIntOrNull() ?: 0
        if ('0' in flags) s = signo + s.padStart(w - signo.length, '0') else { s = signo + s; s = if ('-' in flags) s.padEnd(w) else s.padStart(w) }
        s
    }
}

private fun miles(t: String, l: Locale): String = t.reversed().chunked(3).joinToString(l.punto).reversed()

/** Redondeo «mitad hacia arriba» sobre el número tal como se escribe, igual que Java. */
private fun decimales(x: Double, d: Int): String {
    // El texto más corto que representa el número, sin exponente
    val t = plano(x); val e = t.substringBefore('.'); val f = t.substringAfter('.', "")
    if (f.length <= d) return if (d == 0) e else e + "." + f.padEnd(d, '0')
    val dig = StringBuilder(e + f.take(d)); if (f[d] >= '5') {
        var i = dig.length - 1
        while (i >= 0) { if (dig[i] == '9') { dig[i] = '0'; i-- } else { dig[i] = dig[i] + 1; break } }
        if (i < 0) dig.insert(0, '1')
    }
    val s = dig.toString(); return if (d == 0) s else s.dropLast(d) + "." + s.takeLast(d)
}

private fun plano(x: Double): String {
    val s = x.toString(); val k = s.indexOfFirst { it == 'E' || it == 'e' }; if (k < 0) return s
    val exp = s.substring(k + 1).toInt(); val m = s.substring(0, k); val e = m.substringBefore('.'); val f = m.substringAfter('.', "").let { if (it == "0") "" else it }
    return if (exp >= 0) { val t = e + f; if (f.length <= exp) t.padEnd(e.length + exp, '0') + ".0" else t.take(e.length + exp) + "." + t.drop(e.length + exp) }
    else "0." + "0".repeat(-exp - 1) + e + f
}
