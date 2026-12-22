package com.iparsan.maprog.remote

import com.iparsan.maprog.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.pow

/** Previsión de un día en el inicio de una ruta. */
@Serializable
data class DiaMeteo(
    val fecha: String,
    val min: Double,
    val max: Double,
    /** mm de lluvia en todo el día */
    val lluvia: Double,
    /** viento máximo, km/h */
    val viento: Double,
    /** código de MET Norway: clearsky, partlycloudy, rain, snow, thunder… */
    val cielo: String,
)

/** El tiempo a una hora concreta. */
data class HoraMeteo(val ms: Long, val grados: Double, val viento: Double, val lluvia: Double, val cielo: String) {
    /** Lo que se nota con el viento (fórmula de Environment Canada, la que usa AEMET). */
    val sensacion: Double get() = if (grados > 10 || viento < 4.8) grados else 13.12 + 0.6215 * grados - 11.37 * viento.pow(0.16) + 0.3965 * grados * viento.pow(0.16)
}

@Serializable
data class Prevision(
    val altitud: Double? = null, val dias: List<DiaMeteo> = emptyList(),
    /** [época en horas, grados, viento, lluvia, cielo] */
    private val horas: List<kotlinx.serialization.json.JsonArray> = emptyList(),
) {
    val porHoras: List<HoraMeteo> by lazy {
        horas.mapNotNull { a -> runCatching { val d = a.take(4).map { it.jsonPrimitive.double }; HoraMeteo((d[0] * 3_600_000).toLong(), d[1], d[2], d[3], a[4].jsonPrimitive.content) }.getOrNull() }
    }
    /** Lo previsto para ese momento, o null si todavía no se sabe. */
    fun a(ms: Long): HoraMeteo? = porHoras.minByOrNull { abs(it.ms + 1_800_000 - ms) }?.takeIf { abs(it.ms + 1_800_000 - ms) <= 3_600_000 }
}

/**
 * Previsión del tiempo de MET Norway (CC BY 4.0; permite el uso comercial).
 * No se llama a su servidor desde el móvil porque sus condiciones piden pasar por un servidor propio que guarde
 * las respuestas: lo hace la función «tiempo» de Supabase (supabase/functions/tiempo).
 */
object Meteo {
    private val http by lazy { OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build() }
    private val json = Json { ignoreUnknownKeys = true }
    /** Dirección de la función; las pruebas la cambian. */
    internal var origen = "${BuildConfig.SUPABASE_URL}/functions/v1"
    private val cache = ConcurrentHashMap<String, Pair<Long, Prevision>>()

    /** [alt]: altitud del sitio en metros, para corregir la temperatura. */
    suspend fun prevision(lat: Double, lon: Double, alt: Double? = null): Prevision? = withContext(Dispatchers.IO) {
        if (!Social.enabled) return@withContext null
        val k = String.format(Locale.US, "lat=%.2f&lon=%.2f", lat, lon) + (alt?.takeIf { it > 0 }?.let { "&alt=${(it / 100).toInt() * 100}" } ?: "")
        cache[k]?.let { (t, p) -> if (System.currentTimeMillis() - t < 3_600_000) return@withContext p }
        runCatching {
            http.newCall(
                Request.Builder().url("$origen/tiempo?$k")
                    .header("apikey", BuildConfig.SUPABASE_ANON_KEY).build(),
            ).execute().use { r ->
                if (!r.isSuccessful) null else json.decodeFromString<Prevision>(r.body?.string().orEmpty()).takeIf { it.dias.isNotEmpty() }
            }
        }.getOrNull()?.also { cache[k] = System.currentTimeMillis() to it }
    }

    fun texto(cielo: String): String {
        val c = cielo.substringBefore('_')
        return when {
            "thunder" in c -> "Tormenta"
            "snow" in c -> "Nieve"
            "sleet" in c -> "Aguanieve"
            c.startsWith("heavyrain") -> "Lluvia fuerte"
            "rain" in c -> "Lluvia"
            c == "fog" -> "Niebla"
            c == "clearsky" -> "Despejado"
            c == "fair" -> "Poco nuboso"
            c == "partlycloudy" -> "Intervalos nubosos"
            else -> "Nublado"
        }
    }
}
