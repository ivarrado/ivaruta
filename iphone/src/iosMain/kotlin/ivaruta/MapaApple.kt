@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
@file:Suppress("PARAMETER_NAME_CHANGED_ON_OVERRIDE")
package com.iparsan.maprog.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import com.google.android.gms.maps.GoogleMap
import com.iparsan.maprog.ui.theme.esOscuro
import com.iparsan.maprog.util.TrackPt
import compat.nsData
import java.io.ByteArrayOutputStream
import kotlin.math.log2
import kotlin.math.pow
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.useContents
import com.iparsan.maprog.ui.components.Pinceles.MUNDO
import com.iparsan.maprog.ui.components.Pinceles.color
import com.iparsan.maprog.ui.components.Pinceles.imagen
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import platform.CoreGraphics.CGLineCap
import platform.CoreGraphics.CGLineJoin
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.CoreLocation.CLLocationCoordinate2D
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.Foundation.NSSelectorFromString
import platform.MapKit.*
import platform.UIKit.UIColor
import platform.UIKit.UIEdgeInsetsMake
import platform.UIKit.UIGestureRecognizer
import platform.UIKit.UIGestureRecognizerDelegateProtocol
import platform.UIKit.UIGestureRecognizerStateBegan
import platform.UIKit.UIGestureRecognizerStateChanged
import platform.UIKit.UIGestureRecognizerStateEnded
import platform.UIKit.UIImage
import platform.UIKit.UILongPressGestureRecognizer
import platform.UIKit.UITapGestureRecognizer
import platform.UIKit.UITouch
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIView
import platform.UIKit.accessibilityElementsHidden
import platform.darwin.NSObject

/** En el iPhone, el sitio de los mapas de Google lo ocupan los de Apple: van con el móvil, son gratis y no piden clave. */
object GoogleMaps { @Suppress("UNUSED_PARAMETER") fun available(context: Context) = true }

/** Mapa de Apple con la misma interfaz que los demás: líneas, marcadores, tu posición, ajuste a la ruta y aviso al mover el mapa. */
@Composable
internal fun GoogleMapView(
    modifier: Modifier, mapType: Int, lines: List<MapLine>, pins: List<MapPin>, myLat: Double?, myLon: Double?, yo: Marca?, giro: Double?,
    fitTo: List<TrackPt>?, follow: Boolean, showCompass: Boolean, interactivo: Boolean, initialCenter: GeoPoint, initialZoom: Double,
    onMapMoved: ((BoundingBox, Double) -> Unit)?, onArrastre: (() -> Unit)?, onToque: ((Double, Double) -> Unit)?, onPulsacion: ((Double, Double) -> Unit)?,
) {
    val m = remember { MapaApple(interactivo, initialCenter, initialZoom) }
    val oscuro = esOscuro()
    m.alMover = onMapMoved; m.alArrastrar = onArrastre; m.alTocar = onToque; m.alPulsar = onPulsacion
    DisposableEffect(m) { m.engancha(); onDispose { m.suelta() } }
    UIKitView(
        factory = { m.vista }, modifier = modifier.clipToBounds(),
        update = { m.pinta(mapType, oscuro, lines, pins, myLat, myLon, yo, giro, fitTo, follow) },
        properties = UIKitInteropProperties(interactionMode = if (interactivo) UIKitInteropInteractionMode.NonCooperative else null, isNativeAccessibilityEnabled = false),
    )
}

private class Chincheta(var pin: MapPin?, var marca: Marca) : MKPointAnnotation()
/** La vista avisa al cambiar de tamaño: hasta entonces no se puede encuadrar nada. */
private class VistaMapa(val alMedir: () -> Unit) : MKMapView(CGRectMake(0.0, 0.0, 0.0, 0.0)) { private var ancho = 0.0; override fun layoutSubviews() { super.layoutSubviews(); val w = bounds.useContents { size.width }; if (w > 0 && w != ancho) { ancho = w; alMedir() } } }

private class MapaApple(private val interactivo: Boolean, private val inicio: GeoPoint, private val zoomInicial: Double) : NSObject(), MKMapViewDelegateProtocol, UIGestureRecognizerDelegateProtocol {
    var alMover: ((BoundingBox, Double) -> Unit)? = null; var alArrastrar: (() -> Unit)? = null; var alTocar: ((Double, Double) -> Unit)? = null; var alPulsar: ((Double, Double) -> Unit)? = null
    private var listo = false; private val espera = ArrayList<() -> Unit>()
    val vista: MKMapView = VistaMapa { mide() }
    private fun mide() { if (listo) return; listo = true; pon(inicio.latitude, inicio.longitude, zoomInicial, false); espera.toList().forEach { it() }; espera.clear(); avisa(); compat.App.apunta("mapa de Apple: zoom ${zoom()}, pedido $zoomInicial") }
    private fun cuando(f: () -> Unit) { if (listo) f() else espera += f }
    private val dentro: () -> Unit = { pon(null, null, zoom() + 1, true) }

    init {
        vista.delegate = this; vista.showsCompass = false; vista.showsScale = interactivo; vista.pitchEnabled = false
        if (!interactivo) { vista.scrollEnabled = false; vista.zoomEnabled = false; vista.rotateEnabled = false; vista.userInteractionEnabled = false }
        else {
            vista.addGestureRecognizer(UITapGestureRecognizer(target = this, action = NSSelectorFromString("toca:")).apply { delegate = this@MapaApple })
            vista.addGestureRecognizer(UILongPressGestureRecognizer(target = this, action = NSSelectorFromString("pulsa:")).apply { delegate = this@MapaApple })
        }
    }
    fun engancha() { if (interactivo) MapZoom.attach(dentro, { pon(null, null, zoom() - 1, true) }, { vista.setCamera((vista.camera.copy() as MKMapCamera).apply { heading = 0.0 }, true) }) { f -> cuando { val (w, h) = vista.bounds.useContents { size.width to size.height }; f(w, h)?.let { pon(it.lat, it.lon, it.zoom, true) } } } }
    fun suelta() { MapZoom.detach(dentro); vista.delegate = null; vista.removeAnnotations(vista.annotations); vista.removeOverlays(vista.overlays)
        vista.accessibilityElementsHidden = true; vista.removeFromSuperview() } // con VoiceOver, MapKit sigue repasando los rótulos un momento después de cerrar el mapa, y al subir hasta la vista de Compose, ya borrada, cerraba la app

    // ---- Zoom como el de los otros mapas: a nivel 0 el mundo mide 256 puntos ----
    private fun zoom(): Double {
        val (w, h) = vista.bounds.useContents { size.width to size.height }; if (w <= 0) return zoomInicial
        fun p(x: Double) = MKMapPointForCoordinate(vista.convertPoint(CGPointMake(x, h / 2), toCoordinateFromView = vista)).useContents { this.x to this.y }
        val a = p(w / 2 - 40); val b = p(w / 2 + 40); val d = kotlin.math.hypot(b.first - a.first, b.second - a.second); return log2(MUNDO * 80 / d / 256)
    }
    private fun pon(lat: Double?, lon: Double?, z: Double, animado: Boolean) {
        val (w, h) = vista.bounds.useContents { size.width to size.height }; val c = if (lat != null && lon != null) CLLocationCoordinate2DMake(lat, lon) else vista.centerCoordinate
        if (vista.camera.heading != 0.0 && lat == null) { vista.setCamera((vista.camera.copy() as MKMapCamera).apply { centerCoordinateDistance *= 2.0.pow(zoom() - z) }, animado); return }
        val k = MUNDO / (256 * 2.0.pow(z.coerceIn(2.0, 20.0))); MKMapPointForCoordinate(c).useContents { vista.setVisibleMapRect(MKMapRectMake(x - w * k / 2, y - h * k / 2, w * k, h * k), animado) }
    }

    // ---- Lo que se pinta ----
    /** El aspecto de cada línea se busca por el título que se le pone: iOS devuelve la misma línea en otro envoltorio, y con «===» no se reconocía y no se pintaba. */
    private class Trazo(val l: MKPolyline, val color: Int, val ancho: Double, val rayas: Boolean) { val clave = "linea-${numero++}"; init { l.setTitle(clave) }; private companion object { var numero = 0 } }
    private var lineas: List<MapLine> = emptyList(); private var trazos: List<Trazo> = emptyList(); private val marcas = LinkedHashMap<List<Any>, Chincheta>(); private var aqui: Chincheta? = null
    private var centrado: Pair<Double, Double>? = null; private var giro: Double? = null; private var encuadrada: List<TrackPt>? = null; private var tipo = -1; private var oscuro: Boolean? = null

    fun pinta(t: Int, osc: Boolean, ls: List<MapLine>, ps: List<MapPin>, la: Double?, lo: Double?, yo: Marca?, g: Double?, fit: List<TrackPt>?, sigue: Boolean) {
        if (tipo != t) { tipo = t; vista.preferredConfiguration = when (t) {
            GoogleMap.MAP_TYPE_HYBRID -> MKHybridMapConfiguration(elevationStyle = MKMapElevationStyleFlat)
            GoogleMap.MAP_TYPE_TERRAIN -> MKStandardMapConfiguration(elevationStyle = MKMapElevationStyleRealistic, emphasisStyle = MKStandardMapEmphasisStyleMuted).apply { pointOfInterestFilter = MKPointOfInterestFilter.filterExcludingAllCategories() }
            else -> MKStandardMapConfiguration(elevationStyle = MKMapElevationStyleFlat) } }
        if (oscuro != osc) { oscuro = osc; vista.overrideUserInterfaceStyle = if (osc) UIUserInterfaceStyle.UIUserInterfaceStyleDark else UIUserInterfaceStyle.UIUserInterfaceStyleLight }
        val nuevas = ls.filter { it.points.size >= 2 }
        if (nuevas != lineas) { val antes = trazos.map { it.l }; lineas = nuevas
            trazos = nuevas.flatMap { l -> val p = poli(l.points); val q = poli(l.points); listOf(Trazo(p, l.borde, l.width + 3.0, false), Trazo(q, l.color, l.width.toDouble(), l.discontinua)) }
            trazos.forEach { vista.addOverlay(it.l, MKOverlayLevelAboveLabels) }; antes.forEach { vista.removeOverlay(it) } }
        val quiero = LinkedHashMap<List<Any>, MapPin>(); ps.forEach { quiero[listOf(it.lat, it.lon, it.marca, it.title)] = it }
        marcas.keys.filter { it !in quiero }.forEach { k -> marcas.remove(k)?.let { vista.removeAnnotation(it) } }
        quiero.entries.forEachIndexed { i, (k, p) -> val a = marcas[k]; if (a != null) { a.pin = p; (vista.viewForAnnotation(a))?.zPriority = 500f + i } else { val n = Chincheta(p, p.marca).apply { setCoordinate(CLLocationCoordinate2DMake(p.lat, p.lon)); setTitle(p.title) }; marcas[k] = n; vista.addAnnotation(n) } }
        if (la != null && lo != null && yo != null) {
            val c = CLLocationCoordinate2DMake(la, lo); val a = aqui
            if (a == null) aqui = Chincheta(null, yo).apply { setCoordinate(c); setTitle("Tú") }.also { vista.addAnnotation(it) } else { a.setCoordinate(c); if (a.marca != yo) { a.marca = yo; vista.viewForAnnotation(a)?.image = imagen(yo) } }
            val gira = giro != g; giro = g
            if (!sigue) centrado = null else if (gira || centrado != la to lo) { centrado = la to lo; cuando { if (gira || vista.camera.heading != 0.0) vista.setCamera((vista.camera.copy() as MKMapCamera).apply { centerCoordinate = c; heading = g ?: 0.0 }, true) else vista.setCenterCoordinate(c, true) } }
        } else { aqui?.let { vista.removeAnnotation(it) }; aqui = null }
        if (fit != null && fit.size >= 2 && encuadrada !== fit) { encuadrada = fit; cuando { vista.setVisibleMapRect(poli(fit).boundingMapRect, UIEdgeInsetsMake(48.0, 48.0, 48.0, 48.0), false) } }
    }
    private fun poli(p: List<TrackPt>): MKPolyline = memScoped { val a = allocArray<CLLocationCoordinate2D>(p.size); p.forEachIndexed { i, q -> a[i].latitude = q.lat; a[i].longitude = q.lon }; MKPolyline.polylineWithCoordinates(a, p.size.toULong()) }

    override fun mapView(mapView: MKMapView, rendererForOverlay: MKOverlayProtocol): MKOverlayRenderer {
        val linea = rendererForOverlay as? MKPolyline ?: return MKOverlayRenderer(rendererForOverlay)
        val t = trazos.firstOrNull { it.clave == linea.title } ?: return MKPolylineRenderer(linea).apply { strokeColor = color(0xFFC21858.toInt()); lineWidth = 5.0 }
        return MKPolylineRenderer(t.l).apply { strokeColor = color(t.color); lineWidth = t.ancho; lineCap = CGLineCap.kCGLineCapRound; lineJoin = CGLineJoin.kCGLineJoinRound; if (t.rayas) lineDashPattern = listOf(7, 9) }
    }
    @ObjCSignatureOverride override fun mapView(mapView: MKMapView, viewForAnnotation: MKAnnotationProtocol): MKAnnotationView? {
        val a = viewForAnnotation as? Chincheta ?: return null
        return (mapView.dequeueReusableAnnotationViewWithIdentifier("i") ?: MKAnnotationView(a, "i")).apply {
            annotation = a; val i = imagen(a.marca); image = i; canShowCallout = a.pin != null && a.pin?.onClick == null; draggable = a.pin?.onMueve != null
            centerOffset = CGPointMake(0.0, if (a.marca is Marca.Gota) -i.size.useContents { height } / 2 else 0.0)
            zPriority = if (a.pin == null) 999f else 500f + marcas.values.indexOf(a); collisionMode = MKAnnotationViewCollisionMode.MKAnnotationViewCollisionModeNone; displayPriority = 1000f; enabled = a.pin != null
        }
    }
    @ObjCSignatureOverride override fun mapView(mapView: MKMapView, didSelectAnnotationView: MKAnnotationView) { val a = didSelectAnnotationView.annotation as? Chincheta ?: return; val f = a.pin?.onClick ?: return; mapView.deselectAnnotation(a, false); f() }
    override fun mapView(mapView: MKMapView, annotationView: MKAnnotationView, didChangeDragState: ULong, fromOldState: ULong) {
        if (didChangeDragState == MKAnnotationViewDragStateEnding || didChangeDragState == MKAnnotationViewDragStateCanceling) {
            annotationView.setDragState(MKAnnotationViewDragStateNone, true); val a = annotationView.annotation as? Chincheta ?: return; val p = a.pin ?: return; val (la, lo) = a.coordinate.useContents { latitude to longitude }
            // Vuelve a su sitio hasta que se sepa el camino: si no lo hay, el punto no se mueve
            a.setCoordinate(CLLocationCoordinate2DMake(p.lat, p.lon)); if (didChangeDragState == MKAnnotationViewDragStateEnding) p.onMueve?.invoke(la, lo)
        }
    }
    @ObjCSignatureOverride override fun mapView(mapView: MKMapView, regionWillChangeAnimated: Boolean) {
        val gesto = (mapView.subviews.firstOrNull() as? UIView)?.gestureRecognizers?.any { (it as UIGestureRecognizer).state.let { s -> s == UIGestureRecognizerStateBegan || s == UIGestureRecognizerStateChanged || s == UIGestureRecognizerStateEnded } } == true
        if (gesto) alArrastrar?.invoke()
    }
    @ObjCSignatureOverride override fun mapView(mapView: MKMapView, regionDidChangeAnimated: Boolean) = avisa()
    override fun mapViewDidChangeVisibleRegion(mapView: MKMapView) { if (interactivo && MapZoom.zoomIn === dentro) MapZoom.giro = mapView.camera.heading.toFloat() }
    private fun avisa() { if (!listo) return; val f = alMover ?: return; vista.region.useContents { f(BoundingBox(center.latitude + span.latitudeDelta / 2, center.longitude + span.longitudeDelta / 2, center.latitude - span.latitudeDelta / 2, center.longitude - span.longitudeDelta / 2), zoom()) } }

    private fun donde(g: UIGestureRecognizer): Pair<Double, Double> = vista.convertPoint(g.locationInView(vista), toCoordinateFromView = vista).useContents { latitude to longitude }
    @ObjCAction fun toca(g: UITapGestureRecognizer) { val (a, b) = donde(g); alTocar?.invoke(a, b) }
    @ObjCAction fun pulsa(g: UILongPressGestureRecognizer) { if (g.state == UIGestureRecognizerStateBegan) { val (a, b) = donde(g); alPulsar?.invoke(a, b) } }
    /** Un toque en un marcador es suyo, no del mapa */
    @ObjCSignatureOverride override fun gestureRecognizer(gestureRecognizer: UIGestureRecognizer, shouldReceiveTouch: UITouch): Boolean { var v: UIView? = shouldReceiveTouch.view; while (v != null) { if (v is MKAnnotationView) return false; v = v.superview }; return true }
}

private object Pinceles {
    const val MUNDO = 268_435_456.0
    val imagenes = HashMap<Marca, UIImage>()
    fun color(c: Int) = UIColor(red = (c shr 16 and 255) / 255.0, green = (c shr 8 and 255) / 255.0, blue = (c and 255) / 255.0, alpha = (c ushr 24) / 255.0)
    fun imagen(m: Marca): UIImage = imagenes.getOrPut(m) { val d: Drawable = Marcadores.de(m); val w = d.getIntrinsicWidth(); val h = d.getIntrinsicHeight(); val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); d.setBounds(0, 0, w, h); d.draw(Canvas(b))
        UIImage(data = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray().nsData(), scale = android.content.res.Resources.getSystem().displayMetrics.density.toDouble()) }
}
