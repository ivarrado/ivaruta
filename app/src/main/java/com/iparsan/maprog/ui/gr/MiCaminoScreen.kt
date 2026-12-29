package com.iparsan.maprog.ui.gr

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.data.HechaEntity
import com.iparsan.maprog.remote.Place
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.ui.components.*
import com.iparsan.maprog.ui.theme.Granada
import com.iparsan.maprog.ui.theme.cifra
import com.iparsan.maprog.util.Coordenadas
import com.iparsan.maprog.util.Fmt
import com.iparsan.maprog.util.Nombres
import com.iparsan.maprog.util.TrackMath
import com.iparsan.maprog.util.TrackPt
import com.iparsan.maprog.util.Ubicacion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.util.GeoPoint

/** Un color para cada Camino del recorrido, en el mapa y en la lista. */
private val COLORES = listOf(Color(0xFFC21858), Color(0xFF1A73E8), Color(0xFFB45F06), Color(0xFF0B7F78), Color(0xFF7A3EB1), Color(0xFF5B6B2A))
private const val SALIDA = "tu punto de salida"
private const val AQUI = "donde estás"
private fun String.may() = replaceFirstChar { it.uppercase() }

/** La entrada a tu Camino, arriba en la lista de los Caminos. */
@Composable
internal fun EntradaMiCamino(onClick: () -> Unit) {
    val plan by MiCamino.plan.collectAsState()
    Surface(onClick, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Signpost, null, Modifier.size(28.dp))
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Tu Camino a Santiago", style = MaterialTheme.typography.titleMedium)
                Text(plan?.let { "Sigue por donde lo dejaste, desde ${it.origen.nombre}" } ?: "Desde tu casa o desde donde estás, por el Camino más cercano", style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Filled.ChevronRight, null)
        }
    }
}

/** El Camino oficial más cercano a tu casa o a donde estás, encadenado con los siguientes hasta Santiago, día a día. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MiCaminoScreen(onBack: () -> Unit, onOpenLocal: (Long) -> Unit, onOpenRemote: (String) -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val repo = MaprogApp.instance.repo
    val plan by MiCamino.plan.collectAsState(); val casa by MiCamino.casa.collectAsState()
    val hechas by repo.hechas.todas().collectAsState(initial = emptyList()); val si = remember(hechas) { hechas.map { it.remoteId }.toSet() }
    /** De dónde se está mirando, antes de empezar: latitud, longitud y nombre */
    var mirando by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var cual by rememberSaveable { mutableIntStateOf(0) }
    var elige by rememberSaveable { mutableStateOf<String?>(null) }
    var mapa by rememberSaveable { mutableStateOf(false) }; var menu by remember { mutableStateOf(false) }; var dejar by rememberSaveable { mutableStateOf(false) }
    var buscando by remember { mutableStateOf(false) }; var abriendo by remember { mutableStateOf<String?>(null) }
    val salida = plan?.origen ?: remember(mirando) { mirando?.let { MiCamino.Sitio(it[0].toDouble(), it[1].toDouble(), it[2]) } }
    fun mira(s: MiCamino.Sitio) { cual = 0; mirando = listOf(s.lat.toString(), s.lon.toString(), s.nombre) }
    fun atras() { when { elige != null -> elige = null; mapa -> mapa = false; plan == null && mirando != null -> mirando = null; else -> onBack() } }
    BackHandler(elige != null || mapa || plan == null && mirando != null) { atras() }

    fun aqui() = scope.launch {
        if (buscando) return@launch
        buscando = true
        // Dentro de casa la primera posición tarda: se insiste una vez antes de rendirse
        val u = Ubicacion.actual(ctx) ?: Ubicacion.actual(ctx); buscando = false
        if (u != null) mira(MiCamino.Sitio(u.latitude, u.longitude, AQUI)) else Toast.makeText(ctx, "No se sabe dónde estás. Enciende la ubicación del móvil y vuelve a probar.", Toast.LENGTH_LONG).show()
    }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> if (r.values.any { it }) aqui() }

    when (elige) {
        "casa" -> { EligeSitio("¿Dónde está tu casa?", "Acércate y toca tu calle. Se guarda solo en este móvil.", "Esta es mi casa", casa, ::atras) { la, lo, _ -> MiCamino.Sitio(la, lo, MiCamino.CASA).let { MiCamino.ponCasa(it); elige = null; mira(it) } }; return }
        "otro" -> { EligeSitio("¿Desde dónde sales?", "Busca un pueblo o toca el mapa.", "Salir de aquí", null, ::atras) { la, lo, n -> elige = null; mira(MiCamino.Sitio(la, lo, n ?: SALIDA)) }; return }
    }

    val (red, fallo, otra) = pide(Unit) { RedCaminos.carga(ctx) }
    val propuestas by produceState<List<Propuesta>?>(null, red, salida, plan?.etapa) {
        value = null; val s = salida; val p = plan
        if (red != null && s != null) value = withContext(Dispatchers.Default) { if (p != null) listOfNotNull(red.repite(p)) else red.propone(s.lat, s.lon) }
    }
    val x = propuestas?.let { it.getOrNull(cual) ?: it.firstOrNull() }
    if (mapa && x != null && salida != null) { MapaEntero(x, salida, ::atras); return }

    Column(Modifier.fillMaxSize()) {
        TopAppBar({ Text("Tu Camino a Santiago", style = MaterialTheme.typography.headlineSmall) }, navigationIcon = { IconButton(::atras) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } }, actions = {
            if (plan != null) Box {
                IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "Más opciones") }
                DropdownMenu(menu, { menu = false }) { DropdownMenuItem({ Text("Dejarlo y elegir otra salida") }, { menu = false; dejar = true }) }
            }
        })
        if (dejar) AlertDialog({ dejar = false }, title = { Text("¿Dejar este Camino?") }, text = { Text("Podrás elegir otra salida. Las etapas que has marcado siguen marcadas.") },
            confirmButton = { TextButton({ dejar = false; mirando = null; MiCamino.empieza(null) }) { Text("Dejarlo") } }, dismissButton = { TextButton({ dejar = false }) { Text("Seguir con él") } })
        when {
            salida == null -> Salidas(casa, buscando, { casa?.let(::mira) ?: run { elige = "casa" } }, { elige = "casa" },
                { if (Ubicacion.alguna(ctx)) aqui() else permiso.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }, { elige = "otro" })
            red == null && fallo != null -> Vacio("No se han podido cargar los Caminos", fallo, icono = Icons.Filled.CloudOff, accion = "Reintentar", onAccion = otra)
            propuestas == null -> repeat(4) { EsqueletoTarjeta() }
            x == null -> Vacio("Ya estás en Santiago", "Desde aquí sale el Camino de Fisterra y Muxía, que está en la lista de Caminos.", icono = Icons.Filled.Flag)
            else -> Itinerario(x, propuestas.orEmpty(), salida, plan != null, si, abriendo, { cual = it }, { mapa = true }, { red?.let { r -> MiCamino.empieza(r.plan(x, salida.copy(nombre = if (salida.nombre == AQUI) SALIDA else salida.nombre))) } }) { i, titulo ->
                val j = x.jornadas[i]; val desde = salida.takeIf { i == 0 && x.andando }; val of = j.oficial
                if (of != null && desde == null) onOpenRemote(of.id) else if (abriendo == null) scope.launch {
                    abriendo = j.clave
                    try { onOpenLocal(MiCamino.abre(j, i + 1, titulo, desde) { Toast.makeText(ctx, "No se ha podido calcular cómo llegar al Camino: la ruta empieza donde lo tomas.", Toast.LENGTH_LONG).show() }) }
                    catch (e: CancellationException) { throw e } catch (e: Exception) { Toast.makeText(ctx, Social.explica(e), Toast.LENGTH_LONG).show() } finally { abriendo = null }
                }
            }
        }
    }
}

/** De dónde se sale. */
@Composable
private fun Salidas(casa: MiCamino.Sitio?, buscando: Boolean, onCasa: () -> Unit, onCambiaCasa: () -> Unit, onAqui: () -> Unit, onOtro: () -> Unit) {
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        item { Text("Elige de dónde sales. La app busca el Camino oficial que pasa más cerca y te lleva por él, enlazando con los siguientes, hasta Santiago de Compostela.", Modifier.padding(top = 4.dp, bottom = 14.dp), style = MaterialTheme.typography.bodyLarge) }
        item { Opcion(Icons.Filled.Home, "Desde mi casa", if (casa == null) "La marcas en el mapa la primera vez" else "Ya sabemos dónde está", onCasa) { if (casa != null) TextButton(onCambiaCasa) { Text("Cambiar") } } }
        item { Opcion(Icons.Filled.MyLocation, "Desde donde estoy", if (buscando) "Buscando tu posición" else "Usa la ubicación del móvil", onAqui) { if (buscando) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp) } }
        item { Opcion(Icons.Filled.Place, "Desde otro sitio", "Un pueblo, una ciudad o un punto del mapa", onOtro) {} }
    }
}

@Composable
private fun Opcion(icono: ImageVector, titulo: String, detalle: String, onClick: () -> Unit, extra: @Composable () -> Unit) {
    Surface(onClick, Modifier.fillMaxWidth().padding(vertical = 5.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icono, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(titulo, style = MaterialTheme.typography.titleMedium); Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            extra()
        }
    }
}

private fun colores(x: Propuesta): Map<String, Color> = x.caminos.map { it.first }.distinct().mapIndexed { i, c -> c to COLORES[i % COLORES.size] }.toMap()

private fun lineas(x: Propuesta, salida: MiCamino.Sitio): List<MapLine> {
    val color = colores(x); val out = ArrayList<MapLine>()
    if (x.entrada.lejos > Propuesta.CERCA_M) out += MapLine(listOf(TrackPt(salida.lat, salida.lon), TrackPt(x.entrada.lat, x.entrada.lon)), 0xFFFFC42E.toInt(), 4f, discontinua = true)
    // Una línea por Camino; si hay un salto (el mar), se corta
    var pts = ArrayList<TrackPt>(); var de: String? = null
    fun cierra() { if (pts.size > 1) out += MapLine(pts, color.getValue(de!!).toArgb(), 5f); pts = ArrayList() }
    for (t in x.jornadas.flatMap { it.trozos }) { if (de != t.camino || pts.isNotEmpty() && TrackMath.distance(pts.last(), t.linea.first()) > 3000) { cierra(); de = t.camino }; pts.addAll(t.linea) }
    cierra(); return out
}
private fun pines(x: Propuesta, salida: MiCamino.Sitio): List<MapPin> {
    val fin = x.jornadas.last().trozos.last().linea.last()
    return listOf(MapPin(fin.lat, fin.lon, "Santiago de Compostela", Marca.Extremo(0xFF14211F.toInt(), "F")), MapPin(salida.lat, salida.lon, salida.nombre.may(), Marca.Extremo(0xFF1E8E3E.toInt(), "S")))
}
private fun entero(x: Propuesta, salida: MiCamino.Sitio) = listOf(TrackPt(salida.lat, salida.lon)) + x.jornadas.flatMap { j -> j.trozos.flatMap { listOf(it.linea.first(), it.linea[it.linea.size / 2], it.linea.last()) } }

@Composable
private fun MapaEntero(x: Propuesta, salida: MiCamino.Sitio, onBack: () -> Unit) {
    val l = remember(x) { lineas(x, salida) }; val p = remember(x) { pines(x, salida) }; val f = remember(x) { entero(x, salida) }
    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        OsmMap(Modifier.fillMaxSize(), layer = MapPrefs.layer, lines = l, pins = p, fitTo = f)
        Box(Modifier.padding(12.dp)) { BotonMapa(Icons.AutoMirrored.Filled.ArrowBack, "Volver", onClick = onBack) }
        Box(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)) { LayerPicker() }
    }
}

@Composable
private fun Itinerario(
    x: Propuesta, todas: List<Propuesta>, salida: MiCamino.Sitio, empezado: Boolean, si: Set<String>, abriendo: String?,
    onCual: (Int) -> Unit, onMapa: () -> Unit, onEmpieza: () -> Unit, onAbre: (Int, String) -> Unit,
) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val repo = MaprogApp.instance.repo
    val color = remember(x) { colores(x) }; val gris = MaterialTheme.colorScheme.onSurfaceVariant
    val hechas = x.jornadas.filter { it.hecha(si) }; val siguiente = x.jornadas.indexOfFirst { !it.hecha(si) }
    fun titulo(i: Int): String { val j = x.jornadas[i]; val de = if (i == 0 && (x.andando || j.desde.isEmpty())) salida.nombre.may() else j.desde; return if (de.isEmpty()) j.hasta else "$de – ${j.hasta}" }
    LazyColumn(contentPadding = PaddingValues(bottom = 28.dp)) {
        item("mapa") {
            val l = remember(x) { lineas(x, salida) }; val p = remember(x) { pines(x, salida) }; val f = remember(x) { entero(x, salida) }
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(230.dp).clip(RoundedCornerShape(18.dp))) {
                OsmMap(Modifier.fillMaxSize(), layer = MapPrefs.layer, lines = l, pins = p, fitTo = f, interactivo = false)
                Box(Modifier.matchParentSize().clickable(onClickLabel = "Ver el mapa entero", onClick = onMapa))
                Box(Modifier.align(Alignment.TopEnd).padding(10.dp)) { BotonMapa(Icons.Filled.Fullscreen, "Ver el mapa entero", onClick = onMapa) }
            }
        }
        item("resumen") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text(x.caminos.first().first, style = MaterialTheme.typography.headlineMedium)
                val donde = if (x.entrada.lejos <= Propuesta.CERCA_M) "pasa por ahí mismo" else "pasa a ${Fmt.km(x.entrada.lejos)}"
                Text(if (x === todas.first() || empezado) "Es el Camino oficial más cercano a ${salida.nombre}: $donde." else "Otra opción desde ${salida.nombre}: $donde.", Modifier.padding(top = 4.dp), color = gris)
                Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                    if (empezado) { Dato("Hechas", "${hechas.size} de ${x.jornadas.size}", Modifier.weight(1f), 28); Dato("Recorridos", Fmt.km(hechas.sumOf { it.metros }), Modifier.weight(1f), 28); Dato("Quedan", Fmt.km(x.metros - hechas.sumOf { it.metros }), Modifier.weight(1f), 28) }
                    else { Dato("Hasta Santiago", Fmt.km(x.metros), Modifier.weight(1f), 28); Dato("Etapas", "${x.jornadas.size}", Modifier.weight(1f), 28); Dato("Subida", Fmt.m(x.desnivel), Modifier.weight(1f), 28) }
                }
                if (empezado) LinearProgressIndicator({ (hechas.sumOf { it.metros } / x.metros).toFloat() }, Modifier.fillMaxWidth().padding(top = 14.dp), drawStopIndicator = {})
            }
        }
        if (!empezado) item("empezar") { BotonPrincipal(onEmpieza, Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp).height(54.dp)) { Text("Hacer este Camino") } }
        else if (siguiente >= 0) item("siguiente") {
            val j = x.jornadas[siguiente]
            Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.padding(16.dp)) {
                    Text(if (hechas.isEmpty()) "Para empezar" else "La siguiente", style = MaterialTheme.typography.labelLarge, color = gris)
                    Text(titulo(siguiente), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.titleLarge)
                    Text(detalle(x, siguiente), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = gris)
                    BotonPrincipal({ onAbre(siguiente, titulo(siguiente)) }, Modifier.fillMaxWidth().padding(top = 12.dp).height(50.dp), enabled = abriendo == null) { Text(if (abriendo == j.clave) "Preparando la ruta" else "Ver la etapa y seguirla") }
                }
            }
        } else item("fin") { Vacio("Has llegado a Santiago", "${x.jornadas.size} etapas y ${Fmt.km(x.metros)} andados desde ${salida.nombre}. ¡Buen Camino!", icono = Icons.Filled.Flag) }

        if (!x.andando && x.entrada.lejos > Propuesta.CERCA_M && (!empezado || siguiente == 0)) item("llegar") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.DirectionsBus, null, tint = gris)
                Text("Primero tienes que llegar al Camino, que está a ${Fmt.km(x.entrada.lejos)} de ${salida.nombre}.", Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyMedium)
                TextButton({ runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${x.entrada.lat},${x.entrada.lon}(${Uri.encode("Inicio del Camino")})"))) }.onFailure { Toast.makeText(ctx, "No hay ninguna app de mapas", Toast.LENGTH_SHORT).show() } }) { Text("Cómo llegar") }
            }
        }
        if (x.caminos.size > 1) {
            item("porTitulo") { Seccion("Por dónde vas") }
            itemsIndexed(x.caminos, key = { i, _ -> "por$i" }) { _, (nombre, m) ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(color.getValue(nombre))); Text(nombre, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyLarge); Text(Fmt.km(m), style = cifra(18))
                }
            }
        }
        if (!empezado && todas.size > 1) {
            item("otrasTitulo") { Seccion("También pasan cerca") }
            itemsIndexed(todas, key = { i, _ -> "otra$i" }) { i, o ->
                if (o !== x) Row(Modifier.fillMaxWidth().clickable { onCual(i) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(o.caminos.first().first, style = MaterialTheme.typography.titleSmall); Text("A ${Fmt.km(o.entrada.lejos)}. Hasta Santiago, ${Fmt.km(o.metros)} en ${o.jornadas.size} etapas", style = MaterialTheme.typography.bodySmall, color = gris) }
                    Icon(Icons.Filled.ChevronRight, null, tint = gris)
                }
            }
        }
        item("diasTitulo") { Seccion("Día a día") }
        itemsIndexed(x.jornadas, key = { i, j -> "$i ${j.clave}" }) { i, j ->
            val antes = x.jornadas.getOrNull(i - 1)?.trozos?.last()
            if (antes != null) TrackMath.distance(antes.linea.last(), j.trozos.first().linea.first()).let { h ->
                if (h > 3000) Text(if (h > 60_000) "De ${antes.hasta ?: "aquí"} a ${j.desde.ifEmpty { "la siguiente etapa" }} se va en barco o en avión." else "Entre ${antes.hasta ?: "aquí"} y ${j.desde.ifEmpty { "la siguiente etapa" }} hay ${Fmt.km(h)} sin Camino oficial.",
                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.tertiaryContainer).padding(12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
            }
            val hecha = j.hecha(si)
            Row(Modifier.fillMaxWidth().clickable(enabled = abriendo == null) { onAbre(i, titulo(i)) }.padding(start = 6.dp, end = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ scope.launch { for (t in j.trozos) if (hecha) repo.hechas.quita(t.clave) else if (t.clave !in si) repo.hechas.pon(HechaEntity(t.clave, t.etapa.name, t.etapa.ref, System.currentTimeMillis())) } }) {
                    if (abriendo == j.clave) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    else Icon(if (hecha) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, if (hecha) "Hecha. Toca para desmarcar" else "Marcar como hecha", tint = if (hecha) Color(0xFF2E8B57) else MaterialTheme.colorScheme.outline)
                }
                Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                    Text(titulo(i), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        for (c in j.trozos.map { it.camino }.distinct()) Box(Modifier.padding(end = 5.dp).size(8.dp).clip(CircleShape).background(color.getValue(c)))
                        Text(detalle(x, i), style = MaterialTheme.typography.bodySmall, color = gris)
                    }
                }
                Column(horizontalAlignment = Alignment.End) { Text(Fmt.km(j.metros), style = cifra(20)); if (!j.enBarco) Text("+${Math.round(j.desnivel)} m", style = MaterialTheme.typography.bodySmall, color = gris) }
            }
        }
        item("nota") { Text("Las etapas son las oficiales. Donde se pasa de un Camino a otro, la app junta los trozos.", Modifier.fillMaxWidth().padding(16.dp), style = MaterialTheme.typography.bodySmall, color = gris, textAlign = TextAlign.Center) }
    }
}

/** «Día 3, Granada» */
private fun detalle(x: Propuesta, i: Int): String {
    val j = x.jornadas[i]
    return listOfNotNull("Día ${i + 1}", j.trozos.first().etapa.province, "en barco".takeIf { j.enBarco }, "más ${Fmt.km(x.entrada.lejos)} hasta el Camino".takeIf { i == 0 && x.andando }).joinToString(", ")
}

/** Un mapa para marcar un sitio, con buscador de pueblos. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EligeSitio(titulo: String, nota: String, boton: String, inicial: MiCamino.Sitio?, onBack: () -> Unit, onElige: (Double, Double, String?) -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var punto by rememberSaveable { mutableStateOf(inicial?.let { listOf(it.lat, it.lon) }) }; var nombre by rememberSaveable { mutableStateOf<String?>(null) }
    var texto by rememberSaveable { mutableStateOf("") }; var res by remember { mutableStateOf<List<Place>>(emptyList()) }
    fun va(la: Double, lo: Double, n: String?, zoom: Double) { punto = listOf(la, lo); nombre = n; texto = ""; res = emptyList(); MapZoom.va(la, lo, zoom) }
    LaunchedEffect(texto) { delay(350); res = if (Coordenadas.lee(texto) != null) emptyList() else runCatching { Social.places(texto) }.getOrDefault(emptyList()) }
    fun aqui() = scope.launch { Ubicacion.actual(ctx)?.let { va(it.latitude, it.longitude, null, 16.5) } ?: Toast.makeText(ctx, "No se sabe dónde estás. Enciende la ubicación del móvil y vuelve a probar.", Toast.LENGTH_LONG).show() }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> if (r.values.any { it }) aqui() }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar({ Text(titulo, style = MaterialTheme.typography.headlineSmall) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } })
        Text(nota, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(texto, { texto = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), placeholder = { Text("Busca tu pueblo o ciudad") }, leadingIcon = { Icon(Icons.Filled.Search, null) }, singleLine = true, shape = RoundedCornerShape(14.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val pines = remember(punto) { listOfNotNull(punto?.let { MapPin(it[0], it[1], titulo, Marca.Gota(Icons.Filled.Home, Granada.toArgb(), grande = true)) }) }
            OsmMap(Modifier.fillMaxSize(), layer = MapPrefs.layer, pins = pines, initialCenter = punto?.let { GeoPoint(it[0], it[1]) } ?: GeoPoint(40.2, -3.7), initialZoom = if (punto != null) 15.5 else 5.8, onToque = { a, b -> punto = listOf(a, b); nombre = null })
            Box(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)) { BotonMapa(Icons.Filled.MyLocation, "Usar donde estoy ahora") { if (Ubicacion.alguna(ctx)) aqui() else permiso.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) } }
            val coord = remember(texto) { Coordenadas.lee(texto) }
            if (coord != null || res.isNotEmpty()) Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(14.dp), shadowElevation = 6.dp) {
                Column {
                    if (coord != null) Text("Ir a ${Coordenadas.sexagesimal(coord.first, coord.second)}", Modifier.fillMaxWidth().clickable { va(coord.first, coord.second, null, 16.0) }.padding(16.dp))
                    res.take(5).forEach { p -> val n = p.name + (p.province?.let { ", $it" } ?: ""); Text(n, Modifier.fillMaxWidth().clickable { va(p.lat, p.lon, n, 14.5) }.padding(horizontal = 16.dp, vertical = 13.dp), style = MaterialTheme.typography.bodyLarge) }
                }
            }
        }
        BotonPrincipal({ punto?.let { onElige(it[0], it[1], nombre) } }, Modifier.fillMaxWidth().padding(16.dp).navigationBarsPadding().height(54.dp), enabled = punto != null) { Text(boton) }
    }
}
