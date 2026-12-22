package com.iparsan.maprog.ui.record

import androidx.core.content.ContextCompat
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.iparsan.maprog.ui.components.BotonPrincipal
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.recording.Ajustes
import com.iparsan.maprog.recording.RecState
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.ui.components.Dato
import com.iparsan.maprog.ui.components.FondoMarca
import com.iparsan.maprog.ui.components.Silueta
import com.iparsan.maprog.ui.components.iconoWaypoint
import com.iparsan.maprog.ui.theme.cifra
import com.iparsan.maprog.util.*
import com.iparsan.maprog.util.Activity
import java.io.File

/**
 * Coordenadas para dar al 112, llamada y envío de la posición. No necesita internet:
 * el GPS funciona sin cobertura, y el 112 usa la red de cualquier compañía.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Emergencia(lat: Double?, lon: Double?, altitud: Double?, precision: Float?, onCerrar: () -> Unit) {
    val ctx = LocalContext.current
    ModalBottomSheet(onDismissRequest = onCerrar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 22.dp).navigationBarsPadding().verticalScroll(rememberScrollState())) {
            Text("Emergencia", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(14.dp))
            BotonPrincipal(
                onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112"))) }.onFailure { Toast.makeText(ctx, "Este dispositivo no puede llamar", Toast.LENGTH_LONG).show() } },
                modifier = Modifier.fillMaxWidth().height(62.dp), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3261E), contentColor = Color.White),
            ) { Icon(Icons.Filled.Call, null); Text("Llamar al 112", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleLarge) }
            Spacer(Modifier.height(18.dp))
            if (lat == null || lon == null) Text("Todavía no se sabe dónde estás. Ponte en un sitio despejado y espera unos segundos.", style = MaterialTheme.typography.bodyLarge)
            else {
                Text("Tu posición", style = MaterialTheme.typography.titleMedium)
                Text(Coordenadas.sexagesimal(lat, lon), style = cifra(27))
                Text("UTM ${Coordenadas.utm(lat, lon)}", style = cifra(21), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    listOfNotNull(altitud?.let { "Altitud ${Fmt.m(it)}" }, precision?.takeIf { it > 0 }?.let { "margen de error de ${it.toInt()} m" }).joinToString(", "),
                    Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                val texto = "Mi posición: ${Coordenadas.decimales(lat, lon)}" + (altitud?.let { " (${it.toInt()} m de altitud)" } ?: "") +
                    "\nhttps://www.google.com/maps?q=${Coordenadas.decimales(lat, lon).replace(" ", "")}"
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(onClick = { runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, texto), "Enviar mi posición")) } }, Modifier.weight(1f).height(50.dp)) {
                        Icon(Icons.Filled.Share, null, Modifier.size(19.dp)); Text("Enviar", Modifier.padding(start = 8.dp))
                    }
                    FilledTonalButton(onClick = {
                        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Mi posición", texto))
                        Toast.makeText(ctx, "Posición copiada", Toast.LENGTH_SHORT).show()
                    }, Modifier.weight(1f).height(50.dp)) { Icon(Icons.Filled.ContentCopy, null, Modifier.size(19.dp)); Text("Copiar", Modifier.padding(start = 8.dp)) }
                }
            }
            Text("Sin internet, prueba a enviarla por SMS. Si no hay cobertura de tu compañía, el 112 puede funcionar con otra.",
                Modifier.padding(vertical = 18.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Marca un punto de interés en el sitio donde estás. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NuevoPunto(onCerrar: () -> Unit, onGuardar: (Wpt) -> Unit) {
    val repo = MaprogApp.instance.repo
    var tipo by rememberSaveable { mutableStateOf("generic") }
    var nombre by rememberSaveable { mutableStateOf("") }
    var desc by rememberSaveable { mutableStateOf("") }
    // La cámara puede hacer que Android cierre la app: la ruta de la foto tiene que sobrevivir
    var foto by rememberSaveable { mutableStateOf<String?>(null) }
    var pendiente by rememberSaveable { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current
    val camara = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) foto = pendiente }
    fun haz() { val (f, uri) = repo.newPhotoFile(); pendiente = f.path; runCatching { camara.launch(uri) }.onFailure { Toast.makeText(ctx, "No hay ninguna app de cámara", Toast.LENGTH_SHORT).show() } }
    // Como la app usa la cámara en «Cimas», Android exige tener el permiso también para abrir la app de cámara
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { si -> if (si) haz() else Toast.makeText(ctx, "Sin permiso de cámara no se pueden hacer fotos. Puedes darlo en los ajustes del móvil.", Toast.LENGTH_LONG).show() }

    ModalBottomSheet(onDismissRequest = onCerrar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())) {
            Text("Nuevo punto", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WaypointTypes.all.forEach { (k, l) -> FilterChip(tipo == k, { tipo = k }, { Text(l) }, leadingIcon = { Icon(iconoWaypoint(k), null, Modifier.size(18.dp)) }) }
            }
            OutlinedTextField(nombre, { nombre = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Nombre") }, placeholder = { Text(WaypointTypes.label(tipo)) }, singleLine = true)
            OutlinedTextField(desc, { desc = it.take(500) }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Nota") })
            Spacer(Modifier.height(12.dp))
            foto?.let { AsyncImage(File(it), "Foto del punto", Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop); Spacer(Modifier.height(10.dp)) }
            OutlinedButton(onClick = { if (ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) haz() else permiso.launch(android.Manifest.permission.CAMERA) }, Modifier.fillMaxWidth().height(48.dp)) {
                Icon(Icons.Filled.PhotoCamera, null, Modifier.size(20.dp)); Text(if (foto == null) "Hacer una foto" else "Repetir la foto", Modifier.padding(start = 8.dp))
            }
            BotonPrincipal(onClick = { onGuardar(Wpt(0.0, 0.0, 0.0, nombre.ifBlank { WaypointTypes.label(tipo) }, tipo, desc, foto?.let { Uri.fromFile(File(it)).toString() })) },
                Modifier.fillMaxWidth().padding(vertical = 14.dp).height(54.dp), shape = RoundedCornerShape(16.dp)) { Text("Guardar punto", style = MaterialTheme.typography.titleMedium) }
        }
    }
}

/** Resumen de la grabación y datos para guardarla. A pantalla completa: hay que ver bien lo que se guarda. */
@Composable
fun GuardarRuta(rec: RecState, guardando: Boolean, onSeguir: () -> Unit, onDescartar: () -> Unit, onGuardar: (String, String, Int, Boolean) -> Unit) {
    val act = Activity.of(rec.activity)
    val conCuenta = Social.enabled && Social.currentUserId() != null
    var nombre by rememberSaveable { mutableStateOf(rec.follow?.takeIf { it.trailId > 0 }?.let { Nombres.de(it.name).titulo } ?: "${act.label} del ${Fmt.date(rec.startedAt)}") }
    var desc by rememberSaveable { mutableStateOf("") }
    // De entrada, la que sale de los kilómetros y la subida, con la misma cuenta que los senderos oficiales
    var dificultad by rememberSaveable { mutableIntStateOf(Tiempo.dificultad(rec.stats.distanceM, rec.stats.elevGainM)) }
    var publica by rememberSaveable { mutableStateOf(false) }
    var descartar by remember { mutableStateOf(false) }
    val corta = rec.points.size < 2

    Dialog(onDismissRequest = onSeguir, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.verticalScroll(rememberScrollState()).imePadding()) {
                FondoMarca(Modifier.fillMaxWidth()) {
                    Column(Modifier.statusBarsPadding().padding(20.dp)) {
                        if (!corta) Silueta(remember(rec.points.size) { Trazo.de(rec.points, 160) }, Modifier.fillMaxWidth().height(170.dp), grosor = 4.dp)
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth()) {
                            Dato("Distancia", Fmt.kmExacto(rec.stats.distanceM), Modifier.weight(1f), 34, Color.White)
                            Dato("Subida", Fmt.m(rec.stats.elevGainM), Modifier.weight(1f), 34, Color.White)
                            Dato("Tiempo", Fmt.duration(rec.elapsedMs() / 1000), Modifier.weight(1f), 34, Color.White)
                        }
                    }
                }
                Column(Modifier.padding(20.dp)) {
                    if (corta) Text("Todavía no hay recorrido que guardar. Sigue grabando o descártala.", style = MaterialTheme.typography.bodyLarge)
                    else {
                        OutlinedTextField(nombre, { nombre = it.take(120) }, Modifier.fillMaxWidth(), label = { Text("Nombre") }, singleLine = true)
                        OutlinedTextField(desc, { desc = it.take(4000) }, Modifier.fillMaxWidth().padding(top = 10.dp), label = { Text("Descripción") }, placeholder = { Text("Cómo está el camino, dónde hay agua, dónde aparcar…") }, minLines = 3)
                        Text("Dificultad", Modifier.padding(top = 18.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
                        ElegirDificultad(dificultad) { dificultad = it }
                        Text("Quién puede verla", Modifier.padding(top = 18.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
                        Opcion(!publica, Icons.Filled.Lock, "Solo yo", "Se queda en este móvil") { publica = false }
                        val oculto = Ajustes.actual.ocultarM
                        Opcion(publica, Icons.Filled.Public, "Todo el mundo",
                            if (!conCuenta) "Inicia sesión en Perfil para publicar" else if (oculto > 0) "Se ocultan los primeros y últimos $oculto m, y las horas" else "Se publica el recorrido entero, sin las horas", conCuenta) { publica = true }
                    }
                    Spacer(Modifier.height(20.dp))
                    if (!corta) BotonPrincipal(onClick = { onGuardar(nombre.ifBlank { "Mi ruta" }.trim(), desc.trim(), dificultad, publica) }, Modifier.fillMaxWidth().height(56.dp), enabled = !guardando, shape = RoundedCornerShape(16.dp)) {
                        Text(if (guardando) "Guardando" else if (publica) "Guardar y publicar" else "Guardar", style = MaterialTheme.typography.titleMedium)
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp).navigationBarsPadding(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = onSeguir) { Text("Seguir grabando") }
                        TextButton(onClick = { descartar = true }, enabled = !guardando) { Text("Descartar", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
    if (descartar) AlertDialog(
        onDismissRequest = { descartar = false },
        title = { Text("¿Descartar la grabación?") },
        text = { Text("Se borrarán los ${Fmt.kmExacto(rec.stats.distanceM)} que has grabado. No se puede deshacer.") },
        confirmButton = { TextButton(onClick = { descartar = false; onDescartar() }) { Text("Descartar", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { descartar = false }) { Text("Conservar") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ElegirDificultad(nivel: Int, onCambio: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Difficulty.labels.forEachIndexed { i, l -> FilterChip(nivel == i + 1, { onCambio(i + 1) }, { Text(l) }) }
    }
}

@Composable
private fun Opcion(si: Boolean, icono: androidx.compose.ui.graphics.vector.ImageVector, titulo: String, texto: String, activa: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp))
            .background(if (si) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow)
            .selectable(si, activa, Role.RadioButton, onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = MaterialTheme.colorScheme.onSurface.copy(alpha = if (activa) 1f else 0.5f)
        Icon(icono, null, tint = c)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall, color = c)
            Text(texto, style = MaterialTheme.typography.bodySmall, color = c)
        }
        RadioButton(si, null, enabled = activa)
    }
}
