package com.iparsan.maprog

import android.app.Application
import android.content.Intent
import android.widget.Toast
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.iparsan.maprog.data.Repo
import com.iparsan.maprog.recording.Ajustes
import com.iparsan.maprog.recording.FollowTarget
import com.iparsan.maprog.recording.Recorder
import com.iparsan.maprog.recording.RecordingService
import com.iparsan.maprog.remote.EnVivo
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.remote.Versiones
import com.iparsan.maprog.ui.MainActivity
import com.iparsan.maprog.ui.components.Connectivity
import com.iparsan.maprog.ui.components.MapPrefs
import com.iparsan.maprog.ui.components.OfflineMaps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.osmdroid.config.Configuration

class MaprogApp : Application(), ImageLoaderFactory {
    lateinit var repo: Repo
        private set
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        instance = this
        // osmdroid: identificador obligatorio para los servidores de teselas de OpenStreetMap
        Configuration.getInstance().apply {
            userAgentValue = USER_AGENT
            osmdroidBasePath = filesDir
            osmdroidTileCache = cacheDir.resolve("tiles")
            // Caché de mapas: también guarda los mapas descargados para usar sin conexión
            tileFileSystemCacheMaxBytes = 1500L * 1024 * 1024
            tileFileSystemCacheTrimBytes = 1200L * 1024 * 1024
        }
        repo = Repo(this)
        Ajustes.init(this)
        MapPrefs.init(this) // capa de mapa elegida (OpenStreetMap, Topo, IGN o Google)
        Connectivity.init(this)
        OfflineMaps.init(this)
        RecordingService.createChannel(this)
        EnVivo.init(this)
        Versiones.init(this)
        com.iparsan.maprog.ui.gr.MiCamino.init(this)
        // Si la app se cerró con una grabación a medias, se recupera (y también la ruta que se estaba siguiendo)
        Recorder.init(filesDir.resolve("grabacion"))
        ambito.launch {
            Recorder.rutaPorRecuperar()?.let { (id, invertida) ->
                repo.loadLocal(id)?.let { t -> Recorder.setFollow(FollowTarget(id, t.name, t.points, t.waypoints, t.activity), invertida) }
            }
            runCatching { repo.completaTrazos() }
            runCatching { repo.limpiaFotos() }
            // Se cierran los enlaces en directo que se quedaron abiertos por falta de cobertura, o de una grabación que ya no existe
            if (!Recorder.state.value.active) runCatching { EnVivo.termina(this@MaprogApp) }
            ponAlDia()
        }
        Connectivity.alVolver = { ambito.launch { delay(3000); ponAlDia() } }
        atajo()
    }

    /** Lo que se quedó a medias sin cobertura: enlaces en directo por cerrar y rutas por publicar. */
    private suspend fun ponAlDia() {
        if (!Social.enabled || !Connectivity.online.value) return
        runCatching { withTimeoutOrNull(20_000) { Social.cuenta.first { it.lista } } }
        if (Social.currentUserId() == null) return
        runCatching { EnVivo.cierraPendientes(this) }
        val n = runCatching { repo.uploadPending() }.getOrDefault(0)
        if (n > 0) Toast.makeText(this, if (n == 1) "Se ha publicado una ruta que estaba pendiente" else "Se han publicado $n rutas pendientes", Toast.LENGTH_SHORT).show()
    }

    /** Tareas que tienen que acabar aunque se cierre la pantalla que las empezó (publicar una ruta, por ejemplo). */
    fun enSegundoPlano(f: suspend () -> Unit) { ambito.launch { runCatching { f() } } }

    /** Mantener pulsado el icono de la app → «Grabar ruta». */
    private fun atajo() = runCatching {
        ShortcutManagerCompat.pushDynamicShortcut(this, ShortcutInfoCompat.Builder(this, "grabar")
            .setShortLabel(getString(R.string.atajo_grabar)).setIcon(IconCompat.createWithResource(this, R.mipmap.ic_launcher))
            .setIntent(Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_GRABAR)).build())
    }

    /**
     * Cargador de imágenes de la app (Coil). Se identifica como «Ivaruta»: Wikimedia Commons,
     * de donde salen las fotos de los senderos, rechaza (error 403) las peticiones que solo dicen «okhttp».
     */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient {
            okhttp3.OkHttpClient.Builder()
                .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build()) }
                .build()
        }
        .crossfade(true)
        .respectCacheHeaders(false) // las fotos no cambian: así también se ven sin conexión
        .build()

    companion object {
        val USER_AGENT = "Ivaruta/${BuildConfig.VERSION_NAME} (https://ivaruta.app; yo@ivarrado.me)"
        lateinit var instance: MaprogApp
            private set
    }
}
