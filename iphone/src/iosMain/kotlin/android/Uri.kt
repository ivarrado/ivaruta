@file:Suppress("CAST_NEVER_SUCCEEDS")
package android.net

import java.io.File
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.precomposedStringWithCanonicalMapping

/** Una dirección: de internet, de un archivo o de otra app («tel:», «geo:»). */
class Uri private constructor(private val s: String, internal val ns: NSURL? = null) {
    val scheme: String? get() = s.substringBefore(':', "").ifEmpty { null }?.takeIf { e -> e[0].isLetter() && e.all { it.isLetterOrDigit() || it in "+-." } }?.lowercase()
    private val sinEsquema get() = if (scheme != null) s.substringAfter(':') else s
    private val autoridad: String? get() = sinEsquema.takeIf { it.startsWith("//") }?.drop(2)?.takeWhile { it != '/' && it != '?' && it != '#' }
    val host: String? get() = autoridad?.substringAfterLast('@')?.substringBefore(':')?.ifEmpty { null }
    val path: String? get() = when { sinEsquema.startsWith("//") -> decode(sinEsquema.drop(2).dropWhile { it != '/' && it != '?' && it != '#' }.takeWhile { it != '?' && it != '#' }); sinEsquema.startsWith("/") -> decode(sinEsquema.takeWhile { it != '?' && it != '#' }); scheme == null -> decode(sinEsquema.takeWhile { it != '?' && it != '#' }); else -> null }
    val lastPathSegment: String? get() = path?.trimEnd('/')?.substringAfterLast('/')?.ifEmpty { null }
    val query: String? get() = s.substringBefore('#').substringAfter('?', "").ifEmpty { null }
    fun getQueryParameter(k: String): String? = query?.split('&')?.firstOrNull { decode(it.substringBefore('=')) == k }?.let { decode(it.substringAfter('=', "").replace('+', ' ')) }
    override fun toString() = s
    override fun equals(other: Any?) = other is Uri && other.s == s
    override fun hashCode() = s.hashCode()
    internal val url: NSURL? get() = ns ?: if (s.startsWith("/")) NSURL.fileURLWithPath(s) else NSURL.URLWithString(s)
    companion object {
        fun parse(s: String) = if (s.startsWith("file:")) Uri(s, NSURL.URLWithString(s)) else Uri(s)
        fun fromFile(f: File): Uri = Uri("file://" + f.path.split('/').joinToString("/") { encode(it) }, NSURL.fileURLWithPath(f.path))
        /** iOS da los nombres con las tildes separadas de su letra: se juntan, para que «Año» sea igual que el que se escribe */
        internal fun de(u: NSURL) = Uri(if (u.fileURL) "file://" + (u.path as NSString?)?.precomposedStringWithCanonicalMapping.orEmpty().split('/').joinToString("/") { encode(it) } else u.absoluteString ?: "", u)
        fun encode(t: String?): String = buildString { for (b in t.orEmpty().encodeToByteArray()) { val c = (b.toInt() and 255).toChar(); if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "_-!.~'()*") append(c) else append('%').append((b.toInt() and 255).toString(16).uppercase().padStart(2, '0')) } }
        fun decode(t: String): String {
            if ('%' !in t) return t
            val e = t.encodeToByteArray(); val o = ByteArray(e.size); var n = 0; var i = 0
            while (i < e.size) { val h = if (e[i] == '%'.code.toByte() && i + 2 < e.size) t.let { e.decodeToString(i + 1, i + 3).toIntOrNull(16) } else null; if (h != null) { o[n++] = h.toByte(); i += 3 } else o[n++] = e[i++] }
            return o.decodeToString(0, n)
        }
    }
}

/** Si hay conexión y cuándo cambia. */
class Network
class NetworkCapabilities internal constructor(private val si: Boolean) { fun hasCapability(c: Int) = si; companion object { const val NET_CAPABILITY_INTERNET = 12 } }
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
class ConnectivityManager {
    open class NetworkCallback { open fun onAvailable(network: Network) {}; open fun onLost(network: Network) {} }
    private val red = Network(); private var hay: Boolean? = null; private val oyen = ArrayList<NetworkCallback>()
    val activeNetwork: Network? get() = red
    /** Hasta que iOS contesta (unas décimas de segundo) se supone que sí la hay */
    fun getNetworkCapabilities(n: Network?) = NetworkCapabilities(hay ?: true)
    private val vigia = platform.Network.nw_path_monitor_create().also { m ->
        platform.Network.nw_path_monitor_set_queue(m, platform.darwin.dispatch_get_main_queue())
        platform.Network.nw_path_monitor_set_update_handler(m) { p ->
            val si = platform.Network.nw_path_get_status(p) == platform.Network.nw_path_status_satisfied; val antes = hay; hay = si
            if (antes != si) oyen.toList().forEach { if (si) { it.onAvailable(red) } else it.onLost(red) }
        }
        platform.Network.nw_path_monitor_start(m)
    }
    fun registerDefaultNetworkCallback(c: NetworkCallback) { oyen += c; hay?.let { if (it) c.onAvailable(red) else c.onLost(red) } }
}
