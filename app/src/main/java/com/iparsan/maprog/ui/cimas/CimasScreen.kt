package com.iparsan.maprog.ui.cimas

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.iparsan.maprog.ui.components.BotonMapa
import com.iparsan.maprog.ui.components.FondoMarca
import com.iparsan.maprog.ui.components.Vacio
import com.iparsan.maprog.ui.theme.Barlow
import com.iparsan.maprog.ui.theme.BarlowCond
import com.iparsan.maprog.ui.theme.Granada
import com.iparsan.maprog.ui.theme.Pinsapo
import com.iparsan.maprog.ui.theme.PinsapoMedio
import com.iparsan.maprog.ui.theme.Retama
import com.iparsan.maprog.ui.theme.esOscuro
import com.iparsan.maprog.util.CimaVista
import com.iparsan.maprog.util.Fmt
import com.iparsan.maprog.util.Horizonte
import com.iparsan.maprog.util.Panorama
import com.iparsan.maprog.util.Ubicacion
import kotlin.math.abs

/**
 * «¿Qué monte es ese?». Dibuja el horizonte que se ve desde un sitio con el nombre de cada cima.
 * Se puede mirar arrastrando, con la brújula del móvil o encima de la cámara.
 * [lat] y [lon]: para mirar desde otro sitio, como el final de una ruta.
 */
@Composable
fun CimasScreen(lat: Double? = null, lon: Double? = null, onPlanificar: (Double, Double) -> Unit, onCerrar: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val vm: CimasViewModel = viewModel()
    val pideSitio = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.desdeAqui() }
    LifecycleResumeEffect(Unit) { vm.alDia(); onPauseOrDispose {} }
    LaunchedEffect(lat, lon) { if (vm.horizonte == null) { if (lat != null && lon != null) vm.desde(lat, lon) else vm.desdeAqui() } }
    val h = vm.horizonte
    if (h == null) {
        Column(Modifier.fillMaxSize()) {
            FondoMarca(Modifier.fillMaxWidth()) { Text("Cimas", Modifier.statusBarsPadding().padding(start = 16.dp, top = 14.dp, bottom = 14.dp), color = Color.White, style = MaterialTheme.typography.headlineMedium) }
            if (vm.error != null) Vacio("No se puede dibujar el horizonte", vm.error!!, icono = Icons.Filled.Terrain, accion = if (lat == null && !Ubicacion.alguna(ctx)) "Permitir ubicación" else "Reintentar") {
                if (lat != null && lon != null) vm.desde(lat, lon)
                else if (Ubicacion.alguna(ctx)) vm.desdeAqui()
                else pideSitio.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
            else Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text(vm.paso ?: "", Modifier.padding(top = 18.dp), style = MaterialTheme.typography.titleMedium)
                Text("Se guarda en el móvil para la próxima vez", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }

    var brujula by rememberSaveable { mutableStateOf(!vm.elegido) }
    var camara by rememberSaveable { mutableStateOf(false) }
    val sensor = orientacion(brujula || camara, h.lat, h.lon)
    var centro by rememberSaveable { mutableDoubleStateOf(mejorVista(h)) }
    var campo by rememberSaveable { mutableDoubleStateOf(62.0) }
    /** Corrección a mano de la brújula, que cerca de metales se va unos grados */
    var ajuste by rememberSaveable { mutableDoubleStateOf(0.0) }
    var elegida by remember { mutableStateOf<CimaVista?>(null) }
    val conSensor = sensor != null
    val az = if (conSensor) (sensor.azimut + ajuste + 360) % 360 else centro
    var campoCamara by remember { mutableDoubleStateOf(55.0) }
    val fov = if (camara) campoCamara else campo

    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> camara = ok }
    fun alternaCamara() {
        if (camara) camara = false
        else if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) camara = true else permiso.launch(Manifest.permission.CAMERA)
    }

    val oscuro = esOscuro()
    val medidor = rememberTextMeasurer(200)
    val visibles = remember(h, fov) { Panorama.elige(h.cimas, fov / 11) }
    val azActual by rememberUpdatedState(az); val fovActual by rememberUpdatedState(fov); val visActual by rememberUpdatedState(visibles)

    Box(Modifier.fillMaxSize().background(Pinsapo)) {
        if (camara) CamaraDeFondo(Modifier.fillMaxSize()) { campoCamara = it }
        Box(
            Modifier.fillMaxSize()
                .pointerInput(conSensor, camara) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val d = -pan.x / size.width * fovActual
                        if (conSensor) ajuste += d else centro = (centro + d + 360) % 360
                        if (!camara) campo = (campo / zoom).coerceIn(18.0, 120.0)
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { p ->
                        val a = azActual + (p.x / size.width - 0.5) * fovActual
                        elegida = visActual.minByOrNull { Panorama.diferencia(it.azimut, a) }?.takeIf { Panorama.diferencia(it.azimut, a) < fovActual / 16 }
                    }
                }
                .drawWithCache { onDrawBehind { dibuja(h, visibles, az, fov, medidor, oscuro, camara, sensor?.inclinacion, elegida) } },
        )
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.clip(RoundedCornerShape(12.dp)).background(Pinsapo.copy(alpha = 0.86f)).padding(horizontal = 14.dp, vertical = 8.dp)) {
                Text("${visibles.size} cimas a la vista", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text("Desde ${Fmt.m(h.altura)} de altitud", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
            }
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            if (vm.elegido && onCerrar == null) BotonMapa(Icons.Filled.MyLocation, "Mirar desde mi posición", Modifier.padding(end = 8.dp)) { vm.desdeAqui() }
            if (!vm.elegido) {
                BotonMapa(Icons.Filled.Explore, if (brujula) "Dejar de usar la brújula" else "Usar la brújula", Modifier.padding(end = 8.dp), activo = brujula && conSensor) { if (conSensor) centro = az; brujula = !brujula; ajuste = 0.0 }
                BotonMapa(Icons.Filled.CameraAlt, if (camara) "Quitar la cámara" else "Ver con la cámara", activo = camara) { alternaCamara() }
            }
            if (onCerrar != null) BotonMapa(Icons.Filled.Close, "Cerrar", Modifier.padding(start = 8.dp), onClick = onCerrar)
        }
        if ((brujula || camara) && sensor?.precisa == false) Text(
            "Mueve el móvil haciendo un ocho para ajustar la brújula", Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 84.dp).clip(RoundedCornerShape(8.dp)).background(Retama).padding(horizontal = 12.dp, vertical = 6.dp),
            color = Color(0xFF2A1D00), style = MaterialTheme.typography.labelLarge,
        )
        AnimatedVisibility(elegida != null, Modifier.align(Alignment.BottomCenter)) {
            elegida?.let { c -> Tarjeta(c, onPlanificar) { elegida = null } }
        }
    }
}

@Composable
private fun Tarjeta(c: CimaVista, onPlanificar: (Double, Double) -> Unit, onCerrar: () -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(12.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
        Row(Modifier.padding(start = 18.dp, top = 12.dp, bottom = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(c.sitio.nombre, style = MaterialTheme.typography.titleLarge)
                val alto = if (c.sitio.ele > 0) "${Fmt.m(c.sitio.ele.toDouble())} de altitud. " else ""
                Text("${alto}A ${Fmt.km(c.distanciaM)}, hacia el ${Panorama.cardinal(c.azimut)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.material3.TextButton({ onPlanificar(c.sitio.lat, c.sitio.lon) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("Planificar una ruta hasta aquí") }
            }
            IconButton(onCerrar) { Icon(Icons.Filled.Close, "Cerrar") }
        }
    }
}

/** Al abrir sin brújula, se mira hacia donde hay más montaña. */
internal fun mejorVista(h: Horizonte): Double {
    val c = Panorama.elige(h.cimas, 4.0); if (c.isEmpty()) return 0.0
    return (0 until 360 step 10).maxByOrNull { a -> c.filter { Panorama.diferencia(it.azimut, a.toDouble()) < 28 }.sumOf { 1 + it.angulo.coerceAtLeast(0.0) + it.sitio.ele / 1500.0 } }!!.toDouble()
}

internal fun DrawScope.dibuja(h: Horizonte, cimas: List<CimaVista>, az: Double, fov: Double, medidor: TextMeasurer, oscuro: Boolean, camara: Boolean, inclinacion: Double?, elegida: CimaVista?) {
    val pxGrado = size.width / fov.toFloat()
    // Sin cámara se exagera el relieve: las montañas lejanas levantan muy pocos grados
    val vertical = if (camara) pxGrado else pxGrado * 1.9f
    val suelo = if (camara) size.height / 2 + (inclinacion ?: 0.0).toFloat() * vertical else size.height * 0.60f
    fun x(a: Double): Float { var d = (a - az) % 360; if (d > 180) d -= 360; if (d < -180) d += 360; return size.width / 2 + (d * pxGrado).toFloat() }
    fun y(angulo: Double) = suelo - angulo.toFloat() * vertical

    if (!camara) drawRect(Brush.verticalGradient(if (oscuro) listOf(Color(0xFF071312), Color(0xFF17302E), Color(0xFF35504B)) else listOf(Color(0xFF9CC7D6), Color(0xFFD8E8E6), Color(0xFFF6EFD9)), 0f, suelo))
    val i0 = Math.floor((az - fov / 2) / 360 * Horizonte.N).toInt() - 1; val i1 = Math.ceil((az + fov / 2) / 360 * Horizonte.N).toInt() + 1
    // De lejos a cerca: las sierras de delante tapan a las de detrás
    for (f in h.franjas.indices.reversed()) {
        val r = h.franjas[f]; val p = Path(); var abierto = false; var ult = 0f
        for (i in i0..i1) {
            val a = r[i.mod(Horizonte.N)]; val px = size.width / 2 + ((i * 360.0 / Horizonte.N - az) * pxGrado).toFloat()
            val py = if (a <= -89f) size.height else y(a.toDouble()).coerceAtMost(size.height)
            if (!abierto) { p.moveTo(px, py); abierto = true } else p.lineTo(px, py)
            ult = px
        }
        val t = f / (h.franjas.size - 1f)
        if (camara) { if (f >= 1) drawPath(p, Color.White.copy(alpha = 0.25f + 0.35f * t), style = Stroke(1.6.dp.toPx(), join = StrokeJoin.Round)) }
        else {
            val linea = Path().apply { addPath(p) }
            p.lineTo(ult, size.height); p.lineTo(size.width / 2 + ((i0 * 360.0 / Horizonte.N - az) * pxGrado).toFloat(), size.height); p.close()
            val c = if (oscuro) lerp(Color(0xFF0A1B19), Color(0xFF3E5A55), t) else lerp(Pinsapo, Color(0xFFB4CFCF), t)
            drawPath(p, c)
            drawPath(linea, lerp(c, Color.White, if (oscuro) 0.12f else 0.22f), style = Stroke(1.2.dp.toPx(), join = StrokeJoin.Round))
        }
    }
    // Nombres: inclinados, en una franja fija de arriba, con un hilo hasta su cima
    val tinta = if (camara || oscuro) Color.White else Color(0xFF14211F)
    val base = if (camara) (suelo - 6 * vertical).coerceIn(size.height * 0.30f, size.height * 0.62f) else size.height * 0.37f
    val estilo = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = tinta)
    val cifra = TextStyle(fontFamily = BarlowCond, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = tinta.copy(alpha = 0.82f))
    for (c in cimas) {
        val px = x(c.azimut); if (px < -20.dp.toPx() || px > size.width + 4.dp.toPx()) continue
        val py = y(c.angulo); val si = c.sitio == elegida?.sitio; val col = if (si) Granada else tinta
        val arriba = minOf(base, py - 14.dp.toPx())
        if (camara) drawLine(Color.Black.copy(alpha = 0.35f), Offset(px, arriba), Offset(px, py), 3.dp.toPx())
        drawLine(col.copy(alpha = if (si) 1f else 0.55f), Offset(px, arriba), Offset(px, py - 3.dp.toPx()), (if (si) 2 else 1).dp.toPx())
        drawCircle(if (si) Granada else if (camara || oscuro) Retama else Granada, (if (si) 5 else 3).dp.toPx(), Offset(px, py))
        rotate(-52f, Offset(px, arriba)) {
            val n = medidor.measure(c.sitio.nombre, estilo.copy(color = if (si) Granada else tinta), maxLines = 1)
            val d = medidor.measure(listOfNotNull(c.sitio.ele.takeIf { it > 0 }?.let { Fmt.m(it.toDouble()) }, Fmt.km(c.distanciaM)).joinToString(", "), cifra, maxLines = 1)
            if (camara) drawRoundRect(Color.Black.copy(alpha = 0.42f), Offset(px + 1.dp.toPx(), arriba - n.size.height * 0.55f), Size(n.size.width + 12.dp.toPx(), n.size.height + d.size.height * 0.95f), androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
            drawText(n, topLeft = Offset(px + 6.dp.toPx(), arriba - n.size.height * 0.55f)); drawText(d, topLeft = Offset(px + 6.dp.toPx(), arriba + n.size.height * 0.34f))
        }
    }
    // Brújula
    val alto = 46.dp.toPx(); drawRect(Pinsapo.copy(alpha = if (camara) 0.75f else 0.94f), Offset(0f, size.height - alto), Size(size.width, alto))
    var g = (Math.floor((az - fov / 2) / 5) * 5).toInt()
    while (g <= az + fov / 2) {
        val px = size.width / 2 + ((g - az) * pxGrado).toFloat(); val m = g.mod(360)
        val grande = m % 45 == 0; val medio = m % 15 == 0
        drawLine(Color.White.copy(alpha = if (grande) 0.9f else 0.45f), Offset(px, size.height - alto), Offset(px, size.height - alto + (if (grande) 11 else if (medio) 8 else 5).dp.toPx()), 1.dp.toPx(), StrokeCap.Round)
        if (grande || (medio && fov < 90)) {
            val t = medidor.measure(if (grande) Panorama.cardinal(m.toDouble()) else "$m°", TextStyle(fontFamily = if (grande) Barlow else BarlowCond, fontWeight = FontWeight.SemiBold, fontSize = if (grande) 16.sp else 13.sp, color = if (m == 0) Retama else Color.White.copy(alpha = if (grande) 1f else 0.75f)))
            drawText(t, topLeft = Offset(px - t.size.width / 2, size.height - alto + 15.dp.toPx()))
        }
        g += 5
    }
    drawPath(Path().apply { val cx = size.width / 2; val cy = size.height - alto; moveTo(cx - 7.dp.toPx(), cy - 1); lineTo(cx + 7.dp.toPx(), cy - 1); lineTo(cx, cy + 8.dp.toPx()); close() }, Retama)
}
