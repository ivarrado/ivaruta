package com.iparsan.maprog.util

import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Coordenadas en los formatos que piden los servicios de emergencia. */
object Coordenadas {
    fun decimales(lat: Double, lon: Double): String = String.format(Locale.US, "%.5f, %.5f", lat, lon)

    fun sexagesimal(lat: Double, lon: Double): String = gms(lat, 'N', 'S') + "  " + gms(lon, 'E', 'O')

    private fun gms(v: Double, pos: Char, neg: Char): String {
        val total = Math.round(abs(v) * 3600 * 10)
        val g = total / 36000; val m = total % 36000 / 600; val s = total % 600 / 10.0
        return String.format(Locale("es", "ES"), "%d° %02d′ %04.1f″ %c", g, m, s, if (v >= 0) pos else neg)
    }

    /** UTM con datum WGS84 (equivale a ETRS89 en España a efectos prácticos). */
    fun utm(lat: Double, lon: Double): String {
        val zona = floor((lon + 180) / 6).toInt() + 1
        val a = 6378137.0; val f = 1 / 298.257223563; val k0 = 0.9996
        val e2 = f * (2 - f); val ep2 = e2 / (1 - e2)
        val phi = Math.toRadians(lat); val dl = Math.toRadians(lon - ((zona - 1) * 6 - 180 + 3))
        val n = a / sqrt(1 - e2 * sin(phi) * sin(phi))
        val t = tan(phi) * tan(phi); val c = ep2 * cos(phi) * cos(phi); val aa = cos(phi) * dl
        val m = a * ((1 - e2 / 4 - 3 * e2 * e2 / 64 - 5 * e2 * e2 * e2 / 256) * phi -
            (3 * e2 / 8 + 3 * e2 * e2 / 32 + 45 * e2 * e2 * e2 / 1024) * sin(2 * phi) +
            (15 * e2 * e2 / 256 + 45 * e2 * e2 * e2 / 1024) * sin(4 * phi) - (35 * e2 * e2 * e2 / 3072) * sin(6 * phi))
        val x = k0 * n * (aa + (1 - t + c) * aa * aa * aa / 6 +
            (5 - 18 * t + t * t + 72 * c - 58 * ep2) * Math.pow(aa, 5.0) / 120) + 500000
        var y = k0 * (m + n * tan(phi) * (aa * aa / 2 + (5 - t + 9 * c + 4 * c * c) * Math.pow(aa, 4.0) / 24 +
            (61 - 58 * t + t * t + 600 * c - 330 * ep2) * Math.pow(aa, 6.0) / 720))
        if (lat < 0) y += 10_000_000
        val banda = "CDEFGHJKLMNPQRSTUVWX"[((lat + 80) / 8).toInt().coerceIn(0, 19)]
        return String.format(Locale.US, "%d%c  %.0f  %.0f", zona, banda, x, y)
    }

    /** Entiende «37.0533, -3.3114», «37° 3′ 12″ N 3° 18′ 41″ O» y «30S 472315 4100770». null si no son coordenadas de la Tierra. */
    fun lee(texto: String): Pair<Double, Double>? {
        val t = texto.trim().uppercase()
        Regex("""^(\d{1,2})\s*([C-HJ-NP-X])\s+(\d{5,7})(?:[.,]\d+)?\s+(\d{6,8})(?:[.,]\d+)?$""").find(t)?.let { m ->
            val (z, b, x, y) = m.destructured; return deUtm(z.toInt(), b[0], x.toDouble(), y.toDouble())
        }
        val gms = Regex("""(\d{1,3})\s*[°º]\s*(?:(\d{1,2}(?:[.,]\d+)?)\s*['′’]\s*)?(?:(\d{1,2}(?:[.,]\d+)?)\s*(?:[\u0022″”]|''))?\s*([NSEWO])""").findAll(t).toList()
        val r = if (gms.size == 2) {
            fun num(q: String) = q.replace(',', '.').toDoubleOrNull() ?: 0.0
            fun v(m: MatchResult): Double {
                val (g, mi, se, l) = m.destructured
                val x = g.toDouble() + num(mi) / 60 + num(se) / 3600
                return if (l in "SWO") -x else x
            }
            v(gms[0]) to v(gms[1])
        } else {
            val n = Regex("""^\(?\s*(-?\d{1,3}[.,]\d+)\s*[°º]?\s*(?:[,;]\s*|\s+)(-?\d{1,3}[.,]\d+)\s*[°º]?\s*\)?$""").find(t) ?: return null
            n.groupValues[1].replace(',', '.').toDouble() to n.groupValues[2].replace(',', '.').toDouble()
        }
        return r.takeIf { it.first in -90.0..90.0 && it.second in -180.0..180.0 }
    }

    private fun deUtm(zona: Int, banda: Char, x: Double, y0: Double): Pair<Double, Double>? {
        if (zona !in 1..60) return null
        val a = 6378137.0; val f = 1 / 298.257223563; val k0 = 0.9996; val e2 = f * (2 - f); val ep2 = e2 / (1 - e2)
        val y = if (banda < 'N') y0 - 10_000_000 else y0
        val mu = y / k0 / (a * (1 - e2 / 4 - 3 * e2 * e2 / 64 - 5 * e2 * e2 * e2 / 256)); val e1 = (1 - sqrt(1 - e2)) / (1 + sqrt(1 - e2))
        val p1 = mu + (3 * e1 / 2 - 27 * e1 * e1 * e1 / 32) * sin(2 * mu) + (21 * e1 * e1 / 16 - 55 * Math.pow(e1, 4.0) / 32) * sin(4 * mu) + (151 * e1 * e1 * e1 / 96) * sin(6 * mu)
        val c = ep2 * cos(p1) * cos(p1); val t = tan(p1) * tan(p1); val n = a / sqrt(1 - e2 * sin(p1) * sin(p1)); val r = a * (1 - e2) / Math.pow(1 - e2 * sin(p1) * sin(p1), 1.5); val d = (x - 500000) / (n * k0)
        val lat = p1 - n * tan(p1) / r * (d * d / 2 - (5 + 3 * t + 10 * c - 4 * c * c - 9 * ep2) * Math.pow(d, 4.0) / 24 + (61 + 90 * t + 298 * c + 45 * t * t - 252 * ep2 - 3 * c * c) * Math.pow(d, 6.0) / 720)
        val lon = (d - (1 + 2 * t + c) * d * d * d / 6 + (5 - 2 * c + 28 * t - 3 * c * c + 8 * ep2 + 24 * t * t) * Math.pow(d, 5.0) / 120) / cos(p1)
        return Math.toDegrees(lat) to Math.toDegrees(lon) + (zona - 1) * 6 - 180 + 3
    }
}
