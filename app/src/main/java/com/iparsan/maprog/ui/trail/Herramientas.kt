package com.iparsan.maprog.ui.trail

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.data.Formato
import com.iparsan.maprog.data.ListEntity
import com.iparsan.maprog.data.ListEntryEntity
import com.iparsan.maprog.data.TrailFull
import com.iparsan.maprog.remote.HoraMeteo
import com.iparsan.maprog.remote.Meteo
import com.iparsan.maprog.ui.components.*
import com.iparsan.maprog.ui.theme.cifra
import com.iparsan.maprog.util.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.io.FileOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class Herramienta(val titulo: String, val icono: ImageVector) {
    TRESD("Verla en 3D", Icons.Filled.ViewInAr), TIEMPO("Tiempo por horas", Icons.Filled.WbCloudy), JORNADAS("Hacerla en varios días", Icons.Filled.NightShelter),
    RELOJ("Pasarla al reloj", Icons.Filled.Watch), PAPEL("Hoja para imprimir", Icons.Filled.Print), POSTAL("Imagen para compartir", Icons.Filled.Image), EDITAR("Editar el recorrido", Icons.Filled.ContentCut),
}

/** Lo que se puede hacer con la ruta, en una cuadrícula de dos columnas. */
@Composable
fun CuadriculaHerramientas(conEditar: Boolean, onElige: (Herramienta) -> Unit) {
    Seccion("Prepárala")
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Herramienta.entries.filter { it != Herramienta.EDITAR || conEditar }.chunked(2).forEach { par ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                par.forEach { h ->
                    Surface({ onElige(h) }, Modifier.weight(1f).height(60.dp), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(h.icono, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(h.titulo, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleSmall, maxLines = 2)
                        }
                    }
                }
                if (par.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Fuentes, refugios, miradores y cimas junto al camino, con el kilómetro en el que están. */
@Composable
fun EnElCamino(sitios: List<EnRuta>) {
    if (sitios.isEmpty()) return
    var todos by rememberSaveable { mutableStateOf(false) }
    Seccion("En el camino")
    val lista = if (todos) sitios else sitios.take(5)
    lista.forEach { e ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
                Icon(iconoWaypoint(Sitios.waypoint(e.sitio.tipo)), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(e.sitio.nombreVisible, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val d = listOfNotNull(Sitios.etiqueta(e.sitio.tipo).takeIf { e.sitio.nombre.isNotEmpty() }, e.sitio.ele.takeIf { it > 0 }?.let { Fmt.m(it.toDouble()) }, if (e.desvioM > 40) "a ${Fmt.km(e.desvioM)} del camino" else null).joinToString(", ")
                if (d.isNotEmpty()) Text(d, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("km " + String.format(java.util.Locale("es", "ES"), "%.1f", e.metros / 1000), style = cifra(18), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (sitios.size > 5) TextButton({ todos = !todos }, Modifier.padding(horizontal = 6.dp)) { Text(if (todos) "Ver menos" else "Ver los ${sitios.size}") }
    Text("Datos de OpenStreetMap. Las fuentes pueden estar secas y no todas están analizadas.", Modifier.padding(horizontal = 16.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Tiempo y desnivel de cada kilómetro de una ruta grabada. */
@Composable
fun TablaParciales(p: List<Parcial>) {
    if (p.size < 2) return
    var todos by rememberSaveable { mutableStateOf(false) }
    val lento = p.maxOf { it.ritmoS }.coerceAtLeast(1); val rapido = p.filter { it.metros > 500 }.minByOrNull { it.ritmoS }
    Seccion("Kilómetro a kilómetro")
    (if (todos) p else p.take(6)).forEach { k ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (k.metros > 950) "${k.km}" else Fmt.km(k.metros), Modifier.width(52.dp), style = cifra(18))
            Box(Modifier.weight(1f).height(22.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth((k.ritmoS.toFloat() / lento).coerceIn(0.05f, 1f)).background(if (k === rapido) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)))
            }
            Text(Fmt.duration(k.segundos).removePrefix("0:"), Modifier.width(64.dp).padding(start = 10.dp), style = cifra(18))
            Text("+${Math.round(k.subeM)} m", Modifier.width(58.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (p.size > 6) TextButton({ todos = !todos }, Modifier.padding(horizontal = 6.dp)) { Text(if (todos) "Ver menos" else "Ver los ${p.size}") }
}

private fun avisa(ctx: Context, s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()
fun comparte(ctx: Context, uri: Uri, mime: String, titulo: String) = ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri("", uri) }, titulo))

/** Abre la hoja o la acción de cada herramienta. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsaHerramienta(h: Herramienta, t: TrailFull, sitios: List<EnRuta>, onAbrirLista: () -> Unit, onCerrar: () -> Unit) {
    val ctx = LocalContext.current
    when (h) {
        Herramienta.TIEMPO -> ModalBottomSheet(onCerrar, sheetState = rememberModalBottomSheetState(true)) { TiempoEnRuta(t, sitios) }
        Herramienta.JORNADAS -> ModalBottomSheet(onCerrar, sheetState = rememberModalBottomSheetState(true)) { HojaJornadas(t, onAbrirLista) }
        Herramienta.RELOJ -> ModalBottomSheet(onCerrar) { HojaReloj(t) }
        Herramienta.PAPEL, Herramienta.POSTAL -> {
            LaunchedEffect(h) {
                try {
                    val repo = MaprogApp.instance.repo
                    if (h == Herramienta.PAPEL) { val (f, u) = repo.archivo(t.name, "pdf"); Papel.pdf(ctx, t, sitios, f); comparte(ctx, u, "application/pdf", "Imprimir o enviar la hoja de ruta") }
                    else { val b = Papel.postal(ctx, t); val (f, u) = repo.archivo(t.name, "jpg"); kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } }; comparte(ctx, u, "image/jpeg", "Compartir la imagen") }
                } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { avisa(ctx, "No se ha podido crear. Comprueba que hay conexión para descargar el mapa.") }
                onCerrar()
            }
            AlertDialog({}, confirmButton = {}, text = { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(30.dp)); Text(if (h == Herramienta.PAPEL) "Preparando la hoja con el mapa" else "Preparando la imagen", Modifier.padding(start = 18.dp)) } })
        }
        else -> {}
    }
}

// ---------------------------------------------------------------- El tiempo a lo largo de la ruta

private data class Paso(val nombre: String, val metros: Double, val p: TrackPt, val segundos: Long)

@Composable
private fun TiempoEnRuta(t: TrailFull, sitios: List<EnRuta>) {
    val dura = if (t.totalTimeS > 0) t.totalTimeS else Tiempo.estimado(t.distanceM, t.elevGainM, t.elevLossM, t.activity)
    val pasos = remember(t.points) {
        val ac = TrackMath.cumulative(t.points); val c = Ritmo.coste(t.points, ac); val total = ac.last(); val alto = t.points.indices.maxByOrNull { t.points[it].ele }!!
        val out = mutableListOf(Triple("Salida", 0.0, t.points.first()), Triple("Llegada", total, t.points.last()))
        fun mete(n: String, m: Double, p: TrackPt) { if (out.none { kotlin.math.abs(it.second - m) < total * 0.09 }) out += Triple(n, m, p) }
        mete("Punto más alto", ac[alto], t.points[alto])
        sitios.filter { it.sitio.tipo in "RO" }.forEach { mete(it.sitio.nombreVisible, it.metros, Edita.enDistancia(t.points, ac, it.metros)) }
        for (f in listOf(0.5, 0.25, 0.75)) mete("Kilómetro ${Math.round(total * f / 1000)}", total * f, Edita.enDistancia(t.points, ac, total * f))
        out.sortedBy { it.second }.take(7).map { (n, m, p) -> Paso(n, m, p, Ritmo.segundosEn(t.points, ac, c, m, dura)) }
    }
    val hoy = LocalDate.now(); val tarde = LocalTime.now().hour >= 13
    var dia by rememberSaveable { mutableIntStateOf(if (tarde) 1 else 0) }
    var media by rememberSaveable { mutableFloatStateOf(if (tarde) 18f else (LocalTime.now().hour * 2 + 2f).coerceIn(18f, 40f)) } // medias horas desde las 0:00
    val sale = hoy.plusDays(dia.toLong()).atTime((media / 2).toInt(), if (media.toInt() % 2 == 1) 30 else 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val previsto by produceState<Map<Paso, com.iparsan.maprog.remote.Prevision?>?>(null, pasos) {
        value = coroutineScope { pasos.map { p -> async { p to Meteo.prevision(p.p.lat, p.p.lon, p.p.ele) } }.awaitAll().toMap() }
    }
    Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().verticalScroll(rememberScrollState())) {
        Text("El tiempo en la ruta", style = MaterialTheme.typography.headlineMedium)
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Hoy", "Mañana", hoy.plusDays(2).dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale("es", "ES")).replaceFirstChar { it.uppercase() }).forEachIndexed { i, s -> FilterChip(dia == i, { dia = i }, { Text(s) }) }
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) { Text("Sales a las", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Text(Fmt.horaCorta(sale), style = cifra(28), color = MaterialTheme.colorScheme.primary) }
        Slider(media, { media = Math.round(it).toFloat() }, valueRange = 8f..44f)
        val v = previsto
        if (v == null) Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        else if (v.values.all { it == null || it.porHoras.isEmpty() }) Text("La previsión por horas no está disponible ahora. Vuelve a probar dentro de un rato.", Modifier.padding(vertical = 20.dp))
        else {
            val filas = pasos.map { it to v[it]?.a(sale + it.segundos * 1000) }
            consejo(filas.mapNotNull { it.second })?.let { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.tertiaryContainer).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer); Text(c, Modifier.padding(start = 10.dp), color = MaterialTheme.colorScheme.onTertiaryContainer, style = MaterialTheme.typography.bodyMedium)
                }
            }
            filas.forEach { (p, h) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(Fmt.horaCorta(sale + p.segundos * 1000), Modifier.width(54.dp), style = cifra(20))
                    Column(Modifier.weight(1f)) { Text(p.nombre, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(Fmt.m(p.p.ele), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (h == null) Text("Sin datos aún", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else {
                        Icon(iconoCielo(h.cielo), Meteo.texto(h.cielo), Modifier.size(24.dp), tint = MaterialTheme.colorScheme.secondary)
                        Text("${Math.round(h.grados)}°", Modifier.width(46.dp).padding(start = 10.dp), style = cifra(22))
                        Column(Modifier.width(92.dp)) {
                            Text("${Math.round(h.viento)} km/h", style = MaterialTheme.typography.bodySmall)
                            Text(if (h.lluvia >= 0.1) String.format(java.util.Locale("es", "ES"), "%.1f mm", h.lluvia) else if (h.sensacion < h.grados - 2) "Se notan ${Math.round(h.sensacion)}°" else "Sin lluvia", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        Text("Horas calculadas a un ritmo medio y sin paradas. Previsión: MET Norway (CC BY 4.0).", Modifier.padding(vertical = 14.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun iconoCielo(cielo: String): ImageVector { val c = cielo.substringBefore('_'); return when { "thunder" in c -> Icons.Filled.Thunderstorm; "snow" in c -> Icons.Filled.AcUnit; "sleet" in c || "rain" in c -> Icons.Filled.WaterDrop; c == "fog" -> Icons.Filled.Dehaze; c == "clearsky" || c == "fair" -> if (cielo.endsWith("night")) Icons.Filled.NightsStay else Icons.Filled.WbSunny; c == "partlycloudy" -> Icons.Filled.WbCloudy; else -> Icons.Filled.Cloud } }

/** Lo peor que hay en el camino, dicho en una frase. */
internal fun consejo(h: List<HoraMeteo>): String? = when {
    h.isEmpty() -> null
    h.any { "thunder" in it.cielo } -> "Hay tormenta prevista en la ruta. En las cimas y los collados es peligroso: mejor otro día."
    h.maxOf { it.viento } >= 50 -> "Viento muy fuerte, de hasta ${Math.round(h.maxOf { it.viento })} km/h. En las crestas cuesta mantenerse de pie."
    h.any { "snow" in it.cielo } -> "Hay nieve prevista. El camino puede quedar tapado."
    h.minOf { it.sensacion } <= -10 -> "Frío intenso: con el viento se notan ${Math.round(h.minOf { it.sensacion })}°."
    h.sumOf { it.lluvia } >= 3 -> "Llueve en parte de la ruta. Lleva impermeable y cuidado con los barrancos."
    h.maxOf { it.grados } >= 32 -> "Mucho calor, hasta ${Math.round(h.maxOf { it.grados })}°. Sal temprano y lleva más agua."
    else -> null
}

// ---------------------------------------------------------------- Varios días

@Composable
private fun HojaJornadas(t: TrailFull, onAbrirLista: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val repo = MaprogApp.instance.repo
    var dias by rememberSaveable { mutableIntStateOf(Jornadas.dias(t.points, 7.0, t.activity).coerceIn(2, 30)) }
    val techos = remember(t.points) { Sitios.enRuta(t.points, "RTA", 500.0) }
    val j = remember(dias, techos) { Jornadas.reparte(t.points, dias, t.activity, techos.map { it.metros }) }
    var ocupado by remember { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().verticalScroll(rememberScrollState())) {
        Text("Hacerla en varios días", style = MaterialTheme.typography.headlineMedium)
        Text("El esfuerzo se reparte por igual, contando la subida. Si hay un refugio o un camping cerca del final del día, la jornada acaba allí.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Días", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            FilledTonalIconButton({ dias-- }, enabled = dias > 2) { Icon(Icons.Filled.Remove, "Un día menos") }
            Text("$dias", Modifier.padding(horizontal = 18.dp), style = cifra(32)); FilledTonalIconButton({ dias++ }, enabled = dias < 30) { Icon(Icons.Filled.Add, "Un día más") }
        }
        j.forEach { d ->
            val techo = techos.filter { kotlin.math.abs(it.metros - d.hastaM) < 30 }.minByOrNull { it.desvioM }
            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${d.dia}", Modifier.width(38.dp), style = cifra(30), color = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text("${Fmt.km(d.stats.distanceM)}, ${Fmt.m(d.stats.elevGainM)} de subida", style = MaterialTheme.typography.titleSmall)
                    Text(if (d.dia == j.size) "Hasta el final" else techo?.let { "Hasta ${it.sitio.nombreVisible}" } ?: "Hasta el km ${Math.round(d.hastaM / 1000)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(Fmt.tiempoCorto(d.segundos), style = cifra(20))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        BotonPrincipal({
            ocupado = true
            scope.launch { try {
                val lista = repo.lists.insert(ListEntity(name = t.name.take(60)))
                j.forEach { d -> repo.lists.add(ListEntryEntity(lista, repo.savePlan("Día ${d.dia}: ${t.name}".take(120), "", t.activity, d.puntos, t.waypoints.filter { w -> d.puntos.any { TrackMath.distance(it.lat, it.lon, w.lat, w.lon) < 150 } }))) }
                avisa(ctx, "Guardadas en Perfil, en la lista «${t.name.take(60)}»"); onAbrirLista()
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { ocupado = false; avisa(ctx, "No se han podido guardar") } }
        }, Modifier.fillMaxWidth().padding(vertical = 18.dp).height(54.dp), enabled = !ocupado) { Text("Guardar las $dias jornadas") }
    }
}

// ---------------------------------------------------------------- Al reloj

@Composable
private fun HojaReloj(t: TrailFull) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val repo = MaprogApp.instance.repo
    fun manda(f: Formato) { scope.launch { runCatching { comparte(ctx, repo.exporta(t, f), f.mime, "Enviar la ruta") }.onFailure { avisa(ctx, "No se ha podido crear el archivo") } } }
    Column(Modifier.padding(bottom = 16.dp).navigationBarsPadding()) {
        Text("Pasarla al reloj", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.headlineMedium)
        Text("Elige un archivo y ábrelo con la app de tu reloj o ciclocomputador. Ella se encarga de enviárselo.", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for ((f, a, b) in listOf(
            Triple(Formato.GPX, "Archivo GPX", "Vale para casi todos los relojes y apps"),
            Triple(Formato.TCX, "Archivo TCX, con avisos de giro", "Avisa de cada giro, fuente y cima en los relojes que lo admiten"),
            Triple(Formato.KML, "Archivo KML", "Para verla en mapas y globos en el ordenador"),
        )) Row(Modifier.fillMaxWidth().clickable { manda(f) }.padding(horizontal = 20.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (f == Formato.KML) Icons.Filled.Public else Icons.Filled.Watch, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.padding(start = 16.dp)) { Text(a, style = MaterialTheme.typography.titleMedium); Text(b, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
