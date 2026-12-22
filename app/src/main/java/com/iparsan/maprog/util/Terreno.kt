package com.iparsan.maprog.util

import android.graphics.BitmapFactory
import android.util.LruCache
import com.iparsan.maprog.MaprogApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.tan

/** Altura del terreno en un punto, o null si no se sabe. */
fun interface Relieve { fun altura(lat: Double, lon: Double): Double? }

/**
 * Relieve de toda la Tierra en teselas («Terrain Tiles», datos abiertos en Amazon S3, con el modelo del IGN en España).
 * Con él se dibujan las cimas que se ven, las zonas de mucha pendiente y la altura de las rutas planificadas.
 * Las teselas se guardan en el móvil: donde ya se ha estado, funciona sin conexión.
 */
object Terreno {
    private const val ORIGEN = "https://elevation-tiles-prod.s3.amazonaws.com/terrarium"
    private val http by lazy { OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build() }
    private val permisos = Semaphore(6)
    /** Cuartos de metro: en un Short caben alturas de hasta 8.191 m. 128 kB por tesela. */
    private val memoria = LruCache<Long, ShortArray>(96)
    private fun carpeta() = File(MaprogApp.instance.filesDir, "terreno")

    fun clave(z: Int, x: Int, y: Int) = z.toLong() shl 48 or (x.toLong() shl 24) or y.toLong()
    fun tx(lon: Double, z: Int) = (lon + 180) / 360 * (1 shl z)
    fun ty(lat: Double, z: Int) = (1 - asinh(tan(Math.toRadians(lat))) / PI) / 2 * (1 shl z)

    /** Tesela ya cargada en memoria o guardada en el móvil. No usa la red. */
    fun local(z: Int, x: Int, y: Int): ShortArray? {
        val k = clave(z, x, y); memoria.get(k)?.let { return it }
        val f = File(carpeta(), "$z/$x/$y.png"); if (!f.exists()) return null
        return runCatching { decodifica(f.readBytes()) }.getOrNull()?.also { memoria.put(k, it) }
    }

    suspend fun carga(z: Int, x: Int, y: Int): ShortArray? = local(z, x, y) ?: withContext(Dispatchers.IO) {
        permisos.withPermit {
            runCatching {
                http.newCall(Request.Builder().url("$ORIGEN/$z/$x/$y.png").header("User-Agent", MaprogApp.USER_AGENT).build()).execute().use { r ->
                    val b = r.body?.bytes()
                    if (!r.isSuccessful || b == null) null else {
                        val d = decodifica(b)
                        val f = File(carpeta(), "$z/$x/$y.png"); f.parentFile?.mkdirs()
                        val tmp = File(f.path + ".tmp"); tmp.writeBytes(b); tmp.renameTo(f)
                        memoria.put(clave(z, x, y), d); d
                    }
                }
            }.getOrNull()
        }
    }

    fun decodifica(png: ByteArray): ShortArray {
        val bmp = BitmapFactory.decodeByteArray(png, 0, png.size) ?: error("Tesela de relieve ilegible")
        val px = IntArray(256 * 256); bmp.getPixels(px, 0, 256, 0, 0, 256, 256); bmp.recycle()
        return ShortArray(px.size) { i ->
            val c = px[i]; val m = ((c shr 16 and 255) * 256 + (c shr 8 and 255) + (c and 255) / 256.0) - 32768
            (m * 4).coerceIn(-2000.0, 32767.0).toInt().toShort()
        }
    }

    /** Carga las teselas que cubren un círculo alrededor de un punto y devuelve el relieve de esa zona. */
    suspend fun zona(lat: Double, lon: Double, radioM: Double, z: Int, progreso: (Int, Int) -> Unit = { _, _ -> }): Mosaico {
        val g = radioM / 111_195.0; val gx = g / kotlin.math.cos(Math.toRadians(lat))
        return caja(lat - g, lon - gx, lat + g, lon + gx, z, progreso)
    }

    suspend fun caja(sur: Double, oeste: Double, norte: Double, este: Double, z: Int, progreso: (Int, Int) -> Unit = { _, _ -> }): Mosaico {
        val x0 = floor(tx(oeste, z)).toInt(); val x1 = floor(tx(este, z)).toInt()
        val y0 = floor(ty(norte, z)).toInt(); val y1 = floor(ty(sur, z)).toInt()
        val nx = x1 - x0 + 1; val ny = y1 - y0 + 1; var hechas = 0
        val t = coroutineScope {
            (0 until nx * ny).map { i -> async { carga(z, x0 + i % nx, y0 + i / nx).also { hechas++; progreso(hechas, nx * ny) } } }.awaitAll()
        }
        return Mosaico(z, x0, y0, nx, ny, t.toTypedArray())
    }

    /** Pone la altura del terreno a una lista de puntos. Los que no se saben se quedan como estaban. */
    suspend fun conAltura(p: List<TrackPt>, z: Int = 13): List<TrackPt> {
        if (p.isEmpty()) return p
        val m = caja(p.minOf { it.lat }, p.minOf { it.lon }, p.maxOf { it.lat }, p.maxOf { it.lon }, z)
        return p.map { q -> m.altura(q.lat, q.lon)?.let { q.copy(ele = it) } ?: q }
    }

    fun bytes(): Long = carpeta().walkTopDown().filter { it.isFile }.sumOf { it.length() }
    fun borra() { memoria.evictAll(); carpeta().deleteRecursively() }
}

/** Varias teselas juntas. La altura se interpola entre los cuatro píxeles de alrededor. */
class Mosaico(private val z: Int, private val x0: Int, private val y0: Int, private val nx: Int, private val ny: Int, private val t: Array<ShortArray?>) : Relieve {
    val completo: Boolean get() = t.all { it != null }
    val vacio: Boolean get() = t.all { it == null }

    private fun px(x: Int, y: Int): Double? {
        if (x < 0 || y < 0) return null
        val i = x shr 8; val j = y shr 8
        if (i >= nx || j >= ny) return null
        return t[j * nx + i]?.let { it[(y and 255) * 256 + (x and 255)] / 4.0 }
    }

    override fun altura(lat: Double, lon: Double): Double? {
        val fx = (Terreno.tx(lon, z) - x0) * 256 - 0.5; val fy = (Terreno.ty(lat, z) - y0) * 256 - 0.5
        val ix = floor(fx).toInt(); val iy = floor(fy).toInt(); val a = fx - ix; val b = fy - iy
        val p = px(ix, iy); val q = px(ix + 1, iy); val r = px(ix, iy + 1); val s = px(ix + 1, iy + 1)
        if (p == null || q == null || r == null || s == null) return px(floor(fx + 0.5).toInt(), floor(fy + 0.5).toInt())
        return (p * (1 - a) + q * a) * (1 - b) + (r * (1 - a) + s * a) * b
    }
}
