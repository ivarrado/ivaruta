package com.iparsan.maprog.ui.trail

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.data.TrailFull
import com.iparsan.maprog.data.toPt
import com.iparsan.maprog.ui.components.*
import com.iparsan.maprog.ui.theme.Granada
import com.iparsan.maprog.util.*
import kotlinx.coroutines.launch

/** Recortar, partir, unir, invertir y limpiar el recorrido de una ruta del móvil. Nada cambia hasta pulsar «Guardar». */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorRecorrido(t: TrailFull, onCerrar: () -> Unit, onGuardado: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val repo = MaprogApp.instance.repo
    var pts by remember { mutableStateOf(t.points) }
    val antes = remember { mutableStateListOf<List<TrackPt>>() }
    val ac = remember(pts) { TrackMath.cumulative(pts) }; val total = ac.last()
    var rango by remember(pts) { mutableStateOf(0f..total.toFloat()) }
    var unir by remember { mutableStateOf(false) }
    val entero = rango.start <= 1f && rango.endInclusive >= total - 1
    val trozo = remember(pts, rango) { if (entero) pts else Edita.tramo(pts, rango.start.toDouble(), rango.endInclusive.toDouble()) }
    val s = remember(trozo) { TrackMath.stats(trozo) }
    var salir by remember { mutableStateOf(false) }
    val cambiada = antes.isNotEmpty() || !entero
    fun cierra() { if (cambiada) salir = true else onCerrar() }
    fun cambia(n: List<TrackPt>, que: String) { if (n.size < 2) return; antes += pts; pts = n; Toast.makeText(ctx, que, Toast.LENGTH_SHORT).show() }
    /** Los puntos de interés que quedan a menos de 200 m de lo que se conserva. */
    fun puntosDe(p: List<TrackPt>) = t.waypoints.filter { w -> p.any { TrackMath.distance(it.lat, it.lon, w.lat, w.lon) < 200 } }

    Dialog(::cierra, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(::cierra) { Icon(Icons.Filled.Close, "Cerrar sin guardar") }
                    Text("Editar el recorrido", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton({
                        scope.launch { runCatching { repo.cambiaRecorrido(t.localId!!, trozo, puntosDe(trozo)) }.onSuccess { onGuardado() }.onFailure { Toast.makeText(ctx, "No se ha podido guardar", Toast.LENGTH_LONG).show() } }
                    }, enabled = cambiada) { Text("Guardar") }
                }
                OsmMap(Modifier.weight(1f).fillMaxWidth(), MapPrefs.layer, remember(pts, trozo) { if (entero) listOf(trackLine(pts)) else listOf(MapLine(pts, 0xFF8A9693.toInt(), 4f), MapLine(trozo, Granada.toArgb(), 6f)) }, remember(trozo) { startEndPins(trozo) }, fitTo = pts)
                Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding()) {
                    Row(Modifier.fillMaxWidth().padding(top = 14.dp)) { Dato("Distancia", Fmt.kmExacto(s.distanceM), Modifier.weight(1f), 26); Dato("Subida", Fmt.m(s.elevGainM), Modifier.weight(1f), 26); Dato("Bajada", Fmt.m(s.elevLossM), Modifier.weight(1f), 26) }
                    Text("Mueve los extremos para quedarte con un trozo", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    RangeSlider(rango, { if (it.endInclusive - it.start > 50) rango = it }, valueRange = 0f..total.toFloat().coerceAtLeast(1f))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        @Composable fun op(n: String, ic: androidx.compose.ui.graphics.vector.ImageVector, si: Boolean = true, f: () -> Unit) = AssistChip(f, { Text(n) }, enabled = si, leadingIcon = { Icon(ic, null, Modifier.size(18.dp)) })
                        op("Deshacer", Icons.Filled.Undo, antes.isNotEmpty()) { pts = antes.removeAt(antes.size - 1) }
                        op("Quedarme con el trozo", Icons.Filled.ContentCut, !entero) { cambia(trozo, "Recortada") }
                        op("Guardar el trozo aparte", Icons.Filled.CallSplit, !entero) { scope.launch { val r = runCatching { repo.savePlan("${t.name} (trozo)".take(120), "", t.activity, trozo, puntosDe(trozo), planned = t.saved) }; Toast.makeText(ctx, if (r.isSuccess) "Guardado como otra ruta en Perfil" else "No se ha podido guardar", Toast.LENGTH_LONG).show() } }
                        op("Unir con otra", Icons.Filled.Merge) { unir = true }
                        op("Invertir", Icons.Filled.SwapHoriz) { cambia(Edita.invierte(pts), "En sentido contrario") }
                        op("Quitar saltos del GPS", Icons.Filled.AutoFixHigh) { val n = Edita.limpia(pts); if (n.size == pts.size) Toast.makeText(ctx, "No hay saltos que quitar", Toast.LENGTH_SHORT).show() else cambia(n, "Quitados ${pts.size - n.size} puntos") }
                    }
                }
            }
        }
        if (salir) AlertDialog({ salir = false }, title = { Text("¿Salir sin guardar?") }, text = { Text("Se perderán los cambios del recorrido.") },
            confirmButton = { TextButton({ salir = false; onCerrar() }) { Text("Salir") } }, dismissButton = { TextButton({ salir = false }) { Text("Seguir editando") } })
        if (unir) {
            val todas by repo.trails.allTrails().collectAsState(initial = emptyList())
            ModalBottomSheet({ unir = false }) {
                Text("Unir con otra ruta", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.headlineMedium)
                Text("Se añade al final. Si encaja mejor al revés, se le da la vuelta.", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(Modifier.navigationBarsPadding()) {
                    items(todas.filter { it.id != t.localId }, key = { it.id }) { r ->
                        Row(Modifier.fillMaxWidth().clickable { scope.launch { cambia(Edita.une(pts, repo.trails.points(r.id).map { it.toPt() }), "Unida con ${r.name}"); unir = false } }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(r.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Text(Fmt.km(r.distanceM), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}
