package com.iparsan.maprog.util

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class TrackStats(
    val distanceM: Double = 0.0,
    val elevGainM: Double = 0.0,
    val elevLossM: Double = 0.0,
    val maxEleM: Double = 0.0,
    val minEleM: Double = 0.0,
    val totalTimeS: Long = 0,
    val movingTimeS: Long = 0,
    val circular: Boolean = false,
) {
    val avgSpeedKmh: Double get() = if (movingTimeS > 0) distanceM / movingTimeS * 3.6 else 0.0
}

/**
 * Suma distancia, desnivel y tiempo punto a punto, sin volver a recorrer la ruta entera cada vez.
 * Al grabar llega un punto cada dos segundos: recalcularlo todo gastaba más batería cuanto más larga era la ruta.
 *
 * El desnivel lleva histéresis: la altura del GPS tiene mucho ruido, así que solo se cuenta una subida
 * o una bajada cuando supera [umbral] metros.
 */
class Acumulador(private val umbral: Double = 4.0) {
    private var primero: TrackPt? = null
    private var ultimo: TrackPt? = null
    private var n = 0
    private var dist = 0.0
    private var sube = 0.0
    private var baja = 0.0
    private var maxE = 0.0
    private var minE = 0.0
    private var ref = 0.0
    private var moviendoMs = 0L

    /** [nuevoTramo]: el punto llega tras una pausa. El hueco no cuenta como distancia, desnivel ni tiempo en marcha. */
    fun add(p: TrackPt, nuevoTramo: Boolean = false) {
        val a = ultimo
        if (a == null) {
            primero = p; maxE = p.ele; minE = p.ele; ref = p.ele
        } else {
            maxE = max(maxE, p.ele)
            minE = min(minE, p.ele)
            if (nuevoTramo) {
                ref = p.ele
            } else {
                val d = TrackMath.distance(a, p)
                dist += d
                // En milésimas: quitando los decimales de cada tramo se perdía hasta un segundo por punto
                val ms = p.time - a.time
                // Se considera «en movimiento» si va a más de 0,5 km/h
                if (a.time > 0 && ms in 1..600_000 && d / (ms / 1000.0) > 0.14) moviendoMs += ms
                val diff = p.ele - ref
                if (diff >= umbral) { sube += diff; ref = p.ele }
                else if (diff <= -umbral) { baja += -diff; ref = p.ele }
            }
        }
        ultimo = p
        n++
    }

    fun stats(): TrackStats {
        val a = primero ?: return TrackStats()
        val b = ultimo ?: a
        val total = if (a.time > 0 && b.time > 0) (b.time - a.time) / 1000 else 0
        val circular = n > 10 && dist > 300 && TrackMath.distance(a, b) < 150
        return TrackStats(dist, sube, baja, maxE, minE, total, if (moviendoMs > 0) (moviendoMs + 500) / 1000 else total, circular)
    }
}

object TrackMath {
    private const val R = 6_371_000.0

    fun distance(a: TrackPt, b: TrackPt): Double = distance(a.lat, a.lon, b.lat, b.lon)

    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val h = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * R * atan2(sqrt(h), sqrt(1 - h))
    }

    /** Rumbo de un punto a otro, en grados (0 = norte, 90 = este). */
    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val a = Math.toRadians(lat1); val b = Math.toRadians(lat2); val dl = Math.toRadians(lon2 - lon1)
        val y = sin(dl) * cos(b)
        val x = cos(a) * sin(b) - sin(a) * cos(b) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    fun stats(points: List<TrackPt>, threshold: Double = 4.0): TrackStats =
        Acumulador(threshold).apply { points.forEach { add(it) } }.stats()

    /** Distancia acumulada en cada punto (para el perfil de elevación). */
    fun cumulative(points: List<TrackPt>): List<Double> {
        val out = ArrayList<Double>(points.size)
        var acc = 0.0
        points.forEachIndexed { i, p ->
            if (i > 0) acc += distance(points[i - 1], p)
            out.add(acc)
        }
        return out
    }

    /**
     * Quita los puntos que no aportan forma (Douglas-Peucker): los que se desvían del trazado
     * menos de [toleranciaM] metros. Mantiene las curvas, al contrario que quitar uno de cada varios.
     */
    fun simplify(points: List<TrackPt>, toleranciaM: Double = 3.0): List<TrackPt> {
        if (points.size < 3) return points
        val keep = BooleanArray(points.size)
        keep[0] = true; keep[points.size - 1] = true
        val pila = ArrayDeque<IntArray>()
        pila.addLast(intArrayOf(0, points.size - 1))
        while (pila.isNotEmpty()) {
            val (i, j) = pila.removeLast()
            var peor = 0.0; var idx = -1
            for (k in i + 1 until j) {
                val d = Segmento.proyecta(points[k].lat, points[k].lon, points[i], points[j]).distanciaM
                if (d > peor) { peor = d; idx = k }
            }
            if (idx > 0 && peor > toleranciaM) {
                keep[idx] = true
                pila.addLast(intArrayOf(i, idx)); pila.addLast(intArrayOf(idx, j))
            }
        }
        return points.filterIndexed { k, _ -> keep[k] }
    }

    /**
     * Pendiente suavizada (en %) en cada punto: se mide en una ventana de unos 100 m para que el
     * ruido de la altitud no pinte paredes donde no las hay.
     */
    fun slopes(points: List<TrackPt>, cum: List<Double>, ventanaM: Double = 100.0): List<Double> {
        var a = 0; var b = 0
        return points.indices.map { i ->
            while (cum[i] - cum[a] > ventanaM / 2 && a < i) a++
            while (b < points.size - 1 && cum[b] - cum[i] < ventanaM / 2) b++
            val d = cum[b] - cum[a]
            if (d < 10) 0.0 else (points[b].ele - points[a].ele) / d * 100
        }
    }

    /**
     * Puntuación de Ivaruta (0–100), fórmula propia:
     * premia rutas bien documentadas (descripción, fotos, waypoints) y valoradas por la comunidad.
     */
    fun trailRank(descriptionLen: Int, photos: Int, waypoints: Int, claps: Int, comments: Int): Int {
        var r = 10
        r += when { descriptionLen > 300 -> 12; descriptionLen > 80 -> 8; descriptionLen > 0 -> 3; else -> 0 }
        r += min(photos, 5) * 3
        r += min(waypoints, 5) * 2
        r += min(claps * 3, 30)
        r += min(comments * 4, 20)
        return r.coerceIn(0, 100)
    }
}

/** Proyección de una posición sobre el tramo recto que une dos puntos de la ruta. */
object Segmento {
    /** [t] va de 0 (en el primer punto) a 1 (en el segundo). */
    data class Proyeccion(val distanciaM: Double, val t: Double, val lat: Double, val lon: Double)

    fun proyecta(lat: Double, lon: Double, a: TrackPt, b: TrackPt): Proyeccion {
        // En tramos de pocos kilómetros la Tierra es plana a todos los efectos: se trabaja en metros
        val ky = 111_195.0
        val kx = ky * cos(Math.toRadians(lat))
        val bx = (b.lon - a.lon) * kx; val by = (b.lat - a.lat) * ky
        val px = (lon - a.lon) * kx; val py = (lat - a.lat) * ky
        val l2 = bx * bx + by * by
        val t = if (l2 == 0.0) 0.0 else ((px * bx + py * by) / l2).coerceIn(0.0, 1.0)
        return Proyeccion(hypot(px - t * bx, py - t * by), t, a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
    }
}
