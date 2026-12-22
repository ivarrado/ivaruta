package com.iparsan.maprog.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

object Fmt {
    private val es = Locale("es", "ES")

    fun km(m: Double): String = when {
        m < 999.5 -> "${m.roundToInt()} m"
        m < 99_950 -> String.format(es, "%.1f km", m / 1000)
        else -> String.format(es, "%,d km", (m / 1000).roundToInt())
    }
    /** Con dos decimales, para la grabación en marcha. */
    fun kmExacto(m: Double): String = if (m < 999.5) "${m.roundToInt()} m" else String.format(es, "%.2f km", m / 1000)
    fun m(m: Double): String = String.format(es, "%,d m", m.roundToInt())
    fun speed(kmh: Double): String = String.format(es, "%.1f km/h", kmh)

    fun duration(s: Long): String {
        val h = s / 3600
        val mi = (s % 3600) / 60
        val se = s % 60
        return if (h > 0) String.format(es, "%d:%02d:%02d", h, mi, se) else String.format(es, "%02d:%02d", mi, se)
    }

    /** «2 h 05 min», «45 min». */
    fun tiempo(s: Long): String {
        val min = (s + 30) / 60
        return if (min >= 60) String.format(es, "%d h %02d min", min / 60, min % 60) else "$min min"
    }

    /** «2 h 40»: para las tarjetas, donde no cabe más. */
    fun tiempoCorto(s: Long): String { val min = (s + 30) / 60; return if (min >= 60) String.format(es, "%d h %02d", min / 60, min % 60) else "$min min" }

    /** Ritmo en minutos por kilómetro («12:30 /km»); null si no te mueves. */
    fun ritmo(segundos: Long, metros: Double): String? {
        if (metros < 50 || segundos <= 0) return null
        val spk = (segundos / (metros / 1000)).toLong()
        return if (spk > 5999) null else String.format(es, "%d:%02d /km", spk / 60, spk % 60)
    }

    /** Para leer en voz alta: «1,3 kilómetros», «80 metros». */
    fun hablado(m: Double): String {
        if (m < 995) return "${(m / 10).toInt() * 10} metros"
        val km = String.format(es, "%.1f", m / 1000).removeSuffix(",0")
        return if (km == "1") "1 kilómetro" else "$km kilómetros"
    }

    fun horaCorta(ms: Long): String = SimpleDateFormat("H:mm", es).format(Date(ms))
    fun date(ms: Long): String = SimpleDateFormat("d MMM yyyy", es).format(Date(ms))
    fun dateIso(ms: Long): String = java.time.Instant.ofEpochMilli(ms / 1000 * 1000).toString()
}
