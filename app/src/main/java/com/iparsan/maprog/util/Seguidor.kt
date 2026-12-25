package com.iparsan.maprog.util

import kotlin.math.max
import kotlin.math.min

enum class FollowEvent { OFF_ROUTE, STILL_OFF_ROUTE, BACK_ON_ROUTE, NEAR_WAYPOINT, FINISHED, WRONG_WAY }

/** Dónde estás respecto a la ruta que sigues. */
data class Avance(
    /** Metros recorridos de la ruta (no los que has andado tú) */
    val recorridoM: Double = 0.0,
    /** Punto de la ruta que tienes justo detrás */
    val indice: Int = 0,
    /** Metros que te separan del trazado */
    val desvioM: Double = 0.0,
    val fuera: Boolean = false,
    /** Has llegado a pisar la ruta al menos una vez */
    val empezada: Boolean = false,
    val terminada: Boolean = false,
    /** Punto del trazado más cercano a ti (para saber hacia dónde volver) */
    val cercanoLat: Double? = null,
    val cercanoLon: Double? = null,
    val waypoint: String? = null,
)

/**
 * Sigue tu posición sobre una ruta.
 *
 * - Mide la distancia al **trazado**, no a sus puntos. En los senderos oficiales los puntos están a unos
 *   95 m unos de otros: midiendo a los puntos, el móvil avisaba de que te habías salido yendo por el camino.
 * - Busca cerca de donde ibas. Así no se confunde donde la ruta se cruza consigo misma ni da por terminada
 *   una ruta circular nada más empezar, cuando la salida y la llegada son el mismo sitio.
 * - No avisa por un salto suelto del GPS: hacen falta [CONFIRMAR] posiciones seguidas fuera.
 */
class Seguidor(private val puntos: List<TrackPt>, private val waypoints: List<Wpt> = emptyList()) {
    val acumulada: List<Double> = TrackMath.cumulative(puntos)
    val total: Double = acumulada.lastOrNull() ?: 0.0
    private val circular = puntos.size > 2 && total > 600 && TrackMath.distance(puntos.first(), puntos.last()) < 150

    /** Subida que queda desde cada punto hasta el final, con la misma histéresis que el desnivel total. */
    private val subidaRestante: DoubleArray = DoubleArray(puntos.size).also { out ->
        if (puntos.isEmpty()) return@also
        var ref = puntos.last().ele; var acc = 0.0
        for (i in puntos.indices.reversed()) {
            val diff = ref - puntos[i].ele // recorriendo al revés, bajar es subir
            if (diff >= 4.0) { acc += diff; ref = puntos[i].ele } else if (diff <= -4.0) ref = puntos[i].ele
            out[i] = acc
        }
    }
    private val bajadaRestante: DoubleArray = DoubleArray(puntos.size).also { out ->
        if (puntos.isEmpty()) return@also
        var ref = puntos.last().ele; var acc = 0.0
        for (i in puntos.indices.reversed()) {
            val diff = puntos[i].ele - ref
            if (diff >= 4.0) { acc += diff; ref = puntos[i].ele } else if (diff <= -4.0) ref = puntos[i].ele
            out[i] = acc
        }
    }

    var avance = Avance(); private set
    private var inicioM = 0.0
    private var seguidasFuera = 0
    private var seguidasDentro = 0
    private var seguidasSalto = 0
    private var haciaAtras = 0.0
    private var avisoSentido = false
    private var ultimoAvisoMs = 0L
    private var desvioAviso = 0.0
    private val vistos = HashSet<Int>()

    fun quedaM() = max(0.0, total - avance.recorridoM)
    fun quedaSubidaM() = subidaRestante.getOrElse(avance.indice) { 0.0 }
    fun quedaBajadaM() = bajadaRestante.getOrElse(avance.indice) { 0.0 }

    private data class Cand(val i: Int, val s: Double, val p: Segmento.Proyeccion)

    /** Tramo más cercano entre dos distancias del recorrido. Con empate (±[empateM]) gana el primero. */
    private fun busca(lat: Double, lon: Double, desde: Double = 0.0, hasta: Double = Double.MAX_VALUE, empateM: Double = 0.0): Cand? {
        var mejor: Cand? = null
        for (i in 0 until puntos.size - 1) {
            if (acumulada[i + 1] < desde) continue
            if (acumulada[i] > hasta) break
            val p = Segmento.proyecta(lat, lon, puntos[i], puntos[i + 1])
            if (mejor == null || p.distanciaM < mejor.p.distanciaM - empateM) {
                mejor = Cand(i, acumulada[i] + (acumulada[i + 1] - acumulada[i]) * p.t, p)
            }
        }
        return mejor
    }

    fun posicion(lat: Double, lon: Double, precisionM: Float, limiteM: Double, ahoraMs: Long): List<FollowEvent> {
        if (puntos.size < 2) return emptyList()
        val ev = ArrayList<FollowEvent>(2)
        val a = avance

        val c: Cand = if (!a.empezada) {
            // Primera vez: el tramo más cercano; en una circular, el principio y no el final
            val cerca = busca(lat, lon)!!
            val c0 = busca(lat, lon, empateM = if (cerca.p.distanciaM < limiteM) limiteM / 2 else 0.0)!!
            // En una circular se suele aparcar junto a los últimos metros: eso no es ir por el final, es no haber empezado
            if (circular && c0.s > total - 300) busca(lat, lon, 0.0, 300.0)?.takeIf { it.p.distanciaM < max(limiteM, 150.0) } ?: c0 else c0
        } else {
            val local = busca(lat, lon, a.recorridoM - VENTANA_ATRAS, a.recorridoM + VENTANA_DELANTE)
            if (local != null && local.p.distanciaM <= limiteM) local
            else busca(lat, lon)!!.let { g ->
                // Otro tramo de la ruta está mucho más cerca: has atajado o has vuelto a ella por otro sitio
                if (local == null || g.p.distanciaM < local.p.distanciaM - 10) g else local
            }
        }

        val dentro = c.p.distanciaM <= limiteM
        // Con mala señal no se decide que te has salido: la culpa puede ser del GPS
        val fiable = precisionM <= max(limiteM, 25.0) * 1.5
        var fuera = a.fuera
        var empezada = a.empezada
        var recorrido = a.recorridoM
        var indice = a.indice

        if (dentro) {
            if (!empezada) { empezada = true; inicioM = c.s }
            // El recorrido solo salta lejos si se confirma: un salto suelto no mueve tu posición en la ruta
            val salto = a.empezada && (c.s < a.recorridoM - VENTANA_ATRAS || c.s > a.recorridoM + VENTANA_DELANTE)
            seguidasDentro++
            seguidasSalto = if (salto) seguidasSalto + 1 else 0
            if (!salto || seguidasSalto >= CONFIRMAR) {
                if (salto) { inicioM = min(inicioM, c.s); haciaAtras = 0.0; seguidasSalto = 0 }
                else if (a.empezada) {
                    val d = c.s - a.recorridoM
                    haciaAtras = if (d < 0) haciaAtras - d else max(0.0, haciaAtras - 2 * d)
                }
                recorrido = c.s; indice = c.i
            }
            seguidasFuera = 0
            if (fuera && seguidasDentro >= 2) { fuera = false; ev += FollowEvent.BACK_ON_ROUTE }
        } else if (fiable) {
            seguidasDentro = 0; seguidasSalto = 0
            seguidasFuera++
            if (!fuera && empezada && seguidasFuera >= CONFIRMAR) {
                fuera = true; ultimoAvisoMs = ahoraMs; desvioAviso = c.p.distanciaM; ev += FollowEvent.OFF_ROUTE
            } else if (fuera && c.p.distanciaM < desvioAviso - ACERCARSE_M) {
                // Ya estás volviendo: no hace falta insistir
                ultimoAvisoMs = ahoraMs; desvioAviso = c.p.distanciaM
            } else if (fuera && ahoraMs - ultimoAvisoMs >= REPETIR_MS) {
                ultimoAvisoMs = ahoraMs; desvioAviso = c.p.distanciaM; ev += FollowEvent.STILL_OFF_ROUTE
            }
        }

        // Llevas un buen rato recorriéndola al revés
        if (!avisoSentido && haciaAtras > 150) { avisoSentido = true; ev += FollowEvent.WRONG_WAY }

        var terminada = a.terminada
        if (!terminada && dentro && empezada && inicioM < total - 100 && recorrido >= total - 30) {
            terminada = true; ev += FollowEvent.FINISHED
        }

        val w = waypoints.withIndex().firstOrNull { (i, w) -> i !in vistos && TrackMath.distance(w.lat, w.lon, lat, lon) < 35 }
        if (w != null) { vistos += w.index; ev += FollowEvent.NEAR_WAYPOINT }

        avance = Avance(recorrido, indice, c.p.distanciaM, fuera, empezada, terminada, c.p.lat, c.p.lon, w?.value?.name ?: a.waypoint)
        return ev
    }

    companion object {
        const val CONFIRMAR = 3
        const val ACERCARSE_M = 15.0
        const val REPETIR_MS = 90_000L
        private const val VENTANA_ATRAS = 200.0
        private const val VENTANA_DELANTE = 500.0

        /** «delante», «a tu derecha»… según hacia dónde caminas y dónde queda la ruta. */
        fun lado(rumboTuyo: Double, rumboRuta: Double): String {
            val d = ((rumboRuta - rumboTuyo) % 360 + 360) % 360
            return when {
                d < 45 || d >= 315 -> "delante de ti"
                d < 135 -> "a tu derecha"
                d < 225 -> "detrás de ti"
                else -> "a tu izquierda"
            }
        }
    }
}

/**
 * Tiempo estimado con las velocidades del método MIDE para quien camina
 * (4 km/h en horizontal, 400 m/h subiendo y 600 m/h bajando); en bici o corriendo se escala.
 */
object Tiempo {
    /** La misma escala que los senderos homologados del servidor: kilómetros más uno por cada 100 m de subida. */
    fun dificultad(distM: Double, subeM: Double): Int { val s = distM / 1000 + subeM / 100; return when { s < 10 -> 1; s < 18 -> 2; s < 28 -> 3; s < 40 -> 4; else -> 5 } }

    fun estimado(distM: Double, subeM: Double, bajaM: Double, actividad: String): Long {
        val (kmh, factorDesnivel) = when (actividad) {
            "running", "trail_running" -> 8.5 to 2.0
            "mtb" -> 13.0 to 1.8
            "road_bike" -> 21.0 to 2.2
            "car", "moto" -> 30.0 to 20.0
            "kayak" -> 5.0 to 1.0
            "boat" -> 12.0 to 20.0
            "ski", "snowshoe", "mountaineering" -> 3.0 to 1.0
            "horse" -> 6.0 to 1.3
            else -> 4.0 to 1.0
        }
        val h = distM / 1000 / kmh
        val v = subeM / (400 * factorDesnivel) + bajaM / (600 * factorDesnivel)
        return ((max(h, v) + minOf(h, v) / 2) * 3600).toLong()
    }
}
