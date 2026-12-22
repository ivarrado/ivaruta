package com.iparsan.maprog.ui.plan

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PedalBike
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.UTurnLeft
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.remote.Modo
import com.iparsan.maprog.remote.Place
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.ui.components.BotonMapa
import com.iparsan.maprog.ui.components.BotonPrincipal
import com.iparsan.maprog.ui.components.Dato
import com.iparsan.maprog.ui.components.DatosPerfil
import com.iparsan.maprog.ui.components.FondoMarca
import com.iparsan.maprog.ui.components.LayerPicker
import com.iparsan.maprog.ui.components.MapPin
import com.iparsan.maprog.ui.components.MapPrefs
import com.iparsan.maprog.ui.components.MapZoom
import com.iparsan.maprog.ui.components.Marca
import com.iparsan.maprog.ui.components.OsmMap
import com.iparsan.maprog.ui.components.PerfilElevacion
import com.iparsan.maprog.ui.components.iconoWaypoint
import com.iparsan.maprog.ui.components.trackLine
import com.iparsan.maprog.ui.theme.Granada
import com.iparsan.maprog.ui.theme.PinsapoMedio
import com.iparsan.maprog.ui.theme.Retama
import com.iparsan.maprog.util.EnRuta
import com.iparsan.maprog.util.Fmt
import com.iparsan.maprog.util.Sitios
import com.iparsan.maprog.util.TrackPt
import com.iparsan.maprog.util.Ubicacion
import com.iparsan.maprog.util.Wpt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.util.GeoPoint

private fun icono(m: Modo): ImageVector = when (m) { Modo.SENDERO -> Icons.Filled.Hiking; Modo.BTT -> Icons.Filled.PedalBike; Modo.CARRETERA -> Icons.Filled.DirectionsBike; Modo.RECTA -> Icons.Filled.Timeline }

/** Trazar una ruta tocando el mapa: los tramos siguen los caminos. [destino]: si viene de otra pantalla, hasta dónde ir desde donde estás. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanScreen(destino: Pair<Double, Double>? = null, onGuardada: (Long) -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    val vm: PlanViewModel = viewModel()
    var yo by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    val centro = remember { destino?.let { GeoPoint(it.first, it.second) } ?: vm.plano.puntos.lastOrNull()?.let { GeoPoint(it.lat, it.lon) } }
    var movido by remember { mutableStateOf(false) }
    var buscar by rememberSaveable { mutableStateOf(false) }
    var circular by rememberSaveable { mutableStateOf(false) }
    var guardar by rememberSaveable { mutableStateOf(false) }
    var perfil by rememberSaveable { mutableStateOf(true) }
    var senalado by remember { mutableStateOf<TrackPt?>(null) }
    // Una circular propuesta se enseña entera; al trazar a mano el mapa no se mueve solo
    val encaja = remember(vm.plano) { vm.plano.recorrido.takeIf { vm.plano.tramos.size == vm.plano.puntos.size && it.size > 1 } }

    LaunchedEffect(Unit) {
        yo = Ubicacion.actual(ctx)?.let { it.latitude to it.longitude }
        if (destino != null && vm.plano.vacio) { yo?.let { vm.marca(it.first, it.second) }; vm.marca(destino.first, destino.second) }
        // El mapa sale desde el primer momento y va a donde estás en cuanto se sabe, si no lo has movido tú antes
        else if (centro == null && !movido && vm.plano.vacio) yo?.let { MapZoom.va(it.first, it.second, 14.5) }
    }
    fun aMiSitio() = scope.launch {
        yo = Ubicacion.actual(ctx)?.let { it.latitude to it.longitude } ?: yo
        yo?.let { MapZoom.va(it.first, it.second, 14.5) } ?: Toast.makeText(ctx, "No se sabe dónde estás. Enciende la ubicación del móvil y vuelve a probar.", Toast.LENGTH_LONG).show()
    }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> if (r.values.any { it }) aMiSitio() }

    val p = vm.plano; val recorrido = p.recorrido
    val datos = remember(p) { if (recorrido.size > 1) DatosPerfil(recorrido) else null }
    // Fuera del hilo de la pantalla: en una ruta larga tarda, y el mapa se quedaba parado a cada toque
    val sitios by produceState(emptyList<EnRuta>(), p) { value = if (recorrido.size > 1) withContext(Dispatchers.Default) { Sitios.enRuta(recorrido, "FMRTC", 90.0).filter { it.sitio.tipo != Sitios.CIMA || it.sitio.nombre.isNotEmpty() } } else emptyList() }

    Column(Modifier.fillMaxSize()) {
        FondoMarca(Modifier.fillMaxWidth()) {
            Column(Modifier.statusBarsPadding()) {
                Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Planificar", Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.headlineMedium)
                    IconButton({ circular = true }) { Icon(Icons.Filled.AutoAwesome, "Proponer una ruta circular", tint = Color.White) }
                    IconButton({ buscar = true }) { Icon(Icons.Filled.Search, "Ir a un sitio", tint = Color.White) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Modo.entries.forEach { m ->
                        val si = m == vm.modo
                        Surface({ vm.modo = m }, shape = RoundedCornerShape(12.dp), color = if (si) Color.White else Color.White.copy(alpha = 0.14f), contentColor = if (si) Color(0xFF14211F) else Color.White) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(icono(m), null, Modifier.size(19.dp)); Text(m.label, Modifier.padding(start = 7.dp), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
        if (vm.trabajando) LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp), color = Retama, trackColor = PinsapoMedio) else Spacer(Modifier.fillMaxWidth().height(3.dp).background(PinsapoMedio))

        Box(Modifier.weight(1f).fillMaxWidth()) {
            run {
                val pines = remember(p, vm.elegido, senalado, sitios) {
                    p.puntos.mapIndexed { i, q ->
                        val extremo = i == 0 || i == p.puntos.size - 1
                        MapPin(q.lat, q.lon, "Punto ${i + 1}", Marca.Extremo(when { i == vm.elegido -> Granada.toArgb(); i == 0 -> 0xFF1C7C3C.toInt(); extremo -> 0xFF14211F.toInt(); else -> PinsapoMedio.toArgb() }, "${i + 1}"),
                            { vm.elegido = if (vm.elegido == i) null else i }, { a, b -> vm.mueve(i, a, b) })
                    } + sitios.map { e -> MapPin(e.sitio.lat, e.sitio.lon, e.sitio.nombreVisible, Marca.Gota(iconoWaypoint(Sitios.waypoint(e.sitio.tipo)), PinsapoMedio.toArgb()), { Toast.makeText(ctx, "${e.sitio.nombreVisible}, a ${Fmt.km(e.metros)} de la salida", Toast.LENGTH_SHORT).show() }) } +
                        listOfNotNull(senalado?.let { MapPin(it.lat, it.lon, "", Marca.Lupa) })
                }
                OsmMap(
                    Modifier.fillMaxSize(), layer = MapPrefs.layer.let { if (it.isGoogle) com.iparsan.maprog.ui.components.MapLayer.IGN_ORTO else it }, lines = if (recorrido.size > 1) listOf(trackLine(recorrido)) else emptyList(), pins = pines,
                    myLat = yo?.first, myLon = yo?.second, fitTo = encaja, initialCenter = centro ?: GeoPoint(40.2, -3.7), initialZoom = if (centro != null) 14.5 else 6.3,
                    onArrastre = { movido = true },
                    onToque = { a, b -> movido = true; val i = vm.elegido; if (i != null) vm.mueve(i, a, b) else vm.marca(a, b) },
                )
            }
            Column(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LayerPicker()
                BotonMapa(Icons.Filled.MyLocation, "Ir a mi posición") { if (Ubicacion.alguna(ctx)) aMiSitio() else permiso.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }
            }
            val nota = when {
                vm.aviso != null -> vm.aviso
                vm.elegido != null -> "Toca el mapa para llevar aquí el punto ${vm.elegido!! + 1}"
                p.vacio -> "Toca el mapa donde quieras empezar"
                p.puntos.size == 1 && p.tramos.isEmpty() -> "Toca el siguiente sitio por el que quieras pasar"
                else -> null
            }
            if (nota != null) Text(
                nota, Modifier.align(Alignment.TopCenter).padding(12.dp).clip(RoundedCornerShape(10.dp)).background(if (vm.aviso != null) Retama else Color(0xE60F3D3A)).padding(horizontal = 14.dp, vertical = 8.dp),
                color = if (vm.aviso != null) Color(0xFF2A1D00) else Color.White, style = MaterialTheme.typography.labelLarge,
            )
            vm.elegido?.let { i ->
                Surface(Modifier.align(Alignment.BottomCenter).padding(12.dp), shape = RoundedCornerShape(16.dp), shadowElevation = 6.dp) {
                    Row(Modifier.padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Punto ${i + 1}", style = MaterialTheme.typography.titleMedium)
                        TextButton({ vm.quita(i) }, Modifier.padding(start = 10.dp)) { Text("Quitar") }
                        TextButton({ vm.elegido = null }) { Text("Dejar como está") }
                    }
                }
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Herramienta(Icons.AutoMirrored.Filled.Undo, "Deshacer", vm.puedeDeshacer) { vm.deshace() }
                    Herramienta(Icons.AutoMirrored.Filled.Redo, "Rehacer", vm.puedeRehacer) { vm.rehace() }
                    Herramienta(Icons.Filled.Loop, "Cerrar vuelta", p.puntos.size > 1) { vm.cierra() }
                    Herramienta(Icons.Filled.UTurnLeft, "Ida y vuelta", p.puntos.size > 1) { vm.regresa() }
                    Herramienta(Icons.Filled.SwapHoriz, "Invertir", p.tramos.isNotEmpty()) { vm.invierte() }
                    Herramienta(Icons.Filled.Delete, "Borrar", !p.vacio) { vm.vacia() }
                }
                AnimatedVisibility(datos != null) {
                    Column {
                        if (perfil && datos != null && datos.hayAltitud) PerfilElevacion(datos, Modifier.padding(horizontal = 16.dp), alto = 78.dp, leyenda = false) { senalado = it }
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Dato("Distancia", Fmt.km(vm.stats.distanceM), Modifier.weight(1f), 26); Dato("Subida", Fmt.m(vm.stats.elevGainM), Modifier.weight(1f), 26); Dato("Tiempo", Fmt.tiempoCorto(vm.segundos), Modifier.weight(1f), 26)
                            BotonPrincipal({ guardar = true }, enabled = !vm.trabajando) { Text("Guardar") }
                        }
                    }
                }
            }
        }
    }

    if (buscar) IrA({ buscar = false }) { la, lo -> movido = true; MapZoom.va(la, lo, 14.5); buscar = false }
    if (circular) Circular(vm.trabajando, { circular = false }) { km ->
        val d = p.puntos.firstOrNull()?.let { it.lat to it.lon } ?: yo
        if (d == null) Toast.makeText(ctx, "Marca antes el punto de salida en el mapa", Toast.LENGTH_LONG).show() else vm.circular(d.first, d.second, km)
        circular = false
    }
    if (guardar) {
        var nombre by rememberSaveable { mutableStateOf("") }
        AlertDialog(onDismissRequest = { guardar = false }, title = { Text("Guardar la ruta") },
            text = { Column { Text("La tendrás en Perfil, en Guardadas, lista para seguirla."); OutlinedTextField(nombre, { nombre = it.take(120) }, Modifier.fillMaxWidth().padding(top = 14.dp), label = { Text("Nombre") }, singleLine = true) } },
            confirmButton = { TextButton({
                guardar = false
                scope.launch { try {
                    val w = sitios.map { e -> Wpt(e.sitio.lat, e.sitio.lon, e.sitio.ele.toDouble(), e.sitio.nombreVisible, Sitios.waypoint(e.sitio.tipo)) }
                    val id = (ctx.applicationContext as MaprogApp).repo.savePlan(nombre.trim().ifEmpty { "Mi ruta de ${Fmt.km(vm.stats.distanceM)}" }, "", vm.modo.actividad, recorrido, w)
                    vm.vacia(); onGuardada(id)
                } catch (e: CancellationException) { throw e } catch (e: Exception) { Toast.makeText(ctx, "No se ha podido guardar", Toast.LENGTH_LONG).show() } }
            }) { Text("Guardar") } }, dismissButton = { TextButton({ guardar = false }) { Text("Cancelar") } })
    }
}

@Composable
private fun Herramienta(icono: ImageVector, texto: String, activa: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme.onSurface.copy(alpha = if (activa) 1f else 0.35f)
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(activa, onClick = onClick).padding(horizontal = 11.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icono, null, Modifier.size(22.dp), tint = c); Text(texto, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelSmall, color = c, maxLines = 1)
    }
}

/** Buscar un pueblo o escribir unas coordenadas. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IrA(onCerrar: () -> Unit, onElige: (Double, Double) -> Unit) {
    var t by rememberSaveable { mutableStateOf("") }; var res by remember { mutableStateOf<List<Place>>(emptyList()) }
    val coord = remember(t) { com.iparsan.maprog.util.Coordenadas.lee(t) }
    LaunchedEffect(t) { delay(350); res = if (coord != null) emptyList() else runCatching { Social.places(t) }.getOrDefault(emptyList()) }
    ModalBottomSheet(onDismissRequest = onCerrar) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding()) {
            Text("Ir a", style = MaterialTheme.typography.headlineMedium)
            OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth().padding(top = 12.dp), placeholder = { Text("Un pueblo o unas coordenadas") }, singleLine = true, shape = RoundedCornerShape(14.dp))
            if (coord != null) TextButton({ onElige(coord.first, coord.second) }) { Text("Ir a ${com.iparsan.maprog.util.Coordenadas.sexagesimal(coord.first, coord.second)}") }
            res.take(8).forEach { p -> Text(p.name + (p.province?.let { ", $it" } ?: ""), Modifier.fillMaxWidth().clickable { onElige(p.lat, p.lon) }.padding(vertical = 13.dp), style = MaterialTheme.typography.bodyLarge) }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Circular(ocupado: Boolean, onCerrar: () -> Unit, onPide: (Double) -> Unit) {
    var km by rememberSaveable { mutableFloatStateOf(10f) }
    ModalBottomSheet(onDismissRequest = onCerrar) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text("Proponer una ruta circular", style = MaterialTheme.typography.headlineMedium)
            Text("Sale del primer punto que hayas marcado o de donde estás, y vuelve al mismo sitio por otro camino.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("${Math.round(km)} km", Modifier.padding(top = 18.dp), style = com.iparsan.maprog.ui.theme.cifra(38), color = MaterialTheme.colorScheme.primary)
            Slider(km, { km = it }, valueRange = 3f..50f)
            BotonPrincipal({ onPide(Math.round(km).toDouble()) }, Modifier.fillMaxWidth().padding(vertical = 14.dp).height(54.dp), enabled = !ocupado) { Text("Buscar ruta") }
            Text("Cada vez que lo pidas saldrá hacia un lado distinto. Compruébala en el mapa antes de ir: puede haber caminos cortados.", Modifier.padding(bottom = 20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
