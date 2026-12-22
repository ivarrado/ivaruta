@file:Suppress("UNUSED_PARAMETER", "unused")
package org.osmdroid.tileprovider.modules

import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.iparsan.maprog.MaprogApp
import compat.Cerrojo
import compat.IO
import compat.System
import compat.enPantalla
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.skia.Image
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.MapTileIndex

abstract class MapTileModuleProviderBase(hilos: Int, cola: Int) {
    abstract inner class TileLoader { abstract fun loadTile(i: Long): Drawable? }
    protected abstract fun getName(): String
    protected abstract fun getThreadGroupName(): String
    abstract fun getUsesDataConnection(): Boolean
    abstract fun getMinimumZoomLevel(): Int
    abstract fun getMaximumZoomLevel(): Int
    abstract fun setTileSource(s: ITileSource?)
    abstract fun getTileLoader(): TileLoader
}

/** Los mapas guardados en el móvil, un archivo por tesela. La fecha del archivo es la de caducidad. */
class SqlTileWriter {
    private fun f(s: String, i: Long) = File(raiz, "$s/${MapTileIndex.getZoom(i)}/${MapTileIndex.getX(i)}/${MapTileIndex.getY(i)}")
    fun exists(s: ITileSource, i: Long) = f(s.name(), i).exists()
    fun saveFile(s: ITileSource, i: Long, e: InputStream, caduca: Long?): Boolean = guarda(s.name(), i, e.readBytes(), caduca)
    internal fun guarda(s: String, i: Long, b: ByteArray, caduca: Long?): Boolean {
        val a = f(s, i); a.parentFile?.mkdirs(); val t = File(a.path + ".tmp")
        return runCatching { t.writeBytes(b); t.setLastModified(caduca ?: (System.currentTimeMillis() + MES)); t.renameTo(a) }.getOrDefault(false)
    }
    /** Lo guardado y si ya ha caducado */
    internal fun lee(s: String, i: Long): Pair<ByteArray, Boolean>? { val a = f(s, i); return runCatching { a.readBytes() to (a.lastModified() < System.currentTimeMillis()) }.getOrNull() }
    fun purgeCache(s: String): Boolean = File(raiz, s).deleteRecursively()
    companion object {
        private const val MES = 30L * 24 * 3600 * 1000
        internal val raiz by lazy { File(MaprogApp.instance.filesDir, "teselas") }
        /** Si ocupa demasiado, se borra lo que antes caduca: los mapas descargados a propósito valen un año y son los últimos en irse. */
        fun recorta() {
            val c = Configuration.getInstance(); val l = raiz.walkTopDown().filter { it.isFile }.map { Triple(it, it.length(), it.lastModified()) }.toList(); var n = l.sumOf { it.second }
            if (n > c.tileFileSystemCacheMaxBytes) for ((f, b, _) in l.sortedBy { it.third }) { if (n <= c.tileFileSystemCacheTrimBytes) break; if (f.delete()) n -= b }
        }
    }
}

/** Teselas en memoria y las que están de camino. Lo comparten todos los mapas de la app. */
internal object Teselas {
    private data class Clave(val s: String, val i: Long)
    private class Encargo(val k: Clave, val s: ITileSource, val m: MapTileModuleProviderBase?)
    /** Sube cada vez que llega una: los mapas que la leen se vuelven a pintar */
    var llegadas by mutableIntStateOf(0); private set
    private val memoria = object : android.util.LruCache<Clave, Image>(140 * 1024 * 1024) { override fun sizeOf(key: Clave, value: Image) = value.width * value.height * 4 }
    private val l = Cerrojo(); private val cola = LinkedHashMap<Clave, Encargo>(); private val curso = HashSet<Clave>(); private val falla = HashMap<Clave, Long>(); private val porFuente = HashMap<String, Int>()
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO); private val disco = SqlTileWriter()
    private val http by lazy { OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build() }

    fun enMemoria(s: ITileSource, i: Long): Image? = memoria.get(Clave(s.name(), i))
    /** El servidor de OpenStreetMap pide que no se le hagan más de dos descargas a la vez */
    private fun tope(s: String) = if (s == "Mapnik") 2 else if (s == "Pendientes") 2 else 6

    /** La tesela, si ya está. Si no, se encarga: las últimas pedidas van primero, que son las que se están viendo. */
    fun dame(s: ITileSource, m: MapTileModuleProviderBase?, i: Long): Image? {
        val k = Clave(s.name(), i); memoria.get(k)?.let { return it }
        l.con {
            if (k in curso) return@con; val f = falla[k]; if (f != null && System.currentTimeMillis() - f < 15_000) return@con
            cola.remove(k); cola[k] = Encargo(k, s, m); if (cola.size > 160) cola.remove(cola.keys.first())
        }
        arranca(); return null
    }
    private fun arranca() {
        while (true) {
            val e = l.con { cola.values.reversed().firstOrNull { (porFuente[it.k.s] ?: 0) < tope(it.k.s) }?.also { cola.remove(it.k); curso += it.k; porFuente[it.k.s] = (porFuente[it.k.s] ?: 0) + 1 } } ?: return
            ambito.launch {
                val img = runCatching { trae(e) }.getOrNull()
                if (img != null) memoria.put(e.k, img)
                l.con { curso -= e.k; porFuente[e.k.s] = porFuente.getValue(e.k.s) - 1; if (img == null) falla[e.k] = System.currentTimeMillis() else falla.remove(e.k) }
                if (img != null) enPantalla { llegadas++ }
                arranca()
            }
        }
    }
    private fun trae(e: Encargo): Image? {
        e.m?.let { return (it.getTileLoader().loadTile(e.k.i) as? BitmapDrawable)?.bitmap?.imagen() }
        val g = disco.lee(e.k.s, e.k.i); val vieja = g?.first?.let { runCatching { abre(it) }.getOrNull() }
        if (vieja != null && !g.second) return vieja
        val b = runCatching { baja(e.s as OnlineTileSourceBase, e.k.i) }.getOrNull() ?: return vieja
        val nueva = runCatching { abre(b) }.getOrNull() ?: return vieja
        disco.guarda(e.k.s, e.k.i, b, null); return nueva
    }
    /** Se descomprime ya, en el hilo de fondo, para que el mapa no dé tirones al pintarla. */
    private fun abre(b: ByteArray): Image = BitmapFactory.decodeByteArray(b, 0, b.size)?.imagen() ?: error("Tesela ilegible")
    private fun baja(s: OnlineTileSourceBase, i: Long): ByteArray? = http.newCall(Request.Builder().url(s.getTileURLString(i)).header("User-Agent", Configuration.getInstance().userAgentValue).build()).execute().use { r -> if (r.isSuccessful) r.body?.bytes()?.takeIf { it.isNotEmpty() } else null }
}
