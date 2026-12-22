package com.iparsan.maprog.ui.record

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.AreaChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsNotFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Sos
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material.icons.filled.TurnSharpLeft
import androidx.compose.material.icons.filled.TurnSharpRight
import androidx.compose.material.icons.filled.TurnSlightLeft
import androidx.compose.material.icons.filled.TurnSlightRight
import androidx.compose.material.icons.filled.UTurnLeft
import androidx.compose.material.icons.filled.UTurnRight
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iparsan.maprog.ui.components.BotonPrincipal
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.recording.Ajustes
import com.iparsan.maprog.recording.RecState
import com.iparsan.maprog.recording.RecStatus
import com.iparsan.maprog.recording.Recorder
import com.iparsan.maprog.recording.RecordingService
import com.iparsan.maprog.recording.SenalGps
import com.iparsan.maprog.remote.EnVivo
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.ui.components.*
import com.iparsan.maprog.ui.theme.Granada
import com.iparsan.maprog.ui.theme.Pinsapo
import com.iparsan.maprog.util.TrackPt
import com.iparsan.maprog.ui.theme.Retama
import com.iparsan.maprog.ui.theme.TrackPropio
import com.iparsan.maprog.util.*
import com.iparsan.maprog.util.Activity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.util.GeoPoint

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordScreen(onSaved: (Long) -> Unit) {
    val ctx = LocalContext.current
    val rec by Recorder.state.collectAsStateWithLifecycle()
    val aj by Ajustes.estado.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val repo = MaprogApp.instance.repo

    var permiso by remember { mutableStateOf(Ubicacion.precisa(ctx)) }
    var negado by remember { mutableStateOf(false) }
    var previa by remember { mutableStateOf<Location?>(null) }
    var verPerfil by remember { mutableStateOf(false) }
    // Lo que está a medias sobrevive a girar el móvil y a que Android cierre la app mientras se usa la cámara
    var verPunto by rememberSaveable { mutableStateOf(false) }
    /** Dónde estabas al pulsar «Punto»: mientras se escribe el nombre se sigue andando */
    var sitioPunto by rememberSaveable { mutableStateOf<DoubleArray?>(null) }
    var verGuardar by rememberSaveable { mutableStateOf(false) }
    var estabaEnPausa by rememberSaveable { mutableStateOf(false) }
    var guardando by remember { mutableStateOf(false) }
    var verEmergencia by remember { mutableStateOf(false) }
    var centrar by remember { mutableStateOf(true) }
    /** El mapa gira para que hacia donde andas quede arriba */
    var rumboArriba by rememberSaveable { mutableStateOf(false) }
    var ultimoGiro by remember { mutableStateOf<Double?>(null) }
    var senalado by remember { mutableStateOf<TrackPt?>(null) }
    var verVivo by remember { mutableStateOf(false) }
    val vivo by EnVivo.estado.collectAsStateWithLifecycle()

    val pide = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permiso = Ubicacion.precisa(ctx); negado = !permiso
    }
    // El permiso se puede haber dado en los ajustes del móvil: se mira cada vez que se vuelve
    LifecycleResumeEffect(Unit) { permiso = Ubicacion.precisa(ctx); if (permiso) negado = false; onPauseOrDispose {} }
    // La pantalla se queda encendida mientras grabas, si así se ha elegido en Ajustes
    val ventana = LocalActivity.current?.window
    DisposableEffect(rec.active, aj.pantallaEncendida) {
        val si = rec.active && aj.pantallaEncendida
        if (si) ventana?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { ventana?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    // Posición antes de empezar a grabar (cuando ya graba, la da el servicio)
    if (permiso && !rec.active) PosicionPrevia { previa = it }

    val lat = if (rec.active) rec.lastLat else previa?.latitude ?: rec.lastLat
    val lon = if (rec.active) rec.lastLon else previa?.longitude ?: rec.lastLon
    val follow = rec.follow

    Column(Modifier.fillMaxSize()) {
        // ---- Datos ----
        if (rec.active) PanelDatos(rec) else Spacer(Modifier.fillMaxWidth().background(Pinsapo).statusBarsPadding())
        if (rec.active) AvisoRuta(rec)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // Fuera de la ruta: una línea amarilla hasta el punto por el que volver a ella
            val vuelta = rec.avance.takeIf { rec.active && it.fuera && it.cercanoLat != null && lat != null && lon != null }?.let { listOf(TrackPt(lat!!, lon!!), TrackPt(it.cercanoLat!!, it.cercanoLon!!)) }
            val lineas = remember(follow?.points, rec.points, vuelta) {
                buildList {
                    if (follow != null) add(trackLine(follow.points))
                    if (rec.points.size >= 2) add(MapLine(rec.points, TrackPropio.toArgb(), 4f))
                    if (vuelta != null) add(MapLine(vuelta, Retama.toArgb(), 5f, discontinua = true))
                }
            }
            val pines = remember(follow?.points, follow?.waypoints, rec.waypoints, senalado) {
                (follow?.let { startEndPins(it.points) + waypointPins(it.waypoints) } ?: emptyList()) + waypointPins(rec.waypoints) +
                    listOfNotNull(senalado?.let { MapPin(it.lat, it.lon, "", Marca.Lupa) })
            }
            val giro = if (!rumboArriba || !rec.active) null else if (centrar) rec.rumbo else ultimoGiro
            SideEffect { ultimoGiro = giro }
            val inicio = remember { if (lat != null && lon != null) GeoPoint(lat, lon) else null }
            OsmMap(
                Modifier.fillMaxSize(), layer = MapPrefs.layer, lines = lineas, pins = pines, myLat = lat, myLon = lon, rumbo = if (rec.active) rec.rumbo else null, giro = giro,
                follow = centrar && lat != null && (rec.active || follow == null), fitTo = if (!rec.active) follow?.points else null, showCompass = false,
                initialCenter = inicio ?: ESPANA, initialZoom = if (inicio != null) 15.5 else 6.3,
                onArrastre = { centrar = false },
            )
            Column(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LayerPicker(onNorte = { rumboArriba = false })
                BotonMapa(if (rumboArriba) Icons.Filled.Navigation else Icons.Filled.MyLocation,
                    if (!centrar || !rec.active) "Centrar en mi posición" else if (rumboArriba) "Dejar el norte arriba" else "Girar el mapa hacia donde ando", activo = centrar) {
                    if (!rec.active) { centrar = true; if (lat != null && lon != null) MapZoom.va(lat, lon, 15.5) else Toast.makeText(ctx, "Todavía no se sabe dónde estás", Toast.LENGTH_SHORT).show() }
                    else if (!centrar) centrar = true
                    else { rumboArriba = !rumboArriba; Toast.makeText(ctx, if (rumboArriba) "El mapa gira contigo" else "El norte, arriba", Toast.LENGTH_SHORT).show() }
                }
            }
            Column(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 44.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (rec.active) BotonMapa(if (aj.voz) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff, if (aj.voz) "Quitar la voz" else "Activar la voz") {
                    Ajustes.cambia { it.copy(voz = !it.voz) }
                    Toast.makeText(ctx, if (aj.voz) "Voz desactivada" else "Te avisará por voz de los desvíos y cada kilómetro", Toast.LENGTH_SHORT).show()
                }
                if (rec.active && Social.enabled) BotonMapa(Icons.Filled.Sensors, if (vivo != null) "Compartiendo dónde estás" else "Compartir dónde estoy", activo = vivo != null) { verVivo = true }
                if (rec.active || lat != null) Surface(onClick = { verEmergencia = true }, shape = CircleShape, color = Color(0xFFB3261E), contentColor = Color.White, shadowElevation = 3.dp, modifier = Modifier.size(46.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Sos, "Emergencia", Modifier.size(26.dp)) }
                }
            }
            if (rec.active && rec.senal != SenalGps.BUENA || !rec.active && permiso) EstadoGps(rec, previa, Modifier.align(Alignment.TopStart).padding(12.dp))
        }
        // ---- Controles ----
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 12.dp) {
            if (!rec.active) Preparar(
                permiso, negado, follow?.name,
                onPermiso = {
                    if (negado) ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
                    else pide.launch(permisos())
                },
                onEmpezar = {
                    if (!Ubicacion.encendida(ctx)) {
                        Toast.makeText(ctx, "Enciende la ubicación del móvil para grabar", Toast.LENGTH_LONG).show()
                        runCatching { ctx.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                    } else { MaprogApp.instance.enSegundoPlano { EnVivo.termina(ctx.applicationContext) }; centrar = true; Recorder.start(); RecordingService.start(ctx) }
                },
            ) else Column {
                AnimatedVisibility(verPerfil) {
                    val datos = remember(follow?.points ?: (rec.points.size / 10)) { DatosPerfil(follow?.points ?: rec.points) }
                    PerfilElevacion(datos, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), alto = 96.dp, progresoM = if (follow != null && rec.avance.empezada) rec.avance.recorridoM else null, leyenda = false) { senalado = it }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    BotonAccion(Icons.Filled.AddLocationAlt, "Punto") { sitioPunto = if (rec.lastLat != null && rec.lastLon != null) doubleArrayOf(rec.lastLat!!, rec.lastLon!!, rec.lastEle) else null; verPunto = true }
                    BotonAccion(Icons.Filled.AreaChart, "Perfil", verPerfil) { verPerfil = !verPerfil }
                    val grabando = rec.status == RecStatus.RECORDING
                    Surface(
                        onClick = { if (grabando) Recorder.pause() else sigue(ctx) }, shape = CircleShape, modifier = Modifier.size(74.dp),
                        color = if (grabando) Granada else TrackPropio, contentColor = Color.White,
                    ) { Box(contentAlignment = Alignment.Center) { Icon(if (grabando) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (grabando) "Pausar" else "Reanudar", Modifier.size(38.dp)) } }
                    BotonAccion(Icons.Filled.SwapHoriz, if (follow != null) "Invertir" else "Volver") {
                        if (follow != null) { Recorder.reverseFollow(); Toast.makeText(ctx, "Ruta en sentido contrario", Toast.LENGTH_SHORT).show() }
                        else if (Recorder.volverAlInicio()) Toast.makeText(ctx, "Sigue la línea para volver al inicio", Toast.LENGTH_LONG).show()
                        else Toast.makeText(ctx, "Aún no has recorrido nada", Toast.LENGTH_SHORT).show()
                    }
                    BotonAccion(Icons.Filled.Stop, "Terminar") { estabaEnPausa = rec.status == RecStatus.PAUSED; Recorder.pause(); verGuardar = true }
                }
            }
        }
    }

    if (rec.recuperada && !verGuardar) AlertDialog(
        onDismissRequest = { Recorder.avisoRecuperadaVisto() },
        title = { Text("Hemos recuperado tu grabación") },
        text = {
            Column {
                Text("La app se cerró con una ruta a medias: ${Fmt.kmExacto(rec.stats.distanceM)} y ${rec.points.size} puntos. No se ha perdido nada.")
                if (!Bateria.exenta(ctx)) TextButton(onClick = { Bateria.pide(ctx) }, contentPadding = PaddingValues(0.dp)) { Text("Evitar que Android la cierre otra vez") }
            }
        },
        confirmButton = { TextButton(onClick = { Recorder.avisoRecuperadaVisto(); sigue(ctx) }) { Text("Seguir grabando") } },
        dismissButton = { TextButton(onClick = { estabaEnPausa = false; Recorder.pause(); Recorder.avisoRecuperadaVisto(); verGuardar = true }) { Text("Terminar y guardar") } },
    )
    if (verPunto) NuevoPunto(
        onCerrar = { verPunto = false },
        onGuardar = { w ->
            val s = sitioPunto ?: if (rec.lastLat != null && rec.lastLon != null) doubleArrayOf(rec.lastLat!!, rec.lastLon!!, rec.lastEle) else null
            if (s == null) Toast.makeText(ctx, "Todavía no hay señal de GPS. Espera un momento.", Toast.LENGTH_SHORT).show()
            else { Recorder.addWaypoint(w.copy(lat = s[0], lon = s[1], ele = s[2])); verPunto = false }
        },
    )
    if (verVivo) HojaEnVivo(rec) { verVivo = false }
    if (verEmergencia) Emergencia(lat, lon, if (rec.active) rec.lastEle.takeIf { rec.hayAltitud } else previa?.takeIf { it.hasAltitude() }?.let { it.altitude - Altimetro.aproximado(it.latitude, it.longitude) }, rec.accuracyM.takeIf { rec.active } ?: previa?.accuracy) { verEmergencia = false }
    if (verGuardar && rec.active) GuardarRuta(
        rec, guardando,
        // Si ya estaba en pausa antes de pulsar «Terminar», se queda en pausa
        onSeguir = { verGuardar = false; if (!estabaEnPausa) sigue(ctx) },
        onDescartar = { verGuardar = false; MaprogApp.instance.enSegundoPlano { EnVivo.termina(ctx.applicationContext) }; RecordingService.stop(ctx); Recorder.reset() },
        onGuardar = { nombre, desc, dificultad, publica ->
            // Un segundo toque mientras guarda la guardaría dos veces
            if (!guardando) { guardando = true; scope.launch {
                try {
                    // Primero se guarda y solo después se borra el diario: si algo falla, la grabación sigue ahí.
                    // Y las dos cosas van juntas aunque se salga de la pantalla: si no, la ruta quedaría guardada y también a medias
                    val id = withContext(NonCancellable) {
                        val id = repo.saveRecorded(nombre, desc, rec.activity, dificultad, publica, rec.points, rec.waypoints, rec.stats, rec.elapsedMs() / 1000)
                        MaprogApp.instance.enSegundoPlano { EnVivo.avanza(ctx.applicationContext, rec, ya = true); EnVivo.termina(ctx.applicationContext) }
                        RecordingService.stop(ctx); Recorder.reset()
                        if (publica && Social.currentUserId() != null) MaprogApp.instance.enSegundoPlano {
                            val r = runCatching { repo.upload(id) }
                            val m = if (r.isSuccess) "Ruta publicada" else r.exceptionOrNull()?.message?.takeIf { "demasiado corta" in it } ?: "Guardada en el móvil. Se publicará cuando haya cobertura."
                            Toast.makeText(ctx.applicationContext, m, Toast.LENGTH_LONG).show()
                        }
                        id
                    }
                    verGuardar = false
                    onSaved(id)
                } catch (e: CancellationException) { throw e } catch (e: Exception) {
                    android.util.Log.e("Ivaruta", "Al guardar la grabación", e)
                    Toast.makeText(ctx, "No se ha podido guardar. ¿Queda sitio en el móvil? Tu grabación sigue aquí, vuelve a intentarlo.", Toast.LENGTH_LONG).show()
                } finally { guardando = false }
            } }
        },
    )
}

private val ESPANA = GeoPoint(40.2, -3.7)

/** Sigue grabando. El servicio puede no estar en marcha: si Android cerró la app, solo queda la grabación en pausa. */
private fun sigue(ctx: Context) { Recorder.resume(); RecordingService.start(ctx) }

/** Tiempo, distancia y desnivel, grandes: se leen de un vistazo y con sol. */
@Composable
private fun PanelDatos(rec: RecState) {
    // El reloj solo repinta este panel, no el mapa
    var ahora by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(rec.status) {
        while (rec.status == RecStatus.RECORDING) { ahora = System.currentTimeMillis(); delay(1000) }
        ahora = System.currentTimeMillis()
    }
    FondoMarca(Modifier.fillMaxWidth(), intensidad = 0.07f) {
        Column(Modifier.statusBarsPadding().padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Dato("Distancia", Fmt.kmExacto(rec.stats.distanceM), Modifier.weight(1.15f), 44, Color.White)
                Dato(if (rec.status == RecStatus.PAUSED) "En pausa" else "Tiempo", Fmt.duration(rec.elapsedMs(ahora) / 1000), Modifier.weight(1f), 44, if (rec.status == RecStatus.PAUSED) Retama else Color.White)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                Dato("Subida", Fmt.m(rec.stats.elevGainM), Modifier.weight(1f), 24, Color.White)
                Dato("Altitud", if (rec.hayAltitud) Fmt.m(rec.lastEle) else "–", Modifier.weight(1f), 24, Color.White)
                if (rec.activity in Activity.A_PIE) Dato("Ritmo medio", Fmt.ritmo(rec.stats.movingTimeS, rec.stats.distanceM) ?: "–", Modifier.weight(1.2f), 24, Color.White)
                else Dato("Velocidad", Fmt.speed(rec.speedKmh), Modifier.weight(1.2f), 24, Color.White)
            }
        }
    }
}

/** Lo que falta de la ruta, y el aviso bien visible si te has salido. También la hora de anochecer cuando se acerca. */
@Composable
private fun AvisoRuta(rec: RecState) {
    val ctx = LocalContext.current
    val f = rec.follow
    val ahora = System.currentTimeMillis()
    // Ritmo real frente al teórico, para estimar a qué hora llegas
    val quedaS = if (f != null) remember(rec.avance.indice, rec.stats.movingTimeS / 60) {
        val teorico = Tiempo.estimado(rec.quedaM, rec.quedaSubidaM, rec.quedaBajadaM, rec.activity)
        val hechoTeorico = Tiempo.estimado(rec.stats.distanceM, rec.stats.elevGainM, rec.stats.elevLossM, rec.activity)
        val factor = if (hechoTeorico > 900) (rec.stats.movingTimeS.toDouble() / hechoTeorico).coerceIn(0.5, 2.0) else 1.0
        (teorico * factor).toLong()
    } else 0L
    val noche = rec.lastLat?.let { la -> rec.lastLon?.let { lo -> remember((la * 10).toInt(), (lo * 10).toInt()) { Sol.hoy(la, lo)?.anocheceMs } } }

    // El siguiente cambio de dirección, para no tener que mirar el mapa
    val guia by produceState<Guia?>(null, f?.points) { value = f?.let { withContext(Dispatchers.Default) { Guia(it.points) } } }
    val giro = if (f != null && rec.avance.empezada && !rec.avance.fuera && !rec.avance.terminada) guia?.proximo(rec.avance.recorridoM)?.takeIf { it.metros - rec.avance.recorridoM < 500 } else null

    if (f != null) {
        val fuera = rec.isOffRoute
        val lejos = !rec.avance.empezada && rec.avance.cercanoLat != null
        val fondo = if (fuera) Retama else MaterialTheme.colorScheme.surfaceContainer
        val tinta = if (fuera) Color(0xFF201600) else MaterialTheme.colorScheme.onSurface
        Row(Modifier.fillMaxWidth().background(fondo).padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                when {
                    lejos -> {
                        Text("La ruta está a ${Fmt.km(rec.avance.desvioM)}", style = MaterialTheme.typography.titleMedium, color = tinta)
                        Text(f.name, style = MaterialTheme.typography.bodySmall, color = tinta, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    fuera -> {
                        val lado = rec.rumbo?.let { r -> if (rec.lastLat != null && rec.lastLon != null && rec.avance.cercanoLat != null) Seguidor.lado(r, TrackMath.bearing(rec.lastLat, rec.lastLon, rec.avance.cercanoLat, rec.avance.cercanoLon!!)) else null }
                        Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Filled.Warning, null, Modifier.size(20.dp), tint = tinta); Text("Te has salido de la ruta", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium, color = tinta) }
                        Text("Está a ${Fmt.km(rec.avance.desvioM)}" + (lado?.let { ", $it" } ?: ""), style = MaterialTheme.typography.bodyMedium, color = tinta)
                    }
                    rec.avance.terminada -> Text("Has llegado al final de la ruta", style = MaterialTheme.typography.titleMedium, color = tinta)
                    else -> Column {
                        Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                            Dato("Quedan", Fmt.km(rec.quedaM), tam = 22)
                            Dato("Por subir", Fmt.m(rec.quedaSubidaM), tam = 22)
                            if (quedaS > 0) Dato("Llegada", Fmt.horaCorta(ahora + quedaS * 1000), tam = 22)
                        }
                        giro?.let { g ->
                            val m = g.metros - rec.avance.recorridoM
                            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(iconoGiro(g.grados), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                                Text(if (m < 18) g.texto.replaceFirstChar { it.uppercase() } else "En ${(m / 10).toInt() * 10} m, ${g.texto}", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            if (lejos) TextButton(onClick = {
                val s = f.points.first()
                val uri = Uri.parse("geo:0,0?q=${s.lat},${s.lon}(" + Uri.encode("Inicio: ${f.name}") + ")")
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) }.onFailure { Toast.makeText(ctx, "No hay ninguna app de mapas instalada", Toast.LENGTH_SHORT).show() }
            }) { Text("Cómo llegar") }
            IconButton(onClick = { Recorder.setFollow(null) }) { Icon(Icons.Filled.Close, "Dejar de seguir la ruta", tint = tinta) }
        }
    }
    // Avisa si se va a hacer de noche: con ruta, si llegas después; sin ruta, cuando queda hora y media
    if (noche != null && noche > ahora) {
        val tarde = f != null && rec.avance.empezada && !rec.avance.terminada && ahora + quedaS * 1000 > noche - 15 * 60_000
        if (tarde || noche - ahora < 90 * 60_000) Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer).padding(horizontal = 18.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.WbTwilight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Text(if (tarde) "Anochece a las ${Fmt.horaCorta(noche)}, antes de que llegues" else "Anochece a las ${Fmt.horaCorta(noche)}. Queda ${Fmt.tiempo((noche - ahora) / 1000)} de luz",
                Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
        }
    }
}

private fun iconoGiro(g: Double): ImageVector = when {
    kotlin.math.abs(g) > 150 -> if (g > 0) Icons.Filled.UTurnRight else Icons.Filled.UTurnLeft
    kotlin.math.abs(g) > 100 -> if (g > 0) Icons.Filled.TurnSharpRight else Icons.Filled.TurnSharpLeft
    kotlin.math.abs(g) > 60 -> if (g > 0) Icons.Filled.TurnRight else Icons.Filled.TurnLeft
    else -> if (g > 0) Icons.Filled.TurnSlightRight else Icons.Filled.TurnSlightLeft
}

@Composable
private fun EstadoGps(rec: RecState, previa: Location?, modifier: Modifier) {
    val (icono, texto) = when {
        rec.active && rec.senal == SenalGps.APAGADO -> Icons.Filled.GpsOff to "Ubicación apagada"
        rec.active && rec.senal == SenalGps.DEBIL -> Icons.Filled.GpsNotFixed to "Señal débil"
        rec.active -> Icons.Filled.GpsNotFixed to "Buscando GPS"
        previa == null -> Icons.Filled.GpsNotFixed to "Buscando GPS"
        previa.accuracy > 35 -> Icons.Filled.GpsNotFixed to "Precisión: ${previa.accuracy.toInt()} m"
        else -> Icons.Filled.GpsFixed to "GPS listo"
    }
    Row(modifier.clip(RoundedCornerShape(10.dp)).background(Pinsapo.copy(alpha = 0.88f)).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icono, null, Modifier.size(17.dp), tint = if (icono == Icons.Filled.GpsFixed) Color(0xFF8FE3B0) else Retama)
        Text(texto, Modifier.padding(start = 7.dp), color = Color.White, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun BotonAccion(icono: ImageVector, texto: String, activo: Boolean = false, onClick: () -> Unit) {
    val c = if (activo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).widthIn(min = 58.dp).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icono, null, Modifier.size(27.dp), tint = c)
        Text(texto, Modifier.padding(top = 3.dp), style = MaterialTheme.typography.labelMedium, color = c)
    }
}

/** Antes de empezar: actividad, ruta a seguir y el botón de grabar. */
@Composable
private fun Preparar(permiso: Boolean, negado: Boolean, ruta: String?, onPermiso: () -> Unit, onEmpezar: () -> Unit) {
    val rec by Recorder.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 14.dp)) {
        if (ruta != null) {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Vas a seguir", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Nombres.de(ruta).titulo, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { Recorder.setFollow(null) }) { Icon(Icons.Filled.Close, "Quitar la ruta") }
            }
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Avisarme si me salgo más de", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                ElegirDesvio()
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // La actividad elegida va la primera, para no tener que buscarla
            Activity.entries.sortedByDescending { it.key == rec.activity }.forEach { a ->
                val si = a.key == rec.activity
                Surface(onClick = { Recorder.setActivity(a.key) }, shape = RoundedCornerShape(12.dp), color = if (si) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = if (si) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurface) {
                    Row(Modifier.padding(horizontal = 13.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { Icon(a.icono(), null, Modifier.size(21.dp)); Text(a.label, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge) }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        if (!permiso) Column(Modifier.padding(horizontal = 18.dp)) {
            Text(
                if (negado) "Ivaruta no tiene permiso para usar la ubicación precisa. Actívalo en los ajustes del móvil para poder grabar."
                else "Para dibujar tu recorrido, Ivaruta usa la ubicación precisa mientras grabas, también con la pantalla apagada. Nadie la ve si no publicas la ruta.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            BotonPrincipal(onPermiso, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(16.dp)) { Text(if (negado) "Abrir ajustes" else "Permitir ubicación", style = MaterialTheme.typography.titleMedium) }
        } else BotonPrincipal(onEmpezar, Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(60.dp), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = Granada, contentColor = Color.White)) {
            Icon(Icons.Filled.FiberManualRecord, null, Modifier.size(20.dp)); Text(if (ruta != null) "Empezar a seguir" else "Empezar a grabar", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleLarge)
        }
    }
}

/** Distancia del aviso de «te has salido»; también se cambia en Ajustes. */
@Composable
fun ElegirDesvio() {
    val aj by Ajustes.estado.collectAsStateWithLifecycle()
    var abierto by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { abierto = true }) { Text("${aj.desvioM} m", style = MaterialTheme.typography.titleMedium) }
        DropdownMenu(abierto, { abierto = false }) {
            Ajustes.DESVIOS.forEach { m -> DropdownMenuItem({ Text("$m m") }, { Ajustes.cambia { it.copy(desvioM = m) }; abierto = false }) }
        }
    }
}

/** Escucha el GPS solo mientras se ve la pantalla, para mostrar tu posición antes de grabar. */
@SuppressLint("MissingPermission")
@Composable
private fun PosicionPrevia(onLocation: (Location) -> Unit) {
    val ctx = LocalContext.current
    val vida = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(vida) {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var gps = 0L
        val oye = object : LocationListener {
            override fun onLocationChanged(l: Location) {
                if (l.provider == LocationManager.GPS_PROVIDER) gps = System.currentTimeMillis() else if (System.currentTimeMillis() - gps < 20_000) return
                onLocation(l)
            }
            @Deprecated("Deprecated in Java") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        fun escucha() {
            try {
                lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }?.let(onLocation)
                for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) if (p in lm.allProviders) lm.requestLocationUpdates(p, 3000L, 5f, oye, Looper.getMainLooper())
            } catch (_: SecurityException) { }
        }
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_START) escucha() else if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) lm.removeUpdates(oye)
        }
        vida.addObserver(obs)
        onDispose { vida.removeObserver(obs); lm.removeUpdates(oye) }
    }
}

private fun permisos(): Array<String> = buildList {
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    add(Manifest.permission.ACCESS_COARSE_LOCATION)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()
