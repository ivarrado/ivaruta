package com.iparsan.maprog.remote

import android.content.Context
import android.os.BatteryManager
import com.iparsan.maprog.recording.RecState
import com.iparsan.maprog.recording.RecStatus
import com.iparsan.maprog.util.TrackMath
import com.iparsan.maprog.util.TrackPt
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Compartir por dónde vas con un enlace. Solo lo ve quien lo tenga, se apaga al terminar y caduca solo.
 * Sin cobertura, los puntos se quedan en la grabación y salen todos juntos cuando vuelve.
 */
object EnVivo {
    data class Sesion(val id: String, val clave: String, val nombre: String, val enviados: Int = 0, val ultimo: Long = 0, val fallo: Boolean = false) { val enlace: String get() = "https://ivaruta.app/vivo/#$clave" }
    @Serializable private data class Nueva(val id: String, @SerialName("token") val clave: String)

    private val _estado = MutableStateFlow<Sesion?>(null)
    val estado: StateFlow<Sesion?> = _estado.asStateFlow()
    private val turno = Mutex()
    private const val CADA_MS = 25_000L

    /** Si Android cerró la app a mitad de ruta, se sigue compartiendo con el mismo enlace. */
    fun init(ctx: Context) { leeSesion(ctx) }
    private fun leeSesion(ctx: Context) { val p = prefs(ctx); val id = p.getString("id", null) ?: return; _estado.value = Sesion(id, p.getString("clave", "")!!, p.getString("nombre", "")!!, p.getInt("enviados", 0)) }
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("en_vivo", Context.MODE_PRIVATE)
    private fun guarda(ctx: Context, s: Sesion?) { _estado.value = s; prefs(ctx).edit().apply { if (s == null) clear() else { putString("id", s.id); putString("clave", s.clave); putString("nombre", s.nombre); putInt("enviados", s.enviados) } }.apply() }

    suspend fun empieza(ctx: Context, nombre: String, ruta: List<TrackPt>): Sesion {
        val c = Social.client ?: error("La parte social no está configurada"); if (Social.currentUserId() == null) error("Inicia sesión en Perfil para compartir dónde estás")
        var tol = 10.0; var r = TrackMath.simplify(ruta, tol); while (r.size > 1200) { tol *= 2; r = TrackMath.simplify(ruta, tol) }
        val n = c.postgrest.rpc("vivo_empieza", buildJsonObject {
            put("nombre", nombre.take(80)); put("ruta", buildJsonArray { r.forEach { p -> addJsonArray { add(redondea(p.lat)); add(redondea(p.lon)) } } })
        }).decodeAs<Nueva>()
        return Sesion(n.id, n.clave, nombre).also { guarda(ctx, it) }
    }

    private fun redondea(v: Double) = Math.round(v * 1e6) / 1e6
    /** El servidor guarda 6.000 puntos por sesión: sin quitar los que no aportan forma, una jornada larga dejaba de avanzar en el mapa. */
    internal fun paquete(p: List<TrackPt>): JsonArray = buildJsonArray { p.forEach { q -> addJsonArray { add(redondea(q.lat)); add(redondea(q.lon)); add(Math.round(q.ele)); add(q.time / 1000) } } }

    /** Lo llama el servicio de grabación cada pocos segundos: manda lo nuevo si ya toca. */
    suspend fun avanza(ctx: Context, s: RecState, ya: Boolean = false) = turno.withLock {
        val v = _estado.value ?: return@withLock; if (!s.active || !ya && System.currentTimeMillis() - v.ultimo < CADA_MS) return@withLock
        val desde = v.enviados.coerceAtMost(s.points.size); val nuevos = s.points.subList(desde, minOf(s.points.size, desde + 400))
        val bat = ctx.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 1..100 }
        val r = runCatching {
            Social.client!!.postgrest.rpc("vivo_envia", buildJsonObject {
                put("sesion", v.id); put("puntos", paquete(TrackMath.simplify(nuevos, 4.0))); put("distancia", JsonPrimitive(Math.round(s.stats.distanceM))); put("bateria", JsonPrimitive(bat)); put("en_pausa", s.status == RecStatus.PAUSED)
            }).decodeAs<Boolean>()
        }
        val n = System.currentTimeMillis()
        when {
            r.isFailure -> _estado.value = v.copy(ultimo = n, fallo = true) // sin cobertura: se reintenta con lo pendiente
            r.getOrNull() == false -> guarda(ctx, null) // el enlace ha caducado
            else -> guarda(ctx, v.copy(enviados = desde + nuevos.size, ultimo = if (desde + nuevos.size < s.points.size) 0 else n, fallo = false))
        }
    }

    suspend fun termina(ctx: Context) = turno.withLock {
        val v = _estado.value ?: return@withLock; guarda(ctx, null)
        apunta(ctx, sinCerrar(ctx) + v.id); cierra(ctx)
    }

    // Si se termina sin cobertura, el enlace se cierra en cuanto la app vuelva a tener conexión
    private fun aparte(ctx: Context) = ctx.getSharedPreferences("en_vivo_cierre", Context.MODE_PRIVATE)
    private fun sinCerrar(ctx: Context): Set<String> = aparte(ctx).getStringSet("ids", emptySet()).orEmpty().toSet()
    private fun apunta(ctx: Context, ids: Set<String>) = aparte(ctx).edit().putStringSet("ids", ids).apply()
    private suspend fun cierra(ctx: Context) {
        for (id in sinCerrar(ctx)) if (runCatching { Social.client!!.postgrest.rpc("vivo_termina", buildJsonObject { put("sesion", id) }) }.isSuccess) apunta(ctx, sinCerrar(ctx) - id)
    }
    suspend fun cierraPendientes(ctx: Context) = turno.withLock { if (Social.enabled && sinCerrar(ctx).isNotEmpty()) cierra(ctx) }
}
