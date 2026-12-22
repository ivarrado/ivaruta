package com.iparsan.maprog.util

import kotlin.math.exp
import kotlin.math.pow

/**
 * Altitud sobre el nivel del mar, fiable y sin saltos.
 *
 * El GPS da la altura sobre el elipsoide, que en España está unos 50 m por encima del nivel del mar que usan
 * los mapas. Aquí se corrige con la ondulación del geoide que mandan los satélites (mensajes NMEA) y se suaviza.
 * Si el móvil tiene barómetro, se usa para las subidas y bajadas (es mucho más fino que el GPS) y el GPS solo
 * va corrigiendo el nivel de fondo.
 */
class Altimetro {
    /** Metros del elipsoide sobre el nivel del mar en tu zona; null hasta que llega por NMEA. */
    var geoide: Double? = null; private set
    private var baro: Double? = null
    private var nivel: Double? = null // diferencia entre el GPS y el barómetro
    private var suave: Double? = null
    private var ultimoMs = 0L
    private var muestras = 0
    val conBarometro get() = baro != null

    fun nmea(frase: String) { geoideDe(frase)?.let { geoide = it } }

    fun presion(hPa: Float) {
        if (hPa !in 300f..1100f) return
        val h = 44330.0 * (1 - (hPa / 1013.25).pow(1 / 5.255))
        baro = baro?.let { it + (h - it) * 0.25 } ?: h
    }

    /** Llega una posición con altura. [msl]: Android ya la da sobre el nivel del mar. Devuelve la altitud corregida. */
    fun gps(altura: Double, msl: Boolean, precisionVertical: Float?, ms: Long, lat: Double, lon: Double): Double {
        val h = if (msl) altura else altura - (geoide ?: aproximado(lat, lon))
        val dt = if (ultimoMs == 0L) 0.0 else ((ms - ultimoMs) / 1000.0).coerceIn(0.0, 60.0)
        ultimoMs = ms
        muestras++
        val ruido = ((precisionVertical ?: 10f) / 10.0).coerceIn(0.5, 4.0)
        val b = baro
        if (b != null) {
            // Las primeras posiciones cuentan más; luego el nivel se ajusta muy despacio (cambios de tiempo)
            val tau = if (muestras < 15) 10.0 else 240.0 * ruido
            nivel = nivel?.let { it + (h - b - it) * (1 - exp(-dt / tau)) } ?: (h - b)
            suave = null
            return b + nivel!!
        }
        val s = suave
        suave = if (s == null || dt >= 60) h else s + (h - s) * (1 - exp(-dt / (12.0 * ruido)))
        return suave!!
    }

    /** Altitud ahora mismo (con barómetro se actualiza aunque no llegue GPS). */
    fun actual(): Double? = baro?.let { b -> nivel?.let { b + it } } ?: suave

    companion object {
        /** Ondulación del geoide en una frase GGA («…,altitud,M,ondulación,M,…»); null si no la trae. */
        fun geoideDe(frase: String): Double? {
            if (frase.length < 7 || !frase.startsWith("$") || !frase.startsWith("GGA", 3)) return null
            val p = frase.substringBefore('*').split(',')
            if (p.size < 13 || p[6] == "0" || p[9].isEmpty()) return null
            return p[11].toDoubleOrNull()?.takeIf { it in -110.0..90.0 && it != 0.0 }
        }

        /** Mientras no llega el dato bueno: en España y Portugal ronda los 50 m. Fuera de aquí no se corrige. */
        fun aproximado(lat: Double, lon: Double): Double =
            if (lat in 27.0..44.5 && lon in -19.0..4.8) 50.0 else 0.0
    }
}
