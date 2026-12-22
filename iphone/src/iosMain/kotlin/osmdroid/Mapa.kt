@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@file:Suppress("UNUSED_PARAMETER", "unused")
package org.osmdroid.views

import android.content.Context
import android.content.res.Resources
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.viewinterop.Vista
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asinh
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.tan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.osmdroid.events.MapListener
import org.osmdroid.tileprovider.MapTileProviderBase
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.modules.Teselas
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.ScaleBarOverlay
import org.osmdroid.views.overlay.TilesOverlay

class CustomZoomButtonsController { enum class Visibility { ALWAYS, NEVER, SHOW_AND_FADEOUT }; fun setVisibility(v: Visibility) {} }

/**
 * El mapa. Hace lo mismo que el osmdroid de Android (que no existe para iPhone) y se le habla igual:
 * teselas, líneas, marcadores, giro, inercia al soltar, pellizco y doble toque para acercar.
 */
class MapView(val context: Context) : Vista {
    val resources: Resources = context.resources; internal val dens = resources.displayMetrics.density
    val zoomController = CustomZoomButtonsController(); val controller = Control()
    val overlays: MutableList<Overlay> = ArrayList()
    val tileRequestCompleteHandler: Any? = null
    var tileProvider: MapTileProviderBase = MapTileProviderBasic(context, TileSourceFactory.MAPNIK); private set
    inner class Manager { val tilesOverlay = TilesOverlay(tileProvider, context) }
    val overlayManager = Manager()
    var isTilesScaledToDpi = true; var minZoomLevel = 0.0; var maxZoomLevel = 22.0
    /** Tamaño en px de la pantalla */
    var width = 0; private set
    var height = 0; private set
    val isLayoutOccurred get() = width > 0
    var zoomLevelDouble = 5.0; private set
    /** Centro del mapa, de 0 a 1 (proyección web de Mercator) */
    internal var cx = 0.5; internal var cy = 0.4
    internal val lat get() = latitud(cy)
    internal val mundo get() = 256.0 * dens * 2.0.pow(zoomLevelDouble)
    internal val pxCentroX get() = width / 2f; internal val pxCentroY get() = height / 2f
    var mapOrientation = 0f; set(v) { field = v; invalidate() }
    internal var bocadillo: Marker? = null

    private val version = mutableIntStateOf(0); private var ambito: CoroutineScope? = null; private var anima: Job? = null
    private val oyen = ArrayList<MapListener>(); private val alMedir = ArrayList<(MapView, Int, Int, Int, Int) -> Unit>(); private var toca: ((MapView, MotionEvent) -> Boolean)? = null; private var gestos = true

    fun setMultiTouchControls(si: Boolean) { gestos = si }
    fun setTileSource(s: ITileSource) { tileProvider.tileSource = s; invalidate() }
    fun addMapListener(l: MapListener) { oyen += l }
    fun addOnFirstLayoutListener(f: (MapView, Int, Int, Int, Int) -> Unit) { if (width > 0) f(this, 0, 0, width, height) else alMedir += f }
    fun setOnTouchListener(f: (MapView, MotionEvent) -> Boolean) { toca = f }
    fun performClick() = true
    fun performHapticFeedback(n: Int) = platform.UIKit.UIImpactFeedbackGenerator(platform.UIKit.UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium).impactOccurred()
    fun post(f: () -> Unit) { compat.luego(0, f) }
    fun invalidate() { version.intValue++ }
    fun onResume() {}; fun onPause() {}; fun onDetach() { anima?.cancel() }

    // ---- Cuentas ----
    private fun gira(x: Float, y: Float, g: Double): Pair<Double, Double> { val a = g / 180 * PI; return x * cos(a) - y * sin(a) to x * sin(a) + y * cos(a) }
    /** Dónde cae un sitio en la pantalla (px) */
    internal fun enPantalla(p: GeoPoint): Pair<Float, Float> { val m = mundo; val (a, b) = gira(((x(p.longitude) - cx) * m).toFloat(), ((y(p.latitude) - cy) * m).toFloat(), mapOrientation.toDouble()); return (a + width / 2f).toFloat() to (b + height / 2f).toFloat() }
    private fun mundoEn(px: Float, py: Float): Pair<Double, Double> { val (a, b) = gira(px - width / 2f, py - height / 2f, -mapOrientation.toDouble()); return cx + a / mundo to cy + b / mundo }
    internal fun sitio(px: Float, py: Float): GeoPoint { val (a, b) = mundoEn(px, py); return GeoPoint(latitud(b), longitud(a)) }
    /** Medio ancho y medio alto (px, en los ejes del mapa) de lo que hay que pintar */
    internal fun alcance(): Pair<Double, Double> { val a = abs(mapOrientation / 180 * PI); val w = width / 2.0; val h = height / 2.0; return w * abs(cos(a)) + h * abs(sin(a)) to w * abs(sin(a)) + h * abs(cos(a)) }
    val boundingBox: BoundingBox get() { val (w, h) = alcance(); return BoundingBox(latitud(cy - h / mundo), longitud(cx + w / mundo), latitud(cy + h / mundo), longitud(cx - w / mundo)) }

    private fun sinSalirse() { cx = cx.mod(1.0); val h = (height / 2.0 / mundo).coerceAtMost(0.5); cy = cy.coerceIn(h, 1 - h) }
    private fun avisa(zoom: Boolean) { invalidate(); oyen.forEach { if (zoom) it.onZoom(null) else it.onScroll(null) } }
    /** Cambia el zoom dejando quieto el punto [px], [py] de la pantalla */
    private fun acerca(z: Double, px: Float, py: Float) { val (a, b) = mundoEn(px, py); zoomLevelDouble = z.coerceIn(minZoomLevel, maxZoomLevel); val (c, d) = mundoEn(px, py); cx += a - c; cy += b - d; sinSalirse(); avisa(true) }
    fun zoomToBoundingBox(b: BoundingBox, animado: Boolean) {
        if (width == 0) return; val w = abs(x(b.lonEast) - x(b.lonWest)).coerceAtLeast(1e-9); val h = abs(y(b.latSouth) - y(b.latNorth)).coerceAtLeast(1e-9)
        zoomLevelDouble = log2(minOf(width / w, height / h) / (256.0 * dens)).coerceIn(minZoomLevel, maxZoomLevel); cx = (x(b.lonEast) + x(b.lonWest)) / 2; cy = (y(b.latSouth) + y(b.latNorth)) / 2; sinSalirse(); avisa(true)
    }

    inner class Control {
        fun setZoom(z: Double) { zoomLevelDouble = z.coerceIn(minZoomLevel, maxZoomLevel); avisa(true) }
        fun setCenter(p: GeoPoint) { cx = x(p.longitude); cy = y(p.latitude); avisa(false) }
        fun animateTo(p: GeoPoint) = animateTo(p, null, 500L, null)
        fun animateTo(p: GeoPoint, z: Double?, ms: Long?, giro: Float? = null) {
            val x1 = x(p.longitude); val y1 = y(p.latitude); val z1 = (z ?: zoomLevelDouble).coerceIn(minZoomLevel, maxZoomLevel); val dura = ms ?: 500L; val a = ambito
            if (a == null || width == 0) { cx = x1; cy = y1; zoomLevelDouble = z1; giro?.let { mapOrientation = it }; avisa(true); return }
            val x0 = cx; val y0 = cy; val z0 = zoomLevelDouble; val g0 = mapOrientation; val dg = giro?.let { ((it - g0) % 360 + 540) % 360 - 180 } ?: 0f
            // Muy lejos no se viaja: se vería pasar medio mundo a medio cargar
            if (hypot(x1 - x0, y1 - y0) * 256 * 2.0.pow(maxOf(z0, z1)) > 60_000) { cx = x1; cy = y1; zoomLevelDouble = z1; giro?.let { mapOrientation = it }; sinSalirse(); avisa(true); return }
            corre(dura) { t -> val k = 1 - (1 - t) * (1 - t)
                val zz = z0 + (z1 - z0) * k; zoomLevelDouble = zz
                // Con cambio de zoom, el recorrido se reparte según lo que se ve: si no, el destino pega un tirón al final
                val e = if (abs(z1 - z0) < 0.01) k else (2.0.pow(-z0) - 2.0.pow(-zz)) / (2.0.pow(-z0) - 2.0.pow(-z1))
                cx = x0 + (x1 - x0) * e; cy = y0 + (y1 - y0) * e; if (giro != null) mapOrientation = (g0 + dg * k).toFloat(); sinSalirse(); avisa(true) }
        }
        fun zoomIn(): Boolean { paso(1.0, width / 2f, height / 2f); return true }
        fun zoomOut(): Boolean { paso(-1.0, width / 2f, height / 2f); return true }
    }
    private var meta: Double? = null
    private fun paso(d: Double, px: Float, py: Float) {
        // Dos toques seguidos en el + acercan dos niveles
        val z0 = zoomLevelDouble; val z1 = ((meta?.takeIf { anima?.isActive == true } ?: z0) + d).coerceIn(minZoomLevel, maxZoomLevel); if (ambito == null) { acerca(z1, px, py); return }
        corre(260) { t -> acerca(z0 + (z1 - z0) * (1 - (1 - t) * (1 - t)), px, py) }; meta = z1
    }
    private fun corre(ms: Long, f: (Double) -> Unit) {
        anima?.cancel(); meta = null
        anima = ambito?.launch { var ini = 0L; while (true) { val t = withFrameNanos { n -> if (ini == 0L) ini = n; (n - ini) / 1e6 / ms }; f(t.coerceAtMost(1.0)); if (t >= 1) break } }
    }
    private fun lanza(vx: Float, vy: Float) {
        anima?.cancel(); meta = null
        anima = ambito?.launch { var ant = 0L; var a = vx.toDouble(); var b = vy.toDouble()
            while (hypot(a, b) > 25 * dens) { val dt = withFrameNanos { n -> val d = if (ant == 0L) 0.0 else (n - ant) / 1e9; ant = n; d.coerceAtMost(0.05) }; mueve((a * dt).toFloat(), (b * dt).toFloat()); val k = exp(-dt * 4.2); a *= k; b *= k } }
    }
    private fun mueve(dx: Float, dy: Float) { val (a, b) = gira(dx, dy, -mapOrientation.toDouble()); cx -= a / mundo; cy -= b / mundo; sinSalirse(); avisa(false) }

    // ---- Dedos ----
    private fun dedo(a: Int) { toca?.invoke(this, MotionEvent(a)) }
    private fun toqueSimple(p: Offset) { if (overlays.reversed().any { it.toque(p.x, p.y, this) }) return; if (bocadillo != null) { bocadillo = null; invalidate() } }

    private suspend fun PointerInputScope.gestosDelMapa(alc: CoroutineScope) {
        var ultimoToque: Offset? = null; var espera: Job? = null
        awaitEachGesture {
            val abajo = awaitFirstDown(requireUnconsumed = false); abajo.consume(); anima?.cancel(); meta = null; dedo(MotionEvent.ACTION_DOWN)
            val doble = espera?.isActive == true && ultimoToque?.let { (it - abajo.position).getDistance() < 48 * dens } == true
            if (doble) espera?.cancel()
            val slop = viewConfiguration.touchSlop; val v = VelocityTracker().apply { addPosition(abajo.uptimeMillis, abajo.position) }
            var movido = false; var varios = false; var arr: Marker? = null; var larga = false; var ultima = abajo.position; val inicio = abajo.uptimeMillis
            while (true) {
                val ev = if (!movido && !varios && !larga && !doble) try { withTimeout((viewConfiguration.longPressTimeoutMillis - (currentEvent.changes.firstOrNull()?.uptimeMillis ?: inicio) + inicio).coerceAtLeast(1)) { awaitPointerEvent() } } catch (e: PointerEventTimeoutCancellationException) {
                    larga = true; val k = overlays.reversed().firstOrNull { it is Marker && it.isDraggable && it.toca(ultima.x, ultima.y, this@MapView) } as Marker?
                    if (k != null) { arr = k; k.arrastra?.onMarkerDragStart(k) } else overlays.reversed().any { it.larga(ultima.x, ultima.y, this@MapView) }
                    continue
                } else awaitPointerEvent()
                val d = ev.changes.filter { it.pressed }
                if (d.isEmpty()) { ev.changes.forEach { it.consume() }; break }
                val q = arr
                if (q != null) { val p = d[0].position; ultima = p; val alto = q.icon?.getIntrinsicHeight() ?: 0
                    // El marcador va un poco por encima del dedo, para ver dónde se deja
                    q.position = sitio(p.x, p.y - alto * 0.6f); q.arrastra?.onMarkerDrag(q); invalidate(); d.forEach { it.consume() }; continue }
                if (larga) { d.forEach { it.consume() }; continue }
                if (d.size >= 2) {
                    varios = true; val a = d[0]; val b = d[1]; val ant = (a.previousPosition + b.previousPosition) / 2f; val ah = (a.position + b.position) / 2f
                    val l0 = (a.previousPosition - b.previousPosition).getDistance(); val l1 = (a.position - b.position).getDistance()
                    if (a.positionChanged() || b.positionChanged()) { mueve(ah.x - ant.x, ah.y - ant.y); if (l0 > 1 && l1 > 1) acerca(zoomLevelDouble + log2((l1 / l0).toDouble()), ah.x, ah.y); dedo(MotionEvent.ACTION_MOVE) }
                    d.forEach { it.consume() }; v.resetTracking(); continue
                }
                val p = d[0]; ultima = p.position
                if (varios) { if (p.positionChanged()) { val m = p.position - p.previousPosition; mueve(m.x, m.y) }; p.consume(); continue }
                v.addPosition(p.uptimeMillis, p.position)
                if (!movido && (p.position - abajo.position).getDistance() > slop) movido = true
                if (movido && p.positionChanged()) { val m = p.position - p.previousPosition; mueve(m.x, m.y); dedo(MotionEvent.ACTION_MOVE) }
                p.consume()
            }
            dedo(MotionEvent.ACTION_UP)
            val k = arr
            when {
                k != null -> { k.arrastra?.onMarkerDragEnd(k); invalidate() }
                larga || varios -> {}
                movido -> { val w = v.calculateVelocity(); if (hypot(w.x, w.y) > 200 * dens / 3) lanza(w.x, w.y) }
                doble -> { ultimoToque = null; paso(1.0, ultima.x, ultima.y) }
                else -> { ultimoToque = ultima; val p = ultima; espera = alc.launch { kotlinx.coroutines.delay(viewConfiguration.doubleTapTimeoutMillis); toqueSimple(p) } }
            }
        }
    }

    @Composable
    override fun Pinta(modifier: Modifier) {
        val a = rememberCoroutineScope(); DisposableEffect(Unit) { ambito = a; onDispose { anima?.cancel(); ambito = null } }
        val med = modifier.onSizeChanged { s -> val nueva = width == 0 && s.width > 0; width = s.width; height = s.height; if (nueva) { sinSalirse(); alMedir.toList().also { alMedir.clear() }.forEach { it(this, 0, 0, width, height) } }; invalidate() }
        Canvas(if (gestos) med.pointerInput(this) { gestosDelMapa(a) } else med) {
            version.intValue; Teselas.llegadas
            drawIntoCanvas { q ->
                val c = q.nativeCanvas; if (width == 0) return@drawIntoCanvas
                c.save(); c.clipRect(org.jetbrains.skia.Rect.makeWH(width.toFloat(), height.toFloat()))
                val fondo = overlayManager.tilesOverlay; c.drawRect(org.jetbrains.skia.Rect.makeWH(width.toFloat(), height.toFloat()), org.jetbrains.skia.Paint().apply { color = fondo.loadingBackgroundColor })
                c.save(); c.translate(width / 2f, height / 2f); if (mapOrientation != 0f) c.rotate(mapOrientation)
                fondo.pinta(c, this@MapView); overlays.forEach { it.pinta(c, this@MapView) }; c.restore()
                overlays.forEach { if (it is Marker) it.pintaDerecho(c, this@MapView) else if (it is ScaleBarOverlay) it.pintaFija(c, this@MapView) }
                c.restore()
            }
        }
    }

    companion object {
        internal fun x(lon: Double) = (lon + 180) / 360
        internal fun y(lat: Double) = (1 - asinh(tan(lat.coerceIn(-85.0511, 85.0511) / 180 * PI)) / PI) / 2
        internal fun latitud(y: Double) = atan(sinh(PI * (1 - 2 * y.coerceIn(0.0, 1.0)))) * 180 / PI
        internal fun longitud(x: Double) = x * 360 - 180
    }
}
