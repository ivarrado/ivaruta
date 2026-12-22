package com.iparsan.maprog.util

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/** Hora de amanecer y anochecer calculada en el móvil, sin conexión (algoritmo del Almanaque Náutico, ±2 min). */
object Sol {
    data class Dia(val amaneceMs: Long, val anocheceMs: Long)

    /** null si ese día el sol no sale o no se pone (cerca de los polos). */
    fun dia(lat: Double, lon: Double, fecha: LocalDate = LocalDate.now()): Dia? {
        val sale = evento(lat, lon, fecha, true) ?: return null
        val pone = evento(lat, lon, fecha, false) ?: return null
        return Dia(sale, pone)
    }

    fun hoy(lat: Double, lon: Double, ahoraMs: Long = System.currentTimeMillis()): Dia? =
        dia(lat, lon, java.time.Instant.ofEpochMilli(ahoraMs).atZone(ZoneId.systemDefault()).toLocalDate())

    private fun evento(lat: Double, lon: Double, f: LocalDate, sale: Boolean): Long? {
        val r = Math.PI / 180
        val lngHour = lon / 15
        val t = f.dayOfYear + ((if (sale) 6 else 18) - lngHour) / 24
        val m = 0.9856 * t - 3.289
        val l = norm(m + 1.916 * sin(m * r) + 0.020 * sin(2 * m * r) + 282.634, 360.0)
        var ra = norm(Math.atan(0.91764 * tan(l * r)) / r, 360.0)
        ra += floor(l / 90) * 90 - floor(ra / 90) * 90
        ra /= 15
        val sinDec = 0.39782 * sin(l * r)
        val cosDec = cos(asin(sinDec))
        val cosH = (cos(90.833 * r) - sinDec * sin(lat * r)) / (cosDec * cos(lat * r))
        if (cosH > 1 || cosH < -1) return null
        val h = (if (sale) 360 - acos(cosH) / r else acos(cosH) / r) / 15
        val ut = norm(h + ra - 0.06571 * t - 6.622 - lngHour, 24.0)
        // El día UTC puede no coincidir con el local en longitudes extremas: se elige el instante más cercano al mediodía solar
        val base = f.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val mediodia = base + ((12 - lngHour) * 3_600_000).toLong()
        val ms = base + (ut * 3_600_000).toLong()
        return listOf(ms - DIA, ms, ms + DIA).minByOrNull { kotlin.math.abs(it - mediodia) }
    }

    private const val DIA = 86_400_000L
    private fun norm(v: Double, max: Double) = ((v % max) + max) % max
}
