@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package compat

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.window.ComposeUIViewController
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.crossfade
import com.iparsan.maprog.BuildConfig
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.recording.RecordingService
import com.iparsan.maprog.remote.RevisaVersion
import com.iparsan.maprog.remote.Versiones
import com.iparsan.maprog.ui.MainActivity
import com.iparsan.maprog.ui.cimas.CimasViewModel
import com.iparsan.maprog.ui.explore.ExploreViewModel
import com.iparsan.maprog.ui.plan.PlanViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.UserAgent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSURL
import platform.UIKit.UIViewController

/** El arranque en el iPhone. Lo llama el código Swift de iphone/App, que solo pone la ventana. */
object App {
    /** Compilación de pruebas (simulador): se puede abrir una pantalla concreta y fingir cosas */
    val enPruebas: Boolean = BuildConfig.DEBUG
    private lateinit var actividad: MainActivity
    private var cambiaBarra: ((Boolean) -> Unit)? = null; internal var clara = false; private set

    fun arranca() {
        Modelos.fabrica[ExploreViewModel::class] = { ExploreViewModel(it) }
        Modelos.fabrica[PlanViewModel::class] = { PlanViewModel(it) }
        Modelos.fabrica[CimasViewModel::class] = { CimasViewModel(it) }
        android.app.Service.fabrica[RecordingService::class] = { RecordingService() }
        SingletonImageLoader.setSafe { c -> ImageLoader.Builder(c).components { add(KtorNetworkFetcherFactory(httpClient = { HttpClient(Darwin) { install(UserAgent) { agent = MaprogApp.USER_AGENT } } })) }.crossfade(true).build() }
        // Si nace a la vez que la llegada de una tesela, Compose no se entera del cambio y el mapa se queda en blanco
        org.osmdroid.tileprovider.modules.Teselas.llegadas
        Servicios.gps // el GPS tiene que nacer en el hilo de la pantalla
        Avisos.prepara(); RevisaVersion.registra(); fingeVersion(); MaprogApp().onCreate()
        CoroutineScope(Dispatchers.IO).launch { runCatching { org.osmdroid.tileprovider.modules.SqlTileWriter.recorta() } }
        actividad = MainActivity()
        val ruta = if (enPruebas) NSProcessInfo.processInfo.environment["IVARUTA_RUTA"] as? String else null
        actividad.intent = ruta?.let { Intent("prueba.RUTA").putExtra("ruta", it) }
        actividad.onCreate(null as Bundle?)
        if (enPruebas) (NSProcessInfo.processInfo.environment["IVARUTA_GPX"] as? String)?.let { val f = java.io.File(platform.Foundation.NSTemporaryDirectory(), "prueba.gpx"); f.writeText(it); luego(3000) { abreUrl(NSURL.fileURLWithPath(f.path)) } }
    }

    /** En las pruebas: hace como si se hubiera publicado la versión que se diga. Con IVARUTA_AVISA, además, lo que se hace con la app cerrada. */
    private fun fingeVersion() {
        val e = NSProcessInfo.processInfo.environment; val v = (if (enPruebas) e["IVARUTA_VERSION"] as? String else null) ?: return
        android.content.SharedPreferences.de("versiones").edit().clear().apply()
        Versiones.pide = { _, _ -> "{\"apps\":[{\"versions\":[{\"version\":\"$v\",\"localizedDescription\":\"Lo que trae la versión nueva.\",\"downloadURL\":\"-\"}]}]}" }
        if (e["IVARUTA_AVISA"] != null) luego(9000) { CoroutineScope(Dispatchers.Main).launch { Versiones.mira(ya = true); Versiones.avisa(MaprogApp.instance) } }
    }

    /** La pantalla de la app. [barra]: recibe true cuando la hora y la batería tienen que verse oscuras. */
    fun pantalla(barra: (Boolean) -> Unit): UIViewController { cambiaBarra = barra; barra(clara); return ComposeUIViewController { CompositionLocalProvider(LocalActivity provides actividad) { actividad.contenido() } } }
    internal fun barraClara(si: Boolean) { clara = si; cambiaBarra?.invoke(si) }

    /** Para seguir en el registro del simulador lo que hacen las pruebas */
    internal fun apunta(t: String) { if (enPruebas) platform.Foundation.NSLog("IVA %s".replace("%s", t)) }

    fun alFrente() = actividad.onStart()
    fun abre(i: Intent) = enPantalla { actividad.onNewIntent(i) }
    /** Un archivo que manda otra app o un enlace «ivaruta://ruta?id=…» */
    fun abreUrl(u: NSURL) = abre(Intent(Intent.ACTION_VIEW, if (u.scheme == "ivaruta") Uri.parse("https://ivaruta.app/" + (u.absoluteString ?: "").substringAfter("://")) else Uri.de(u)))
    fun atajoGrabar() = abre(Intent(MainActivity.ACTION_GRABAR))

    /** iOS cambia de sitio la carpeta de la app cada vez que se actualiza: una ruta guardada antes se pasa a la de ahora. */
    fun alDia(p: String): String { for (c in listOf("/Library/Application Support", "/Library/Caches")) { val i = p.indexOf(c); if (i > 0 && "/Containers/Data/Application/" in p) return (platform.Foundation.NSHomeDirectory() + p.substring(i)) }; return p }
}

/** La hora y la batería, oscuras mientras [si]. Espera un poco para ir detrás de lo que pone MainActivity al cambiar de pantalla. */
@androidx.compose.runtime.Composable
fun BarraClara(si: Boolean) = androidx.compose.runtime.LaunchedEffect(si) { kotlinx.coroutines.delay(60); App.barraClara(si) }
