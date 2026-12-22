package com.iparsan.maprog.remote

import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.util.TrackMath
import com.iparsan.maprog.util.TrackPt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** Cómo se va de un punto a otro al planificar. */
enum class Modo(val label: String, val detalle: String, internal val perfil: String, internal val costing: String, val actividad: String) {
    SENDERO("A pie", "Prefiere senderos y caminos", "hiking-mountain", "pedestrian", "hiking"),
    BTT("BTT", "Pistas y sendas para bici de montaña", "mtb", "bicycle", "mtb"),
    CARRETERA("Bici", "Carreteras tranquilas y carriles bici", "fastbike", "bicycle", "road_bike"),
    RECTA("En línea recta", "Campo a través, sin seguir caminos", "", "", "hiking"),
}

/**
 * Traza rutas por los caminos de OpenStreetMap. Usa BRouter (software libre) y, si no responde, Valhalla en los
 * servidores de FOSSGIS. Los dos son servidores que mantiene la comunidad: con muchos usuarios habrá que montar uno propio.
 */
object Rutero {
    class SinCamino(m: String) : Exception(m)

    private val http by lazy { OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).build() }
    private val json = Json { ignoreUnknownKeys = true }
    private fun n(v: Double) = String.format(Locale.US, "%.6f", v)

    private fun pide(url: String): String {
        http.newCall(Request.Builder().url(url).header("User-Agent", MaprogApp.USER_AGENT).build()).execute().use { r ->
            val t = r.body?.string().orEmpty()
            // Saturado o caído no es lo mismo que «no hay camino»: entonces se prueba con el otro servidor
            if (r.code == 403 || r.code == 429 || r.code >= 500) throw java.io.IOException("El servidor de caminos ha respondido ${r.code}")
            if (!r.isSuccessful) throw SinCamino(t.take(200))
            return t
        }
    }

    /** Camino entre dos puntos, con altitud. En línea recta no usa la red. */
    suspend fun tramo(a: TrackPt, b: TrackPt, modo: Modo): List<TrackPt> = withContext(Dispatchers.IO) {
        if (modo == Modo.RECTA) return@withContext recta(a, b)
        try {
            try { brouter(listOf(a, b), modo) } catch (e: java.io.IOException) { valhalla(listOf(a, b), modo) }
        } catch (e: SinCamino) { throw SinCamino("No hay ningún camino que una esos dos puntos. Prueba en línea recta.") }
    }

    fun recta(a: TrackPt, b: TrackPt): List<TrackPt> {
        val k = (TrackMath.distance(a, b) / 60).toInt().coerceIn(1, 400)
        return (0..k).map { i -> TrackPt(a.lat + (b.lat - a.lat) * i / k, a.lon + (b.lon - a.lon) * i / k, a.ele + (b.ele - a.ele) * i / k) }
    }

    private fun brouter(p: List<TrackPt>, modo: Modo, extra: String = ""): List<TrackPt> {
        val ll = p.joinToString("%7C") { "${n(it.lon)},${n(it.lat)}" }
        return geojson(pide("https://brouter.de/brouter?lonlats=$ll&profile=${modo.perfil}&alternativeidx=0&format=geojson$extra"))
    }

    internal fun geojson(t: String): List<TrackPt> {
        val o = runCatching { json.parseToJsonElement(t).jsonObject }.getOrNull() ?: throw SinCamino(t.take(200))
        val c = o["features"]!!.jsonArray[0].jsonObject["geometry"]!!.jsonObject["coordinates"]!!.jsonArray
        return c.map { val x = it.jsonArray; TrackPt(x[1].jsonPrimitive.double, x[0].jsonPrimitive.double, if (x.size > 2) x[2].jsonPrimitive.double else 0.0) }
    }

    private suspend fun valhalla(p: List<TrackPt>, modo: Modo): List<TrackPt> {
        val q = """{"locations":[${p.joinToString(",") { """{"lat":${n(it.lat)},"lon":${n(it.lon)}}""" }}],"costing":"${modo.costing}","directions_type":"none"}"""
        val o = json.parseToJsonElement(pide("https://valhalla1.openstreetmap.de/route?json=" + java.net.URLEncoder.encode(q, "UTF-8"))) as JsonObject
        val forma = (o["trip"]!!.jsonObject["legs"] as JsonArray)[0].jsonObject["shape"]!!.jsonPrimitive.contentOrNull ?: throw SinCamino("sin trazado")
        return com.iparsan.maprog.util.Terreno.conAltura(polilinea(forma))
    }

    /** Formato «encoded polyline» con seis decimales. */
    internal fun polilinea(s: String): List<TrackPt> {
        val out = ArrayList<TrackPt>(); var i = 0; var la = 0; var lo = 0
        fun num(): Int { var r = 0; var k = 0; while (true) { val c = s[i++].code - 63; r = r or (c and 31 shl k); k += 5; if (c < 32) break }; return if (r and 1 != 0) (r shr 1).inv() else r shr 1 }
        while (i < s.length) { la += num(); lo += num(); out += TrackPt(la / 1e6, lo / 1e6) }
        return out
    }

    /**
     * Ruta circular de unos [km] kilómetros que sale de [a] y vuelve. El servidor pide un radio de búsqueda y no una
     * longitud: se prueba, se compara con lo pedido y se ajusta. [rumbo]: hacia dónde sale, en grados.
     */
    suspend fun circular(a: TrackPt, km: Double, rumbo: Int, modo: Modo): List<TrackPt> = withContext(Dispatchers.IO) {
        var radio = km * 1000 / 7; var mejor: List<TrackPt>? = null; var error = Double.MAX_VALUE
        for (k in 0 until 4) {
            val r = try { brouter(listOf(a), modo, "&engineMode=4&roundTripDistance=${radio.roundToInt()}&direction=${rumbo.mod(360)}") } catch (e: SinCamino) { if (mejor == null && k == 3) throw SinCamino("No sale una ruta circular desde ahí. Prueba con otra distancia u otro punto."); radio *= 0.8; continue }
            val l = TrackMath.cumulative(r).last() / 1000; val e = kotlin.math.abs(l - km) / km
            if (e < error) { error = e; mejor = r }
            if (e < 0.12) break
            radio = (radio * (if (l > 0) km / l else 2.5).coerceIn(0.35, 2.5))
        }
        mejor ?: throw SinCamino("No sale una ruta circular desde ahí. Prueba con otra distancia u otro punto.")
    }
}
