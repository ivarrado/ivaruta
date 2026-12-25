package com.iparsan.maprog.ui.trail

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.iparsan.maprog.ui.components.BotonPrincipal
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.data.ListEntity
import com.iparsan.maprog.data.ListEntryEntity
import com.iparsan.maprog.data.TrailFull
import com.iparsan.maprog.recording.FollowTarget
import com.iparsan.maprog.recording.Recorder
import com.iparsan.maprog.remote.Comment
import com.iparsan.maprog.remote.DiaMeteo
import com.iparsan.maprog.remote.Estado
import com.iparsan.maprog.remote.Meteo
import com.iparsan.maprog.remote.Prevision
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.ui.components.*
import com.iparsan.maprog.ui.record.ElegirDificultad
import com.iparsan.maprog.ui.theme.Granada
import com.iparsan.maprog.ui.theme.Pinsapo
import com.iparsan.maprog.ui.theme.Retama
import com.iparsan.maprog.ui.theme.cifra
import com.iparsan.maprog.util.*
import com.iparsan.maprog.util.Activity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Las últimas fichas abiertas: al volver del 3D o de otra pantalla, la ruta sale al momento y donde se dejó. */
private val abiertas = android.util.LruCache<String, TrailFull>(6)

/** Dirección pública de una ruta: abre la app si está instalada y, si no, su página en ivaruta.app. */
fun enlaceRuta(remoteId: String) = "https://ivaruta.app/ruta/?id=$remoteId"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrailDetailScreen(
    localId: Long?, remoteId: String?, onBack: () -> Unit, onFollow: () -> Unit, onOpenUser: (String) -> Unit, onOpenLocal: (Long) -> Unit,
    onTresD: () -> Unit = {}, onListas: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val repo = MaprogApp.instance.repo
    val scope = rememberCoroutineScope()

    val clave = if (localId != null) "l$localId" else "r$remoteId"
    var trail by remember { mutableStateOf(abiertas.get(clave)) }
    var error by remember { mutableStateOf<String?>(null) }
    var intento by remember { mutableIntStateOf(0) }
    var ocupado by remember { mutableStateOf(false) }
    var comentarios by remember { mutableStateOf<List<Comment>>(emptyList()) }
    var aplaudida by remember { mutableStateOf(false) }
    var guardadaId by remember { mutableStateOf(localId) }
    var prevision by remember { mutableStateOf<Prevision?>(null) }
    var verListas by remember { mutableStateOf(false) }
    var borrar by remember { mutableStateOf(false) }
    var editar by remember { mutableStateOf(false) }
    var mapaGrande by remember { mutableStateOf(false) }
    var denuncia by remember { mutableStateOf<Pair<String, String>?>(null) }
    var foto by remember { mutableStateOf<String?>(null) }
    var herramienta by remember { mutableStateOf<Herramienta?>(null) }
    var miNota by remember { mutableStateOf<Int?>(null) }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()
    /** Lo que se hace fuera de la pantalla puede fallar (sin sitio, sin conexión): se dice, no se cierra la app. */
    fun intenta(f: suspend () -> Unit) { scope.launch { try { f() } catch (e: CancellationException) { throw e } catch (e: Exception) { toast(Social.explica(e)) } } }
    LaunchedEffect(trail) { trail?.let { abiertas.put(clave, it) } }

    LaunchedEffect(localId, remoteId, intento) {
        error = null
        try {
            // Una ruta guardada se abre desde el móvil aunque se llegue a ella desde el buscador: así funciona sin conexión
            val copia = remoteId?.let { repo.trails.byRemoteId(it)?.id }
            if (copia != null) guardadaId = copia
            val t = when {
                localId != null -> repo.loadLocal(localId)
                remoteId != null -> try { repo.loadRemote(remoteId) } catch (e: Exception) { if (e is CancellationException || copia == null) throw e else repo.loadLocal(copia) }
                else -> null
            }
            if (t == null) { error = "Esta ruta ya no existe o es privada."; return@LaunchedEffect }
            trail = t
            // Cada cosa por su lado: el tiempo no tiene que esperar a los comentarios
            t.remoteId?.let { rid ->
                launch { intentaCalla { comentarios = Social.comments(rid) } }
                launch { intentaCalla { aplaudida = Social.hasClapped(rid) } }
                launch { intentaCalla { miNota = Social.miNota(rid) } }
                // La copia del móvil no sabe qué nota le ha puesto la gente
                if (t.localId != null) launch { intentaCalla { Social.trail(rid)?.let { r -> trail = trail?.copy(claps = r.clapsCount, comments = r.commentsCount, rating = r.rating, ratings = r.ratingsCount) } } }
            }
            launch { t.points.firstOrNull()?.let { prevision = Meteo.prevision(it.lat, it.lon) } }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { if (trail == null) error = Social.explica(e) }
    }

    val t = trail
    if (t == null) {
        Box(Modifier.fillMaxSize()) {
            if (error != null) Vacio("No se ha podido abrir la ruta", error!!, Modifier.align(Alignment.Center), Icons.Filled.CloudOff, "Reintentar") { intento++ }
            else Column { Esqueleto(Modifier.fillMaxWidth().height(320.dp)); EsqueletoTarjeta() }
            BotonFoto(Icons.AutoMirrored.Filled.ArrowBack, "Atrás", Modifier.statusBarsPadding().padding(12.dp), onBack)
        }
        return
    }
    val mia = t.localId != null && !t.saved || t.authorId != null && t.authorId == Social.currentUserId()
    val nombre = remember(t.name, t.ref) { Nombres.de(t.name, t.ref) }
    val perfil = remember(t.points) { DatosPerfil(t.points) }
    val guardada = guardadaId != null
    val sitios by produceState(emptyList<EnRuta>(), t.points) {
        Sitios.prepara(ctx)
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Sitios.enRuta(t.points, "FMRTVCAWOU", 130.0).filter { it.sitio.nombre.isNotEmpty() || it.sitio.tipo in "FMRT" }.filter { e -> t.waypoints.none { w -> TrackMath.distance(w.lat, w.lon, e.sitio.lat, e.sitio.lon) < 40 } }.sinRepetir() }
    }
    val parciales = remember(t.points) { if (t.localId != null && !t.saved) Parciales.de(t.points) else emptyList() }
    val hechas by repo.hechas.todas().collectAsState(initial = emptyList())
    suspend fun guarda(): Long = guardadaId ?: repo.saveRemote(t).also { guardadaId = it }

    fun compartirEnlace() {
        val txt = "${nombre.titulo}: ${Fmt.km(t.distanceM)}, ${Fmt.m(t.elevGainM)} de subida\n${enlaceRuta(t.remoteId!!)}"
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, txt), "Compartir ruta"))
    }
    fun compartirGpx() {
        intenta {
            val uri = repo.exportGpx(t)
            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/gpx+xml").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Compartir archivo GPX"))
        }
    }

    val lista = rememberLazyListState()
    val pasada by remember { derivedStateOf { lista.firstVisibleItemIndex > 0 || lista.firstVisibleItemScrollOffset > 500 } }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), lista, contentPadding = PaddingValues(bottom = 24.dp)) {
                item { Portada(t, nombre, perfil) }
                item { BandaDatos(t) }
                item { AutorOSendero(t, mia, onOpenUser) }
                if (t.activity != "boat") item { Condiciones(t, prevision) } // en barco no hay que llegar antes de que anochezca
                // ---- Mapa y perfil ----
                item {
                    Seccion("Recorrido")
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(230.dp).clip(RoundedCornerShape(20.dp))) {
                        OsmMap(Modifier.fillMaxSize(), MapPrefs.layer, remember(t.points) { listOf(trackLine(t.points)) }, remember(t.points) { startEndPins(t.points) + waypointPins(t.waypoints) }, fitTo = t.points, interactivo = false)
                        // Por encima del mapa: tocar lo abre a pantalla completa y deslizar mueve la página, no el mapa
                        Box(Modifier.matchParentSize().clickable(onClickLabel = "Ver el mapa a pantalla completa") { mapaGrande = true })
                        Row(Modifier.align(Alignment.BottomEnd).padding(10.dp).clip(RoundedCornerShape(10.dp)).background(Pinsapo.copy(alpha = 0.9f)).padding(horizontal = 11.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.OpenInFull, null, Modifier.size(15.dp), tint = Color.White); Text("Abrir mapa", Modifier.padding(start = 7.dp), color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    PerfilElevacion(perfil, Modifier.padding(horizontal = 16.dp).padding(top = 18.dp))
                }
                item { MasDatos(t) }
                if (t.official != null && t.remoteId != null) item {
                    val si = hechas.any { it.remoteId == t.remoteId }
                    FilledTonalButton({ scope.launch { if (si) repo.hechas.quita(t.remoteId) else repo.hechas.pon(com.iparsan.maprog.data.HechaEntity(t.remoteId, t.name, t.ref, System.currentTimeMillis())) } }, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp).height(48.dp), shape = RoundedCornerShape(14.dp)) {
                        Icon(if (si) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null, Modifier.size(20.dp)); Text(if (si) "Hecha" else "Marcar como hecha", Modifier.padding(start = 8.dp))
                    }
                }
                item { CuadriculaHerramientas(conEditar = t.localId != null && (mia || t.planned)) { h -> when (h) { Herramienta.TRESD -> onTresD(); else -> herramienta = h } } }
                if (t.description.isNotBlank()) item {
                    Seccion("Descripción")
                    // Los datos oficiales traen «11.69 km»: en español los decimales van con coma
                    Text(t.description.replace(Regex("(\\d)\\.(\\d{1,2}) km"), "$1,$2 km"), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyLarge)
                }
                item {
                    SinCobertura(t, guardadaId) { kind ->
                        scope.launch {
                            try { OfflineMaps.download(OfflineMaps.key(guarda(), kind), t.name, t.points, kind) } catch (e: Exception) { toast(Social.explica(e)) }
                        }
                    }
                }
                if (parciales.size > 1) item { TablaParciales(parciales) }
                val fotos = t.waypoints.mapNotNull { w -> w.photo?.let { it to w.name } }
                if (fotos.isNotEmpty()) item {
                    Seccion("Fotos")
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(fotos) { (url, n) -> AsyncImage(url, n, Modifier.size(190.dp, 142.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable { foto = url }, contentScale = ContentScale.Crop) }
                    }
                }
                if (t.waypoints.isNotEmpty()) {
                    item { Seccion("Puntos de interés") }
                    items(t.waypoints) { w -> FilaPunto(w) }
                }
                if (sitios.isNotEmpty()) item { EnElCamino(sitios) }
                if (t.remoteId != null && Social.enabled) {
                    item {
                        Valorar(t, miNota) { n ->
                            if (Social.currentUserId() == null) toast("Inicia sesión en Perfil para valorarla")
                            else scope.launch { val antes = miNota; miNota = n; try { Social.valora(t.remoteId, n); Social.trail(t.remoteId)?.let { r -> trail = trail?.copy(rating = r.rating, ratings = r.ratingsCount) } } catch (e: Exception) { miNota = antes; toast(Social.explica(e)) } }
                        }
                    }
                    item { Seccion(if (comentarios.isEmpty()) "Comentarios" else "Comentarios (${comentarios.size})") }
                    if (comentarios.isEmpty()) item { Text("Nadie ha comentado todavía. Si la has hecho hace poco, cuenta cómo está el camino.", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(comentarios, key = { it.id ?: it.hashCode() }) { c ->
                        FilaComentario(c, onOpenUser, onBorrar = {
                            scope.launch { try { Social.deleteComment(c.id!!); comentarios = comentarios - c } catch (e: Exception) { toast(Social.explica(e)) } }
                        }, onDenunciar = { denuncia = "comment" to c.id!! })
                    }
                    item { EscribirComentario { txt, estado, hecho ->
                        scope.launch {
                            try { Social.addComment(t.remoteId, txt, estado); comentarios = Social.comments(t.remoteId); hecho() } catch (e: Exception) { toast(Social.explica(e)) }
                        }
                    } }
                }
            }
            // ---- Barra superior: transparente sobre la foto, sólida al bajar ----
            val oscura = !pasada
            Row(
                Modifier.fillMaxWidth().background(if (pasada) MaterialTheme.colorScheme.surface else Color.Transparent).statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BotonFoto(Icons.AutoMirrored.Filled.ArrowBack, "Atrás", sobreFoto = oscura, onClick = onBack)
                Text(if (pasada) nombre.titulo else "", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (t.remoteId != null) BotonFoto(if (aplaudida) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, if (aplaudida) "Quitar me gusta" else "Me gusta", sobreFoto = oscura, tinte = if (aplaudida) Granada else null) {
                    if (Social.currentUserId() == null) toast("Inicia sesión en Perfil para dar me gusta")
                    else scope.launch { try { aplaudida = Social.toggleClap(t.remoteId) } catch (e: Exception) { toast(Social.explica(e)) } }
                }
                BotonFoto(Icons.Filled.Share, "Compartir", sobreFoto = oscura) { if (t.remoteId != null) compartirEnlace() else compartirGpx() }
                var menu by remember { mutableStateOf(false) }
                Box {
                    BotonFoto(Icons.Filled.MoreVert, "Más opciones", sobreFoto = oscura) { menu = true }
                    DropdownMenu(menu, { menu = false }) {
                        @Composable fun op(txt: String, ic: ImageVector, rojo: Boolean = false, f: () -> Unit) = DropdownMenuItem(
                            { Text(txt, color = if (rojo) MaterialTheme.colorScheme.error else Color.Unspecified) }, { menu = false; f() }, leadingIcon = { Icon(ic, null, tint = if (rojo) MaterialTheme.colorScheme.error else LocalContentColor.current) })
                        op("Añadir a una lista", Icons.AutoMirrored.Filled.PlaylistAdd) { intenta { guarda(); verListas = true } }
                        op("Exportar GPX", Icons.Filled.FileDownload) { compartirGpx() }
                        op("Cómo llegar al inicio", Icons.Filled.Directions) {
                            val p = t.points.firstOrNull() ?: return@op
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${p.lat},${p.lon}(${Uri.encode("Inicio: ${nombre.titulo}")})"))) }.onFailure { toast("No hay ninguna app de mapas instalada") }
                        }
                        if (mia && t.localId != null) {
                            op("Editar", Icons.Filled.Edit) { editar = true }
                            if (t.remoteId == null && Social.enabled) op(if (ocupado) "Publicando" else "Publicar", Icons.Filled.CloudUpload) {
                                if (!ocupado) scope.launch {
                                    ocupado = true
                                    try { val id = repo.upload(t.localId); trail = trail?.copy(remoteId = id, isPublic = true); toast("Ruta publicada") } catch (e: Exception) { toast(Social.explica(e)) }
                                    ocupado = false
                                }
                            }
                        }
                        if (guardada && t.localId != null) op(if (mia) "Eliminar" else "Quitar de guardadas", Icons.Filled.Delete, true) { borrar = true }
                        if (t.remoteId != null && t.official == null && !mia) op("Denunciar", Icons.Filled.Flag) { denuncia = "trail" to t.remoteId }
                    }
                }
            }
        }
        // ---- Acciones principales, siempre a mano ----
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 12.dp) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).navigationBarsPadding(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!mia) OutlinedButton(
                    onClick = { scope.launch { if (guardada) toast("La tienes en Perfil, Guardadas") else try { guarda(); toast("Guardada en el móvil") } catch (e: Exception) { toast(Social.explica(e)) } } },
                    modifier = Modifier.height(54.dp), shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 18.dp),
                ) { Icon(if (guardada) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, null, Modifier.size(20.dp)); Text(if (guardada) "Guardada" else "Guardar", Modifier.padding(start = 7.dp), style = MaterialTheme.typography.titleSmall) }
                BotonPrincipal(
                    onClick = {
                        scope.launch {
                            ocupado = true
                            try {
                                val id = guarda()
                                // Por si se pierde la cobertura a mitad de ruta: se descarga ya el mapa de la zona
                                OfflineMaps.download(OfflineMaps.key(id), t.name, t.points)
                                // Con una grabación en marcha solo se añade la ruta: la actividad ya está elegida
                                if (!Recorder.state.value.active) Recorder.setActivity(t.activity)
                                Recorder.setFollow(FollowTarget(id, t.name, t.points, t.waypoints, t.activity))
                                onFollow()
                            } catch (e: Exception) { toast(Social.explica(e)) }
                            ocupado = false
                        }
                    },
                    modifier = Modifier.weight(1f).height(54.dp), shape = RoundedCornerShape(16.dp), enabled = !ocupado && t.points.size >= 2,
                ) { Icon(Icons.Filled.Navigation, null, Modifier.size(20.dp)); Text("Seguir ruta", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium) }
            }
        }
    }

    herramienta?.let { h ->
        if (h == Herramienta.EDITAR) EditorRecorrido(t, { herramienta = null }) { herramienta = null; intento++ }
        else UsaHerramienta(h, t, sitios, onAbrirLista = { herramienta = null; onListas() }) { herramienta = null }
    }
    if (mapaGrande) MapaCompleto(t, nombre.titulo, perfil) { mapaGrande = false }
    foto?.let { url ->
        Dialog({ foto = null }, DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { foto = null }) {
                AsyncImage(url, "Foto a pantalla completa", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                BotonFoto(Icons.Filled.Close, "Cerrar", Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(10.dp)) { foto = null }
            }
        }
    }
    if (verListas) guardadaId?.let { ListPickerDialog(it) { verListas = false } }
    if (editar && t.localId != null) EditarRuta(t, { editar = false }) { n, d, a, dif ->
        scope.launch {
            try { repo.edit(t.localId, n, d, a, dif); trail = trail?.copy(name = n, description = d, activity = a, difficulty = dif); editar = false } catch (e: Exception) { toast(Social.explica(e)) }
        }
    }
    denuncia?.let { (tipo, id) -> Denunciar(tipo, id) { denuncia = null } }
    if (borrar) AlertDialog(
        onDismissRequest = { borrar = false },
        title = { Text(if (mia) "¿Eliminar esta ruta?" else "¿Quitar de guardadas?") },
        text = { Text(if (!mia) "Podrás volver a guardarla cuando quieras." else if (t.remoteId != null) "Se borrará del móvil y también de la comunidad. No se puede deshacer." else "Se borrará del móvil. No se puede deshacer.") },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    try {
                        if (t.remoteId != null && mia) Social.deleteTrail(t.remoteId)
                        t.localId?.let { id -> repo.borra(id); OfflineMaps.olvida(id) }
                        abiertas.evictAll()
                        borrar = false; onBack()
                    } catch (e: Exception) { toast(Social.explica(e)) }
                }
            }) { Text(if (mia) "Eliminar" else "Quitar", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { borrar = false }) { Text("Cancelar") } },
    )
}

private inline fun intentaCalla(f: () -> Unit) { try { f() } catch (e: CancellationException) { throw e } catch (_: Exception) { } }

/** Botón redondo que se lee sobre una foto o sobre el fondo de la pantalla. */
@Composable
private fun BotonFoto(icono: ImageVector, desc: String, modifier: Modifier = Modifier, onClick: () -> Unit) = BotonFoto(icono, desc, modifier, true, null, onClick)

@Composable
private fun BotonFoto(icono: ImageVector, desc: String, modifier: Modifier = Modifier, sobreFoto: Boolean, tinte: Color? = null, onClick: () -> Unit) {
    Surface(onClick, modifier.size(44.dp), shape = CircleShape, color = if (sobreFoto) Color.Black.copy(alpha = 0.42f) else Color.Transparent, contentColor = if (sobreFoto) Color.White else MaterialTheme.colorScheme.onSurface) {
        Box(contentAlignment = Alignment.Center) { Icon(icono, desc, Modifier.size(23.dp), tint = tinte?.takeIf { !sobreFoto } ?: LocalContentColor.current) }
    }
}

@Composable
private fun Portada(t: TrailFull, n: NombreRuta, perfil: DatosPerfil) {
    val abrir = LocalUriHandler.current
    Box(Modifier.fillMaxWidth().height(350.dp)) {
        if (t.coverUrl != null) {
            AsyncImage(t.coverUrl, "Foto de la zona", Modifier.fillMaxSize().background(Pinsapo), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(VeloFoto))
        } else FondoMarca(Modifier.fillMaxSize(), intensidad = 0.13f) {
            Silueta(remember(t.points) { Trazo.de(t.points, 200) }, Modifier.fillMaxSize().statusBarsPadding().padding(top = 44.dp, bottom = 120.dp), grosor = 4.dp)
        }
        Column(Modifier.align(Alignment.BottomStart).padding(end = 16.dp, bottom = 16.dp)) {
            n.matricula?.let { Matricula(it); Spacer(Modifier.height(8.dp)) }
            Column(Modifier.padding(start = 16.dp)) {
                Text(n.titulo, color = Color.White, style = MaterialTheme.typography.displaySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                val sub = listOfNotNull(n.etapa, t.place).joinToString(". ")
                if (sub.isNotEmpty()) Text(sub, Modifier.padding(top = 3.dp), color = Color.White.copy(alpha = 0.92f), style = MaterialTheme.typography.bodyLarge)
                // Crédito de la foto (lo pide su licencia)
                if (t.coverUrl != null) t.coverAttribution?.let { c ->
                    Text(c.replace(" · ", ", "), Modifier.padding(top = 6.dp).clickable(enabled = t.coverPage != null) { t.coverPage?.let { p -> runCatching { abrir.openUri(p) } } }, color = Color.White.copy(alpha = 0.72f), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun BandaDatos(t: TrailFull) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Dato("Distancia", Fmt.km(t.distanceM), tam = 34)
        Dato("Subida", Fmt.m(t.elevGainM), tam = 34)
        Dato("Tiempo", if (t.totalTimeS > 0) Fmt.tiempo(t.totalTimeS) else "–", tam = 34)
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Dificultad(t.difficulty)
        val a = Activity.of(t.activity)
        Etiqueta(a.icono(), a.label)
        Etiqueta(if (t.circular) Icons.Filled.Loop else Icons.Filled.TrendingFlat, if (t.circular) "Circular" else "Solo ida")
    }
}

@Composable
private fun Etiqueta(icono: ImageVector, texto: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(icono, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(texto, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1)
}

@Composable
private fun AutorOSendero(t: TrailFull, mia: Boolean, onOpenUser: (String) -> Unit) {
    val abrir = LocalUriHandler.current
    val of = t.official
    if (of != null) {
        val tipo = when (of.trailType) { "GR" -> "Sendero de Gran Recorrido"; "PR" -> "Sendero de Pequeño Recorrido"; "SL" -> "Sendero Local"; else -> "Sendero" }
        val titulo = if (of.trailType == "CS") "Camino de Santiago oficial" else "$tipo homologado"
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Verified, null, tint = MaterialTheme.colorScheme.secondary)
            Column(Modifier.padding(start = 10.dp)) {
                Text(titulo, style = MaterialTheme.typography.titleSmall)
                Text((of.attribution ?: "Datos: FEDME").replace(" · ", ", "), Modifier.clickable(enabled = of.sourceUrl != null) { of.sourceUrl?.let { runCatching { abrir.openUri(it) } } }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    } else if (!mia && t.authorName != null) Row(
        Modifier.fillMaxWidth().padding(top = 10.dp).clickable(enabled = t.authorId != null) { t.authorId?.let(onOpenUser) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(t.authorName, 38)
        Column(Modifier.padding(start = 10.dp)) { Text(t.authorName, style = MaterialTheme.typography.titleSmall); if (t.createdAt > 0) Text(Fmt.date(t.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    } else if (mia) Text("Tu ruta del ${Fmt.date(t.createdAt)}. ${if (t.remoteId != null) "Publicada" else "Solo la ves tú"}", Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Luz y tiempo: hasta qué hora se puede salir hoy sin que se haga de noche y qué previsión hay. */
@Composable
private fun Condiciones(t: TrailFull, prevision: Prevision?) {
    val p = t.points.firstOrNull() ?: return
    val sol = remember(p) { Sol.hoy(p.lat, p.lon) } ?: return
    val ahora = System.currentTimeMillis()
    val dura = if (t.totalTimeS > 0) t.totalTimeS else Tiempo.estimado(t.distanceM, t.elevGainM, t.elevLossM, t.activity)
    val limite = sol.anocheceMs - dura * 1000
    val (titulo, detalle) = when {
        dura * 1000 > sol.anocheceMs - sol.amaneceMs -> "No cabe en un día de luz" to "Son ${Fmt.tiempo(dura)} y hoy hay ${Fmt.tiempo((sol.anocheceMs - sol.amaneceMs) / 1000)}. Divídela en etapas."
        ahora < limite -> "Hoy, sal antes de las ${Fmt.horaCorta(limite)}" to "Así llegas con luz: anochece a las ${Fmt.horaCorta(sol.anocheceMs)}"
        else -> "Hoy ya no da tiempo con luz" to "Anochece a las ${Fmt.horaCorta(sol.anocheceMs)} y se tarda ${Fmt.tiempo(dura)}"
    }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.WbTwilight, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.tertiary)
            Column(Modifier.padding(start = 14.dp)) { Text(titulo, style = MaterialTheme.typography.titleMedium); Text(detalle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (prevision != null) {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { prevision.dias.take(4).forEachIndexed { i, d -> DiaTiempo(d, i, Modifier.weight(1f)) } }
            Text("Previsión de MET Norway para el inicio de la ruta" + (prevision.altitud?.let { ", a ${Fmt.m(it)}" } ?: ""), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DiaTiempo(d: DiaMeteo, i: Int, modifier: Modifier) {
    val fecha = remember(d.fecha) { runCatching { LocalDate.parse(d.fecha) }.getOrNull() }
    val ic = iconoCielo(d.cielo)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (fecha == LocalDate.now()) "Hoy" else if (fecha == LocalDate.now().plusDays(1)) "Mañana" else fecha?.dayOfWeek?.getDisplayName(TextStyle.SHORT, Locale("es", "ES"))?.replaceFirstChar { it.uppercase() } ?: "", style = MaterialTheme.typography.labelMedium)
        Icon(ic, Meteo.texto(d.cielo), Modifier.padding(vertical = 5.dp).size(25.dp), tint = if (ic == Icons.Filled.WbSunny) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary)
        Text("${Math.round(d.max)}° / ${Math.round(d.min)}°", style = cifra(18))
        Text(if (d.lluvia >= 0.5) "${Math.round(d.lluvia)} mm" else "${Math.round(d.viento)} km/h", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MasDatos(t: TrailFull) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp)) {
        Dato("Bajada", Fmt.m(t.elevLossM), Modifier.weight(1f), 22)
        Dato("Altitud máxima", Fmt.m(t.maxEleM), Modifier.weight(1f), 22)
        if (t.official == null && t.movingTimeS > 0) Dato("Velocidad media", Fmt.speed(t.distanceM / t.movingTimeS * 3.6), Modifier.weight(1f), 22)
        else Dato("Altitud mínima", Fmt.m(t.minEleM), Modifier.weight(1f), 22)
    }
}

/** Mapas para usar sin conexión: topográfico y satélite, los dos del IGN. */
@Composable
private fun SinCobertura(t: TrailFull, localId: Long?, onDescargar: (OfflineMaps.Kind) -> Unit) {
    if (t.points.size < 2) return
    val online by Connectivity.online
    Seccion("Llévatela sin cobertura")
    Column(Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        OfflineMaps.Kind.entries.forEachIndexed { i, kind ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 62.dp), color = MaterialTheme.colorScheme.outlineVariant)
            val clave = localId?.let { OfflineMaps.key(it, kind) }
            val lista = clave != null && OfflineMaps.downloaded.containsKey(clave)
            val prog = clave?.let { OfflineMaps.progress[it] }
            val bajando = prog != null && !prog.finished
            val mb by produceState(0, t.points, kind) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { OfflineMaps.estimatedMb(t.points, kind) } }
            Column(Modifier.fillMaxWidth().clickable(enabled = !lista && !bajando && online) { onDescargar(kind) }.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (kind == OfflineMaps.Kind.TOPO) Icons.Filled.Terrain else Icons.Filled.SatelliteAlt, null, tint = MaterialTheme.colorScheme.secondary)
                    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                        Text(if (kind == OfflineMaps.Kind.TOPO) "Mapa topográfico" else "Foto aérea con caminos y nombres", style = MaterialTheme.typography.titleSmall)
                        Text(
                            when {
                                lista -> "En el móvil, lista para usar"
                                bajando -> "Descargando, ${prog!!.done * 100 / maxOf(1, prog.total)} %"
                                prog != null -> "Se ha quedado a medias. Toca para seguir"
                                !online -> "Sin conexión no se puede descargar"
                                mb > 0 -> "Unos $mb MB"
                                else -> "Calculando tamaño"
                            }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(if (lista) Icons.Filled.CheckCircle else Icons.Filled.FileDownload, if (lista) "Descargado" else "Descargar", tint = if (lista) Color(0xFF2E8B57) else MaterialTheme.colorScheme.primary)
                }
                if (bajando) LinearProgressIndicator({ prog!!.done / maxOf(1f, prog.total.toFloat()) }, Modifier.fillMaxWidth().padding(top = 10.dp))
            }
        }
    }
}

@Composable
private fun FilaPunto(w: Wpt) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(if (w.type == "danger") MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(iconoWaypoint(w.type), WaypointTypes.label(w.type), Modifier.size(22.dp), tint = if (w.type == "danger") MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text(w.name, style = MaterialTheme.typography.titleSmall)
            if (w.description.isNotBlank()) Text(w.description, style = MaterialTheme.typography.bodyMedium)
            if (w.ele != 0.0) Text(Fmt.m(w.ele), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilaComentario(c: Comment, onOpenUser: (String) -> Unit, onBorrar: () -> Unit, onDenunciar: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
        Box(Modifier.clickable { onOpenUser(c.userId) }) { Avatar(c.username, 36) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(c.username ?: "Usuario", style = MaterialTheme.typography.titleSmall)
            val est = c.conditions.mapNotNull { Estado.de(it) }
            if (est.isNotEmpty()) FlowRow(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                est.forEach { e -> Text(e.label, Modifier.clip(RoundedCornerShape(7.dp)).background(if (e.malo) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 9.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium, color = if (e.malo) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSecondaryContainer) }
            }
            if (c.text.isNotBlank()) Text(c.text, style = MaterialTheme.typography.bodyLarge)
            c.createdAt?.let { f -> runCatching { java.time.OffsetDateTime.parse(f).toInstant().toEpochMilli() }.getOrNull()?.let { Text(Fmt.date(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        }
        if (c.id != null) Box {
            IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "Opciones del comentario", Modifier.size(20.dp)) }
            DropdownMenu(menu, { menu = false }) {
                if (c.userId == Social.currentUserId()) DropdownMenuItem({ Text("Borrar") }, { menu = false; onBorrar() }) else DropdownMenuItem({ Text("Denunciar") }, { menu = false; onDenunciar() })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EscribirComentario(onEnviar: (String, Set<Estado>, () -> Unit) -> Unit) {
    var txt by remember { mutableStateOf("") }
    var estado by remember { mutableStateOf(emptySet<Estado>()) }
    if (Social.currentUserId() == null) { Text("Inicia sesión en Perfil para comentar.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text("¿Cómo está el camino?", style = MaterialTheme.typography.titleSmall)
        FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Estado.entries.forEach { e -> FilterChip(e in estado, { estado = if (e in estado) estado - e else if (e == Estado.BIEN) setOf(e) else estado - Estado.BIEN + e }, { Text(e.label) }) }
        }
        OutlinedTextField(txt, { txt = it.take(1000) }, Modifier.fillMaxWidth().padding(top = 6.dp), placeholder = { Text("Cuenta algo que le sirva al siguiente") }, shape = RoundedCornerShape(16.dp),
            trailingIcon = { IconButton({ onEnviar(txt.trim().ifEmpty { estado.joinToString(", ") { it.label } }, estado) { txt = ""; estado = emptySet() } }, enabled = txt.isNotBlank() || estado.isNotEmpty()) { Icon(Icons.AutoMirrored.Filled.Send, "Publicar comentario") } })
    }
}

/** Nota media y la tuya, de una a cinco estrellas. */
@Composable
private fun Valorar(t: TrailFull, mia: Int?, onNota: (Int) -> Unit) {
    Seccion("Valoración")
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (t.rating != null && t.ratings > 0) { Text(String.format(Locale("es", "ES"), "%.1f", t.rating), style = cifra(34)); Text(if (t.ratings == 1) "1 valoración" else "${t.ratings} valoraciones", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else Text("Sin valoraciones todavía", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        (1..5).forEach { n -> IconButton({ onNota(n) }, Modifier.size(42.dp)) { Icon(if (n <= (mia ?: 0)) Icons.Filled.Star else Icons.Filled.StarBorder, "$n de 5", Modifier.size(28.dp), tint = if (n <= (mia ?: 0)) Color(0xFFE0A100) else MaterialTheme.colorScheme.onSurfaceVariant) } }
    }
}

/** Mapa a pantalla completa con el perfil debajo: al pasar el dedo por el perfil, el punto se ve en el mapa. */
@Composable
private fun MapaCompleto(t: TrailFull, titulo: String, perfil: DatosPerfil, onCerrar: () -> Unit) {
    var punto by remember { mutableStateOf<TrackPt?>(null) }
    Dialog(onCerrar, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            Box(Modifier.weight(1f)) {
                val fijos = remember(t.points) { startEndPins(t.points) + waypointPins(t.waypoints) }
                OsmMap(Modifier.fillMaxSize(), MapPrefs.layer, remember(t.points) { listOf(trackLine(t.points)) }, punto?.let { fijos + MapPin(it.lat, it.lon, "", Marca.Lupa) } ?: fijos, fitTo = t.points)
                BotonMapa(Icons.Filled.Close, "Cerrar el mapa", Modifier.statusBarsPadding().padding(12.dp), onClick = onCerrar)
                LayerPicker(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp))
            }
            Column(Modifier.padding(horizontal = 16.dp).padding(top = 14.dp, bottom = 12.dp).navigationBarsPadding()) {
                Text(titulo, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                PerfilElevacion(perfil, Modifier.padding(top = 6.dp), alto = 110.dp) { punto = it }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun EditarRuta(t: TrailFull, onCerrar: () -> Unit, onGuardar: (String, String, String, Int) -> Unit) {
    var n by remember { mutableStateOf(t.name) }
    var d by remember { mutableStateOf(t.description) }
    var a by remember { mutableStateOf(t.activity) }
    var dif by remember { mutableIntStateOf(t.difficulty) }
    ModalBottomSheet(onCerrar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())) {
            Text("Editar ruta", style = MaterialTheme.typography.headlineMedium)
            OutlinedTextField(n, { n = it.take(120) }, Modifier.fillMaxWidth().padding(top = 12.dp), label = { Text("Nombre") }, singleLine = true)
            OutlinedTextField(d, { d = it.take(4000) }, Modifier.fillMaxWidth().padding(top = 10.dp), label = { Text("Descripción") }, minLines = 4)
            Text("Dificultad", Modifier.padding(top = 16.dp, bottom = 6.dp), style = MaterialTheme.typography.titleMedium)
            ElegirDificultad(dif) { dif = it }
            Text("Actividad", Modifier.padding(top = 12.dp, bottom = 6.dp), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Activity.entries.forEach { x -> FilterChip(a == x.key, { a = x.key }, { Text(x.label) }) } }
            BotonPrincipal({ onGuardar(n.trim(), d.trim(), a, dif) }, Modifier.fillMaxWidth().padding(vertical = 16.dp).height(54.dp), enabled = n.isNotBlank(), shape = RoundedCornerShape(16.dp)) { Text("Guardar cambios", style = MaterialTheme.typography.titleMedium) }
        }
    }
}

/** Denuncia de una ruta, un comentario o un perfil. Google Play la exige en las apps con contenido de usuarios. */
@Composable
fun Denunciar(tipo: String, id: String, onCerrar: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val motivos = listOf("Es peligroso o el trazado es falso", "Insultos o acoso", "Publicidad o spam", "Contenido sexual o violento", "Muestra datos privados de alguien", "Copia contenido de otra persona")
    var m by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onCerrar, title = { Text("¿Qué pasa con ${when (tipo) { "trail" -> "esta ruta"; "comment" -> "este comentario"; else -> "este perfil" }}?") },
        text = { Column { motivos.forEach { x -> Row(Modifier.fillMaxWidth().clickable { m = x }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(m == x, { m = x }); Text(x) } } } },
        confirmButton = {
            TextButton(enabled = m != null, onClick = {
                scope.launch {
                    val r = runCatching { Social.denunciar(tipo, id, m!!) }
                    Toast.makeText(ctx, if (r.isSuccess) "Gracias. Lo revisaremos." else Social.explica(r.exceptionOrNull()!!), Toast.LENGTH_LONG).show()
                    onCerrar()
                }
            }) { Text("Denunciar") }
        },
        dismissButton = { TextButton(onCerrar) { Text("Cancelar") } },
    )
}

/** Diálogo para añadir la ruta a tus listas, quitarla o crear una nueva. */
@Composable
fun ListPickerDialog(trailId: Long, onDismiss: () -> Unit) {
    val repo = MaprogApp.instance.repo
    val scope = rememberCoroutineScope()
    val lists by repo.lists.lists().collectAsState(initial = emptyList())
    val en by repo.lists.listsOf(trailId).collectAsState(initial = emptyList())
    var nueva by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Mis listas") },
        text = {
            Column {
                lists.forEach { l: ListEntity ->
                    val si = l.id in en
                    fun cambia() { scope.launch { if (si) repo.lists.remove(l.id, trailId) else repo.lists.add(ListEntryEntity(l.id, trailId)) } }
                    Row(Modifier.fillMaxWidth().clickable { cambia() }, verticalAlignment = Alignment.CenterVertically) { Checkbox(si, { cambia() }); Text(l.name, style = MaterialTheme.typography.bodyLarge) }
                }
                OutlinedTextField(nueva, { nueva = it.take(60) }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Nueva lista") }, placeholder = { Text("Pirineos 2027") }, singleLine = true,
                    trailingIcon = { IconButton({ scope.launch { repo.lists.add(ListEntryEntity(repo.lists.insert(ListEntity(name = nueva.trim())), trailId)); nueva = "" } }, enabled = nueva.isNotBlank()) { Icon(Icons.Filled.Add, "Crear lista") } })
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Hecho") } },
    )
}
