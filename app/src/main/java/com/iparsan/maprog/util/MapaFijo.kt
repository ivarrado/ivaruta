package com.iparsan.maprog.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.ui.components.IgnNombres
import com.iparsan.maprog.ui.components.IgnOrto
import com.iparsan.maprog.ui.components.IgnTopo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.MapTileIndex
import java.util.concurrent.TimeUnit
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.min

/** Mapa quieto de una ruta, como imagen: para el PDF y para la postal que se comparte. */
class MapaFijo(val imagen: Bitmap, private val x0: Double, private val y0: Double, private val mundo: Double, val completo: Boolean) {
    fun x(lon: Double) = ((lon + 180) / 360 * mundo - x0).toFloat()
    fun y(lat: Double) = (Terreno.ty(lat, 0) * mundo - y0).toFloat()

    fun camino(p: List<TrackPt>) = Path().apply { p.forEachIndexed { i, q -> if (i == 0) moveTo(x(q.lon), y(q.lat)) else lineTo(x(q.lon), y(q.lat)) } }

    /** Dibuja la ruta con borde blanco y los puntos de salida y llegada. */
    fun ruta(p: List<TrackPt>, grosor: Float, color: Int = GRANADA) {
        val c = Canvas(imagen); val k = camino(p)
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
        t.color = Color.WHITE; t.strokeWidth = grosor * 1.8f; c.drawPath(k, t); t.color = color; t.strokeWidth = grosor; c.drawPath(k, t)
        fun punto(q: TrackPt, col: Int) {
            val r = grosor * 1.7f; val f = Paint(Paint.ANTI_ALIAS_FLAG); f.color = Color.WHITE; c.drawCircle(x(q.lon), y(q.lat), r * 1.35f, f); f.color = col; c.drawCircle(x(q.lon), y(q.lat), r, f)
        }
        punto(p.last(), 0xFF14211F.toInt()); punto(p.first(), 0xFF1C7C3C.toInt())
    }

    /** Metros que mide un píxel en el centro del mapa. */
    fun metrosPorPixel(lat: Double) = 40_075_016.0 * kotlin.math.cos(Math.toRadians(lat)) / mundo

    companion object {
        const val GRANADA = 0xFFC21858.toInt()
        private val http by lazy { OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build() }

        /**
         * [zona]: rectángulo de la imagen en el que tiene que caber la ruta (el resto se rellena con mapa).
         * Los niveles del mapa van de dos en dos veces: la imagen se estira lo justo para que la ruta llene su sitio.
         */
        suspend fun de(p: List<TrackPt>, ancho: Int, alto: Int, zona: RectF, foto: Boolean): MapaFijo = withContext(Dispatchers.IO) {
            val x = p.map { (it.lon + 180) / 360 }; val y = p.map { Terreno.ty(it.lat, 0) }
            val dx = maxOf(x.max() - x.min(), 1e-6); val dy = maxOf(y.max() - y.min(), 1e-6)
            val mundo = min(min(zona.width() / dx, zona.height() / dy), 256.0 * (1 shl 17))
            val z = floor(ln(mundo / 256) / ln(2.0) + 0.35).toInt().coerceIn(5, if (foto) 18 else 17)
            val x0 = (x.max() + x.min()) / 2 * mundo - zona.centerX(); val y0 = (y.max() + y.min()) / 2 * mundo - zona.centerY()
            val lado = mundo / (1 shl z); val bmp = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888); val c = Canvas(bmp); c.drawColor(0xFFE4E8E2.toInt())
            val suave = Paint(Paint.FILTER_BITMAP_FLAG); var faltan = 0
            val celdas = buildList { for (j in floor(y0 / lado).toInt()..floor((y0 + alto) / lado).toInt()) for (i in floor(x0 / lado).toInt()..floor((x0 + ancho) / lado).toInt()) add(i to j) }
            for (src in if (foto) listOf(IgnOrto, IgnNombres) else listOf<OnlineTileSourceBase>(IgnTopo)) celdas.chunked(8).forEach { grupo ->
                coroutineScope { grupo.map { (i, j) -> async { Triple(i, j, tesela(src, z, i, j)) } }.awaitAll() }.forEach { (i, j, b) ->
                    if (b == null) { if (src != IgnNombres) faltan++; return@forEach }
                    c.drawBitmap(b, null, RectF((i * lado - x0).toFloat(), (j * lado - y0).toFloat(), ((i + 1) * lado - x0 + 0.5).toFloat(), ((j + 1) * lado - y0 + 0.5).toFloat()), suave); b.recycle()
                }
            }
            MapaFijo(bmp, x0, y0, mundo, faltan <= celdas.size / 10)
        }

        private fun tesela(src: OnlineTileSourceBase, z: Int, x: Int, y: Int): Bitmap? = runCatching {
            http.newCall(Request.Builder().url(src.getTileURLString(MapTileIndex.getTileIndex(z, x, y))).header("User-Agent", MaprogApp.USER_AGENT).build()).execute().use { r ->
                if (!r.isSuccessful) null else r.body?.bytes()?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            }
        }.getOrNull()
    }
}
