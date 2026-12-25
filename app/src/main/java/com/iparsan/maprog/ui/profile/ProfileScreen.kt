package com.iparsan.maprog.ui.profile

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iparsan.maprog.ui.components.BotonPrincipal
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.data.ListEntity
import com.iparsan.maprog.data.TrailEntity
import com.iparsan.maprog.remote.Profile
import com.iparsan.maprog.remote.RemoteTrail
import com.iparsan.maprog.remote.SearchQuery
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.remote.Sort
import com.iparsan.maprog.ui.components.*
import com.iparsan.maprog.ui.explore.ficha
import com.iparsan.maprog.ui.theme.Retama
import com.iparsan.maprog.ui.trail.Denunciar
import com.iparsan.maprog.util.Fmt
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

fun TrailEntity.ficha() = FichaRuta(
    nombre = name, actividad = activity, distanciaM = distanceM, subidaM = elevGainM, dificultad = difficulty, tiempoS = totalTimeS, ref = ref,
    detalle = if (saved) place ?: authorName else Fmt.date(createdAt) + if (pendingUpload) ", pendiente de publicar" else if (remoteId != null) ", publicada" else "",
    foto = coverUrl, trazo = trazo, circular = circular,
)

/** Resumen de lo andado en un año. */
data class Anio(val anio: Int, val rutas: Int, val metros: Double, val subida: Double, val segundos: Long, val porMes: List<Double>, val masLarga: Double)

fun resumenAnual(rutas: List<TrailEntity>, anio: Int, zona: ZoneId = ZoneId.systemDefault()): Anio {
    val propias = rutas.filter { !it.saved }.map { it to Instant.ofEpochMilli(it.createdAt).atZone(zona) }.filter { it.second.year == anio }
    return Anio(anio, propias.size, propias.sumOf { it.first.distanceM }, propias.sumOf { it.first.elevGainM }, propias.sumOf { it.first.movingTimeS },
        (1..12).map { m -> propias.filter { it.second.monthValue == m }.sumOf { it.first.distanceM } }, propias.maxOfOrNull { it.first.distanceM } ?: 0.0)
}

@Composable
fun ProfileScreen(
    onOpenLocal: (Long) -> Unit, onOpenUser: (String) -> Unit, onOpenList: (Long) -> Unit, onImportarWeb: () -> Unit, onAjustes: () -> Unit, onExplorar: () -> Unit, onGrabar: () -> Unit, onNumeros: () -> Unit = {}, onGr: () -> Unit = {}, onCaminos: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val repo = MaprogApp.instance.repo
    val scope = rememberCoroutineScope()
    val cuenta by Social.cuenta.collectAsState(initial = Social.cuentaAhora())
    val userId = cuenta.id
    var profile by remember { mutableStateOf<Profile?>(null) }
    var siguiendo by remember { mutableStateOf<List<Profile>>(emptyList()) }
    var seguidores by remember { mutableIntStateOf(0) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editarBio by remember { mutableStateOf(false) }
    var nuevaLista by remember { mutableStateOf(false) }
    var entrar by rememberSaveable { mutableStateOf(false) }
    var importar by remember { mutableStateOf(false) }

    val mias by repo.trails.myTrails().collectAsState(initial = null)
    val guardadas by repo.trails.savedTrails().collectAsState(initial = emptyList())
    val listas by repo.lists.lists().collectAsState(initial = emptyList())

    val importador = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val (ids, aviso) = com.iparsan.maprog.ui.importaVarios(repo, uris)
            Toast.makeText(ctx, aviso, Toast.LENGTH_LONG).show()
            if (ids.size == 1) onOpenLocal(ids[0]) else if (ids.isNotEmpty()) tab = 0
        }
    }
    LaunchedEffect(userId) {
        val uid = userId ?: run { profile = null; siguiendo = emptyList(); seguidores = 0; return@LaunchedEffect }
        runCatching {
            profile = Social.profile(uid)
            siguiendo = Social.profiles(Social.following(uid))
            seguidores = Social.followers(uid).size
            val n = repo.uploadPending()
            if (n > 0) Toast.makeText(ctx, if (n == 1) "Se ha publicado una ruta que estaba pendiente" else "Se han publicado $n rutas pendientes", Toast.LENGTH_SHORT).show()
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            FondoMarca(Modifier.fillMaxWidth()) {
                Column(Modifier.statusBarsPadding().padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (userId != null) Avatar(profile?.username, 46)
                        Column(Modifier.weight(1f).padding(start = if (userId != null) 12.dp else 0.dp).clickable(enabled = userId != null) { editarBio = true }) {
                            Text(profile?.username ?: "Tus rutas", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                            if (userId != null) Text(profile?.bio?.ifBlank { null } ?: "$seguidores ${if (seguidores == 1) "seguidor" else "seguidores"}", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
                        }
                        IconButton({ importar = true }) { Icon(Icons.Filled.FileOpen, "Importar una ruta", tint = Color.White) }
                        IconButton(onAjustes) { Icon(Icons.Filled.Settings, "Ajustes", tint = Color.White) }
                    }
                    Spacer(Modifier.height(14.dp))
                    ResumenAnio(mias.orEmpty())
                    Row(Modifier.padding(top = 14.dp, end = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((n, ic, f) in listOf(Triple("Tus números", Icons.Filled.Insights, onNumeros), Triple("Tus GR", Icons.Filled.Flag, onGr), Triple("Tus Caminos", Icons.Filled.Signpost, onCaminos))) Surface(f, Modifier.weight(1f), shape = RoundedCornerShape(12.dp), color = Color.White.copy(alpha = 0.14f), contentColor = Color.White) {
                            Column(Modifier.padding(horizontal = 6.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) { Icon(ic, null, Modifier.size(20.dp)); Text(n, Modifier.padding(top = 5.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
            }
        }
        if (cuenta.sinRed) item {
            Text("Tu cuenta sigue aquí. Se conectará cuando haya cobertura.", Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (Social.enabled && cuenta.lista && !cuenta.sinRed && userId == null) item {
            Surface({ entrar = true }, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Crea tu cuenta o entra", style = MaterialTheme.typography.titleMedium)
                        Text("Hace falta para publicar rutas, comentar y seguir a otras personas", style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Filled.ChevronRight, null)
                }
            }
        }
        item {
            PrimaryScrollableTabRow(tab, Modifier.padding(top = 8.dp), edgePadding = 8.dp, divider = {}) {
                listOf("Mis rutas", "Guardadas", "Listas", "Siguiendo").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t, style = MaterialTheme.typography.titleSmall) }, unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Spacer(Modifier.height(8.dp))
        }
        when (tab) {
            0 -> {
                if (mias?.isEmpty() == true) item { Vacio("Tu primera ruta te espera", "Pulsa grabar cuando salgas a andar, o importa las que ya tengas en archivos GPX.", icono = Icons.Filled.Hiking, accion = "Grabar una ruta", onAccion = onGrabar) }
                if (mias.orEmpty().any { it.pendingUpload } && userId != null) item {
                    TextButton({ scope.launch { val n = repo.uploadPending(); Toast.makeText(ctx, if (n > 0) "Publicadas: $n" else "No se han podido publicar. Prueba con mejor cobertura.", Toast.LENGTH_SHORT).show() } }, Modifier.padding(horizontal = 8.dp)) { Icon(Icons.Filled.Sync, null); Text("Publicar las pendientes", Modifier.padding(start = 8.dp)) }
                }
                items(mias.orEmpty(), key = { it.id }) { t -> TarjetaRuta(t.ficha(), compacta = true) { onOpenLocal(t.id) } }
            }
            1 -> {
                if (guardadas.isEmpty()) item { Vacio("No tienes rutas guardadas", "Guarda las que quieras hacer y las tendrás en el móvil aunque no haya cobertura.", icono = Icons.Filled.Bookmark, accion = "Explorar rutas", onAccion = onExplorar) }
                items(guardadas, key = { it.id }) { t -> TarjetaRuta(t.ficha(), compacta = true) { onOpenLocal(t.id) } }
            }
            2 -> {
                if (listas.isEmpty()) item { Vacio("Agrupa tus rutas en listas", "Por viaje, por compañía o por ganas: «Pirineos 2027», «Con los niños»…", icono = Icons.AutoMirrored.Filled.List, accion = "Crear una lista") { nuevaLista = true } }
                else item { TextButton({ nuevaLista = true }, Modifier.padding(horizontal = 8.dp)) { Icon(Icons.Filled.Add, null); Text("Nueva lista", Modifier.padding(start = 8.dp)) } }
                items(listas, key = { it.id }) { l -> FilaLista(l, onOpenList) }
            }
            3 -> {
                if (siguiendo.isEmpty()) item { Vacio(if (userId == null) "Entra para seguir a otras personas" else "Todavía no sigues a nadie", "Busca a alguien por su nombre en Explora o entra en el perfil del autor de una ruta.", icono = Icons.Filled.Group) }
                items(siguiendo, key = { it.id }) { p ->
                    Row(Modifier.fillMaxWidth().clickable { onOpenUser(p.id) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { Avatar(p.username, 42); Text(p.username, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
    }

    if (entrar) Acceso({ entrar = false }) { entrar = false }
    if (importar) HojaImportar({ importar = false }, { importar = false; importador.launch(arrayOf("*/*")) }, { importar = false; onImportarWeb() })
    if (editarBio) {
        var bio by remember { mutableStateOf(profile?.bio ?: "") }
        AlertDialog({ editarBio = false }, title = { Text("Sobre ti") },
            text = { OutlinedTextField(bio, { bio = it.take(300) }, minLines = 3, placeholder = { Text("Por dónde sueles andar") }) },
            confirmButton = { TextButton({ scope.launch { try { Social.updateBio(bio.trim()); profile = profile?.copy(bio = bio.trim()); editarBio = false } catch (e: Exception) { Toast.makeText(ctx, Social.explica(e), Toast.LENGTH_LONG).show() } } }) { Text("Guardar") } },
            dismissButton = { TextButton({ editarBio = false }) { Text("Cancelar") } })
    }
    if (nuevaLista) PedirNombre("Nueva lista", "", "Crear", { nuevaLista = false }) { scope.launch { repo.lists.insert(ListEntity(name = it)) }; nuevaLista = false }
}

/** Kilómetros del año, mes a mes. */
@Composable
private fun ResumenAnio(rutas: List<TrailEntity>) {
    val hoy = LocalDate.now()
    val primero = remember(rutas) { rutas.minOfOrNull { Instant.ofEpochMilli(it.createdAt).atZone(ZoneId.systemDefault()).year } ?: hoy.year }
    var anio by rememberSaveable { mutableIntStateOf(hoy.year) }
    val r = remember(rutas, anio) { resumenAnual(rutas, anio) }
    Column(Modifier.padding(end = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$anio", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Color.White)
            if (primero < hoy.year) {
                IconButton({ anio-- }, enabled = anio > primero) { Icon(Icons.Filled.ChevronLeft, "Año anterior", tint = Color.White.copy(alpha = if (anio > primero) 1f else 0.3f)) }
                IconButton({ anio++ }, enabled = anio < hoy.year) { Icon(Icons.Filled.ChevronRight, "Año siguiente", tint = Color.White.copy(alpha = if (anio < hoy.year) 1f else 0.3f)) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Dato("Recorridos", if (r.metros == 0.0) "0 km" else Fmt.km(r.metros), Modifier.weight(1.2f), 36, Color.White)
            Dato("Subidos", Fmt.m(r.subida), Modifier.weight(1.2f), 36, Color.White)
            Dato(if (r.rutas == 1) "Ruta" else "Rutas", "${r.rutas}", Modifier.weight(0.7f), 36, Color.White)
        }
        val tope = (r.porMes.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
        val meses = "EFMAMJJASOND"
        Row(Modifier.fillMaxWidth().padding(top = 14.dp).semantics { contentDescription = "Kilómetros por mes" }, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            r.porMes.forEachIndexed { i, m ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    val actual = anio == hoy.year && i == hoy.monthValue - 1
                    Canvas(Modifier.fillMaxWidth().height(46.dp)) {
                        val h = (m / tope * size.height).toFloat()
                        drawRoundRect(Color.White.copy(alpha = 0.10f), size = size, cornerRadius = CornerRadius(3.dp.toPx()))
                        if (m > 0) drawRoundRect(if (actual) Retama else Color.White.copy(alpha = 0.78f), Offset(0f, size.height - h.coerceAtLeast(3.dp.toPx())), Size(size.width, h.coerceAtLeast(3.dp.toPx())), CornerRadius(3.dp.toPx()))
                    }
                    Text("${meses[i]}", Modifier.padding(top = 3.dp), style = MaterialTheme.typography.labelSmall, color = if (actual) Retama else Color.White.copy(alpha = 0.7f))
                }
            }
        }
    }
}

@Composable
private fun FilaLista(l: ListEntity, onOpen: (Long) -> Unit) {
    val rutas by MaprogApp.instance.repo.lists.trailsInList(l.id).collectAsState(initial = emptyList())
    Row(Modifier.fillMaxWidth().clickable { onOpen(l.id) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        FondoMarca(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)), intensidad = 0.14f) {
            val s = rutas.firstOrNull { it.trazo.length > 8 }?.trazo
            if (s != null) Silueta(s, Modifier.fillMaxSize().padding(8.dp)) else Icon(Icons.AutoMirrored.Filled.List, null, Modifier.align(Alignment.Center), tint = Retama)
        }
        Column(Modifier.padding(start = 14.dp)) {
            Text(l.name, style = MaterialTheme.typography.titleMedium)
            Text(if (rutas.size == 1) "1 ruta" else "${rutas.size} rutas, ${Fmt.km(rutas.sumOf { it.distanceM })}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HojaImportar(onCerrar: () -> Unit, onArchivo: () -> Unit, onEnlace: () -> Unit) = ModalBottomSheet(onCerrar) {
    Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
        Text("Importar una ruta", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.headlineMedium)
        for ((ic, t, f) in listOf(
            Triple(Icons.Filled.FileOpen, "Desde archivos GPX" to "Uno, varios a la vez o un ZIP con todas tus rutas", onArchivo),
            Triple(Icons.Filled.Link, "Desde el enlace de una web" to "Abres la página de la ruta y descargas su GPX con tu cuenta", onEnlace),
        )) Row(Modifier.fillMaxWidth().clickable(onClick = f).padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(ic, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.padding(start = 16.dp)) { Text(t.first, style = MaterialTheme.typography.titleMedium); Text(t.second, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
fun PedirNombre(titulo: String, inicial: String, accion: String, onCerrar: () -> Unit, onOk: (String) -> Unit) {
    var n by remember { mutableStateOf(inicial) }
    AlertDialog(onCerrar, title = { Text(titulo) }, text = { OutlinedTextField(n, { n = it.take(60) }, singleLine = true, label = { Text("Nombre") }) },
        confirmButton = { TextButton({ onOk(n.trim()) }, enabled = n.isNotBlank()) { Text(accion) } }, dismissButton = { TextButton(onCerrar) { Text("Cancelar") } })
}

/** Registro, inicio de sesión y recuperación de contraseña. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Acceso(onCerrar: () -> Unit, onDentro: () -> Unit) {
    val scope = rememberCoroutineScope()
    var nueva by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var clave by remember { mutableStateOf("") }
    var ver by remember { mutableStateOf(false) }
    var usuario by rememberSaveable { mutableStateOf("") }
    var ocupado by remember { mutableStateOf(false) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var fallo by remember { mutableStateOf<String?>(null) }
    val valido = "@" in email && clave.length >= (if (nueva) 8 else 6) && (!nueva || usuario.length >= 3)

    ModalBottomSheet(onCerrar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (nueva) "Crear cuenta" else "Entrar", style = MaterialTheme.typography.headlineMedium)
            if (nueva) OutlinedTextField(usuario, { t -> usuario = t.lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it in "._" }.take(26) }, Modifier.fillMaxWidth(), label = { Text("Nombre de usuario") }, supportingText = { Text("Es lo que verán los demás. Mejor que no sea tu nombre completo.") }, singleLine = true)
            OutlinedTextField(email, { email = it.trim() }, Modifier.fillMaxWidth().semantics { contentType = ContentType.EmailAddress }, label = { Text("Correo") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            OutlinedTextField(clave, { clave = it }, Modifier.fillMaxWidth().semantics { contentType = if (nueva) ContentType.NewPassword else ContentType.Password }, label = { Text("Contraseña") }, supportingText = if (nueva) { { Text("Al menos 8 caracteres") } } else null, singleLine = true,
                visualTransformation = if (ver) VisualTransformation.None else PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = { IconButton({ ver = !ver }) { Icon(if (ver) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (ver) "Ocultar contraseña" else "Ver contraseña") } })
            fallo?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            mensaje?.let { Text(it, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.titleSmall) }
            BotonPrincipal(
                enabled = valido && !ocupado, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp),
                onClick = {
                    scope.launch {
                        ocupado = true; fallo = null; mensaje = null
                        try {
                            if (nueva) {
                                Social.signUp(email, clave, usuario)
                                if (Social.currentUserId() != null) onDentro() else { mensaje = "Te hemos mandado un correo. Ábrelo para confirmar la cuenta y después entra aquí."; nueva = false }
                            } else { Social.signIn(email, clave); runCatching { Social.cargaBloqueados() }; onDentro() }
                        } catch (e: Exception) { fallo = traducir(e) }
                        ocupado = false
                    }
                },
            ) { if (ocupado) CircularProgressIndicator(Modifier.size(22.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.5.dp) else Text(if (nueva) "Crear cuenta" else "Entrar", style = MaterialTheme.typography.titleMedium) }
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ nueva = !nueva; fallo = null; mensaje = null }) { Text(if (nueva) "Ya tengo cuenta" else "Crear cuenta") }
                if (!nueva) TextButton({
                    if ("@" !in email) fallo = "Escribe tu correo arriba y te mandamos un enlace para cambiarla."
                    else scope.launch { try { Social.recuperarClave(email); fallo = null; mensaje = "Si hay una cuenta con ese correo, te llegará un enlace para elegir otra contraseña." } catch (e: Exception) { fallo = traducir(e) } }
                }) { Text("He olvidado la contraseña") }
            }
        }
    }
}

private fun traducir(e: Exception): String {
    val m = e.message.orEmpty()
    return when {
        "Invalid login" in m || "invalid_credentials" in m -> "El correo o la contraseña no son correctos."
        "not confirmed" in m || "email_not_confirmed" in m -> "Antes tienes que confirmar la cuenta desde el correo que te mandamos."
        "already registered" in m || "user_already_exists" in m -> "Ya hay una cuenta con ese correo. Prueba a entrar."
        "rate limit" in m.lowercase() || "over_email_send" in m -> "Demasiados intentos. Espera unos minutos."
        "weak_password" in m -> "Esa contraseña es fácil de adivinar. Prueba con otra más larga."
        else -> Social.explica(e)
    }
}

// ------------------- Perfil de otra persona -------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserScreen(userId: String, onBack: () -> Unit, onOpenRemote: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf<Profile?>(null) }
    var rutas by remember { mutableStateOf<List<RemoteTrail>>(emptyList()) }
    var sigo by remember { mutableStateOf(false) }
    var seguidores by remember { mutableIntStateOf(0) }
    var bloqueado by remember { mutableStateOf(userId in Social.bloqueados) }
    var menu by remember { mutableStateOf(false) }
    var denunciar by remember { mutableStateOf(false) }
    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()
    LaunchedEffect(userId, bloqueado) {
        try {
            profile = Social.profile(userId)
            rutas = Social.search(SearchQuery(authorId = userId, sort = Sort.RECENT), 100)
            sigo = Social.isFollowing(userId); seguidores = Social.followers(userId).size
        } catch (e: Exception) { toast(Social.explica(e)) }
    }
    Scaffold(topBar = {
        TopAppBar({ Text(profile?.username ?: "") }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } }, actions = {
            if (userId != Social.currentUserId()) Box {
                IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "Más opciones") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text(if (bloqueado) "Desbloquear" else "Bloquear") }, { menu = false; scope.launch { try { Social.bloquear(userId, !bloqueado); bloqueado = !bloqueado; toast(if (bloqueado) "Ya no verás sus rutas ni sus comentarios" else "Desbloqueado") } catch (e: Exception) { toast(Social.explica(e)) } } })
                    DropdownMenuItem({ Text("Denunciar") }, { menu = false; denunciar = true })
                }
            }
        })
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(profile?.username, 68)
                    Row(Modifier.padding(start = 20.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) { Dato(if (rutas.size == 1) "Ruta" else "Rutas", "${rutas.size}"); Dato(if (seguidores == 1) "Seguidor" else "Seguidores", "$seguidores"); Dato("Recorridos", Fmt.km(rutas.sumOf { it.distanceM })) }
                }
                profile?.bio?.takeIf { it.isNotBlank() }?.let { Text(it, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) }
                if (userId != Social.currentUserId() && !bloqueado) {
                    val f: () -> Unit = {
                        if (Social.currentUserId() == null) toast("Inicia sesión en Perfil para seguir a otras personas")
                        else scope.launch { try { sigo = Social.toggleFollow(userId); seguidores += if (sigo) 1 else -1 } catch (e: Exception) { toast(Social.explica(e)) } }
                    }
                    if (sigo) OutlinedButton(f, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Text("Dejar de seguir") } else BotonPrincipal(f, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Text("Seguir") }
                }
                Spacer(Modifier.height(8.dp))
            }
            if (bloqueado) item { Vacio("Has bloqueado a esta persona", "No ves sus rutas ni sus comentarios. Puedes desbloquearla en el menú de arriba.", icono = Icons.Filled.Block) }
            items(rutas, key = { it.id }) { r -> TarjetaRuta(r.ficha()) { onOpenRemote(r.id) } }
        }
    }
    if (denunciar) Denunciar("profile", userId) { denunciar = false }
}

// ------------------- Una lista -------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(listId: Long, onBack: () -> Unit, onOpenLocal: (Long) -> Unit) {
    val repo = MaprogApp.instance.repo
    val scope = rememberCoroutineScope()
    val rutas by repo.lists.trailsInList(listId).collectAsState(initial = emptyList())
    val listas by repo.lists.lists().collectAsState(initial = emptyList())
    val lista = listas.firstOrNull { it.id == listId }
    var borrar by remember { mutableStateOf(false) }
    var nombre by remember { mutableStateOf(false) }
    Scaffold(topBar = {
        TopAppBar({ Text(lista?.name ?: "") }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } }, actions = {
            IconButton({ nombre = true }) { Icon(Icons.Filled.Edit, "Cambiar el nombre") }
            IconButton({ borrar = true }) { Icon(Icons.Filled.Delete, "Borrar la lista") }
        })
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            if (rutas.isEmpty()) item { Vacio("Esta lista está vacía", "Abre una ruta y elige «Añadir a una lista» en el menú de arriba a la derecha.", icono = Icons.AutoMirrored.Filled.List) }
            items(rutas, key = { it.id }) { t -> TarjetaRuta(t.ficha(), compacta = true) { onOpenLocal(t.id) } }
        }
    }
    if (nombre && lista != null) PedirNombre("Cambiar el nombre", lista.name, "Guardar", { nombre = false }) { scope.launch { repo.lists.rename(listId, it) }; nombre = false }
    if (borrar && lista != null) AlertDialog({ borrar = false }, title = { Text("¿Borrar «${lista.name}»?") }, text = { Text("Se borra la lista, no las rutas.") },
        confirmButton = { TextButton({ scope.launch { repo.lists.delete(lista); borrar = false; onBack() } }) { Text("Borrar", color = MaterialTheme.colorScheme.error) } }, dismissButton = { TextButton({ borrar = false }) { Text("Cancelar") } })
}
