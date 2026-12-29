package com.iparsan.maprog.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.recording.Ajustes
import com.iparsan.maprog.recording.RecStatus
import com.iparsan.maprog.recording.Recorder
import com.iparsan.maprog.recording.RecordingService
import com.iparsan.maprog.remote.Versiones
import com.iparsan.maprog.ui.cimas.CimasScreen
import com.iparsan.maprog.ui.explore.ExploreScreen
import com.iparsan.maprog.ui.importar.EnlacesRuta
import com.iparsan.maprog.ui.importar.ImportarWebScreen
import com.iparsan.maprog.ui.gr.CaminoEtapasScreen
import com.iparsan.maprog.ui.gr.CaminosScreen
import com.iparsan.maprog.ui.gr.GrEtapasScreen
import com.iparsan.maprog.ui.gr.GrScreen
import com.iparsan.maprog.ui.gr.MiCaminoScreen
import com.iparsan.maprog.ui.mapas.ZonasScreen
import com.iparsan.maprog.ui.plan.PlanScreen
import com.iparsan.maprog.ui.stats.StatsScreen
import com.iparsan.maprog.ui.tresd.TresDScreen
import com.iparsan.maprog.ui.profile.AjustesScreen
import com.iparsan.maprog.ui.profile.ListScreen
import com.iparsan.maprog.ui.profile.ProfileScreen
import com.iparsan.maprog.ui.profile.UserScreen
import com.iparsan.maprog.ui.record.RecordScreen
import com.iparsan.maprog.ui.theme.Granada
import com.iparsan.maprog.ui.theme.IvarutaTheme
import com.iparsan.maprog.ui.theme.esOscuro
import com.iparsan.maprog.ui.trail.TrailDetailScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

object Routes {
    const val EXPLORE = "explore"
    const val RECORD = "record"
    const val PROFILE = "profile"
    const val CIMAS = "cimas"
    const val PLAN = "plan"
    /** Cimas desde un punto concreto */
    fun cimas(lat: Double, lon: Double) = "cimas/${lat.toFloat()}/${lon.toFloat()}"
    /** Planificador, con un destino ya puesto si se indica */
    fun plan(lat: Double, lon: Double) = "planificar/${lat.toFloat()}/${lon.toFloat()}"
    const val AJUSTES = "ajustes"
    const val ZONAS = "zonas"
    const val NUMEROS = "numeros"
    const val GR = "gr"
    const val CAMINOS = "caminos"
    const val MI_CAMINO = "micamino"
    fun localTrail(id: Long) = "trail/local/$id"
    fun remoteTrail(id: String) = "trail/remote/$id"
    fun user(id: String) = "user/$id"
    fun list(id: Long) = "list/$id"
    const val IMPORTAR = "importar?url={url}"
    fun importar(url: String?) = if (url == null) "importar" else "importar?url=${Uri.encode(url)}"
}

class MainActivity : ComponentActivity() {

    /** Pantalla que hay que abrir al llegar desde fuera (un GPX, un enlace, la notificación…) */
    private val destino = mutableStateOf<String?>(null)
    /** Se ha tocado la notificación de «hay una versión nueva» */
    private val version = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        if (savedInstanceState == null) atiende(intent)
        setContent {
            val oscuro = esOscuro()
            // Se decide una vez: quien llega por un enlace ve la ruta, y la bienvenida le saldrá la próxima vez
            var bienvenida by rememberSaveable { mutableStateOf(!Ajustes.actual.bienvenidaVista) }
            LaunchedEffect(destino.value) { if (destino.value != null) bienvenida = false }
            IvarutaTheme(oscuro) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (bienvenida && destino.value == null) Bienvenida { bienvenida = false } else MaprogRoot(destino.value, oscuro) { destino.value = null }
                    val nueva by Versiones.nueva.collectAsStateWithLifecycle()
                    if (version.value) nueva?.let { DialogoVersion(it) { version.value = false } }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        atiende(intent)
    }

    override fun onStart() {
        super.onStart()
        MaprogApp.instance.enSegundoPlano { Versiones.mira() }
        // Quedó una grabación en marcha pero Android paró el servicio: se vuelve a encender el GPS
        val s = Recorder.state.value
        if (s.status == RecStatus.RECORDING && !RecordingService.activo) {
            runCatching { RecordingService.start(this) }
            destino.value = Routes.RECORD
        } else if (s.recuperada) destino.value = Routes.RECORD
    }

    private fun atiende(intent: Intent?) {
        when (intent?.action) {
            ACTION_GRABAR -> destino.value = Routes.RECORD
            ACTION_VERSION -> version.value = Versiones.nueva.value != null
            // Solo en las compilaciones de depuración: abrir una pantalla directamente, para las pruebas
            "prueba.RUTA" -> if (com.iparsan.maprog.BuildConfig.DEBUG) destino.value = intent.getStringExtra("ruta")
            Intent.ACTION_SEND -> compartido(intent)
            Intent.ACTION_SEND_MULTIPLE -> androidx.core.content.IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.takeIf { it.isNotEmpty() }?.let { importa(*it.toTypedArray()) }
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return
                if (uri.scheme == "https") rutaDelEnlace(uri)?.let { destino.value = Routes.remoteTrail(it) } else importa(uri)
            }
        }
    }

    /** «Compartir» desde otra app: un GPX se importa; un enlace de ruta abre la pantalla de importación. */
    private fun compartido(intent: Intent) {
        val stream = androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        if (stream != null) { importa(stream); return }
        val link = EnlacesRuta.extract(intent.getStringExtra(Intent.EXTRA_TEXT))
        when {
            link == null -> Toast.makeText(this, "Para importar, comparte el enlace de una ruta o un archivo GPX", Toast.LENGTH_LONG).show()
            rutaDelEnlace(Uri.parse(link)) != null -> destino.value = Routes.remoteTrail(rutaDelEnlace(Uri.parse(link))!!)
            else -> destino.value = Routes.importar(link)
        }
    }

    private fun importa(vararg uris: Uri) {
        lifecycleScope.launch {
            val (ids, aviso) = importaVarios((application as MaprogApp).repo, uris.toList())
            Toast.makeText(this@MainActivity, aviso, Toast.LENGTH_LONG).show()
            if (ids.size == 1) destino.value = Routes.localTrail(ids[0]) else if (ids.isNotEmpty()) destino.value = Routes.PROFILE
        }
    }

    companion object {
        const val ACTION_GRABAR = "app.ivaruta.GRABAR"
        const val ACTION_VERSION = "app.ivaruta.VERSION"
        private val uuid = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

        /** Identificador de la ruta en un enlace de ivaruta.app («https://ivaruta.app/ruta/?id=…»). */
        fun rutaDelEnlace(uri: Uri): String? =
            if (uri.host != "ivaruta.app") null else runCatching { uri.getQueryParameter("id") }.getOrNull()?.takeIf { uuid.matches(it) }
    }
}

/** Importa unos cuantos archivos y dice en una frase cómo ha ido. */
suspend fun importaVarios(repo: com.iparsan.maprog.data.Repo, uris: List<Uri>): Pair<List<Long>, String> {
    val ids = ArrayList<Long>(); var fallo: String? = null; var malos = 0
    for (u in uris) try { ids += repo.importa(u) } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: com.iparsan.maprog.data.Repo.NoImportable) { malos++; fallo = e.message } catch (e: Exception) { malos++ }
    val bien = ids.distinct()
    return bien to when {
        bien.isEmpty() -> "No se ha podido importar. ${fallo ?: "Comprueba que sea un archivo GPX"}."
        malos > 0 -> "Importadas ${bien.size}. ${if (malos == 1) "Un archivo no se ha podido leer" else "$malos archivos no se han podido leer"}."
        bien.size == 1 -> "Ruta importada"
        else -> "${bien.size} rutas importadas"
    }
}

@Composable
private fun MaprogRoot(destino: String?, oscuro: Boolean, onAbierto: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val rec by Recorder.state.collectAsStateWithLifecycle()

    // Iconos de la barra de estado: blancos sobre el verde de la marca y las fotos; oscuros en las pantallas claras
    val actividad = androidx.activity.compose.LocalActivity.current
    LaunchedEffect(route, oscuro) {
        val claras = route in setOf(Routes.AJUSTES, Routes.ZONAS, Routes.NUMEROS, Routes.GR, "gr/{ref}", Routes.CAMINOS, "camino/{codigo}", Routes.MI_CAMINO, "user/{id}", "list/{id}", Routes.IMPORTAR)
        actividad?.window?.let { w -> WindowCompat.getInsetsController(w, w.decorView).isAppearanceLightStatusBars = claras && !oscuro }
    }
    LaunchedEffect(destino) {
        if (destino != null) {
            // Si la app se acaba de abrir, se espera a que la navegación esté lista
            snapshotFlow { nav.currentBackStackEntry }.first { it != null }
            runCatching { if (destino == Routes.RECORD || destino == Routes.PROFILE) nav.goTab(destino) else nav.navigate(destino) }
            onAbierto()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            NavHost(nav, startDestination = Routes.EXPLORE) {
                composable(Routes.EXPLORE) { ExploreScreen({ nav.navigate(Routes.remoteTrail(it)) }, { nav.navigate(Routes.localTrail(it)) }, { nav.navigate(Routes.user(it)) }, onGr = { nav.navigate(Routes.GR) }, onCaminos = { nav.navigate(Routes.CAMINOS) }) }
                composable(Routes.RECORD) { RecordScreen(onSaved = { id -> nav.navigate(Routes.localTrail(id)) }) }
                composable(Routes.PLAN) { PlanScreen { id -> nav.navigate(Routes.localTrail(id)) } }
                composable("planificar/{lat}/{lon}", listOf(navArgument("lat") { type = NavType.FloatType }, navArgument("lon") { type = NavType.FloatType })) { e ->
                    PlanScreen(e.arguments!!.getFloat("lat").toDouble() to e.arguments!!.getFloat("lon").toDouble()) { id -> nav.navigate(Routes.localTrail(id)) }
                }
                composable(Routes.CIMAS) { CimasScreen(onPlanificar = { a, b -> nav.navigate(Routes.plan(a, b)) }) }
                composable("cimas/{lat}/{lon}", listOf(navArgument("lat") { type = NavType.FloatType }, navArgument("lon") { type = NavType.FloatType })) { e ->
                    CimasScreen(e.arguments!!.getFloat("lat").toDouble(), e.arguments!!.getFloat("lon").toDouble(), { a, b -> nav.navigate(Routes.plan(a, b)) }, { nav.popBackStack() })
                }
                composable(Routes.PROFILE) {
                    ProfileScreen(
                        onOpenLocal = { nav.navigate(Routes.localTrail(it)) }, onOpenUser = { nav.navigate(Routes.user(it)) }, onOpenList = { nav.navigate(Routes.list(it)) },
                        onImportarWeb = { nav.navigate(Routes.importar(null)) }, onAjustes = { nav.navigate(Routes.AJUSTES) },
                        onExplorar = { nav.goTab(Routes.EXPLORE) }, onGrabar = { nav.goTab(Routes.RECORD) }, onNumeros = { nav.navigate(Routes.NUMEROS) }, onGr = { nav.navigate(Routes.GR) }, onCaminos = { nav.navigate(Routes.CAMINOS) },
                    )
                }
                composable(Routes.AJUSTES) { AjustesScreen({ nav.popBackStack() }) { nav.navigate(Routes.ZONAS) } }
                composable(Routes.ZONAS) { ZonasScreen { nav.popBackStack() } }
                composable(Routes.NUMEROS) { StatsScreen({ nav.popBackStack() }) { nav.navigate(Routes.localTrail(it)) } }
                composable(Routes.GR) { GrScreen({ nav.popBackStack() }) { nav.navigate("gr/${Uri.encode(it)}") } }
                composable("gr/{ref}") { e -> GrEtapasScreen(e.arguments?.getString("ref").orEmpty(), { nav.popBackStack() }) { nav.navigate(Routes.remoteTrail(it)) } }
                composable(Routes.CAMINOS) { CaminosScreen({ nav.popBackStack() }, { nav.navigate(Routes.MI_CAMINO) }) { nav.navigate("camino/$it") } }
                composable(Routes.MI_CAMINO) { MiCaminoScreen({ nav.popBackStack() }, { nav.navigate(Routes.localTrail(it)) }) { nav.navigate(Routes.remoteTrail(it)) } }
                composable("camino/{codigo}") { e -> CaminoEtapasScreen(e.arguments?.getString("codigo").orEmpty(), { nav.popBackStack() }) { nav.navigate(Routes.remoteTrail(it)) } }
                composable("tresd/{tipo}/{id}") { e -> val id = e.arguments?.getString("id").orEmpty(); val local = e.arguments?.getString("tipo") == "local"; TresDScreen(if (local) id.toLongOrNull() else null, id.takeIf { !local }) { nav.popBackStack() } }
                composable(Routes.IMPORTAR, listOf(navArgument("url") { type = NavType.StringType; nullable = true; defaultValue = null })) { e ->
                    ImportarWebScreen(e.arguments?.getString("url"), { nav.popBackStack() }, { id -> nav.navigate(Routes.localTrail(id)) { popUpTo(Routes.IMPORTAR) { inclusive = true } } })
                }
                composable("trail/local/{id}", listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    TrailDetailScreen(e.arguments?.getLong("id"), null, { nav.popBackStack() }, { nav.goTab(Routes.RECORD) }, { nav.navigate(Routes.user(it)) }, { nav.navigate(Routes.localTrail(it)) }, { nav.navigate("tresd/local/${e.arguments?.getLong("id")}") }, { nav.goTab(Routes.PROFILE) })
                }
                composable("trail/remote/{id}") { e ->
                    TrailDetailScreen(null, e.arguments?.getString("id"), { nav.popBackStack() }, { nav.goTab(Routes.RECORD) }, { nav.navigate(Routes.user(it)) }, { nav.navigate(Routes.localTrail(it)) }, { nav.navigate("tresd/remote/${e.arguments?.getString("id")}") }, { nav.goTab(Routes.PROFILE) })
                }
                composable("user/{id}") { e -> UserScreen(e.arguments?.getString("id") ?: "", { nav.popBackStack() }, { nav.navigate(Routes.remoteTrail(it)) }) }
                composable("list/{id}", listOf(navArgument("id") { type = NavType.LongType })) { e -> ListScreen(e.arguments?.getLong("id") ?: 0, { nav.popBackStack() }, { nav.navigate(Routes.localTrail(it)) }) }
            }
        }
        // Mientras grabas en primer plano no hay barra: más sitio para el mapa y ningún toque sin querer
        if (route in setOf(Routes.EXPLORE, Routes.PROFILE, Routes.PLAN, Routes.CIMAS) || (route == Routes.RECORD && !rec.active) || route == null) BarraInferior(route, rec.active) { nav.goTab(it) }
        else if (route == Routes.RECORD) Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding())
    }
}

/** Cinco pestañas, con «Grabar» en el centro y en el color de la marca. */
@Composable
fun BarraInferior(route: String?, grabando: Boolean, onTab: (String) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(66.dp).padding(horizontal = 4.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            Pestana("Explora", if (route == Routes.EXPLORE) Icons.Filled.Explore else Icons.Outlined.Explore, route == Routes.EXPLORE, Modifier.weight(1f)) { onTab(Routes.EXPLORE) }
            Pestana("Planificar", if (route == Routes.PLAN) Icons.Filled.Route else Icons.Outlined.Route, route == Routes.PLAN, Modifier.weight(1f)) { onTab(Routes.PLAN) }
            // En la propia pestaña de grabar, el botón importante es el de la pantalla: este baja el tono
            val aqui = route == Routes.RECORD
            val fondo = if (aqui) MaterialTheme.colorScheme.primaryContainer else Granada
            val letra = if (aqui) MaterialTheme.colorScheme.onPrimaryContainer else Color.White
            Column(
                Modifier.weight(1.05f).padding(horizontal = 4.dp).clip(RoundedCornerShape(18.dp)).background(fondo).clickable(role = Role.Tab) { onTab(Routes.RECORD) }.padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Filled.FiberManualRecord, null, Modifier.size(24.dp), tint = letra)
                Text(if (grabando) "Grabando" else "Grabar", Modifier.padding(top = 1.dp), style = MaterialTheme.typography.labelMedium, color = letra, maxLines = 1)
            }
            Pestana("Cimas", if (route == Routes.CIMAS) Icons.Filled.Terrain else Icons.Outlined.Terrain, route == Routes.CIMAS, Modifier.weight(1f)) { onTab(Routes.CIMAS) }
            Pestana("Perfil", if (route == Routes.PROFILE) Icons.Filled.Person else Icons.Outlined.Person, route == Routes.PROFILE, Modifier.weight(1f)) { onTab(Routes.PROFILE) }
        }
    }
}

@Composable
private fun Pestana(texto: String, icono: ImageVector, activa: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = if (activa) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.clip(CircleShape).clickable(role = Role.Tab, onClick = onClick).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icono, null, Modifier.size(25.dp), tint = c)
        Text(texto, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelMedium, color = c)
    }
}

private fun NavHostController.goTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
