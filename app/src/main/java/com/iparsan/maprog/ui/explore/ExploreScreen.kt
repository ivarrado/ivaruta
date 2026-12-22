package com.iparsan.maprog.ui.explore

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.iparsan.maprog.ui.components.BotonPrincipal
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.R
import com.iparsan.maprog.remote.Place
import com.iparsan.maprog.remote.RemoteTrail
import com.iparsan.maprog.remote.SearchQuery
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.remote.Sort
import com.iparsan.maprog.remote.Spain
import com.iparsan.maprog.ui.components.*
import com.iparsan.maprog.ui.profile.ficha
import com.iparsan.maprog.ui.theme.Granada
import com.iparsan.maprog.ui.theme.Pinsapo
import com.iparsan.maprog.ui.theme.PinsapoMedio
import com.iparsan.maprog.util.Activity
import com.iparsan.maprog.util.Difficulty
import com.iparsan.maprog.util.Fmt
import com.iparsan.maprog.util.Ubicacion
import kotlinx.coroutines.delay
import org.osmdroid.util.GeoPoint

fun RemoteTrail.ficha(aMetros: Double? = null) = FichaRuta(
    nombre = name, actividad = activity, distanciaM = distanceM, subidaM = elevGainM, dificultad = difficulty, tiempoS = totalTimeS,
    ref = ref, detalle = if (official) lugar else listOfNotNull(username, lugar).joinToString(", ").ifEmpty { null },
    foto = coverUrl, aplausos = clapsCount, aMetros = aMetros, circular = circular,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(onOpenRemote: (String) -> Unit, onOpenLocal: (Long) -> Unit, onOpenUser: (String) -> Unit, onGr: () -> Unit = {}, vm: ExploreViewModel = viewModel()) {
    val ctx = LocalContext.current
    var filtros by remember { mutableStateOf(false) }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> if (r.values.any { it }) vm.cercaDeMi() }
    fun cerca() {
        if (Ubicacion.alguna(ctx)) vm.cercaDeMi()
        else permiso.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    LaunchedEffect(Unit) { vm.inicia() }
    BackHandler(vm.modoMapa) { vm.modoMapa = false }

    if (!Social.enabled) { SoloLocal(onOpenLocal); return }

    Column(Modifier.fillMaxSize()) {
        Cabecera(vm)
        FiltrosRapidos(vm, onFiltros = { filtros = true }, onCerca = ::cerca)
        Box(Modifier.fillMaxWidth().height(3.dp)) { if (vm.cargando && vm.rutas.isNotEmpty()) LinearProgressIndicator(Modifier.fillMaxSize()) }
        Box(Modifier.fillMaxSize()) {
            if (vm.modoMapa) MapaRutas(vm, onOpenRemote) else ListaRutas(vm, ::cerca, onOpenRemote, onOpenUser, onGr, onQuitarFiltros = { vm.texto = ""; vm.busca(SearchQuery()) })
            Surface(
                onClick = { vm.modoMapa = !vm.modoMapa },
                modifier = Modifier.align(if (vm.modoMapa) Alignment.TopCenter else Alignment.BottomCenter).padding(vertical = 14.dp),
                shape = CircleShape, color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface, shadowElevation = 6.dp,
            ) {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (vm.modoMapa) Icons.AutoMirrored.Filled.List else Icons.Filled.Map, null, Modifier.size(20.dp))
                    Text(if (vm.modoMapa) "Lista" else "Mapa", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    if (filtros) ModalBottomSheet(onDismissRequest = { filtros = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        FiltersSheet(vm.query) { q -> filtros = false; vm.busca(q) }
    }
}

/** Logotipo y buscador sobre el verde de la marca. */
@Composable
private fun Cabecera(vm: ExploreViewModel) {
    val foco = LocalFocusManager.current
    FondoMarca(Modifier.fillMaxWidth()) {
        Column(Modifier.statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp)) {
            Image(painterResource(R.drawable.logotipo_claro), "Ivaruta", Modifier.height(27.dp))
            Spacer(Modifier.height(12.dp))
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface) {
                Row(Modifier.fillMaxWidth().height(50.dp).padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    BasicTextField(
                        vm.texto, vm::escribe, Modifier.weight(1f).padding(horizontal = 10.dp), singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { foco.clearFocus(); vm.buscaTexto() }),
                        decorationBox = { campo ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (vm.texto.isEmpty()) Text("Busca una ruta, un pueblo o un GR", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                campo()
                            }
                        },
                    )
                    if (vm.texto.isNotEmpty()) IconButton(onClick = { vm.texto = ""; foco.clearFocus(); vm.buscaTexto() }) { Icon(Icons.Filled.Close, "Borrar") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FiltrosRapidos(vm: ExploreViewModel, onFiltros: () -> Unit, onCerca: () -> Unit) {
    val q = vm.query
    var orden by remember { mutableStateOf(false) }
    val n = activeFilters(q)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Ficha(if (n > 0) "Filtros ($n)" else "Filtros", Icons.Filled.Tune, n > 0, onFiltros)
        Ficha("Cerca de mí", Icons.Filled.NearMe, q.nearMe) { if (q.nearMe) vm.quitaCerca() else onCerca() }
        Box {
            Ficha(q.sort.label, Icons.AutoMirrored.Filled.Sort, false) { orden = true }
            DropdownMenu(orden, { orden = false }) {
                Sort.entries.filter { it != Sort.NEAREST || q.near != null }.forEach { s ->
                    DropdownMenuItem({ Text(s.label, fontWeight = if (s == q.sort) FontWeight.Bold else FontWeight.Normal) }, { orden = false; vm.busca(q.copy(sort = s)) })
                }
            }
        }
        Ficha("Circular", Icons.Filled.Loop, q.onlyCircular) { vm.busca(q.copy(onlyCircular = !q.onlyCircular)) }
        Ficha("Fácil", null, q.maxDifficulty == 1) { vm.busca(q.copy(maxDifficulty = if (q.maxDifficulty == 1) null else 1)) }
        Ficha("Menos de 10 km", null, q.maxDistanceKm == 10 && q.minDistanceKm == null) {
            vm.busca(if (q.maxDistanceKm == 10 && q.minDistanceKm == null) q.copy(maxDistanceKm = null) else q.copy(minDistanceKm = null, maxDistanceKm = 10))
        }
        for (k in listOf("GR", "PR", "SL")) Ficha(k, null, k in q.trailKinds) { vm.busca(q.copy(trailKinds = q.trailKinds.toggle(k))) }
    }
}

@Composable
private fun Ficha(texto: String, icono: ImageVector?, activa: Boolean, onClick: () -> Unit) {
    FilterChip(
        activa, onClick, { Text(texto, style = MaterialTheme.typography.labelLarge) }, Modifier.height(38.dp),
        leadingIcon = icono?.let { { Icon(it, null, Modifier.size(18.dp)) } }, shape = RoundedCornerShape(10.dp),
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.secondary, selectedLabelColor = MaterialTheme.colorScheme.onSecondary, selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondary),
    )
}

@Composable
private fun ListaRutas(vm: ExploreViewModel, onCerca: () -> Unit, onOpen: (String) -> Unit, onOpenUser: (String) -> Unit, onGr: () -> Unit, onQuitarFiltros: () -> Unit) {
    val ctx = LocalContext.current
    val q = vm.query
    val lista = rememberLazyListState()
    // Al acercarse al final se pide la página siguiente
    val cercaDelFinal by remember { derivedStateOf { (lista.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= lista.layoutInfo.totalItemsCount - 6 } }
    LaunchedEffect(cercaDelFinal, vm.rutas.size) { if (cercaDelFinal) vm.mas() }
    LaunchedEffect(q) { lista.scrollToItem(0) }

    LazyColumn(Modifier.fillMaxSize(), lista, contentPadding = PaddingValues(bottom = 90.dp)) {
        if (vm.guardadas) item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.tertiaryContainer).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CloudOff, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                Text("Sin conexión. Estas son las rutas de la última vez.", Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
                TextButton(onClick = { vm.busca(q) }) { Text("Reintentar") }
            }
        }
        val titulo = when {
            q.paso != null -> "Pasan por aquí"
            q.text.isNotEmpty() -> null
            q.nearMe -> "Cerca de ti"
            q.near != null -> "Cerca de ${q.near.name}"
            activeFilters(q) == 0 && q.sort == Sort.POPULAR && q.bbox == null -> "Rutas por toda España"
            else -> null
        }
        if (titulo != null && vm.rutas.isNotEmpty()) item {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp)) {
                Text(titulo, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                if (q.near != null) Text("Rutas que empiezan a menos de ${q.radiusKm} km", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (!q.nearMe && q.near == null && q.text.isEmpty() && !Ubicacion.alguna(ctx)) item {
            Surface(onClick = onCerca, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.MyLocation, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    Column(Modifier.padding(start = 14.dp)) {
                        Text("Ver las rutas que tengo cerca", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        Text("Usa tu ubicación solo para ordenar la lista", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }
            }
        }
        if (q.trailKinds == setOf("GR") || q.text.isEmpty() && q.paso == null && activeFilters(q) == 0) item {
            Surface(onClick = onGr, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Matricula("GR", color = Granada)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) { Text("Grandes recorridos, etapa a etapa", style = MaterialTheme.typography.titleSmall); Text("Elige un GR y ve marcando lo que llevas hecho", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Icon(Icons.Filled.ChevronRight, null)
                }
            }
        }
        if (vm.personas.isNotEmpty()) {
            item { Seccion("Personas") }
            items(vm.personas.take(5), key = { "p" + it.id }) { p ->
                Row(Modifier.fillMaxWidth().clickable { onOpenUser(p.id) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p.username, 42)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(p.username, style = MaterialTheme.typography.titleMedium)
                        if (!p.bio.isNullOrBlank()) Text(p.bio, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
            if (vm.rutas.isNotEmpty()) item { Seccion("Rutas") }
        }
        if (vm.rutas.isEmpty()) {
            if (vm.cargando) items(3) { EsqueletoTarjeta() }
            else if (vm.error != null) item { Vacio("No se han podido cargar las rutas", vm.error!!, icono = Icons.Filled.CloudOff, accion = "Reintentar") { vm.busca(q) } }
            else item {
                Vacio(
                    if (q.text.isNotEmpty()) "Nada con «${q.text}»" else "Ninguna ruta con estos filtros",
                    if (q.text.isNotEmpty()) "Prueba con el pueblo, la provincia o la matrícula del sendero, como «GR 7»." else "Amplía la distancia, elige otra zona o quita algún filtro.",
                    icono = Icons.Filled.Explore, accion = "Quitar filtros", onAccion = onQuitarFiltros,
                )
            }
        }
        items(vm.rutas, key = { it.id }) { r -> TarjetaRuta(r.ficha(vm.distanciaA(r))) { onOpen(r.id) } }
        if (vm.cargandoMas) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
    }
}

@Composable
private fun MapaRutas(vm: ExploreViewModel, onOpen: (String) -> Unit) {
    var elegida by remember { mutableStateOf<RemoteTrail?>(null) }
    var grupo by remember { mutableStateOf<List<RemoteTrail>>(emptyList()) }
    var zoom by remember { mutableDoubleStateOf(6.0) }
    val centro = remember { vm.posicion?.takeIf { vm.query.nearMe }?.let { GeoPoint(it.first, it.second) } ?: vm.rutas.firstOrNull()?.takeIf { vm.query.near != null || vm.query.text.isNotEmpty() }?.let { GeoPoint(it.startLat, it.startLon) } }
    // El nivel de zoom se redondea para no reagrupar en cada fotograma del gesto
    val nivel = Math.round(zoom * 2) / 2.0
    val pins = remember(vm.rutas, nivel, elegida) {
        agrupa(vm.rutas, nivel, { it.startLat }, { it.startLon }).map { g ->
            if (g.size == 1) {
                val r = g[0]; val sel = r.id == elegida?.id
                MapPin(r.startLat, r.startLon, r.name, Marca.Gota(Activity.of(r.activity).icono(), (if (sel) Granada else PinsapoMedio).toArgb(), sel), onClick = { elegida = r; grupo = emptyList() })
            } else MapPin(g.sumOf { it.startLat } / g.size, g.sumOf { it.startLon } / g.size, "${g.size} rutas", Marca.Grupo(g.size), onClick = {
                if (nivel >= 14) { grupo = g; elegida = null } else MapZoom.zoomIn?.invoke()
            })
        }
    }
    Box(Modifier.fillMaxSize()) {
        OsmMap(
            Modifier.fillMaxSize(), layer = MapPrefs.layer, pins = vm.query.paso?.let { p -> pins + MapPin(p.first, p.second, "Aquí", Marca.Lupa) } ?: pins,
            myLat = vm.posicion?.first, myLon = vm.posicion?.second,
            initialCenter = centro ?: GeoPoint(40.2, -3.7), initialZoom = if (centro != null) 11.0 else 6.3,
            onPulsacion = { a, b -> elegida = null; grupo = emptyList(); vm.buscaPaso(a, b) },
            onMapMoved = { b, z -> zoom = z; vm.buscaEnMapa(doubleArrayOf(b.latSouth, b.lonWest, b.latNorth, b.lonEast)) },
        )
        LayerPicker(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp))
        if (vm.query.paso != null) Surface({ vm.quitaPaso() }, Modifier.align(Alignment.TopCenter).padding(top = 72.dp), shape = RoundedCornerShape(10.dp), color = Pinsapo, contentColor = Color.White, shadowElevation = 4.dp) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (vm.cargando) "Buscando rutas que pasan por aquí" else if (vm.rutas.isEmpty()) "Ninguna ruta pasa por aquí" else if (vm.rutas.size == 1) "1 ruta pasa por aquí" else "${vm.rutas.size} rutas pasan por aquí", style = MaterialTheme.typography.labelLarge)
                Icon(Icons.Filled.Close, "Quitar", Modifier.padding(start = 10.dp).size(18.dp))
            }
        } else if (zoom >= 11) Text("Mantén pulsado un sitio para ver qué rutas pasan por él", Modifier.align(Alignment.TopCenter).padding(top = 72.dp).clip(RoundedCornerShape(8.dp)).background(Pinsapo.copy(alpha = 0.86f)).padding(horizontal = 12.dp, vertical = 5.dp), color = Color.White, style = MaterialTheme.typography.labelMedium)
        else if (vm.quedan) Text(
            "Acerca el mapa para ver todas", Modifier.align(Alignment.TopCenter).padding(top = 72.dp).clip(RoundedCornerShape(8.dp)).background(Pinsapo.copy(alpha = 0.86f)).padding(horizontal = 12.dp, vertical = 5.dp),
            color = Color.White, style = MaterialTheme.typography.labelMedium,
        )
        AnimatedVisibility(elegida != null || grupo.isNotEmpty(), Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            LazyColumn(Modifier.heightIn(max = 260.dp).padding(bottom = 10.dp)) {
                items(elegida?.let { listOf(it) } ?: grupo, key = { it.id }) { r -> TarjetaRuta(r.ficha(vm.distanciaA(r)), compacta = true) { onOpen(r.id) } }
            }
        }
    }
}

/** Compilación sin servidor: solo las rutas del móvil. */
@Composable
private fun SoloLocal(onOpenLocal: (Long) -> Unit) {
    val rutas by MaprogApp.instance.repo.trails.allTrails().collectAsState(initial = emptyList())
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
        item { Seccion("Rutas de tu móvil") }
        if (rutas.isEmpty()) item { Vacio("Todavía no hay rutas", "Graba una o importa un archivo GPX desde tu perfil.", icono = Icons.Filled.Explore) }
        items(rutas, key = { it.id }) { t -> TarjetaRuta(t.ficha()) { onOpenLocal(t.id) } }
    }
}

private fun activeFilters(q: SearchQuery): Int = listOfNotNull(
    q.activities.takeIf { it.isNotEmpty() }, q.minDistanceKm ?: q.maxDistanceKm, q.maxDifficulty, q.maxElevGainM, q.maxHours,
    if (q.onlyCircular) 1 else null, if (q.followedOnly) 1 else null,
    q.trailKinds.takeIf { it.isNotEmpty() }, q.communities.takeIf { it.isNotEmpty() }, q.provinces.takeIf { it.isNotEmpty() }, q.near.takeIf { !q.nearMe },
).size

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun FiltersSheet(initial: SearchQuery, onApply: (SearchQuery) -> Unit) {
    // Selección múltiple: conjuntos de valores elegidos (vacío = todos)
    var activities by remember { mutableStateOf(initial.activities) }
    var kinds by remember { mutableStateOf(initial.trailKinds) }
    // Distancia en km: 0 = sin mínimo, 100 = sin máximo
    var distRange by remember { mutableStateOf((initial.minDistanceKm ?: 0).toFloat()..(initial.maxDistanceKm ?: 100).toFloat()) }
    var maxDiff by remember { mutableStateOf((initial.maxDifficulty ?: 5).toFloat()) }
    var maxGain by remember { mutableStateOf((initial.maxElevGainM ?: 2000).toFloat()) }
    var maxHours by remember { mutableStateOf((initial.maxHours ?: 12).toFloat()) }
    var circular by remember { mutableStateOf(initial.onlyCircular) }
    var followed by remember { mutableStateOf(initial.followedOnly) }
    var communities by remember { mutableStateOf(initial.communities) }
    var provinces by remember { mutableStateOf(initial.provinces) }
    var near by remember { mutableStateOf(initial.near.takeIf { !initial.nearMe }) }
    var radius by remember { mutableStateOf(initial.radiusKm.toFloat().coerceIn(5f, 50f)) }
    var placeText by remember { mutableStateOf("") }
    var placeResults by remember { mutableStateOf<List<Place>>(emptyList()) }

    LaunchedEffect(placeText) {
        delay(350)
        placeResults = try { Social.places(placeText) } catch (_: Exception) { emptyList() }
    }

    val sinMarcas = SliderDefaults.colors(activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent)
    val dMin = distRange.start.toInt(); val dMax = distRange.endInclusive.toInt()
    // El botón queda siempre a la vista: no hace falta bajar hasta el final para aplicar un filtro
    Column {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Text("Filtros", style = MaterialTheme.typography.headlineMedium)

        // ---- Cerca de (pueblo o ciudad) ----
        Spacer(Modifier.height(20.dp))
        Text("Cerca de", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
        if (near != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(near!!.name + (near!!.province?.let { " ($it)" } ?: ""), Modifier.weight(1f))
                TextButton(onClick = { near = null }) { Text("Quitar") }
            }
            Text("Radio: ${radius.toInt()} km")
            Slider(value = radius, onValueChange = { radius = it }, valueRange = 5f..50f, steps = 8, colors = sinMarcas)
        } else {
            OutlinedTextField(
                value = placeText, onValueChange = { placeText = it },
                placeholder = { Text("Pueblo o ciudad (p. ej. Lanjarón)") },
                singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
            )
            placeResults.forEach { p ->
                Text(
                    p.name + (p.province?.let { ", $it" } ?: ""),
                    Modifier.fillMaxWidth().clickable { near = p; placeText = ""; placeResults = emptyList() }.padding(vertical = 8.dp),
                )
            }
        }

        // ---- Distancia, desnivel, duración, dificultad ----
        Spacer(Modifier.height(20.dp))
        Text(
            "Distancia: " + when {
                dMin == 0 && dMax >= 100 -> "cualquiera"
                dMax >= 100 -> "más de $dMin km"
                else -> "$dMin – $dMax km"
            },
            style = MaterialTheme.typography.titleMedium,
        )
        RangeSlider(value = distRange, onValueChange = { distRange = it }, valueRange = 0f..100f, steps = 19, colors = sinMarcas)
        Text("Subida: " + if (maxGain > 1999) "cualquiera" else "hasta ${Fmt.m(maxGain.toDouble())}", style = MaterialTheme.typography.titleMedium)
        Slider(value = maxGain, onValueChange = { maxGain = it }, valueRange = 100f..2000f, steps = 18, colors = sinMarcas)
        Text("Duración: " + if (maxHours > 11.9f) "cualquiera" else "hasta ${Math.round(maxHours)} h", style = MaterialTheme.typography.titleMedium)
        Slider(value = maxHours, onValueChange = { maxHours = it }, valueRange = 1f..12f, steps = 10, colors = sinMarcas)
        Text("Dificultad: " + if (maxDiff > 4.9f) "cualquiera" else if (maxDiff < 1.5f) "solo fáciles" else "hasta ${Difficulty.label(Math.round(maxDiff)).lowercase()}", style = MaterialTheme.typography.titleMedium)
        Slider(value = maxDiff, onValueChange = { maxDiff = it }, valueRange = 1f..5f, steps = 3, colors = sinMarcas)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Solo rutas circulares", Modifier.weight(1f))
            Switch(checked = circular, onCheckedChange = { circular = it })
        }
        // ---- Tipo de ruta (se pueden marcar varios: p. ej. PR y SL a la vez) ----
        Spacer(Modifier.height(20.dp))
        Text("Tipo de ruta", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = kinds.isEmpty(), onClick = { kinds = emptySet() }, label = { Text("Todas") })
            listOf("GR" to "GR, gran recorrido", "PR" to "PR, pequeño recorrido", "SL" to "SL, sendero local", "USUARIO" to "De la comunidad").forEach { (k, l) ->
                FilterChip(selected = k in kinds, onClick = { kinds = kinds.toggle(k) }, label = { Text(l) })
            }
        }

        // ---- Actividad (varias a la vez) ----
        Spacer(Modifier.height(20.dp))
        Text("Actividad", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = activities.isEmpty(), onClick = { activities = emptySet() }, label = { Text("Todas") })
            Activity.entries.forEach { a ->
                FilterChip(selected = a.key in activities, onClick = { activities = activities.toggle(a.key) }, label = { Text(a.label) }, leadingIcon = { Icon(a.icono(), null, Modifier.size(18.dp)) })
            }
        }

        // ---- Comunidades y provincias (varias a la vez) ----
        Spacer(Modifier.height(20.dp))
        Text("Comunidad autónoma", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = communities.isEmpty(), onClick = { communities = emptySet(); provinces = emptySet() }, label = { Text("Toda España") })
            Spain.communities.keys.forEach { c ->
                FilterChip(selected = c in communities, onClick = {
                    communities = communities.toggle(c)
                    // Si se quita una comunidad, se quitan también sus provincias
                    if (c !in communities) provinces = provinces - Spain.communities[c].orEmpty().toSet()
                }, label = { Text(c) })
            }
        }
        val provs = communities.flatMap { Spain.communities[it].orEmpty() }
        if (provs.size > communities.size) {
            Spacer(Modifier.height(8.dp))
            Text("Provincia", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = provinces.isEmpty(), onClick = { provinces = emptySet() }, label = { Text("Todas") })
                provs.forEach { p -> FilterChip(selected = p in provinces, onClick = { provinces = provinces.toggle(p) }, label = { Text(p) }) }
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Solo de autores que sigo", Modifier.weight(1f))
            Switch(checked = followed, onCheckedChange = { followed = it }, enabled = Social.currentUserId() != null)
        }
        Spacer(Modifier.height(16.dp))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onApply(SearchQuery(text = initial.text)) }) { Text("Quitar filtros") }
            BotonPrincipal(modifier = Modifier.weight(1f).padding(start = 12.dp).height(52.dp), onClick = {
                onApply(initial.copy(
                    activities = activities,
                    trailKinds = kinds,
                    minDistanceKm = dMin.takeIf { it >= 1 },
                    maxDistanceKm = dMax.takeIf { it < 100 },
                    maxDifficulty = Math.round(maxDiff).takeIf { it < 5 },
                    maxElevGainM = (Math.round(maxGain / 100) * 100).takeIf { it < 2000 },
                    maxHours = Math.round(maxHours).takeIf { it < 12 },
                    onlyCircular = circular,
                    followedOnly = followed,
                    communities = communities,
                    provinces = provinces,
                    near = near ?: initial.near.takeIf { initial.nearMe },
                    nearMe = near == null && initial.nearMe,
                    radiusKm = if (near == null && initial.nearMe) initial.radiusKm else radius.toInt(),
                    sort = if (near != null && initial.near != near) Sort.NEAREST else if (near == null && !initial.nearMe && initial.sort == Sort.NEAREST) Sort.POPULAR else initial.sort,
                    // Al elegir un pueblo, se deja de limitar a la parte del mapa que se ve
                    bbox = if (near != null) null else initial.bbox,
                ))
            }) { Text("Ver rutas") }
        }
    }
}

/** Añade el valor si no está y lo quita si ya estaba (para los filtros de selección múltiple). */
private fun Set<String>.toggle(v: String): Set<String> = if (v in this) this - v else this + v
