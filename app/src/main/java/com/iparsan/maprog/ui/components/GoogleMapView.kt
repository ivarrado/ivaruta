package com.iparsan.maprog.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.MapColorScheme
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.JointType
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.PolylineOptions
import com.google.android.gms.maps.model.RoundCap
import com.iparsan.maprog.BuildConfig
import com.iparsan.maprog.ui.theme.esOscuro
import com.iparsan.maprog.util.TrackPt
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint

/** ¿Se pueden usar los mapas de Google? Hace falta la clave de la API y los servicios de Google Play. */
object GoogleMaps {
    private var cached: Boolean? = null

    fun available(context: Context): Boolean = cached ?: run {
        val ok = BuildConfig.MAPS_API_KEY.isNotBlank() &&
            runCatching {
                GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
            }.getOrDefault(false)
        cached = ok
        ok
    }
}

/**
 * Mapa de Google (Maps SDK for Android) con la misma interfaz que el mapa de OpenStreetMap:
 * líneas, marcadores, tu posición, ajuste a la ruta y aviso al mover el mapa.
 */
@Composable
internal fun GoogleMapView(
    modifier: Modifier,
    mapType: Int,
    lines: List<MapLine>,
    pins: List<MapPin>,
    myLat: Double?,
    myLon: Double?,
    yo: Marca?,
    giro: Double?,
    fitTo: List<TrackPt>?,
    follow: Boolean,
    showCompass: Boolean,
    interactivo: Boolean,
    initialCenter: GeoPoint,
    initialZoom: Double,
    onMapMoved: ((BoundingBox, Double) -> Unit)?,
    onArrastre: (() -> Unit)?,
    onToque: ((Double, Double) -> Unit)?,
    onPulsacion: ((Double, Double) -> Unit)?,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val holder = remember { GoogleHolder() }
    val mapView = remember {
        object : MapView(context) {
            // Dentro de una página que se desliza, el gesto es del mapa (salvo en las miniaturas)
            override fun dispatchTouchEvent(e: android.view.MotionEvent): Boolean {
                if (interactivo && e.actionMasked == android.view.MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
                return super.dispatchTouchEvent(e)
            }
        }.apply { onCreate(null) }
    }

    val params = GoogleParams(mapType, esOscuro(), lines, pins, myLat, myLon, yo, giro, fitTo, follow, showCompass, onMapMoved, onArrastre, onToque, onPulsacion)

    DisposableEffect(lifecycle) {
        // Al añadirse, el observador recibe ON_START/ON_RESUME si la pantalla ya está activa
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
            val st = lifecycle.currentState
            if (st.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (st.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
            holder.map = null
            holder.zoomIn?.let { MapZoom.detach(it) }
        }
    }

    AndroidView(
        modifier = modifier.clipToBounds(),
        factory = {
            mapView.getMapAsync { g ->
                holder.map = g
                // Lo primero, para que no pise el sitio al que haya que ir
                g.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(initialCenter.latitude, initialCenter.longitude), initialZoom.toFloat()))
                // Sin los botones de zoom de Google: se usan los + y − de Ivaruta
                if (!interactivo) g.uiSettings.setAllGesturesEnabled(false)
                g.uiSettings.isZoomControlsEnabled = false
                if (interactivo) {
                    holder.zoomIn = { g.animateCamera(CameraUpdateFactory.zoomIn()) }
                    val alNorte: () -> Unit = { g.animateCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.builder(g.cameraPosition).bearing(0f).tilt(0f).build())) }
                    // Este mapa se puede girar con dos dedos: la brújula de los botones dice cuánto y lo endereza
                    g.setOnCameraMoveListener { if (MapZoom.zoomIn === holder.zoomIn) MapZoom.giro = g.cameraPosition.bearing }
                    MapZoom.attach(holder.zoomIn!!, { g.animateCamera(CameraUpdateFactory.zoomOut()) }, alNorte) { f ->
                        val d = mapView.resources.displayMetrics.density
                        f((mapView.width / d).toDouble(), (mapView.height / d).toDouble())?.let { v -> g.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(v.lat, v.lon), v.zoom.toFloat()), 550, null) }
                    }
                    g.setOnMapClickListener { p -> holder.params?.onToque?.invoke(p.latitude, p.longitude) }
                    // Los comercios y edificios de Google se quedan con el toque: aquí un toque es siempre un toque en el mapa
                    g.setOnPoiClickListener { p -> holder.params?.onToque?.invoke(p.latLng.latitude, p.latLng.longitude) }
                    g.isIndoorEnabled = false
                    g.setOnMarkerDragListener(object : GoogleMap.OnMarkerDragListener {
                        override fun onMarkerDragStart(m: com.google.android.gms.maps.model.Marker) { mapView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) }
                        override fun onMarkerDrag(m: com.google.android.gms.maps.model.Marker) {}
                        override fun onMarkerDragEnd(m: com.google.android.gms.maps.model.Marker) {
                            val pin = holder.pinDe(m) ?: return; val a = m.position
                            // Vuelve a su sitio hasta que se sepa el camino: si no lo hay, el punto no se mueve
                            m.position = LatLng(pin.lat, pin.lon); pin.onMueve?.invoke(a.latitude, a.longitude)
                        }
                    })
                    g.setOnMapLongClickListener { p -> holder.params?.onPulsacion?.invoke(p.latitude, p.longitude) }
                }
                g.setOnCameraMoveStartedListener { if (it == GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE) holder.params?.onArrastre?.invoke() }
                g.uiSettings.isMapToolbarEnabled = false
                g.setOnMarkerClickListener { m ->
                    val pin = holder.pinDe(m)
                    if (pin?.onClick != null) { pin.onClick.invoke(); true } else false
                }
                g.setOnCameraIdleListener {
                    val cb = holder.params?.onMapMoved ?: return@setOnCameraIdleListener
                    val b = g.projection.visibleRegion.latLngBounds
                    cb(BoundingBox(b.northeast.latitude, b.northeast.longitude, b.southwest.latitude, b.southwest.longitude), g.cameraPosition.zoom.toDouble())
                }
                holder.render(mapView)
            }
            mapView
        },
        // Los datos van dentro del bloque: si solo se usara «holder», Compose creería que no ha cambiado nada y no lo volvería a llamar
        update = { holder.params = params; holder.render(mapView) },
    )
}

private data class GoogleParams(
    val mapType: Int,
    val oscuro: Boolean,
    val lines: List<MapLine>,
    val pins: List<MapPin>,
    val myLat: Double?,
    val myLon: Double?,
    val yo: Marca?,
    val giro: Double?,
    val fitTo: List<TrackPt>?,
    val follow: Boolean,
    val showCompass: Boolean,
    val onMapMoved: ((BoundingBox, Double) -> Unit)?,
    val onArrastre: (() -> Unit)?,
    val onToque: ((Double, Double) -> Unit)?,
    val onPulsacion: ((Double, Double) -> Unit)?,
)

private class GoogleHolder {
    var map: GoogleMap? = null
    var zoomIn: (() -> Unit)? = null
    var params: GoogleParams? = null
    var fittedTo: List<TrackPt>? = null
    private var lineas: List<MapLine> = emptyList()
    private val trazos = ArrayList<com.google.android.gms.maps.model.Polyline>()
    /** Marcadores puestos, por lo que se ve de ellos: el que no cambia se queda y no parpadea */
    private val marcas = HashMap<List<Any>, Pair<com.google.android.gms.maps.model.Marker, MapPin>>()
    fun pinDe(m: com.google.android.gms.maps.model.Marker): MapPin? = marcas.values.firstOrNull { it.first.id == m.id }?.second
    private var aqui: com.google.android.gms.maps.model.Marker? = null
    private var centrado: Pair<Double, Double>? = null
    private var giro: Double? = null
    private var oscuro: Boolean? = null
    private val icons = object : LinkedHashMap<Marca, BitmapDescriptor>(64, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<Marca, BitmapDescriptor>?) = size > 200
    }

    private fun icon(m: Marca): BitmapDescriptor = icons.getOrPut(m) { BitmapDescriptorFactory.fromBitmap(Marcadores.de(m).toBitmap()) }

    fun render(view: MapView) {
        val g = map ?: return
        val p = params ?: return
        val ctx = view.context

        if (g.mapType != p.mapType) g.mapType = p.mapType
        // De noche, el mapa de carreteras también oscuro. Con unos servicios de Google antiguos puede no existir
        if (oscuro != p.oscuro) { oscuro = p.oscuro; runCatching { g.setMapColorScheme(if (p.oscuro) MapColorScheme.DARK else MapColorScheme.LIGHT) } }
        g.uiSettings.isCompassEnabled = p.showCompass

        val dens = ctx.resources.displayMetrics.density
        // Las líneas y los marcadores solo se rehacen si cambian; tu posición se mueve sin tocar lo demás
        val nuevas = p.lines.filter { it.points.size >= 2 }
        if (nuevas != lineas) {
            val mismas = nuevas.size == lineas.size && nuevas.zip(lineas).all { (n, v) -> n.copy(points = emptyList()) == v.copy(points = emptyList()) }
            if (mismas) nuevas.forEachIndexed { i, l ->
                // Grabando solo crece la línea: se alarga la que hay
                if (l.points !== lineas[i].points && l.points != lineas[i].points) { val pts = l.points.map { LatLng(it.lat, it.lon) }; trazos[2 * i].points = pts; trazos[2 * i + 1].points = pts }
            } else {
                trazos.forEach { it.remove() }; trazos.clear()
                nuevas.forEachIndexed { i, l ->
                    val pts = l.points.map { LatLng(it.lat, it.lon) }
                    listOf(l.borde to l.width + 3f, l.color to l.width).forEachIndexed { k, (color, ancho) ->
                        trazos += g.addPolyline(
                            PolylineOptions().addAll(pts).color(color).width(ancho * dens).jointType(JointType.ROUND).startCap(RoundCap()).endCap(RoundCap()).zIndex(i + k * 0.5f)
                                .pattern(if (l.discontinua && k == 1) listOf(com.google.android.gms.maps.model.Dash(7 * dens), com.google.android.gms.maps.model.Gap(9 * dens)) else null),
                        )
                    }
                }
            }
            lineas = nuevas
        }
        val quiero = LinkedHashMap<List<Any>, MapPin>()
        p.pins.forEach { quiero[listOf(it.lat, it.lon, it.marca, it.title)] = it }
        marcas.keys.filter { it !in quiero }.forEach { k -> marcas.remove(k)?.first?.remove() }
        quiero.entries.forEachIndexed { i, (k, pin) ->
            val m = marcas[k]?.first ?: g.addMarker(
                MarkerOptions().position(LatLng(pin.lat, pin.lon)).title(pin.title)
                    .anchor(0.5f, if (pin.marca is Marca.Gota) 1f else 0.5f).icon(icon(pin.marca)).draggable(pin.onMueve != null),
            ) ?: return@forEachIndexed
            // Los últimos, encima (el elegido va el último)
            m.zIndex = i / 1000f; marcas[k] = m to pin
        }
        val lat = p.myLat
        val lon = p.myLon
        if (lat != null && lon != null && p.yo != null) {
            val k = aqui ?: g.addMarker(MarkerOptions().position(LatLng(lat, lon)).title("Tú").anchor(0.5f, 0.5f).zIndex(10f).icon(icon(p.yo)))
            k?.position = LatLng(lat, lon); k?.setIcon(icon(p.yo)); aqui = k
            val gira = giro != p.giro; giro = p.giro
            if (!p.follow) centrado = null
            else if (gira || centrado != lat to lon) {
                centrado = lat to lon
                val c = CameraPosition.builder(g.cameraPosition).target(LatLng(lat, lon))
                if (gira) c.bearing((p.giro ?: 0.0).toFloat())
                g.animateCamera(CameraUpdateFactory.newCameraPosition(c.build()))
            }
        } else { aqui?.remove(); aqui = null }

        val fit = p.fitTo
        if (fit != null && fit.size >= 2 && fittedTo !== fit) {
            fittedTo = fit
            val b = LatLngBounds.builder()
            fit.forEach { b.include(LatLng(it.lat, it.lon)) }
            val bounds = b.build()
            val pad = (48 * ctx.resources.displayMetrics.density).toInt()
            g.setOnMapLoadedCallback {
                runCatching { g.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, pad)) }
            }
            view.post { runCatching { g.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, pad)) } }
        }
    }
}

private fun Drawable.toBitmap(): Bitmap {
    val w = intrinsicWidth.coerceAtLeast(1)
    val h = intrinsicHeight.coerceAtLeast(1)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    setBounds(0, 0, w, h)
    draw(Canvas(bmp))
    return bmp
}
