package com.iparsan.maprog.remote

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.iparsan.maprog.BuildConfig
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.R
import com.iparsan.maprog.recording.Ajustes
import com.iparsan.maprog.recording.Recorder
import com.iparsan.maprog.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Una versión publicada y lo que trae. */
@Serializable
data class Version(val version: String, val cambios: String = "")

/**
 * Avisa de las versiones nuevas. Ivaruta no está en ninguna tienda que lo haga por ella.
 *
 * Pregunta al abrir la app y, un par de veces al día, con la app cerrada ([RevisaVersion]). Cada versión se avisa una sola vez.
 * En Android lee version.json, que se publica junto al APK; en el iPhone, la ficha de la que instalan AltStore y SideStore.
 */
object Versiones {
    const val APK = "https://github.com/ivarrado/ivaruta-descargas/raw/main/Ivaruta.apk"
    private const val CANAL = "versiones"
    private const val NOTIF = 44
    private const val CADA_MS = 6 * 3_600_000L

    val enIphone = BuildConfig.FLAVOR == "iphone"
    /** En la edición de Google Play ya avisa y actualiza Google */
    val activo = BuildConfig.FLAVOR != "play"

    internal const val PARA_ANDROID = "https://raw.githubusercontent.com/ivarrado/ivaruta-descargas/main/version.json"
    internal const val PARA_IPHONE = "https://raw.githubusercontent.com/ivarrado/ivaruta-descargas/iphone/tienda/fuente.json"
    /** La versión instalada; las pruebas la cambian. */
    internal var instalada = BuildConfig.VERSION_NAME

    private val http by lazy { OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build() }
    private val json = Json { ignoreUnknownKeys = true }
    private var prefs: SharedPreferences? = null

    private val _nueva = MutableStateFlow<Version?>(null)
    /** La versión que hay para actualizar, si la hay */
    val nueva: StateFlow<Version?> = _nueva.asStateFlow()
    private val _descartada = MutableStateFlow("")
    /** La versión cuyo aviso de Explora se ha cerrado: no vuelve a salir hasta la siguiente */
    val descartada: StateFlow<String> = _descartada.asStateFlow()

    fun init(ctx: Context) {
        val p = ctx.getSharedPreferences("versiones", Context.MODE_PRIVATE); prefs = p
        // Lo que se encontró la última vez vale sin conexión, hasta que se instala
        _nueva.value = p.getString("nueva", null)?.takeIf { esMayor(it, instalada) }?.let { Version(it, p.getString("cambios", null).orEmpty()) }
        _descartada.value = p.getString("descartada", null).orEmpty()
        if (!activo) return
        ctx.getSystemService(NotificationManager::class.java).apply {
            createNotificationChannel(NotificationChannel(CANAL, "Versiones nuevas", NotificationManager.IMPORTANCE_DEFAULT))
            if (_nueva.value == null) cancel(NOTIF) // ya está actualizada
        }
        RevisaVersion.programa(ctx)
    }

    /**
     * Mira si hay una versión nueva. Devuelve false si no se ha podido saber.
     * [ya]: lo pide el usuario, así que se mira aunque se acabe de mirar.
     */
    suspend fun mira(ya: Boolean = false): Boolean {
        if (!activo || !ya && !Ajustes.actual.avisarVersion) return false
        val ahora = System.currentTimeMillis(); val hace = ahora - (prefs?.getLong("mirado", 0L) ?: 0L)
        if (!ya && hace in 0 until CADA_MS) return true
        val v = withContext(Dispatchers.IO) { runCatching { publicada() }.getOrNull() } ?: return false
        val hay = v.takeIf { esMayor(it.version, instalada) }
        prefs?.edit()?.putLong("mirado", ahora)?.putString("nueva", hay?.version)?.putString("cambios", hay?.cambios)?.apply()
        _nueva.value = hay
        return true
    }

    internal fun publicada(iphone: Boolean = enIphone): Version? {
        if (!iphone) return pide(PARA_ANDROID, null)?.let { json.decodeFromString<Version>(it) }
        val v = pide(PARA_IPHONE, null)?.let { json.decodeFromString<Ficha>(it) }?.apps?.firstOrNull()?.versions?.firstOrNull() ?: return null
        // La ficha puede ir por delante del archivo: hasta que no se puede descargar, no se avisa. Con el primer byte basta para saberlo
        return if (pide(v.downloadURL, "bytes=0-0") != null) Version(v.version, v.localizedDescription) else null
    }
    /** Descarga un texto (o solo un trozo), o null si no está. Las pruebas lo cambian. */
    internal var pide: (url: String, trozo: String?) -> String? = { url, trozo ->
        http.newCall(Request.Builder().url(url).header("User-Agent", MaprogApp.USER_AGENT).let { if (trozo != null) it.header("Range", trozo) else it }.build()).execute().use { r -> if (r.isSuccessful) r.body?.string().orEmpty() else null }
    }

    @Serializable private class Ficha(val apps: List<App> = emptyList())
    @Serializable private class App(val versions: List<Publicada> = emptyList())
    @Serializable private class Publicada(val version: String, val localizedDescription: String = "", val downloadURL: String)

    /** «2.10.0» es mayor que «2.9.1». Lo que no sea un número de versión no es mayor que nada. */
    fun esMayor(a: String, b: String): Boolean {
        fun partes(s: String): List<Int>? = s.trim().substringBefore('-').split('.').map { it.toIntOrNull() ?: return null }
        val x = partes(a) ?: return false; val y = partes(b) ?: return false
        for (i in 0 until maxOf(x.size, y.size)) { val d = (x.getOrNull(i) ?: 0) - (y.getOrNull(i) ?: 0); if (d != 0) return d > 0 }
        return false
    }

    /** La notificación, con la app cerrada. No sale a mitad de una ruta: se deja para la próxima vez. */
    fun avisa(ctx: Context) {
        val v = _nueva.value ?: return
        if (!Ajustes.actual.avisarVersion || Recorder.state.value.active || prefs?.getString("avisada", null) == v.version) return
        val abre = PendingIntent.getActivity(ctx, NOTIF, Intent(ctx, MainActivity::class.java).setAction(MainActivity.ACTION_VERSION), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        ctx.getSystemService(NotificationManager::class.java).notify(NOTIF, NotificationCompat.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_notificacion).setColor(ContextCompat.getColor(ctx, R.color.granada))
            .setContentTitle("Hay una versión nueva de Ivaruta").setContentText("Toca para ver qué trae la ${v.version} y actualizar")
            .setAutoCancel(true).setContentIntent(abre).build())
        vista(v)
    }

    /** El usuario ya sabe que hay una versión nueva: no hace falta la notificación. */
    fun vista(v: Version) { prefs?.edit()?.putString("avisada", v.version)?.apply() }
    fun descarta(v: Version) { _descartada.value = v.version; prefs?.edit()?.putString("descartada", v.version)?.apply() }
}
