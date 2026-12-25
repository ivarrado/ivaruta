package com.iparsan.maprog.ui.profile

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.iparsan.maprog.BuildConfig
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.recording.Ajustes
import com.iparsan.maprog.recording.ModoGps
import com.iparsan.maprog.recording.Tema
import com.iparsan.maprog.remote.RevisaVersion
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.remote.Versiones
import com.iparsan.maprog.ui.DialogoVersion
import com.iparsan.maprog.ui.components.OfflineMaps
import com.iparsan.maprog.ui.theme.cifra
import com.iparsan.maprog.ui.trail.comparte
import com.iparsan.maprog.util.Bateria
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AjustesScreen(onBack: () -> Unit, onZonas: () -> Unit = {}) {
    val ctx = LocalContext.current
    val web = LocalUriHandler.current
    fun abre(u: String) { runCatching { web.openUri(u) }.onFailure { Toast.makeText(ctx, "No hay ninguna app para abrirlo", Toast.LENGTH_SHORT).show() } }
    val repo = MaprogApp.instance.repo
    val propias by repo.trails.myTrails().collectAsState(initial = emptyList())
    var copiando by remember { mutableStateOf<String?>(null) }
    var exenta by remember { mutableStateOf(Bateria.exenta(ctx)) }
    LifecycleResumeEffect(Unit) { exenta = Bateria.exenta(ctx); onPauseOrDispose {} }
    val scope = rememberCoroutineScope()
    val a by Ajustes.estado.collectAsStateWithLifecycle()
    var borrarCuenta by remember { mutableStateOf(false) }
    var borrarMapas by remember { mutableStateOf(false) }
    var dentro by remember { mutableStateOf(Social.currentUserId() != null) }
    val nueva by Versiones.nueva.collectAsStateWithLifecycle()
    var verVersion by remember { mutableStateOf(false) }
    var mirando by remember { mutableStateOf(false) }

    Scaffold(topBar = { TopAppBar({ Text("Ajustes", style = MaterialTheme.typography.headlineSmall) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Titulo("Si te sales de la ruta")
            Interruptor("Avisarme", "Cuando sigues una ruta y te alejas del camino", a.avisarDesvio) { v -> Ajustes.cambia { it.copy(avisarDesvio = v) } }
            Interruptor("Vibrar", "El móvil vibra con los avisos, también con la pantalla apagada", a.vibrar) { v -> Ajustes.cambia { it.copy(vibrar = v) } }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Distancia para avisar", style = MaterialTheme.typography.titleSmall)
                        Text("Metros que te puedes separar del camino", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("${a.desvioM} m", style = cifra(28), color = MaterialTheme.colorScheme.primary)
                }
                val i = Ajustes.DESVIOS.indexOf(a.desvioM).coerceAtLeast(0)
                Slider(i.toFloat(), { v -> Ajustes.cambia { it.copy(desvioM = Ajustes.DESVIOS[Math.round(v)]) } }, valueRange = 0f..(Ajustes.DESVIOS.size - 1).toFloat(), steps = Ajustes.DESVIOS.size - 2, enabled = a.avisarDesvio)
                if (a.desvioM < 40) Text("Con menos de 40 m puede avisar sin motivo: el trazado de algunos senderos oficiales es aproximado, y en los barrancos el GPS falla más.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
            }

            Titulo("Voz")
            Interruptor("Avisos hablados", "Dice los desvíos, los puntos de interés y el final de la ruta", a.voz) { v -> Ajustes.cambia { it.copy(voz = v) } }
            Interruptor("Cada kilómetro", "Kilómetro, tiempo y lo que queda", a.vozCadaKm, a.voz) { v -> Ajustes.cambia { it.copy(vozCadaKm = v) } }
            Interruptor("Giros", "Te dice hacia dónde ir en cada cruce de la ruta que sigues", a.vozGiros, a.voz) { v -> Ajustes.cambia { it.copy(vozGiros = v) } }

            Titulo("Grabación")
            ModoGps.entries.forEach { m -> Eleccion(m.label, m.detalle, a.modoGps == m) { Ajustes.cambia { it.copy(modoGps = m) } } }
            Interruptor("Pantalla siempre encendida", "Solo mientras grabas. Gasta bastante batería", a.pantallaEncendida) { v -> Ajustes.cambia { it.copy(pantallaEncendida = v) } }

            if (!exenta) Enlace("Que Android no corte la grabación", "Deja a Ivaruta fuera del ahorro de batería. Algunos móviles cierran las apps con la pantalla apagada") { Bateria.pide(ctx) }

            Titulo("Privacidad al publicar")
            Text("Se ocultan el principio y el final de tus rutas para que nadie sepa dónde vives o aparcas.", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Ajustes.OCULTAR.forEach { m -> FilterChip(a.ocultarM == m, { Ajustes.cambia { it.copy(ocultarM = m) } }, { Text(if (m == 0) "Nada" else if (m == 1000) "1 km" else "$m m") }) }
            }

            Titulo("Aspecto")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Tema.entries.forEachIndexed { i, t -> SegmentedButton(a.tema == t, { Ajustes.cambia { it.copy(tema = t) } }, SegmentedButtonDefaults.itemShape(i, Tema.entries.size), icon = {}) { Text(t.label) } }
            }

            Titulo("Mapas descargados")
            val n = OfflineMaps.downloaded.size
            Enlace("Descargar una zona", "Para moverte por ella sin cobertura, sigas o no una ruta", f = onZonas)
            Enlace(if (n == 0) "No hay ninguno" else "Borrar los mapas descargados", if (n == 0) "Se descargan desde la ficha de cada ruta" else "$n ${if (n == 1) "mapa ocupa" else "mapas ocupan"} ${OfflineMaps.totalBytes() / 1_000_000} MB", n > 0) { borrarMapas = true }

            Titulo("Tus rutas")
            Enlace(copiando ?: "Guardar una copia de todas", if (propias.isEmpty()) "Todavía no tienes ninguna" else "Un ZIP con ${if (propias.size == 1) "tu ruta" else "tus ${propias.size} rutas"} en GPX. Se recupera desde Perfil, Importar", propias.isNotEmpty() && copiando == null) {
                scope.launch {
                    copiando = "Preparando la copia"
                    try { comparte(ctx, repo.exportaTodo { n, de -> copiando = "Preparando la copia, $n de $de" }, "application/zip", "Guardar la copia de tus rutas") }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Toast.makeText(ctx, "No se ha podido crear la copia. ¿Queda sitio en el móvil?", Toast.LENGTH_LONG).show() }
                    finally { copiando = null }
                }
            }

            if (dentro) {
                Titulo("Cuenta")
                Enlace("Cerrar sesión", Social.currentEmail().orEmpty()) { scope.launch { runCatching { Social.signOut() }; dentro = false; onBack() } }
                Enlace("Borrar mi cuenta", "Borra tu perfil y todo lo que has publicado", rojo = true) { borrarCuenta = true }
            }

            Titulo("Ivaruta")
            if (Versiones.activo) {
                Interruptor("Avisarme de las versiones nuevas", "Mira un par de veces al día si hay una", a.avisarVersion) { v -> Ajustes.cambia { it.copy(avisarVersion = v) }; RevisaVersion.programa(ctx) }
                Enlace(nueva?.let { "Actualizar a la ${it.version}" } ?: "Buscar una versión nueva", if (mirando) "Buscando" else "Tienes la ${BuildConfig.VERSION_NAME}", !mirando) {
                    if (nueva != null) verVersion = true else scope.launch {
                        mirando = true
                        val si = Versiones.mira(ya = true)
                        mirando = false
                        if (Versiones.nueva.value != null) verVersion = true
                        else Toast.makeText(ctx, if (si) "Tienes la última versión" else "No se ha podido comprobar. ¿Hay conexión?", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            Enlace("Política de privacidad", "Qué datos se usan y para qué") { abre("https://ivaruta.app/privacidad/") }
            Enlace("Escríbenos", "yo@ivarrado.me") { abre("mailto:yo@ivarrado.me?subject=Ivaruta%20${BuildConfig.VERSION_NAME}") }
            Enlace("Código fuente", "Software libre, licencia GPL-3.0") { abre("https://github.com/ivarrado/ivaruta") }
            Text(
                "Versión ${BuildConfig.VERSION_NAME}\n\nMapas: colaboradores de OpenStreetMap (ODbL), OpenTopoMap (CC BY-SA), IGN y PNOA (CC BY 4.0 ign.es, scne.es) y Google.\n" +
                    "Senderos señalizados en el mapa: waymarkedtrails.org (CC BY-SA).\nSenderos homologados: FEDME, del Centro de Descargas del CNIG (CC BY 4.0).\nCaminos de Santiago: FEAACS y asociaciones jacobeas, con datos del IGN (CC BY 4.0).\nCimas, fuentes y refugios: colaboradores de OpenStreetMap (ODbL).\nRelieve: Terrain Tiles, en AWS Open Data.\nCaminos del planificador: BRouter y Valhalla, con datos de OpenStreetMap.\nVista 3D: MapLibre (BSD).\nPrevisión: MET Norway (CC BY 4.0).\nLetra: Barlow, de Jeremy Tribby (OFL).",
                Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (verVersion) nueva?.let { DialogoVersion(it) { verVersion = false } }
    if (borrarMapas) AlertDialog({ borrarMapas = false }, title = { Text("¿Borrar los mapas descargados?") }, text = { Text("Las rutas siguen guardadas. Tendrás que volver a descargar los mapas para usarlos sin cobertura.") },
        confirmButton = { TextButton({ OfflineMaps.deleteAll(); borrarMapas = false }) { Text("Borrar") } }, dismissButton = { TextButton({ borrarMapas = false }) { Text("Cancelar") } })
    if (borrarCuenta) {
        var ocupado by remember { mutableStateOf(false) }
        AlertDialog({ if (!ocupado) borrarCuenta = false }, title = { Text("¿Borrar tu cuenta?") },
            text = { Text("Se borran para siempre tu perfil, tus rutas publicadas, tus fotos y tus comentarios. Las rutas de este móvil se quedan aquí.") },
            confirmButton = {
                TextButton(enabled = !ocupado, onClick = {
                    scope.launch {
                        ocupado = true
                        try { Social.borrarCuenta(); dentro = false; borrarCuenta = false; Toast.makeText(ctx, "Cuenta borrada", Toast.LENGTH_LONG).show(); onBack() }
                        catch (e: Exception) { Toast.makeText(ctx, Social.explica(e), Toast.LENGTH_LONG).show() }
                        ocupado = false
                    }
                }) { Text("Borrar cuenta", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton({ borrarCuenta = false }, enabled = !ocupado) { Text("Cancelar") } })
    }
}

@Composable private fun Titulo(t: String) = Text(t, Modifier.padding(start = 16.dp, end = 16.dp, top = 26.dp, bottom = 6.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)

@Composable
private fun Interruptor(t: String, d: String, v: Boolean, activo: Boolean = true, f: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(v, activo, Role.Switch, onValueChange = f).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(t, style = MaterialTheme.typography.titleSmall); Text(d, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Switch(v, null, enabled = activo)
}

@Composable
private fun Eleccion(t: String, d: String, si: Boolean, f: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = f).padding(start = 6.dp, end = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    RadioButton(si, f)
    Column { Text(t, style = MaterialTheme.typography.titleSmall); Text(d, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun Enlace(t: String, d: String, activo: Boolean = true, rojo: Boolean = false, f: () -> Unit) = Column(Modifier.fillMaxWidth().clickable(enabled = activo, onClick = f).padding(horizontal = 16.dp, vertical = 10.dp)) {
    Text(t, style = MaterialTheme.typography.titleSmall, color = if (rojo) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    if (d.isNotEmpty()) Text(d, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
