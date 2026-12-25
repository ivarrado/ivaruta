package com.iparsan.maprog.ui.gr

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.data.HechaEntity
import com.iparsan.maprog.remote.EtapaGr
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.ui.components.*
import com.iparsan.maprog.ui.theme.Granada
import com.iparsan.maprog.ui.theme.cifra
import com.iparsan.maprog.util.Fmt
import com.iparsan.maprog.util.Nombres
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/** Un sendero de Gran Recorrido con todas sus etapas. */
data class Gr(val ref: String, val etapas: List<EtapaGr>) {
    val metros = etapas.sumOf { it.distanceM }
    val provincias = etapas.mapNotNull { it.province }.distinct()
    val texto: String get() = provincias.take(4).joinToString(", ") + if (provincias.size > 4) " y ${provincias.size - 4} más" else ""
}

object Grs {
    /** Nombres con los que se conocen los más populares (el dato oficial solo trae el número). */
    val nombres = mapOf("GR 7" to "De Tarifa a Andorra", "GR 11" to "Senda Pirenaica", "GR 10" to "De Valencia a Lisboa", "GR 92" to "Sendero Mediterráneo", "GR 1" to "Sendero Histórico", "GR 99" to "Camino del Ebro", "GR 14" to "Senda del Duero",
        "GR 113" to "Camino Natural del Tajo", "GR 114" to "Camino Natural del Guadiana", "GR 249" to "Gran Senda de Málaga", "GR 240" to "Sulayr, Sierra Nevada", "GR 247" to "Bosques del Sur", "GR 142" to "Senda de la Alpujarra", "GR 48" to "Sendero de Sierra Morena", "GR 223" to "Camí de Cavalls", "GR 131" to "Canarias, de isla en isla", "GR 109" to "Asturias interior", "GR 160" to "Camino del Cid")

    fun base(ref: String?, nombre: String): String = (Nombres.de(nombre, ref).matricula ?: "GR").substringBefore('.')

    fun agrupa(l: List<EtapaGr>): List<Gr> = l.groupBy { base(it.ref, it.name) }.map { (r, e) -> Gr(r, e.sortedBy { x -> clave(x.name) }) }.sortedByDescending { it.metros }

    /** «Etapa 2» antes que «Etapa 10», y las variantes (GR 7.9) después del recorrido principal. */
    internal fun clave(n: String) = Regex("\\d+").replace(n) { it.value.padStart(4, '0') }

    /** Todas las palabras tienen que estar en la matrícula, el nombre o las provincias. «GR7» vale igual que «GR 7». */
    internal fun coincide(g: Gr, texto: String): Boolean {
        val donde = Nombres.normaliza(g.ref + " " + g.ref.replace(" ", "") + " " + nombres[g.ref].orEmpty() + " " + g.provincias.joinToString(" ")).split(' ')
        val palabras = Nombres.palabras(Nombres.normaliza(texto))
        // Un número suelto es el del GR entero: «7» no es «GR 247»
        return palabras.all { p -> donde.any { d -> if (p.all(Char::isDigit)) d == p else d.startsWith(p) } }
    }

    private var memoria: List<Gr>? = null
    private val json = Json { ignoreUnknownKeys = true }
    /** Lo guardado en el móvil enseguida; se vuelve a pedir si tiene más de una semana. */
    suspend fun todos(ctx: Context): List<Gr> = withContext(Dispatchers.IO) {
        memoria?.let { return@withContext it }
        val f = File(ctx.filesDir, "gr.json"); val ser = ListSerializer(EtapaGr.serializer())
        fun lee() = runCatching { json.decodeFromString(ser, f.readText()) }.getOrNull()
        val copia = if (f.exists() && System.currentTimeMillis() - f.lastModified() < 7 * 86_400_000L) lee() else null
        val l = copia ?: try { Social.etapasGr().also { f.writeText(json.encodeToString(ser, it)) } } catch (e: CancellationException) { throw e } catch (e: Exception) { lee() ?: throw e }
        agrupa(l).also { memoria = it }
    }
}

@Composable
internal fun <T> pide(clave: Any?, f: suspend () -> T): Triple<T?, String?, () -> Unit> {
    var v by remember { mutableStateOf<T?>(null) }; var e by remember { mutableStateOf<String?>(null) }; var n by remember { mutableIntStateOf(0) }
    LaunchedEffect(clave, n) { e = null; try { v = f() } catch (x: CancellationException) { throw x } catch (x: Exception) { e = Social.explica(x) } }
    return Triple(v, e) { n++ }
}

/** Todos los GR de España, con lo que llevas hecho de cada uno. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GrScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val hechas by MaprogApp.instance.repo.hechas.todas().collectAsState(initial = emptyList()); val si = remember(hechas) { hechas.map { it.remoteId }.toSet() }
    val (grs, fallo, otra) = pide(Unit) { Grs.todos(ctx) }
    var texto by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        TopAppBar({ Text("Grandes recorridos", style = MaterialTheme.typography.headlineSmall) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } })
        if (grs == null) { if (fallo != null) Vacio("No se han podido cargar", fallo, icono = Icons.Filled.CloudOff, accion = "Reintentar", onAccion = otra) else repeat(4) { EsqueletoTarjeta() }; return }
        val lista = remember(grs, texto, si) {
            grs.filter { g -> Grs.coincide(g, texto) }.sortedByDescending { g -> g.etapas.count { it.id in si } }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item { OutlinedTextField(texto, { texto = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), placeholder = { Text("GR 7, Cavalls, Granada") }, leadingIcon = { Icon(Icons.Filled.Search, null) }, singleLine = true, shape = RoundedCornerShape(14.dp)) }
            if (lista.isEmpty()) item { Vacio("Ningún GR con «${texto.trim()}»", "Prueba con el número, el nombre o la provincia.", icono = Icons.Filled.Search) }
            items(lista, key = { it.ref }) { g ->
                val n = g.etapas.count { it.id in si }
                Column(Modifier.fillMaxWidth().clickable { onOpen(g.ref) }.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Matricula(g.ref)
                        Text(Grs.nombres[g.ref] ?: g.texto, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (n > 0) "$n de ${g.etapas.size}" else Fmt.km(g.metros), style = cifra(20))
                    }
                    Text(if (n > 0) "${Fmt.km(g.etapas.filter { it.id in si }.sumOf { it.distanceM })} de ${Fmt.km(g.metros)}" else if (g.etapas.size == 1) "1 etapa" else "${g.etapas.size} etapas" + if (Grs.nombres[g.ref] != null) ". ${g.texto}" else "", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (n > 0) LinearProgressIndicator({ (g.etapas.filter { it.id in si }.sumOf { it.distanceM } / g.metros).toFloat() }, Modifier.fillMaxWidth().padding(top = 8.dp), drawStopIndicator = {})
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

/** Las etapas de un GR, para ir marcándolas. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GrEtapasScreen(ref: String, onBack: () -> Unit, onOpenRemote: (String) -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val repo = MaprogApp.instance.repo
    val hechas by repo.hechas.todas().collectAsState(initial = emptyList()); val si = remember(hechas) { hechas.map { it.remoteId }.toSet() }
    val (g, fallo, otra) = pide(ref) { Grs.todos(ctx).firstOrNull { it.ref == ref } }
    Column(Modifier.fillMaxSize()) {
        TopAppBar({ Text(ref, style = MaterialTheme.typography.headlineSmall) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } })
        if (g == null) { if (fallo != null) Vacio("No se han podido cargar las etapas", fallo, icono = Icons.Filled.CloudOff, accion = "Reintentar", onAccion = otra) else repeat(4) { EsqueletoTarjeta() }; return }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(Grs.nombres[ref] ?: "Sendero de Gran Recorrido", style = MaterialTheme.typography.headlineMedium); Text(g.texto, Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val h = g.etapas.filter { it.id in si }
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp)) { Dato("Hechas", "${h.size} de ${g.etapas.size}", Modifier.weight(1f), 30); Dato("Recorridos", Fmt.km(h.sumOf { it.distanceM }), Modifier.weight(1f), 30); Dato("En total", Fmt.km(g.metros), Modifier.weight(1f), 30) }
                    LinearProgressIndicator({ (h.sumOf { it.distanceM } / g.metros).toFloat() }, Modifier.fillMaxWidth().padding(vertical = 14.dp), drawStopIndicator = {})
                }
            }
            items(g.etapas, key = { it.id }) { e ->
                val n = remember(e.name) { Nombres.de(e.name, e.ref) }; val hecha = e.id in si
                Row(Modifier.fillMaxWidth().clickable { onOpenRemote(e.id) }.padding(start = 6.dp, end = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ scope.launch { if (hecha) repo.hechas.quita(e.id) else repo.hechas.pon(HechaEntity(e.id, e.name, e.ref, System.currentTimeMillis())) } }) {
                        Icon(if (hecha) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, if (hecha) "Hecha. Toca para desmarcar" else "Marcar como hecha", tint = if (hecha) Color(0xFF2E8B57) else MaterialTheme.colorScheme.outline)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(n.titulo, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(n.matricula?.takeIf { it != ref }, n.etapa, e.province).joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(horizontalAlignment = Alignment.End) { Text(Fmt.km(e.distanceM), style = cifra(20)); Text("+${Math.round(e.elevGainM)} m", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}
