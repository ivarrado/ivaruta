package com.iparsan.maprog.ui.components

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Paint
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.North
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.maps.GoogleMap
import com.iparsan.maprog.ui.theme.Granada
import com.iparsan.maprog.ui.theme.esOscuro
import com.iparsan.maprog.ui.theme.PinsapoMedio
import com.iparsan.maprog.ui.theme.PositionBlue
import com.iparsan.maprog.util.Encuadre
import com.iparsan.maprog.util.TrackPt
import com.iparsan.maprog.util.Vista
import com.iparsan.maprog.util.Wpt
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.compass.CompassOverlay
import org.osmdroid.views.overlay.compass.InternalCompassOrientationProvider
import org.osmdroid.views.overlay.ScaleBarOverlay

/**
 * Capas de mapa disponibles. Las de OpenStreetMap son libres y no necesitan clave;
 * las de Google usan el Maps SDK for Android y solo aparecen si la app tiene clave y el móvil tiene Google Play.
 */
enum class MapLayer(
    val label: String,
    val detalle: String,
    val source: ITileSource?,
    val googleType: Int = GoogleMap.MAP_TYPE_NONE,
) {
    IGN_ORTO("Foto aérea", "Con caminos y nombres del IGN", IgnOrto),
    IGN("Topográfico IGN", "El mapa oficial de montaña", IgnTopo),
    TOPO("OpenTopoMap", "Relieve y senderos", TileSourceFactory.OpenTopo),
    OSM("Callejero", "OpenStreetMap", TileSourceFactory.MAPNIK),
    GOOGLE("Google Maps", "Carreteras y pueblos", null, GoogleMap.MAP_TYPE_NORMAL),
    GOOGLE_SAT("Google Satélite", "Foto con nombres", null, GoogleMap.MAP_TYPE_HYBRID),
    GOOGLE_TERRAIN("Google Relieve", "Sombras del terreno", null, GoogleMap.MAP_TYPE_TERRAIN);

    val isGoogle: Boolean get() = source == null

    /** Créditos obligatorios de cada mapa (Google pone los suyos dentro del propio mapa). */
    val credits: String?
        get() = when (this) {
            TOPO -> "© OpenStreetMap, OpenTopoMap (CC BY-SA)"
            OSM -> "© colaboradores de OpenStreetMap"
            IGN -> "Mapa: CC BY 4.0 ign.es"
            IGN_ORTO -> "PNOA e IGN: CC BY 4.0 scne.es"
            else -> null
        }

    companion object {
        /** Capas que se pueden usar en este móvil. */
        fun available(context: Context): List<MapLayer> =
            if (GoogleMaps.available(context)) entries.toList() else entries.filter { !it.isGoogle }
    }
}

/** Capa elegida por el usuario. Se guarda en el móvil y es la misma en todas las pantallas. */
object MapPrefs {
    private var prefs: SharedPreferences? = null
    /** De serie, la foto aérea: en el monte es donde mejor se reconoce el terreno. */
    private val DE_SERIE = MapLayer.IGN_ORTO
    private val state = mutableStateOf(DE_SERIE)
    private val extras = mutableStateOf<Set<Encima>>(emptySet())
    val encima: Set<Encima> get() = extras.value
    val layer: MapLayer get() = state.value

    fun init(context: Context) {
        val p = context.getSharedPreferences("mapa", Context.MODE_PRIVATE)
        prefs = p
        val saved = runCatching { MapLayer.valueOf(p.getString("capa", null) ?: DE_SERIE.name) }.getOrDefault(DE_SERIE)
        state.value = if (saved in MapLayer.available(context)) saved else DE_SERIE
        extras.value = p.getStringSet("encima", null).orEmpty().mapNotNull { n -> Encima.entries.firstOrNull { it.name == n } }.toSet()
    }

    /** Cuántas veces se ha enseñado el consejo de mantener pulsado el mapa: a la tercera, o cuando se usa, ya no sale */
    var consejos: Int
        get() = prefs?.getInt("consejos", 0) ?: 0
        set(n) { prefs?.edit()?.putInt("consejos", n)?.apply() }

    fun alterna(e: Encima) {
        extras.value = if (e in extras.value) extras.value - e else extras.value + e
        prefs?.edit()?.putStringSet("encima", extras.value.map { it.name }.toSet())?.apply()
    }

    fun set(layer: MapLayer) {
        state.value = layer
        prefs?.edit()?.putString("capa", layer.name)?.apply()
    }
}

/** Órdenes para el mapa que se está viendo (OpenStreetMap o Google): botones + y − propios, y llevarlo a un sitio. */
object MapZoom {
    internal var zoomIn: (() -> Unit)? = null
    internal var zoomOut: (() -> Unit)? = null
    internal var norte: (() -> Unit)? = null
    /** Cuánto está girado el mapa que se ve, en grados: el rumbo que queda arriba (0 = norte) */
    var giro by mutableFloatStateOf(0f)
        internal set
    /** Lo que se ha pedido antes de que el mapa estuviera listo: el de Google tarda un momento en estarlo */
    private var pendiente: Pair<Long, (Double, Double) -> Vista?>? = null
    /** Lleva el mapa a la vista que se calcule con su ancho y su alto en dp */
    private var lleva: (((Double, Double) -> Vista?) -> Unit)? = null

    internal fun attach(zIn: () -> Unit, zOut: () -> Unit, alNorte: () -> Unit, va: ((Double, Double) -> Vista?) -> Unit) {
        zoomIn = zIn; zoomOut = zOut; norte = alNorte; lleva = va
        pendiente?.let { (t, f) -> if (System.currentTimeMillis() - t < 10_000) va(f) }; pendiente = null
    }
    private fun pide(f: (Double, Double) -> Vista?) { lleva?.invoke(f) ?: run { pendiente = System.currentTimeMillis() to f } }
    internal fun detach(zIn: () -> Unit) { if (zoomIn === zIn) { zoomIn = null; zoomOut = null; norte = null; lleva = null; giro = 0f } }

    /** Mueve el mapa hasta que se vean todos los puntos, dejando libre lo que tapan los botones ([arriba]) y las tarjetas ([abajo]). */
    fun encuadra(puntos: List<Pair<Double, Double>>, arriba: Double, abajo: Double, zoomMax: Double = 15.5) { pide { w, h -> Encuadre.de(puntos, w, h, arriba, abajo, zoomMax = zoomMax) } }
    fun va(lat: Double, lon: Double, zoom: Double) { pide { _, _ -> Vista(lat, lon, zoom) } }
}

/** Una línea a pintar en el mapa. Lleva un borde blanco para que se distinga sobre cualquier mapa. */
data class MapLine(val points: List<TrackPt>, val color: Int, val width: Float = 5f, val discontinua: Boolean = false, val borde: Int = if (discontinua) 0xB3101816.toInt() else android.graphics.Color.WHITE)

/** Un marcador a pintar en el mapa (salida, llegada, waypoints, rutas del explorador...). */
data class MapPin(
    val lat: Double,
    val lon: Double,
    val title: String,
    val marca: Marca,
    val onClick: (() -> Unit)? = null,
    /** Si se puede arrastrar: dónde ha quedado */
    val onMueve: ((Double, Double) -> Unit)? = null,
)

/**
 * Mapa de Ivaruta dentro de Compose. Según la capa usa OpenStreetMap (osmdroid) o Google Maps.
 * Pinta líneas, marcadores, la posición actual y, opcionalmente, ajusta la vista a la ruta.
 */
@Composable
fun OsmMap(
    modifier: Modifier = Modifier,
    layer: MapLayer = MapPrefs.layer,
    lines: List<MapLine> = emptyList(),
    pins: List<MapPin> = emptyList(),
    myLat: Double? = null,
    myLon: Double? = null,
    rumbo: Double? = null,
    /** Rumbo que se quiere arriba, para que el mapa gire contigo. null: el norte */
    giro: Double? = null,
    fitTo: List<TrackPt>? = null,
    follow: Boolean = false,
    showCompass: Boolean = false,
    /** false en las miniaturas: el mapa no se mueve y no roba el gesto de deslizar la página */
    interactivo: Boolean = true,
    initialCenter: GeoPoint = GeoPoint(40.2, -3.7),
    initialZoom: Double = 6.0,
    onMapMoved: ((BoundingBox, Double) -> Unit)? = null,
    /** El usuario ha movido el mapa con el dedo */
    onArrastre: (() -> Unit)? = null,
    /** Toque y pulsación larga en un sitio del mapa */
    onToque: ((Double, Double) -> Unit)? = null,
    onPulsacion: ((Double, Double) -> Unit)? = null,
) {
    val context = LocalContext.current
    // Sin conexión se usa un mapa del IGN, que son los que Ivaruta descarga para las rutas
    // (el topográfico o, si lo tienes elegido, la vista satélite PNOA)
    val online by Connectivity.online
    @Suppress("NAME_SHADOWING")
    val layer = if (!online && !(layer == MapLayer.IGN_ORTO && OfflineMaps.hayFotos)) MapLayer.IGN else layer
    val useGoogle = layer.isGoogle && GoogleMaps.available(context)
    // El mapa no baila con cada temblor del GPS: solo gira cuando el rumbo cambia de verdad
    val girado = remember { doubleArrayOf(Double.NaN) }
    val g = giro?.let { q -> val a = girado[0]; if (a.isNaN() || Math.abs((q - a + 540).mod(360.0) - 180) > 10) q else a }
    girado[0] = g ?: Double.NaN
    // La flecha se dibuja derecha respecto a la pantalla: con el mapa girado hay que descontar el giro
    val yo = if (myLat != null && myLon != null) Marca.Posicion(PositionBlue.toArgb(), rumbo?.let { (((it - (g ?: 0.0)).mod(360.0)) / 10).toInt() * 10 }) else null
    // Al pasar de un mapa libre a uno de Google (o al revés) se sigue viendo el mismo sitio
    val vista = remember { arrayOfNulls<Vista>(1) }
    val avisa by rememberUpdatedState(onMapMoved)
    val alMover = remember { { b: BoundingBox, z: Double -> vista[0] = Vista(b.centerLatitude, b.centerLongitude, z); avisa?.invoke(b, z); Unit } }
    val centro = vista[0]?.let { GeoPoint(it.lat, it.lon) } ?: initialCenter; val zoom = vista[0]?.zoom ?: initialZoom
    Box(modifier.clipToBounds()) {
        if (useGoogle) GoogleMapView(
            Modifier.matchParentSize(), layer.googleType, lines, pins, myLat, myLon, yo, g, fitTo, follow, showCompass, interactivo,
            centro, zoom, alMover, onArrastre, onToque, onPulsacion,
        ) else {
            OsmdroidMap(
                Modifier.matchParentSize(), layer, lines, pins, myLat, myLon, yo, g, fitTo, follow, showCompass, interactivo,
                centro, zoom, alMover, onArrastre, onToque, onPulsacion, if (interactivo) MapPrefs.encima else emptySet(),
            )
            val extras = if (interactivo) MapPrefs.encima else emptySet()
            (listOfNotNull(layer.credits) + extras.mapNotNull { it.credito }.distinct()).joinToString(", ").takeIf { it.isNotEmpty() }?.let {
                Text(
                    it,
                    Modifier.align(Alignment.BottomStart).padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                    color = Color.White, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1,
                )
            }
        }
    }
}

private val NOCHE = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setScale(0.78f, 0.8f, 0.8f, 1f) })

@Composable
private fun OsmdroidMap(
    modifier: Modifier, layer: MapLayer, lines: List<MapLine>, pins: List<MapPin>, myLat: Double?, myLon: Double?, yo: Marca?, giro: Double?,
    fitTo: List<TrackPt>?, follow: Boolean, showCompass: Boolean, interactivo: Boolean,
    initialCenter: GeoPoint, initialZoom: Double, onMapMoved: ((BoundingBox, Double) -> Unit)?, onArrastre: (() -> Unit)?,
    onToque: ((Double, Double) -> Unit)?, onPulsacion: ((Double, Double) -> Unit)?, extras: Set<Encima>,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state = remember { MapState() }
    val oscuro = esOscuro()
    val movido by rememberUpdatedState(onMapMoved)
    val arrastre by rememberUpdatedState(onArrastre)
    val toque by rememberUpdatedState(onToque)
    val pulsacion by rememberUpdatedState(onPulsacion)

    val map = remember {
        MapView(context).apply {
            setMultiTouchControls(interactivo)
            // Sin los botones cuadrados blancos de osmdroid: Ivaruta pone los suyos (MapZoom / LayerPicker)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            // Mientras llega el mapa, papel claro y no la cuadrícula gris de osmdroid
            overlayManager.tilesOverlay.apply { loadingBackgroundColor = 0xFFEDF1EC.toInt(); loadingLineColor = 0xFFE2E8E1.toInt() }
            minZoomLevel = 3.0
            maxZoomLevel = 19.0
            controller.setZoom(initialZoom)
            controller.setCenter(initialCenter)
            if (interactivo) {
                val dens = context.resources.displayMetrics.density
                overlays.add(ScaleBarOverlay(this).apply {
                    setMaxLength(1.2f) // corta, para que no llegue al botón del centro
                    setAlignBottom(true); setAlignRight(false); setCentred(false)
                    setScaleBarOffset((10 * dens).toInt(), (30 * dens).toInt())
                    textPaint.setShadowLayer(3 * dens, 0f, 0f, android.graphics.Color.WHITE)
                    textPaint.isFakeBoldText = true
                    barPaint.setShadowLayer(2 * dens, 0f, 0f, android.graphics.Color.WHITE)
                })
                overlays.add(org.osmdroid.views.overlay.MapEventsOverlay(object : org.osmdroid.events.MapEventsReceiver {
                    override fun singleTapConfirmedHelper(p: GeoPoint): Boolean { toque?.invoke(p.latitude, p.longitude); return toque != null }
                    override fun longPressHelper(p: GeoPoint): Boolean { pulsacion?.invoke(p.latitude, p.longitude); return pulsacion != null }
                }))
                addMapListener(object : MapListener {
                    // Antes de tener tamaño, el rectángulo del mapa todavía no es el que se va a ver
                    fun avisa(): Boolean { if (width > 0 && isLayoutOccurred) movido?.invoke(boundingBox, zoomLevelDouble); return false }
                    override fun onScroll(event: ScrollEvent?) = avisa()
                    override fun onZoom(event: ZoomEvent?) = avisa()
                })
                addOnFirstLayoutListener { _, _, _, _, _ -> post { movido?.invoke(boundingBox, zoomLevelDouble) } }
                setOnTouchListener { v, e ->
                    if (e.actionMasked == MotionEvent.ACTION_MOVE) arrastre?.invoke()
                    if (e.actionMasked == MotionEvent.ACTION_UP) v.performClick()
                    false
                }
            } else setOnTouchListener { _, _ -> true }
        }
    }

    if (interactivo) DisposableEffect(map) {
        val zIn: () -> Unit = { map.controller.zoomIn() }
        MapZoom.attach(zIn, { map.controller.zoomOut() }, { map.mapOrientation = 0f; MapZoom.giro = 0f }) { f ->
            val d = map.resources.displayMetrics.density
            f((map.width / d).toDouble(), (map.height / d).toDouble())?.let { v -> map.controller.animateTo(GeoPoint(v.lat, v.lon), v.zoom.coerceIn(map.minZoomLevel, map.maxZoomLevel), 550L) }
        }
        onDispose { MapZoom.detach(zIn) }
    }

    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> map.onResume()
                Lifecycle.Event.ON_PAUSE -> map.onPause()
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
            state.compass?.disableCompass()
            state.capas.quita(map)
            map.onDetach()
        }
    }

    AndroidView(
        modifier = modifier.clipToBounds(),
        factory = { map },
        update = { m ->
            val src = layer.source ?: TileSourceFactory.OpenTopo
            if (m.tileProvider.tileSource != src) m.setTileSource(src)
            // De noche, el mapa un poco más apagado para no deslumbrar
            m.overlayManager.tilesOverlay.setColorFilter(if (oscuro) NOCHE else null)
            state.capas.pon(m, layer, extras)
            state.lineas(m, lines)
            state.marcadores(m, pins)
            state.yo(m, myLat, myLon, yo)
            val gira = giro != state.giro
            if (gira) state.giro = giro
            if (interactivo) { val x = (giro ?: 0.0).toFloat(); if (MapZoom.giro != x) MapZoom.giro = x }
            val arriba = -(giro ?: 0.0).toFloat()
            if (follow && myLat != null && myLon != null && (gira || state.centrado != (myLat to myLon))) {
                state.centrado = myLat to myLon
                if (gira) m.controller.animateTo(GeoPoint(myLat, myLon), m.zoomLevelDouble, 500L, arriba) else m.controller.animateTo(GeoPoint(myLat, myLon))
            } else {
                if (gira) m.mapOrientation = arriba
                if (!follow) state.centrado = null
            }

            if (showCompass && state.compass == null) {
                val c = CompassOverlay(m.context, InternalCompassOrientationProvider(m.context), m)
                c.enableCompass()
                m.overlays.add(c)
                state.compass = c
            }
            val fit = fitTo
            if (fit != null && fit.size >= 2 && state.fittedTo !== fit) {
                state.fittedTo = fit
                val box = BoundingBox.fromGeoPoints(fit.map { GeoPoint(it.lat, it.lon) })
                m.addOnFirstLayoutListener { _, _, _, _, _ -> m.zoomToBoundingBox(box.increaseByScale(1.3f), false) }
                if (m.width > 0) m.zoomToBoundingBox(box.increaseByScale(1.3f), false)
            }
            m.invalidate()
        },
    )
}

/**
 * Lo que hay pintado en el mapa. Solo se rehace lo que ha cambiado: durante una grabación llega una posición
 * cada dos segundos y volver a crear toda la ruta cada vez gastaba batería y hacía ir el mapa a tirones.
 */
private class MapState {
    var fittedTo: List<TrackPt>? = null
    var compass: CompassOverlay? = null
    var centrado: Pair<Double, Double>? = null
    var giro: Double? = null

    private class Linea(var puntos: List<TrackPt>, val color: Int, val ancho: Float, val discontinua: Boolean, val tonoBorde: Int, val borde: Polyline, val linea: Polyline)
    private val pintadas = ArrayList<Linea>()
    private var pines: List<MapPin> = emptyList()
    private val marcas = ArrayList<Marker>()
    private var aqui: Marker? = null
    val capas = CapasEncima()

    fun lineas(m: MapView, nuevas: List<MapLine>) {
        val validas = nuevas.filter { it.points.size >= 2 }
        val iguales = validas.size == pintadas.size && validas.zip(pintadas).all { (n, p) -> n.color == p.color && n.width == p.ancho && n.discontinua == p.discontinua && n.borde == p.tonoBorde }
        if (!iguales) {
            pintadas.forEach { m.overlays.remove(it.borde); m.overlays.remove(it.linea) }
            pintadas.clear()
            val dens = m.resources.displayMetrics.density
            for (l in validas) {
                val geo = l.points.map { GeoPoint(it.lat, it.lon) }
                fun poli(color: Int, ancho: Float) = Polyline(m).apply {
                    setPoints(geo)
                    outlinePaint.color = color; outlinePaint.strokeWidth = ancho * dens
                    outlinePaint.strokeCap = Paint.Cap.ROUND; outlinePaint.strokeJoin = Paint.Join.ROUND; outlinePaint.isAntiAlias = true
                    isGeodesic = false; infoWindow = null
                }
                pintadas += Linea(
                    l.points, l.color, l.width, l.discontinua, l.borde,
                    poli(l.borde, l.width + 3f),
                    poli(l.color, l.width).apply { if (l.discontinua) outlinePaint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(7 * dens, 9 * dens), 0f) },
                )
            }
            // Debajo de los marcadores
            pintadas.forEachIndexed { i, p -> m.overlays.add(minOf(m.overlays.size, capas.cuantas + 2 * i), p.borde); m.overlays.add(minOf(m.overlays.size, capas.cuantas + 2 * i + 1), p.linea) }
        } else validas.zip(pintadas).forEach { (n, p) ->
            if (!crece(p.puntos, n.points)) {
                val geo = n.points.map { GeoPoint(it.lat, it.lon) }
                p.borde.setPoints(geo); p.linea.setPoints(geo)
            } else for (k in p.puntos.size until n.points.size) {
                val g = GeoPoint(n.points[k].lat, n.points[k].lon)
                p.borde.addPoint(g); p.linea.addPoint(g)
            }
            p.puntos = n.points
        }
    }

    /** La lista nueva es la de antes con algún punto más al final (o la misma). */
    private fun crece(antes: List<TrackPt>, ahora: List<TrackPt>) =
        antes === ahora || (ahora.size >= antes.size && antes.first() == ahora.first() && antes.last() == ahora[antes.size - 1])

    fun marcadores(m: MapView, nuevos: List<MapPin>) {
        if (nuevos === pines || (nuevos.size == pines.size && nuevos.indices.all { igual(nuevos[it], pines[it]) })) { pines = nuevos; return }
        pines = nuevos
        m.overlays.removeAll(marcas.toSet())
        marcas.clear()
        nuevos.forEachIndexed { i, p ->
            marcas += Marker(m).apply {
                position = GeoPoint(p.lat, p.lon)
                title = p.title
                icon = Marcadores.de(p.marca)
                setAnchor(Marker.ANCHOR_CENTER, if (p.marca is Marca.Gota) Marker.ANCHOR_BOTTOM else Marker.ANCHOR_CENTER)
                if (p.onMueve != null) {
                    isDraggable = true
                    setOnMarkerDragListener(object : Marker.OnMarkerDragListener {
                        override fun onMarkerDrag(k: Marker) {}
                        override fun onMarkerDragStart(k: Marker) { m.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) }
                        override fun onMarkerDragEnd(k: Marker) { pines.getOrNull(i)?.onMueve?.invoke(k.position.latitude, k.position.longitude) }
                    })
                }
                if (p.onClick != null) setOnMarkerClickListener { _, _ -> pines.getOrNull(i)?.onClick?.invoke(); true }
            }
        }
        m.overlays.addAll(marcas)
        aqui?.let { m.overlays.remove(it); m.overlays.add(it) }
    }

    private fun igual(a: MapPin, b: MapPin) = a.lat == b.lat && a.lon == b.lon && a.marca == b.marca && a.title == b.title

    fun yo(m: MapView, lat: Double?, lon: Double?, marca: Marca?) {
        if (lat == null || lon == null || marca == null) { aqui?.let { m.overlays.remove(it) }; aqui = null; return }
        val k = aqui ?: Marker(m).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER); setInfoWindow(null); title = "Tú"
            setOnMarkerClickListener { _, _ -> true }
        }.also { aqui = it; m.overlays.add(it) }
        k.icon = Marcadores.de(marca)
        k.position = GeoPoint(lat, lon)
    }
}

fun trackLine(points: List<TrackPt>, color: Int = Granada.toArgb(), width: Float = 5f) = MapLine(points, color, width)

fun waypointPins(wpts: List<Wpt>, onClick: ((Wpt) -> Unit)? = null) = wpts.map { w ->
    val color = if (w.type == "danger") 0xFFB3261E.toInt() else PinsapoMedio.toArgb()
    MapPin(w.lat, w.lon, w.name, Marca.Gota(iconoWaypoint(w.type), color), onClick?.let { { it(w) } })
}

fun startEndPins(points: List<TrackPt>): List<MapPin> {
    if (points.isEmpty()) return emptyList()
    val s = points.first()
    val e = points.last()
    val salida = MapPin(s.lat, s.lon, "Salida", Marca.Extremo(0xFF1E8E3E.toInt(), "S"))
    // En una circular salida y llegada son el mismo sitio: un marcador basta
    if (com.iparsan.maprog.util.TrackMath.distance(s, e) < 60) return listOf(salida)
    return listOf(MapPin(e.lat, e.lon, "Llegada", Marca.Extremo(0xFF14211F.toInt(), "F")), salida)
}

/**
 * Agrupa los marcadores que se pisarían: junta los que caen en la misma casilla de la pantalla.
 * [zoom] es el del mapa; cada casilla mide unos [px] puntos de pantalla.
 */
fun <T> agrupa(items: List<T>, zoom: Double, lat: (T) -> Double, lon: (T) -> Double, px: Int = 64): List<List<T>> {
    val grados = 360.0 / (256 * Math.pow(2.0, zoom)) * px
    fun y(i: T) = Math.toDegrees(Math.log(Math.tan(Math.PI / 4 + Math.toRadians(lat(i)) / 2))) // Mercator: casillas iguales en pantalla
    class Monton(var x: Double, var y: Double, val l: MutableList<T>)
    val montones = items.groupBy { i -> Math.floor(lon(i) / grados).toLong() to Math.floor(y(i) / grados).toLong() }.values
        .map { g -> Monton(g.sumOf { lon(it) } / g.size, g.sumOf { y(it) } / g.size, g.toMutableList()) }.sortedByDescending { it.l.size }
    // Dos montones de casillas vecinas pueden quedar uno encima del otro: el pequeño se une al grande
    val junto = grados * 0.7; val fin = ArrayList<Monton>()
    for (m in montones) {
        val c = fin.firstOrNull { Math.hypot(it.x - m.x, it.y - m.y) < junto }
        if (c == null) fin += m else {
            val n = c.l.size + m.l.size
            c.x = (c.x * c.l.size + m.x * m.l.size) / n; c.y = (c.y * c.l.size + m.y * m.l.size) / n; c.l += m.l
        }
    }
    return fin.map { it.l }
}

/** Botón redondo de los que flotan sobre el mapa. */
@Composable
fun BotonMapa(icono: ImageVector, descripcion: String, modifier: Modifier = Modifier, activo: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick, modifier = modifier.size(46.dp), shape = CircleShape, shadowElevation = 3.dp,
        color = if (activo) MaterialTheme.colorScheme.inverseSurface else MaterialTheme.colorScheme.surface,
        contentColor = if (activo) MaterialTheme.colorScheme.inverseOnSurface else MaterialTheme.colorScheme.onSurface,
    ) { Box(contentAlignment = Alignment.Center) { Icon(icono, descripcion, Modifier.size(23.dp)) } }
}

/** Botón de capas (menú para elegir el mapa; la elección vale para todas las pantallas) y botones de zoom. */
@Composable
fun LayerPicker(modifier: Modifier = Modifier, conZoom: Boolean = true, onNorte: () -> Unit = {}) {
    var open by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Con el mapa girado sale la brújula, para poder volver a poner el norte arriba
        val giro = MapZoom.giro
        if (giro > 1f && giro < 359f) Surface(
            onClick = { onNorte(); MapZoom.norte?.invoke() }, modifier = Modifier.size(46.dp), shape = CircleShape, shadowElevation = 3.dp, color = MaterialTheme.colorScheme.surface, contentColor = Granada,
        ) { Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.North, "Poner el norte arriba", Modifier.size(23.dp).rotate(-giro)) } }
        Box {
            BotonMapa(Icons.Filled.Layers, "Elegir mapa (ahora: ${MapPrefs.layer.label})") { open = true }
            if (open) HojaCapas { open = false }
        }
        if (conZoom) Surface(shape = RoundedCornerShape(23.dp), shadowElevation = 3.dp, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.width(46.dp)) {
                IconButton(onClick = { MapZoom.zoomIn?.invoke() }) { Icon(Icons.Filled.Add, "Acercar") }
                IconButton(onClick = { MapZoom.zoomOut?.invoke() }) { Icon(Icons.Filled.Remove, "Alejar") }
            }
        }
    }
}
