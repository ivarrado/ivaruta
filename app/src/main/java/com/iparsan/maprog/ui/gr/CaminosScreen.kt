package com.iparsan.maprog.ui.gr

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AltRoute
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
import com.iparsan.maprog.remote.EtapaCamino
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.ui.components.*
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

/** Un Camino de Santiago. Las [etapas] son las del recorrido principal, en orden; las variantes van con la etapa a la que sustituyen. */
data class Camino(val codigo: String, val nombre: String, val etapas: List<EtapaCamino>, val variantes: Map<Int, List<EtapaCamino>>) {
    val metros = etapas.sumOf { it.distanceM }
    val provincias = etapas.mapNotNull { it.province }.distinct()
    /** «De Irun a Santiago de Compostela» */
    val trayecto: String get() {
        fun extremos(e: EtapaCamino) = Nombres.de(e.name, e.ref).titulo.split(" – ")
        return "De ${extremos(etapas.first()).first()} a ${extremos(etapas.last()).last()}"
    }
}

object Caminos {
    /** Los que más gente hace, en el orden en que se enseñan. Los de Francia y Portugal que llegan a España tienen su apartado. */
    private val conocidos = listOf("ES01a", "ES01b", "ES01c", "ES03a", "ES05a", "PT01a", "ES02a", "PT03a", "ES18a", "ES06a", "ES04a", "ES07a", "ES17a")
    internal fun conocido(codigo: String) = codigo.substringAfter(':') in conocidos
    private val forma = Regex("""^camino:([A-Z]{2}\d{2}[a-z]?)-(\d+)([a-z]*)""")

    internal fun numero(e: EtapaCamino) = forma.find(e.codigo)?.groupValues?.get(2)?.toInt() ?: 0

    fun agrupa(l: List<EtapaCamino>): List<Camino> = l.mapNotNull { e -> forma.find(e.codigo)?.let { it to e } }.groupBy { it.first.groupValues[1] }.mapNotNull { (codigo, es) ->
        val (principales, otras) = es.sortedBy { it.second.codigo }.partition { it.first.groupValues[3].let { v -> v == "a" || v.isEmpty() } }
        if (principales.isEmpty()) null else Camino(codigo, principales[0].second.ref ?: codigo, principales.map { it.second }, otras.map { it.second }.groupBy(::numero))
    }

    /** Apartados de la lista: los empezados, los más conocidos y el resto por países. */
    fun apartados(l: List<Camino>, hechas: Set<String>): List<Pair<String, List<Camino>>> {
        val (empezados, otros) = l.partition { c -> c.etapas.any { it.id in hechas } }
        val (famosos, resto) = otros.partition { it.codigo in conocidos }
        val porPais = resto.sortedBy { Nombres.normaliza(it.nombre) }.groupBy { it.codigo.take(2) }
        return listOf("Los que llevas empezados" to empezados, "Los más conocidos" to famosos.sortedBy { conocidos.indexOf(it.codigo) }, "Otros por España" to porPais["ES"].orEmpty(),
            "Desde Portugal" to porPais["PT"].orEmpty(), "Desde Francia" to porPais["FR"].orEmpty()).filter { it.second.isNotEmpty() }
    }

    /** Todas las palabras tienen que estar en el nombre, las provincias o los pueblos de sus etapas. «Camino» y «Santiago» no distinguen a ninguno. */
    internal fun coincide(c: Camino, texto: String): Boolean {
        val palabras = Nombres.palabras(Nombres.normaliza(texto)).let { l -> l.filter { it !in setOf("camino", "caminos", "santiago") }.ifEmpty { return true } }
        val donde = Nombres.normaliza(c.nombre + " " + c.provincias.joinToString(" ") + " " + c.etapas.joinToString(" ") { it.name }).split(Regex("[^\\p{L}\\p{N}]+"))
        return palabras.all { p -> donde.any { it.startsWith(p) } }
    }

    private var memoria: List<Camino>? = null
    private val json = Json { ignoreUnknownKeys = true }
    /** Lo guardado en el móvil enseguida; se vuelve a pedir si tiene más de una semana. */
    suspend fun todos(ctx: Context): List<Camino> = withContext(Dispatchers.IO) {
        memoria?.let { return@withContext it }
        val f = File(ctx.filesDir, "caminos.json"); val ser = ListSerializer(EtapaCamino.serializer())
        fun lee() = runCatching { json.decodeFromString(ser, f.readText()) }.getOrNull()
        val copia = if (f.exists() && System.currentTimeMillis() - f.lastModified() < 7 * 86_400_000L) lee() else null
        val l = copia ?: try { Social.etapasCamino().also { if (it.isNotEmpty()) f.writeText(json.encodeToString(ser, it)) } } catch (e: CancellationException) { throw e } catch (e: Exception) { lee() ?: throw e }
        agrupa(l).also { if (it.isNotEmpty()) memoria = it }
    }
}

/** Los Caminos de Santiago oficiales, con lo que llevas hecho de cada uno. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaminosScreen(onBack: () -> Unit, onMio: () -> Unit, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val hechas by MaprogApp.instance.repo.hechas.todas().collectAsState(initial = emptyList()); val si = remember(hechas) { hechas.map { it.remoteId }.toSet() }
    val (caminos, fallo, otra) = pide(Unit) { Caminos.todos(ctx) }
    var texto by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        TopAppBar({ Text("Caminos de Santiago", style = MaterialTheme.typography.headlineSmall) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } })
        if (caminos == null) { if (fallo != null) Vacio("No se han podido cargar", fallo, icono = Icons.Filled.CloudOff, accion = "Reintentar", onAccion = otra) else repeat(4) { EsqueletoTarjeta() }; return }
        val apartados = remember(caminos, texto, si) { Caminos.apartados(caminos.filter { Caminos.coincide(it, texto) }, si) }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item { EntradaMiCamino(onMio) }
            item { OutlinedTextField(texto, { texto = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), placeholder = { Text("Primitivo, Granada, Sarria") }, leadingIcon = { Icon(Icons.Filled.Search, null) }, singleLine = true, shape = RoundedCornerShape(14.dp)) }
            if (apartados.isEmpty()) item { Vacio("Ningún Camino con «${texto.trim()}»", "Prueba con el nombre, la provincia o un pueblo por el que pase.", icono = Icons.Filled.Search) }
            for ((titulo, lista) in apartados) {
                item(titulo) { Seccion(titulo) }
                items(lista, key = { it.codigo }) { c -> FilaCamino(c, si) { onOpen(c.codigo) } }
            }
        }
    }
}

@Composable
private fun FilaCamino(c: Camino, si: Set<String>, onClick: () -> Unit) {
    val h = c.etapas.filter { it.id in si }; val etapas = if (c.etapas.size == 1) "1 etapa" else "${c.etapas.size} etapas"
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.nombre, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (h.isNotEmpty()) "${h.size} de ${c.etapas.size}" else Fmt.km(c.metros), style = cifra(20))
        }
        Text(if (h.isNotEmpty()) "${Fmt.km(h.sumOf { it.distanceM })} de ${Fmt.km(c.metros)}" else "${c.trayecto}, $etapas", Modifier.padding(top = 3.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (h.isNotEmpty()) LinearProgressIndicator({ (h.sumOf { it.distanceM } / c.metros).toFloat() }, Modifier.fillMaxWidth().padding(top = 8.dp), drawStopIndicator = {})
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

/** Las etapas de un Camino, para ir marcándolas. Las variantes se abren desde aquí, pero no cuentan para el total. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaminoEtapasScreen(codigo: String, onBack: () -> Unit, onOpenRemote: (String) -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val repo = MaprogApp.instance.repo
    val hechas by repo.hechas.todas().collectAsState(initial = emptyList()); val si = remember(hechas) { hechas.map { it.remoteId }.toSet() }
    val (c, fallo, otra) = pide(codigo) { Caminos.todos(ctx).firstOrNull { it.codigo == codigo } }
    Column(Modifier.fillMaxSize()) {
        TopAppBar({ Text("Camino de Santiago", style = MaterialTheme.typography.headlineSmall) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } })
        if (c == null) { if (fallo != null) Vacio("No se han podido cargar las etapas", fallo, icono = Icons.Filled.CloudOff, accion = "Reintentar", onAccion = otra) else repeat(4) { EsqueletoTarjeta() }; return }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(c.nombre, style = MaterialTheme.typography.headlineMedium); Text(c.trayecto, Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val h = c.etapas.filter { it.id in si }
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp)) { Dato("Hechas", "${h.size} de ${c.etapas.size}", Modifier.weight(1f), 30); Dato("Recorridos", Fmt.km(h.sumOf { it.distanceM }), Modifier.weight(1f), 30); Dato("En total", Fmt.km(c.metros), Modifier.weight(1f), 30) }
                    LinearProgressIndicator({ (h.sumOf { it.distanceM } / c.metros).toFloat() }, Modifier.fillMaxWidth().padding(vertical = 14.dp), drawStopIndicator = {})
                }
            }
            c.etapas.forEach { e ->
                item(e.id) {
                    val hecha = e.id in si
                    FilaEtapa(e, onClick = { onOpenRemote(e.id) }) {
                        IconButton({ scope.launch { if (hecha) repo.hechas.quita(e.id) else repo.hechas.pon(HechaEntity(e.id, e.name, e.ref, System.currentTimeMillis())) } }) {
                            Icon(if (hecha) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, if (hecha) "Hecha. Toca para desmarcar" else "Marcar como hecha", tint = if (hecha) Color(0xFF2E8B57) else MaterialTheme.colorScheme.outline)
                        }
                    }
                }
                items(c.variantes[Caminos.numero(e)].orEmpty(), key = { it.id }) { v ->
                    FilaEtapa(v, onClick = { onOpenRemote(v.id) }) { Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Filled.AltRoute, "Otra opción para esta etapa", Modifier.size(19.dp), tint = MaterialTheme.colorScheme.outline) } }
                }
            }
        }
    }
}

@Composable
private fun FilaEtapa(e: EtapaCamino, onClick: () -> Unit, marca: @Composable () -> Unit) {
    val n = remember(e.name) { Nombres.de(e.name, e.ref) }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 6.dp, end = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        marca()
        Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
            Text(n.titulo, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(n.etapa, e.province, "En barco".takeIf { e.activity == "boat" }).joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End) { Text(Fmt.km(e.distanceM), style = cifra(20)); if (e.activity != "boat") Text("+${Math.round(e.elevGainM)} m", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
