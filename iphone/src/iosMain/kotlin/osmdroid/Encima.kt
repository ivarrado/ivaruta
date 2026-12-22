@file:Suppress("UNUSED_PARAMETER", "unused")
package org.osmdroid.views.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.MapTileProviderBase
import org.osmdroid.tileprovider.modules.Teselas
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView

/** Algo que se pinta sobre el mapa y puede recibir toques. */
abstract class Overlay {
    /** [c] ya está girado con el mapa y tiene el (0,0) en el centro de la pantalla */
    internal abstract fun pinta(c: org.jetbrains.skia.Canvas, m: MapView)
    /** Un toque en ese punto de la pantalla (px). true si se lo queda */
    internal open fun toque(x: Float, y: Float, m: MapView) = false
    internal open fun larga(x: Float, y: Float, m: MapView) = false
    open fun onDetach(m: MapView) {}
}

/** Una capa de teselas: el mapa de fondo o una de las que van encima. */
class TilesOverlay(internal val p: MapTileProviderBase, c: Context) : Overlay() {
    var loadingBackgroundColor = 0; var loadingLineColor = 0
    private var filtro: android.graphics.ColorFilter? = null
    fun setColorFilter(f: android.graphics.ColorFilter?) { filtro = f }
    private val k = org.jetbrains.skia.Paint().apply { isAntiAlias = false }

    override fun pinta(c: org.jetbrains.skia.Canvas, m: MapView) {
        val s = p.tileSource; if (m.zoomLevelDouble < s.getMinimumZoomLevel() - 0.01) return
        val z = floor(m.zoomLevelDouble + 1e-6).toInt().coerceIn(s.getMinimumZoomLevel(), s.getMaximumZoomLevel()); val n = 1 shl z
        val lado = m.mundo / n; val cx = m.cx * m.mundo; val cy = m.cy * m.mundo; val r = m.alcance()
        k.colorFilter = filtro?.sk
        val girado = m.mapOrientation != 0f
        for (ty in floor((cy - r.second) / lado).toInt().coerceAtLeast(0)..floor((cy + r.second) / lado).toInt().coerceAtMost(n - 1)) for (tx in floor((cx - r.first) / lado).toInt()..floor((cx + r.first) / lado).toInt()) {
            val x = tx.mod(n)
            // Los bordes caen en píxeles enteros: si no, se ven rayas entre tesela y tesela
            fun e(v: Double) = if (girado) v.toFloat() else kotlin.math.round(v + m.pxCentroX).toFloat() - m.pxCentroX
            fun ey(v: Double) = if (girado) v.toFloat() else kotlin.math.round(v + m.pxCentroY).toFloat() - m.pxCentroY
            val d = Rect.makeLTRB(e(tx * lado - cx), ey(ty * lado - cy), e((tx + 1) * lado - cx), ey((ty + 1) * lado - cy))
            val i = Teselas.dame(s, p.propio, MapTileIndex.getTileIndex(z, x, ty))
            if (i != null) { c.drawImageRect(i, Rect.makeWH(i.width.toFloat(), i.height.toFloat()), d, SUAVE, k, true); continue }
            // Mientras llega: el trozo de una tesela más lejana, o las cuatro más cercanas
            var hecho = false
            for (b in 1..6) { val zz = z - b; if (zz < s.getMinimumZoomLevel()) break
                val g = Teselas.enMemoria(s, MapTileIndex.getTileIndex(zz, x shr b, ty shr b)) ?: continue; val t = g.width.toFloat() / (1 shl b); val u = (x and ((1 shl b) - 1)) * t; val v = (ty and ((1 shl b) - 1)) * t
                c.drawImageRect(g, Rect.makeXYWH(u, v, t, t), d, SUAVE, k, true); hecho = true; break }
            if (!hecho && z < s.getMaximumZoomLevel()) for (q in 0..3) { val g = Teselas.enMemoria(s, MapTileIndex.getTileIndex(z + 1, 2 * x + (q and 1), 2 * ty + (q shr 1))) ?: continue; val mw = d.width / 2; val mh = d.height / 2
                c.drawImageRect(g, Rect.makeWH(g.width.toFloat(), g.height.toFloat()), Rect.makeXYWH(d.left + (q and 1) * mw, d.top + (q shr 1) * mh, mw, mh), SUAVE, k, true) }
        }
    }
    private companion object { val SUAVE = FilterMipmap(FilterMode.LINEAR, MipmapMode.NONE) }
}

/** Una línea en el mapa. */
class Polyline(m: MapView) : Overlay() {
    // El de osmdroid ya viene puesto como línea; sin esto se rellenaría el recorrido
    val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }; var isGeodesic = false; var infoWindow: Any? = null
    private var xs = DoubleArray(0); private var ys = DoubleArray(0); private var n = 0
    private var hecha: org.jetbrains.skia.Path? = null; private var escala = 0.0; private var puntos = 0
    fun setPoints(l: List<GeoPoint>) { xs = DoubleArray(l.size) { MapView.x(l[it].longitude) }; ys = DoubleArray(l.size) { MapView.y(l[it].latitude) }; n = l.size; hecha = null }
    fun addPoint(g: GeoPoint) { if (n == xs.size) { xs = xs.copyOf(maxOf(64, n * 2)); ys = ys.copyOf(maxOf(64, n * 2)) }; xs[n] = MapView.x(g.longitude); ys[n] = MapView.y(g.latitude); n++; hecha = null }
    override fun pinta(c: org.jetbrains.skia.Canvas, m: MapView) {
        if (n < 2) return
        // El trazado solo se rehace al cambiar el zoom o los puntos; al mover el mapa basta con correrlo
        val p = hecha?.takeIf { escala == m.mundo } ?: org.jetbrains.skia.PathBuilder().apply {
            moveTo(0f, 0f); var ux = 0f; var uy = 0f
            for (i in 1 until n) { val x = ((xs[i] - xs[0]) * m.mundo).toFloat(); val y = ((ys[i] - ys[0]) * m.mundo).toFloat(); if (i < n - 1 && abs(x - ux) < 1f && abs(y - uy) < 1f) continue; lineTo(x, y); ux = x; uy = y }
        }.snapshot().also { hecha = it; escala = m.mundo }
        c.save(); c.translate(((xs[0] - m.cx) * m.mundo).toFloat(), ((ys[0] - m.cy) * m.mundo).toFloat()); c.drawPath(p, outlinePaint.sk); c.restore()
    }
}

class Marker(private val m: MapView) : Overlay() {
    var position = GeoPoint(0.0, 0.0); var title: String? = null; var icon: Drawable? = null; var isDraggable = false
    private var ax = ANCHOR_CENTER; private var ay = ANCHOR_CENTER; private var pulsa: ((Marker, MapView) -> Boolean)? = null; internal var arrastra: OnMarkerDragListener? = null
    private var conBocadillo = true
    fun setAnchor(x: Float, y: Float) { ax = x; ay = y }
    fun setInfoWindow(v: Any?) { conBocadillo = v != null }
    fun setOnMarkerClickListener(f: (Marker, MapView) -> Boolean) { pulsa = f }
    fun setOnMarkerDragListener(o: OnMarkerDragListener) { arrastra = o }
    interface OnMarkerDragListener { fun onMarkerDrag(k: Marker); fun onMarkerDragStart(k: Marker); fun onMarkerDragEnd(k: Marker) }

    private fun caja(m: MapView): Rect? { val d = icon ?: return null; val (x, y) = m.enPantalla(position); val w = d.getIntrinsicWidth(); val h = d.getIntrinsicHeight(); return Rect.makeXYWH(x - w * ax, y - h * ay, w.toFloat(), h.toFloat()) }
    /** [c] aquí NO está girado: los marcadores siempre se ven derechos */
    internal fun pintaDerecho(c: org.jetbrains.skia.Canvas, m: MapView) {
        val d = icon ?: return; val r = caja(m) ?: return
        if (r.right < 0 || r.bottom < 0 || r.left > m.width || r.top > m.height) return
        val i = dibujos.get(d) ?: run {
            val w = r.width.toInt(); val h = r.height.toInt(); val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888); d.setBounds(0, 0, w, h); d.draw(Canvas(b)); b.imagen().also { dibujos.put(d, it) }
        }
        c.drawImage(i, kotlin.math.round(r.left), kotlin.math.round(r.top))
        if (m.bocadillo === this) title?.takeIf { it.isNotEmpty() }?.let { bocadillo(c, it, (r.left + r.right) / 2, r.top, m.dens) }
    }
    private fun bocadillo(c: org.jetbrains.skia.Canvas, t: String, x: Float, y: Float, d: Float) {
        val l = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14 * d; color = 0xFF14211F.toInt(); textAlign = Paint.Align.CENTER }; val w = l.measureText(t) / 2 + 12 * d; val k = Canvas(c)
        val f = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; setShadowLayer(4 * d, 0f, d, 0x55000000) }; val r = android.graphics.RectF(x - w, y - 40 * d, x + w, y - 8 * d)
        k.drawRoundRect(android.graphics.RectF(r.left - d, r.top, r.right + d, r.bottom + 2 * d), 10 * d, 10 * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33000000 }); k.drawRoundRect(r, 9 * d, 9 * d, f); k.drawText(t, x, y - 19 * d, l)
    }
    override fun pinta(c: org.jetbrains.skia.Canvas, m: MapView) {}
    internal fun toca(x: Float, y: Float, m: MapView): Boolean { val r = caja(m) ?: return false; val g = 5 * m.dens; return x in r.left - g..r.right + g && y in r.top - g..r.bottom + g }
    override fun toque(x: Float, y: Float, m: MapView): Boolean {
        if (!toca(x, y, m)) return false; val f = pulsa
        if (f != null) return f(this, m)
        if (conBocadillo) { m.bocadillo = if (m.bocadillo === this) null else this; m.invalidate() }; return true
    }
    companion object {
        const val ANCHOR_CENTER = 0.5f; const val ANCHOR_BOTTOM = 1f; const val ANCHOR_TOP = 0f
        private val dibujos = android.util.LruCache<Drawable, Image>(300)
    }
}

class MapEventsOverlay(private val r: MapEventsReceiver) : Overlay() {
    override fun pinta(c: org.jetbrains.skia.Canvas, m: MapView) {}
    override fun toque(x: Float, y: Float, m: MapView) = r.singleTapConfirmedHelper(m.sitio(x, y))
    override fun larga(x: Float, y: Float, m: MapView) = r.longPressHelper(m.sitio(x, y))
}

/** La escala: una raya y cuánto mide. */
class ScaleBarOverlay(private val m: MapView) : Overlay() {
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10 * m.dens; textAlign = Paint.Align.CENTER }
    val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * m.dens }
    private var cm = 2.54f; private var dx = 0; private var dy = 0; private var abajo = false
    fun setMaxLength(c: Float) { cm = c }; fun setAlignBottom(si: Boolean) { abajo = si }; fun setAlignRight(si: Boolean) {}; fun setCentred(si: Boolean) {}; fun setScaleBarOffset(x: Int, y: Int) { dx = x; dy = y }
    override fun pinta(c: org.jetbrains.skia.Canvas, m: MapView) {}
    internal fun pintaFija(sk: org.jetbrains.skia.Canvas, m: MapView) {
        val c = Canvas(sk); val w = cm * 163 / 2.54f * m.dens
        val metros = w / m.mundo * 40_075_016.7 * kotlin.math.cos(m.lat / 180 * kotlin.math.PI)
        val t = if (metros >= 5000) "${(metros / 1000).toInt()} km" else if (metros >= 200) "${((metros / 100).toInt() / 10.0).toString().replace('.', ',')} km" else "${metros.toInt()} m"
        val x = dx.toFloat(); val y = if (abajo) m.height - dy.toFloat() else dy.toFloat(); val alto = 3 * m.dens
        val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5 * m.dens; color = 0x99FFFFFF.toInt() }
        for (k in listOf(halo, barPaint)) { c.drawLine(x, y, x + w, y, k); c.drawLine(x, y - barPaint.strokeWidth / 2, x, y + alto, k); c.drawLine(x + w, y - barPaint.strokeWidth / 2, x + w, y + alto, k) }
        c.drawText(t, x + w / 2, y - 4 * m.dens, textPaint)
    }
}
