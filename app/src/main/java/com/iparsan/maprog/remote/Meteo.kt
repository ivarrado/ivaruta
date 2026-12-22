package com.iparsan.maprog.remote

import com.iparsan.maprog.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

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

@Serializable
data class Prevision(val altitud: Double? = null, val dias: List<DiaMeteo> = emptyList())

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

    suspend fun prevision(lat: Double, lon: Double): Prevision? = withContext(Dispatchers.IO) {
        if (!Social.enabled) return@withContext null
        val k = String.format(Locale.US, "lat=%.2f&lon=%.2f", lat, lon)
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
