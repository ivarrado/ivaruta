@file:Suppress("UNUSED_PARAMETER")
package android.util

import compat.Cerrojo
import org.xmlpull.v1.XmlPullParser

/** Guarda lo último que se ha usado y olvida lo más viejo. */
open class LruCache<K : Any, V : Any>(private val max: Int) {
    private val l = Cerrojo(); private val m = LinkedHashMap<K, V>(); private var suma = 0
    protected open fun sizeOf(key: K, value: V) = 1
    fun get(k: K): V? = l.con { m.remove(k)?.also { m[k] = it } }
    fun put(k: K, v: V): V? = l.con {
        val a = m.remove(k); if (a != null) suma -= sizeOf(k, a); m[k] = v; suma += sizeOf(k, v)
        val it = m.entries.iterator(); while (suma > max && it.hasNext()) { val e = it.next(); if (e.key == k) break; suma -= sizeOf(e.key, e.value); it.remove() }
        a
    }
    fun remove(k: K): V? = l.con { m.remove(k)?.also { suma -= sizeOf(k, it) } }
    fun evictAll() = l.con { m.clear(); suma = 0 }
    fun size() = l.con { suma }
}

object Base64 { const val DEFAULT = 0
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class) fun decode(s: String, f: Int): ByteArray = kotlin.io.encoding.Base64.Mime.decode(s) }

object Xml { fun newPullParser(): XmlPullParser = XmlPullParser() }
object Log { fun w(t: String, e: Throwable) = println("$t: $e"); fun w(t: String, m: String, e: Throwable? = null) = println("$t: $m ${e ?: ""}"); fun e(t: String, m: String, e: Throwable? = null) = w(t, m, e); fun d(t: String, m: String) = w(t, m); fun i(t: String, m: String) = w(t, m) }
