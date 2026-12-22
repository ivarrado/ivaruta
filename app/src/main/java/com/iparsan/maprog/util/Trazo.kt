package com.iparsan.maprog.util

import java.util.Locale
import kotlin.math.cos

/** Dibujo en miniatura de una ruta: su silueta en unas pocas coordenadas de 0 a 100, para las tarjetas. */
object Trazo {
    fun de(points: List<TrackPt>, max: Int = 48): String {
        if (points.size < 2) return ""
        val paso = maxOf(1, points.size / max)
        val p = points.filterIndexed { i, _ -> i % paso == 0 || i == points.size - 1 }
        val k = cos(Math.toRadians(points[0].lat))
        val x0 = p.minOf { it.lon } * k; val x1 = p.maxOf { it.lon } * k
        val y0 = p.minOf { it.lat }; val y1 = p.maxOf { it.lat }
        val lado = maxOf(x1 - x0, y1 - y0).takeIf { it > 0 } ?: return ""
        val ox = (lado - (x1 - x0)) / 2; val oy = (lado - (y1 - y0)) / 2
        return p.joinToString(" ") {
            String.format(Locale.US, "%.0f,%.0f", (it.lon * k - x0 + ox) / lado * 100, (y1 - it.lat + oy) / lado * 100)
        }
    }

    fun lee(s: String): List<Pair<Float, Float>> = s.split(' ').mapNotNull { q ->
        val c = q.split(','); val x = c.getOrNull(0)?.toFloatOrNull(); val y = c.getOrNull(1)?.toFloatOrNull()
        if (x == null || y == null) null else x to y
    }
}
