package com.iparsan.maprog.util

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.sinh
import kotlin.math.tan

/** Dónde colocar el mapa. El mundo mide 256·2^zoom puntos de pantalla, igual en los mapas libres que en los de Google. */
data class Vista(val lat: Double, val lon: Double, val zoom: Double)

object Encuadre {
    /** Mercator: de 0 a 1 en cada eje */
    private fun x(lon: Double) = (lon + 180) / 360
    private fun y(lat: Double) = (1 - ln(tan(PI / 4 + Math.toRadians(lat) / 2)) / PI) / 2
    private fun latDe(y: Double) = Math.toDegrees(atan(sinh(PI * (1 - 2 * y))))

    /**
     * La vista más cercana en la que caben todos los [puntos] sin que los tape nada.
     * [ancho] y [alto] son los del mapa; [arriba] y [abajo], lo que ocupan los botones y las tarjetas. Todo en dp.
     */
    fun de(puntos: List<Pair<Double, Double>>, ancho: Double, alto: Double, arriba: Double = 0.0, abajo: Double = 0.0, izquierda: Double = 34.0, derecha: Double = 72.0, zoomMax: Double = 15.5): Vista? {
        if (puntos.isEmpty() || ancho <= 0 || alto <= 0) return null
        val x0 = puntos.minOf { x(it.second) }; val x1 = puntos.maxOf { x(it.second) }
        val y0 = puntos.minOf { y(it.first) }; val y1 = puntos.maxOf { y(it.first) }
        val w = (ancho - izquierda - derecha).coerceAtLeast(60.0); val h = (alto - arriba - abajo).coerceAtLeast(60.0)
        val z = minOf(log2(w / 256 / (x1 - x0).coerceAtLeast(1e-9)), log2(h / 256 / (y1 - y0).coerceAtLeast(1e-9)), zoomMax).coerceAtLeast(4.0)
        // El centro del hueco libre no es el del mapa: abajo hay tarjetas y a la derecha, botones
        val mundo = 256 * Math.pow(2.0, z)
        return Vista(latDe((y0 + y1) / 2 + (abajo - arriba) / 2 / mundo), ((x0 + x1) / 2 + (derecha - izquierda) / 2 / mundo) * 360 - 180, z)
    }

    /** Metros que mide un dp del mapa. */
    fun metrosPorDp(lat: Double, zoom: Double) = 40_075_016.7 * cos(Math.toRadians(lat)) / (256 * Math.pow(2.0, zoom))

    /** De las [lineas], las que pasan a menos de [radioM] metros del toque, la más cercana primero. */
    fun <T> tocadas(lat: Double, lon: Double, radioM: Double, lineas: Map<T, List<TrackPt>>): List<T> {
        val kx = 111_320 * cos(Math.toRadians(lat)); val ky = 110_574.0
        return lineas.mapNotNull { (id, p) ->
            var mejor = Double.MAX_VALUE
            for (i in 1 until p.size) {
                val ax = (p[i - 1].lon - lon) * kx; val ay = (p[i - 1].lat - lat) * ky; val bx = (p[i].lon - lon) * kx; val by = (p[i].lat - lat) * ky
                val dx = bx - ax; val dy = by - ay; val l = dx * dx + dy * dy
                val t = if (l == 0.0) 0.0 else (-(ax * dx + ay * dy) / l).coerceIn(0.0, 1.0)
                mejor = minOf(mejor, hypot(ax + t * dx, ay + t * dy))
            }
            if (mejor <= radioM) id to mejor else null
        }.sortedBy { it.second }.map { it.first }
    }
}
