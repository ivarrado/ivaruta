package com.iparsan.maprog.ui.mapas

import androidx.compose.foundation.border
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.iparsan.maprog.ui.components.*
import com.iparsan.maprog.ui.theme.Retama
import com.iparsan.maprog.util.Ubicacion
import org.osmdroid.util.GeoPoint

/** Descargar el trozo de mapa que se ve en el recuadro, para usarlo sin cobertura. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZonasScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var kind by remember { mutableStateOf(OfflineMaps.Kind.SATELITE) }
    var caja by remember { mutableStateOf<DoubleArray?>(null) }
    var centro by remember { mutableStateOf<GeoPoint?>(null) }; var listo by remember { mutableStateOf(false) }
    var nombre by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { centro = Ubicacion.actual(ctx)?.let { GeoPoint(it.latitude, it.longitude) }; listo = true }
    val teselas = remember(caja, kind) { caja?.let { OfflineMaps.tilesCaja(it[0], it[1], it[2], it[3], kind.zMax) } ?: emptySet() }
    val mb = (teselas.size * kind.mediaBytes / 1_000_000L).toInt()
    val online by Connectivity.online
    Column(Modifier.fillMaxSize()) {
        TopAppBar({ Text("Mapas sin conexión", style = MaterialTheme.typography.headlineSmall) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (listo) OsmMap(Modifier.fillMaxSize(), if (kind == OfflineMaps.Kind.TOPO) MapLayer.IGN else MapLayer.IGN_ORTO, initialCenter = centro ?: GeoPoint(40.2, -3.7), initialZoom = if (centro != null) 12.0 else 6.3,
                onMapMoved = { b, _ -> val dy = (b.latNorth - b.latSouth) * 0.06; val dx = (b.lonEast - b.lonWest) * 0.06; caja = doubleArrayOf(b.latSouth + dy, b.lonWest + dx, b.latNorth - dy, b.lonEast - dx) })
            BoxWithConstraints(Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize().padding(horizontal = maxWidth * 0.06f, vertical = maxHeight * 0.06f).border(3.dp, Retama, RoundedCornerShape(10.dp))) }
        }
        Column(Modifier.heightIn(max = 330.dp).verticalScroll(rememberScrollState()).padding(16.dp).navigationBarsPadding()) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) { listOf(OfflineMaps.Kind.SATELITE to "Foto aérea", OfflineMaps.Kind.TOPO to "Topográfico").forEachIndexed { i, (k, n) -> SegmentedButton(kind == k, { kind = k }, SegmentedButtonDefaults.itemShape(i, 2), icon = {}) { Text(n) } } }
            BotonPrincipal({ nombre = "" }, Modifier.fillMaxWidth().padding(vertical = 12.dp).height(54.dp), enabled = teselas.isNotEmpty() && online) { Text(if (!online) "Sin conexión" else if (teselas.isEmpty()) "Acerca más el mapa" else "Descargar lo del recuadro, unos $mb MB") }
            val zonas = (OfflineMaps.downloaded.keys + OfflineMaps.progress.keys).filter { it.startsWith("zona") }.distinct().sortedDescending()
            zonas.forEach { k ->
                val i = OfflineMaps.downloaded[k]; val p = OfflineMaps.progress[k]
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (k.startsWith("zona0")) Icons.Filled.Terrain else Icons.Filled.SatelliteAlt, null, tint = MaterialTheme.colorScheme.secondary)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(i?.name ?: "Descargando", style = MaterialTheme.typography.titleSmall)
                        Text(if (i != null) "${i.bytes / 1_000_000} MB, lista para usar" else if (p == null) "" else if (p.finished) "Se ha quedado a medias" else "${p.done * 100 / maxOf(1, p.total)} %", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (i != null || p?.finished == true) IconButton({ OfflineMaps.olvidaZona(k) }) { Icon(Icons.Filled.Delete, "Quitar de la lista") }
                }
            }
        }
    }
    nombre?.let { n -> AlertDialog({ nombre = null }, title = { Text("Nombre de la zona") }, text = { OutlinedTextField(n, { nombre = it.take(50) }, singleLine = true, placeholder = { Text("Sierra Nevada") }) },
        confirmButton = { TextButton({ caja?.let { OfflineMaps.descargaZona(n.trim().ifEmpty { "Mi zona" }, it, kind) }; nombre = null }) { Text("Descargar") } }, dismissButton = { TextButton({ nombre = null }) { Text("Cancelar") } }) }
}
