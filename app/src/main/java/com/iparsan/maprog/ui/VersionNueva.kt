package com.iparsan.maprog.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iparsan.maprog.recording.Ajustes
import com.iparsan.maprog.remote.RevisaVersion
import com.iparsan.maprog.remote.Version
import com.iparsan.maprog.remote.Versiones

/** El aviso que sale arriba en Explora mientras hay una versión sin instalar. */
@Composable
fun TarjetaVersion() {
    val v by Versiones.nueva.collectAsStateWithLifecycle(); val descartada by Versiones.descartada.collectAsStateWithLifecycle(); val a by Ajustes.estado.collectAsStateWithLifecycle()
    val n = v ?: return
    if (!a.avisarVersion || descartada == n.version) return
    var abierta by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(n.version) { Versiones.vista(n) }
    Surface({ abierta = true }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.SystemUpdate, null)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text("Hay una versión nueva", style = MaterialTheme.typography.titleMedium)
                Text("Toca para ver qué trae la ${n.version} y actualizar", style = MaterialTheme.typography.bodySmall)
            }
            IconButton({ Versiones.descarta(n) }) { Icon(Icons.Filled.Close, "Cerrar el aviso") }
        }
    }
    if (abierta) DialogoVersion(n) { abierta = false }
}

/** Qué trae la versión nueva y cómo se instala. */
@Composable
fun DialogoVersion(v: Version, onCierra: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onCierra, title = { Text("Ivaruta ${v.version}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                if (v.cambios.isNotBlank()) Text(v.cambios.trim())
                Text(
                    if (Versiones.enIphone) "Se instala desde la tienda con la que pusiste Ivaruta: AltStore o SideStore. Conservas tus rutas."
                    else "Se descarga con el navegador. Al terminar, abre el archivo y pulsa Actualizar. Conservas tus rutas.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton({ onCierra(); runCatching { RevisaVersion.actualiza(ctx) }.onFailure { Toast.makeText(ctx, "Descárgala desde ivaruta.app", Toast.LENGTH_LONG).show() } }) { Text(if (Versiones.enIphone) "Abrir la tienda" else "Descargar") } },
        dismissButton = { TextButton(onCierra) { Text("Ahora no") } },
    )
}
