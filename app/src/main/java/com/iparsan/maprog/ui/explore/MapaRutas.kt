package com.iparsan.maprog.ui.explore

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.remote.RemoteTrail
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.ui.components.*
import com.iparsan.maprog.ui.theme.Pinsapo
import com.iparsan.maprog.util.Activity
import com.iparsan.maprog.util.Encuadre
import com.iparsan.maprog.util.TrackMath
import com.iparsan.maprog.util.TrackPt
import com.iparsan.maprog.util.Vista
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint

/** Lo que ocupan los botones de arriba y las tarjetas de abajo, en dp: al encuadrar una ruta se deja libre. */
private const val ARRIBA = 72.0
private const val ABAJO = 190.0
/** Con más rutas a la vista no se pintan todos los trazados: solo se vería una maraña */
private const val MAX_TRAZADOS = 70

/**
 * El mapa del buscador. Cada ruta va del color de su tipo; las que se pisan se juntan en un círculo con el número,
 * y al tocarlo el mapa se acerca a ellas y salen abajo para pasarlas con el dedo.
 */
@Composable
internal fun MapaRutas(vm: ExploreViewModel, onUbica: () -> Unit, onOpen: (String) -> Unit) {
    val repo = MaprogApp.instance.repo; val scope = rememberCoroutineScope()
    val hechas by remember { repo.hechas.todas().map { l -> l.map { it.remoteId }.toSet() } }.collectAsState(emptySet())
    val guardadas by remember { repo.trails.savedTrails().map { l -> l.mapNotNull { it.remoteId }.toSet() } }.collectAsState(emptySet())

    val inicio = remember {
        vm.vista ?: (vm.posicion?.takeIf { vm.query.nearMe } ?: vm.rutas.firstOrNull()?.takeIf { vm.query.near != null || vm.query.text.isNotEmpty() }?.let { it.startLat to it.startLon })?.let { Vista(it.first, it.second, 11.0) } ?: Vista(40.2, -3.7, 6.3)
    }
    var zoom by remember { mutableDoubleStateOf(inicio.zoom) }
    var caja by remember { mutableStateOf<BoundingBox?>(null) }

    val t = vm.tarjetas
    val pagina = remember(t?.serie) { PagerState(0) { vm.tarjetas?.rutas?.size ?: 0 } }
    val elegida = t?.rutas?.getOrNull(pagina.currentPage.coerceAtMost(t.rutas.size - 1))
    /** La ruta que el mapa tiene que enseñar entera, si no lo está ya */
    var enfoca by remember { mutableStateOf<String?>(null) }
    var ampliada by remember(t?.serie) { mutableStateOf(false) }

    fun cierra() { vm.tarjetas = null; if (vm.query.paso != null) vm.quitaPaso() }
    fun elige(r: RemoteTrail) {
        val i = vm.tarjetas?.rutas?.indexOfFirst { it.id == r.id } ?: -1
        if (i >= 0) scope.launch { pagina.animateScrollToPage(i) }
        else vm.abreTarjetas(listOf(r) + vm.rutas.filter { it.id != r.id }.sortedBy { Social.distKm(r.startLat, r.startLon, it.startLat, it.startLon) }.take(14), Tarjetas.Que.CERCANAS)
        enfoca = r.id
    }
    fun abreGrupo(g: List<RemoteTrail>) {
        enfoca = null
        vm.abreTarjetas(g, Tarjetas.Que.ZONA, doubleArrayOf(g.minOf { it.startLat }, g.minOf { it.startLon }, g.maxOf { it.startLat }, g.maxOf { it.startLon }))
        MapZoom.encuadra(g.map { it.startLat to it.startLon }, ARRIBA, ABAJO)
    }

    // ---- Lo que se pinta ----
    val aLaVista = remember(vm.rutas, t) { (vm.rutas + t?.rutas.orEmpty()).distinctBy { it.id } }
    // El nivel de zoom se redondea para no reagrupar en cada fotograma del gesto
    val nivel = Math.round(zoom * 2) / 2.0
    val conTrazado = remember(vm.rutas, t, nivel) { if (nivel >= 9 && vm.rutas.size <= MAX_TRAZADOS) aLaVista else t?.rutas.orEmpty().take(MAX_TRAZADOS) }
    LaunchedEffect(conTrazado) { vm.pideTrazos(conTrazado) }
    LaunchedEffect(elegida?.id) { elegida?.let { vm.pideTrazos(listOf(it)) } }
    val lineas = conTrazado.filter { it.id != elegida?.id }.mapNotNull { r -> vm.trazos[r.id]?.let { MapLine(it, TipoRuta.de(r).color.toArgb(), 3f, borde = 0xD9FFFFFF.toInt()) } } +
        listOfNotNull(elegida?.let { r -> vm.trazos[r.id]?.let { MapLine(it, TipoRuta.de(r).color.toArgb(), 6f) } })
    val pins = remember(aLaVista, nivel, elegida, hechas, guardadas, vm.query.paso, elegida?.let { vm.trazos[it.id] }) {
        fun gota(r: RemoteTrail, grande: Boolean): MapPin {
            val tipo = TipoRuta.de(r)
            return MapPin(r.startLat, r.startLon, r.name, Marca.Gota(Activity.of(r.activity).icono(), tipo.color.toArgb(), grande, tipo.encima.toArgb(), if (r.id in hechas) Icons.Filled.Check else if (r.id in guardadas) Icons.Filled.Bookmark else null), onClick = { elige(r) })
        }
        agrupa(aLaVista.filter { it.id != elegida?.id }, nivel, { it.startLat }, { it.startLon }).map { g ->
            if (g.size == 1) gota(g[0], false)
            else MapPin(g.sumOf { it.startLat } / g.size, g.sumOf { it.startLon } / g.size, "${g.size} rutas", Marca.Grupo(g.size, TipoRuta.entries.mapNotNull { k -> g.count { TipoRuta.de(it) == k }.takeIf { it > 0 }?.let { k.color.toArgb() to it } }), onClick = { abreGrupo(g) })
        } + listOfNotNull(
            vm.query.paso?.let { p -> MapPin(p.first, p.second, "Aquí", Marca.Lupa) },
            elegida?.let { r -> vm.trazos[r.id]?.takeIf { it.size > 1 && TrackMath.distance(it.first(), it.last()) > 60 }?.last()?.let { f -> MapPin(f.lat, f.lon, "Llegada", Marca.Extremo(0xFF14211F.toInt(), "F")) } },
            elegida?.let { gota(it, true) },
        )
    }

    // ---- Lo que mueve el mapa ----
    // Al elegir una ruta, si no se ve entera se encuadra (cuando ya está su trazado)
    LaunchedEffect(enfoca, enfoca?.let { vm.trazos[it] }) {
        val r = aLaVista.firstOrNull { it.id == enfoca } ?: return@LaunchedEffect
        val linea = vm.trazos[r.id]
        val puntos = linea?.map { it.lat to it.lon } ?: listOf(r.startLat to r.startLon)
        caja?.let { b ->
            val alto = b.latNorth - b.latSouth; val s = b.latSouth + alto * 0.32; val n = b.latNorth - alto * 0.12; val margen = (b.lonEast - b.lonWest) * 0.05
            if (puntos.any { (la, lo) -> la !in s..n || lo !in b.lonWest + margen..b.lonEast - margen }) MapZoom.encuadra(puntos, ARRIBA, ABAJO, if (linea == null) zoom else 15.0)
        }
        if (linea != null) enfoca = null
    }
    LaunchedEffect(pagina) { snapshotFlow { pagina.settledPage }.drop(1).collect { i -> enfoca = vm.tarjetas?.rutas?.getOrNull(i)?.id } }
    LaunchedEffect(vm.rutas) {
        val q = vm.query
        // Al acercarse a un grupo pueden aparecer más rutas suyas de las que cabían en la búsqueda anterior
        vm.tarjetas?.let { x -> x.caja?.let { c -> vm.rutas.filter { it.startLat in c[0]..c[2] && it.startLon in c[1]..c[3] && x.rutas.none { y -> y.id == it.id } }.let { l -> if (l.isNotEmpty()) vm.tarjetas = x.mas(l) } } }
        val b = caja ?: return@LaunchedEffect
        when {
            q.paso != null -> if (vm.tarjetas == null) vm.abreTarjetas(vm.rutas, Tarjetas.Que.PASAN)
            q.bbox != null || vm.rutas.isEmpty() -> {}
            // Se ha buscado un nombre o un sitio: el mapa va a donde están los resultados
            q.text.isNotEmpty() || q.near != null || q.provinces.isNotEmpty() || q.communities.isNotEmpty() -> { vm.tarjetas = null; MapZoom.encuadra(vm.rutas.map { it.startLat to it.startLon }, ARRIBA, 60.0, 13.0) }
            else -> vm.buscaEnMapa(doubleArrayOf(b.latSouth, b.lonWest, b.latNorth, b.lonEast))
        }
    }

    // El consejo de mantener pulsado sale unos segundos, y solo las primeras veces
    var consejo by remember { mutableStateOf(false) }
    val cerca = zoom >= 11
    LaunchedEffect(cerca) { if (cerca && MapPrefs.consejos < 3) { MapPrefs.consejos++; consejo = true; delay(7000) }; consejo = false }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val altura = maxHeight
        OsmMap(
            Modifier.fillMaxSize(), layer = MapPrefs.layer, lines = lineas, pins = pins, myLat = vm.posicion?.first, myLon = vm.posicion?.second,
            initialCenter = GeoPoint(inicio.lat, inicio.lon), initialZoom = inicio.zoom,
            onToque = { a, b ->
                val ids = Encuadre.tocadas(a, b, 18 * Encuadre.metrosPorDp(a, zoom), conTrazado.mapNotNull { r -> vm.trazos[r.id]?.let { r.id to it } }.toMap())
                val rutas = ids.mapNotNull { id -> aLaVista.firstOrNull { it.id == id } }
                when { rutas.isEmpty() -> if (vm.tarjetas != null) cierra(); rutas.size == 1 -> elige(rutas[0]); else -> { vm.abreTarjetas(rutas, Tarjetas.Que.PASAN); enfoca = rutas[0].id } }
            },
            onPulsacion = { a, b -> MapPrefs.consejos = 3; consejo = false; enfoca = null; vm.buscaPaso(a, b) },
            onMapMoved = { b, z -> zoom = z; caja = b; vm.vista = Vista(b.centerLatitude, b.centerLongitude, z); vm.buscaEnMapa(doubleArrayOf(b.latSouth, b.lonWest, b.latNorth, b.lonEast)) },
        )
        Column(Modifier.align(Alignment.TopEnd).padding(top = 66.dp, end = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LayerPicker(conZoom = t == null)
            BotonMapa(Icons.Filled.MyLocation, "Ir a mi posición", onClick = onUbica)
        }
        Column(Modifier.align(Alignment.TopCenter).padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LeyendaTipos(vm.query.trailKinds) { k -> vm.tarjetas = null; vm.busca(vm.query.copy(trailKinds = vm.query.trailKinds.let { if (k.clave in it) it - k.clave else it + k.clave }, ids = null, paso = null)) }
            if (vm.query.paso != null && t == null) Surface({ vm.quitaPaso() }, shape = RoundedCornerShape(10.dp), color = Pinsapo, contentColor = Color.White, shadowElevation = 4.dp) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (vm.cargando) "Buscando rutas que pasan por aquí" else "Ninguna ruta pasa por aquí", style = MaterialTheme.typography.labelLarge)
                    Icon(Icons.Filled.Close, "Quitar", Modifier.padding(start = 10.dp).size(18.dp))
                }
            } else if (t == null) {
                val nota = if (consejo) "Mantén pulsado un sitio para ver qué rutas pasan por él" else if (vm.quedan) "Acerca el mapa para ver todas" else if (vm.rutas.isEmpty() && !vm.cargando && vm.error == null) "Ninguna ruta empieza en esta zona" else null
                if (nota != null) Text(nota, Modifier.clip(RoundedCornerShape(8.dp)).background(Pinsapo.copy(alpha = 0.86f)).padding(horizontal = 12.dp, vertical = 5.dp), color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
        }
        AnimatedVisibility(t != null, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            if (t != null) Panel(t, pagina, ampliada, altura * 0.62f, onAmpliar = { ampliada = !ampliada }, onCerrar = ::cierra, vm, onOpen)
        }
    }
}

/** Las rutas elegidas en el mapa: de una en una para pasarlas con el dedo, o todas en una lista. */
@Composable
private fun Panel(t: Tarjetas, pagina: PagerState, ampliada: Boolean, altoMaximo: androidx.compose.ui.unit.Dp, onAmpliar: () -> Unit, onCerrar: () -> Unit, vm: ExploreViewModel, onOpen: (String) -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 12.dp) {
        Column(Modifier.animateContentSize().padding(bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t.titulo, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                if (t.rutas.size > 1) TextButton(onAmpliar) { Text(if (ampliada) "Ver una a una" else "Ver lista") }
                IconButton(onCerrar) { Icon(Icons.Filled.Close, "Cerrar") }
            }
            if (ampliada) LazyColumn(Modifier.heightIn(max = altoMaximo)) {
                itemsIndexed(t.rutas, key = { _, r -> r.id }) { _, r -> TarjetaRuta(r.ficha(vm.distanciaA(r)), compacta = true, margen = 12.dp) { onOpen(r.id) } }
            } else HorizontalPager(pagina, contentPadding = PaddingValues(start = 8.dp, end = if (t.rutas.size > 1) 24.dp else 8.dp), key = { t.rutas.getOrNull(it)?.id ?: it }) { i ->
                t.rutas.getOrNull(i)?.let { r -> TarjetaRuta(r.ficha(vm.distanciaA(r)), compacta = true, margen = 4.dp) { onOpen(r.id) } }
            }
        }
    }
}
