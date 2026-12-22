package com.iparsan.maprog.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.data.TrailEntity
import com.iparsan.maprog.data.toPt
import com.iparsan.maprog.recording.Ajustes
import com.iparsan.maprog.ui.components.*
import com.iparsan.maprog.ui.theme.cifra
import com.iparsan.maprog.util.Activity
import com.iparsan.maprog.util.Fmt
import com.iparsan.maprog.util.TrackMath
import com.iparsan.maprog.util.TrackPt
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Lo andado en una semana (de lunes a domingo). */
data class Semana(val lunes: LocalDate, val metros: Double, val subida: Double, val rutas: Int)

/** Una marca personal y la ruta en la que se consiguió. */
data class Marcaje(val que: String, val valor: String, val ruta: TrailEntity)

object Resumen {
    private fun dia(t: TrailEntity, z: ZoneId) = Instant.ofEpochMilli(t.createdAt).atZone(z).toLocalDate()

    fun semanas(l: List<TrailEntity>, cuantas: Int = 12, hoy: LocalDate = LocalDate.now(), z: ZoneId = ZoneId.systemDefault()): List<Semana> {
        val esta = hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)); val g = l.groupBy { dia(it, z).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
        return (cuantas - 1 downTo 0).map { esta.minusWeeks(it.toLong()) }.map { s -> val r = g[s].orEmpty(); Semana(s, r.sumOf { it.distanceM }, r.sumOf { it.elevGainM }, r.size) }
    }

    /** Semanas seguidas saliendo. La de ahora no rompe la racha si todavía no has salido. */
    fun racha(l: List<TrailEntity>, hoy: LocalDate = LocalDate.now(), z: ZoneId = ZoneId.systemDefault()): Int {
        val con = l.map { dia(it, z).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }.toSet(); var s = hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)); if (s !in con) s = s.minusWeeks(1)
        var n = 0; while (s in con) { n++; s = s.minusWeeks(1) }; return n
    }

    fun marcas(l: List<TrailEntity>): List<Marcaje> = buildList {
        l.maxByOrNull { it.distanceM }?.let { add(Marcaje("La más larga", Fmt.km(it.distanceM), it)) }
        l.maxByOrNull { it.elevGainM }?.takeIf { it.elevGainM > 0 }?.let { add(Marcaje("La de más subida", Fmt.m(it.elevGainM), it)) }
        l.maxByOrNull { it.maxEleM }?.takeIf { it.maxEleM > 0 }?.let { add(Marcaje("El punto más alto", Fmt.m(it.maxEleM), it)) }
        l.maxByOrNull { it.movingTimeS }?.takeIf { it.movingTimeS > 0 }?.let { add(Marcaje("Más tiempo en marcha", Fmt.tiempo(it.movingTimeS), it)) }
        // El ritmo solo se compara a pie y en rutas de más de 3 km
        l.filter { it.activity in Activity.A_PIE && it.distanceM > 3000 && it.movingTimeS > 600 }.minByOrNull { it.movingTimeS / it.distanceM }?.let { t -> Fmt.ritmo(t.movingTimeS, t.distanceM)?.let { add(Marcaje("El mejor ritmo a pie", it, t)) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(onBack: () -> Unit, onOpenLocal: (Long) -> Unit) {
    val repo = MaprogApp.instance.repo
    val todas by repo.trails.myTrails().collectAsState(initial = emptyList())
    val aj by Ajustes.estado.collectAsStateWithLifecycle()
    val semanas = remember(todas) { Resumen.semanas(todas) }; val marcas = remember(todas) { Resumen.marcas(todas) }; val racha = remember(todas) { Resumen.racha(todas) }
    val calor by produceState(emptyList<List<TrackPt>>(), todas) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { todas.take(300).map { t -> TrackMath.simplify(repo.trails.points(t.id).map { it.toPt() }, 12.0) }.filter { it.size > 1 } } }
    var meta by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TopAppBar({ Text("Tus números", style = MaterialTheme.typography.headlineSmall) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } })
        if (todas.isEmpty()) { Vacio("Todavía no hay nada que contar", "Graba tu primera ruta y aquí verás tus semanas, tus marcas y todos tus caminos en un mapa.", icono = Icons.Filled.Insights); return }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            val ahora = semanas.last(); val metaM = aj.metaSemanaKm * 1000.0
            Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable { meta = true }.padding(18.dp)) {
                Row(verticalAlignment = Alignment.Bottom) { Text("Esta semana", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); if (racha > 1) Text("$racha semanas seguidas", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Bottom) { Text(if (ahora.metros == 0.0) "0 km" else Fmt.km(ahora.metros), style = cifra(44)); Text(if (metaM > 0) " de ${aj.metaSemanaKm} km" else "", Modifier.padding(bottom = 7.dp, start = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (metaM > 0) LinearProgressIndicator({ (ahora.metros / metaM).toFloat().coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(top = 10.dp).height(8.dp), drawStopIndicator = {})
                Text(if (metaM <= 0) "Toca para ponerte una meta" else if (ahora.metros >= metaM) "Meta cumplida" else "Te quedan ${Fmt.km(metaM - ahora.metros)}", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Seccion("Últimas doce semanas"); BarrasSemanas(semanas, metaM)
            Seccion("Tus marcas")
            marcas.forEach { m ->
                Row(Modifier.fillMaxWidth().clickable { onOpenLocal(m.ruta.id) }.padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(m.que, style = MaterialTheme.typography.titleSmall); Text("${m.ruta.name}, ${Fmt.date(m.ruta.createdAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
                    Text(m.valor, style = cifra(22))
                }
            }
            Seccion("Por dónde has andado")
            if (calor.isNotEmpty()) Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(380.dp).clip(RoundedCornerShape(20.dp))) {
                // Un color que se suma: por donde más pasas, más se marca
                OsmMap(Modifier.fillMaxSize(), if (MapPrefs.layer.isGoogle) MapLayer.IGN_ORTO else MapPrefs.layer, remember(calor) { calor.map { MapLine(it, 0x99FF3D7F.toInt(), 4.5f) } }, fitTo = remember(calor) { calor.flatten() })
                LayerPicker(Modifier.align(Alignment.CenterEnd).padding(end = 10.dp))
            }
            Seccion("En total")
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Dato("Recorridos", Fmt.km(todas.sumOf { it.distanceM }), Modifier.weight(1f), 28); Dato("Subidos", Fmt.m(todas.sumOf { it.elevGainM }), Modifier.weight(1f), 28); Dato("En marcha", Fmt.tiempoCorto(todas.sumOf { it.movingTimeS }), Modifier.weight(1f), 28) }
        }
    }
    if (meta) {
        var km by remember { mutableFloatStateOf(aj.metaSemanaKm.toFloat()) }
        AlertDialog({ meta = false }, title = { Text("Meta de la semana") }, text = { Column { Text(if (km < 1) "Sin meta" else "${Math.round(km)} km", style = cifra(38), color = MaterialTheme.colorScheme.primary); Slider(km, { km = it }, valueRange = 0f..100f, steps = 19) } },
            confirmButton = { TextButton({ Ajustes.cambia { it.copy(metaSemanaKm = Math.round(km)) }; meta = false }) { Text("Guardar") } }, dismissButton = { TextButton({ meta = false }) { Text("Cancelar") } })
    }
}

@Composable
private fun BarrasSemanas(s: List<Semana>, meta: Double) {
    var sel by remember { mutableIntStateOf(s.size - 1) }; val tope = maxOf(s.maxOf { it.metros }, meta, 1.0)
    val barra = MaterialTheme.colorScheme.secondary; val viva = MaterialTheme.colorScheme.primary; val fondo = MaterialTheme.colorScheme.surfaceContainer; val linea = MaterialTheme.colorScheme.outline
    Column(Modifier.padding(horizontal = 16.dp)) {
        val x = s[sel]; val fin = x.lunes.plusDays(6)
        Text("${x.lunes.dayOfMonth}/${x.lunes.monthValue} a ${fin.dayOfMonth}/${fin.monthValue}: ${if (x.metros == 0.0) "sin salidas" else "${Fmt.km(x.metros)}, ${Fmt.m(x.subida)} de subida"}", style = MaterialTheme.typography.bodyMedium)
        Box(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                s.forEachIndexed { i, w ->
                    Canvas(Modifier.weight(1f).height(120.dp).clickable(onClickLabel = "Ver la semana") { sel = i }) {
                        val r = CornerRadius(4.dp.toPx()); drawRoundRect(fondo, size = size, cornerRadius = r); val h = (w.metros / tope * size.height).toFloat()
                        if (w.metros > 0) drawRoundRect(if (i == sel) viva else barra.copy(alpha = 0.7f), Offset(0f, size.height - h.coerceAtLeast(4f)), Size(size.width, h.coerceAtLeast(4f)), r)
                    }
                }
            }
            if (meta > 0) Canvas(Modifier.fillMaxWidth().height(120.dp)) { val y = (size.height * (1 - meta / tope)).toFloat(); drawLine(linea, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f))) }
        }
    }
}
