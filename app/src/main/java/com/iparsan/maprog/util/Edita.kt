package com.iparsan.maprog.util

/** Cambios sobre el recorrido de una ruta: recortar, partir, unir, invertir y limpiar. No tocan la original: devuelven otra. */
object Edita {
    /** El trozo entre dos distancias del recorrido, en metros. Los extremos se calculan aunque caigan entre dos puntos. */
    fun tramo(p: List<TrackPt>, desdeM: Double, hastaM: Double): List<TrackPt> {
        if (p.size < 2) return p
        val ac = TrackMath.cumulative(p)
        val a = desdeM.coerceIn(0.0, ac.last()); val b = hastaM.coerceIn(a, ac.last())
        val out = ArrayList<TrackPt>()
        out += enDistancia(p, ac, a)
        for (i in p.indices) if (ac[i] > a + 0.5 && ac[i] < b - 0.5) out += p[i]
        out += enDistancia(p, ac, b)
        return out
    }

    /** El punto que está a [m] metros del principio, siguiendo el recorrido. */
    fun enDistancia(p: List<TrackPt>, ac: List<Double>, m: Double): TrackPt {
        val i = ac.binarySearch(m).let { if (it >= 0) it else -it - 1 }
        if (i <= 0) return p.first()
        if (i >= p.size) return p.last()
        val a = p[i - 1]; val b = p[i]; val t = if (ac[i] > ac[i - 1]) (m - ac[i - 1]) / (ac[i] - ac[i - 1]) else 0.0
        return TrackPt(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t, a.ele + (b.ele - a.ele) * t, if (a.time > 0 && b.time > 0) a.time + ((b.time - a.time) * t).toLong() else 0)
    }

    /** Una detrás de otra. Si la segunda encaja mejor al revés, se le da la vuelta. Las horas se quitan si dejan de ir en orden. */
    fun une(a: List<TrackPt>, b: List<TrackPt>): List<TrackPt> {
        if (a.isEmpty()) return b
        if (b.isEmpty()) return a
        val derecha = TrackMath.distance(a.last(), b.first()); val reves = TrackMath.distance(a.last(), b.last())
        val s = if (reves < derecha) invierte(b) else b
        val todo = a + (if (TrackMath.distance(a.last(), s.first()) < 1) s.drop(1) else s)
        return if (todo.zipWithNext().all { (x, y) -> x.time in 1..y.time }) todo else todo.map { it.copy(time = 0) }
    }

    fun invierte(p: List<TrackPt>) = p.asReversed().map { it.copy(time = 0) }

    /** Quita los saltos del GPS: puntos que se alejan y vuelven en un pico imposible. */
    fun limpia(p: List<TrackPt>): List<TrackPt> {
        if (p.size < 3) return p
        val out = ArrayList<TrackPt>(p.size); out += p.first()
        for (i in 1 until p.size - 1) {
            val a = out.last(); val b = p[i]; val c = p[i + 1]
            val pico = TrackMath.distance(a, b) + TrackMath.distance(b, c); val recto = TrackMath.distance(a, c)
            val giro = TrackMath.distance(a, b) > 25 && pico > 6 * recto + 40
            val dt = (b.time - a.time) / 1000.0
            val volando = a.time > 0 && dt > 0 && TrackMath.distance(a, b) / dt > 45
            if (!giro && !volando) out += b
        }
        out += p.last()
        return out
    }
}

/** Un kilómetro (o el último trozo) de una ruta. */
data class Parcial(val km: Int, val metros: Double, val segundos: Long, val subeM: Double, val bajaM: Double) {
    val ritmoS: Long get() = if (metros > 0) (segundos / (metros / 1000)).toLong() else 0
}

object Parciales {
    /** Tiempo y desnivel de cada kilómetro. Vacío si la ruta no tiene horas. */
    fun de(p: List<TrackPt>, cada: Double = 1000.0): List<Parcial> {
        if (p.size < 2 || p.first().time <= 0 || p.last().time <= p.first().time) return emptyList()
        val total = TrackMath.cumulative(p).last(); val out = ArrayList<Parcial>(); var d = 0.0
        while (d < total - 20) {
            val t = Edita.tramo(p, d, d + cada); val s = TrackMath.stats(t)
            out += Parcial(out.size + 1, s.distanceM, s.movingTimeS, s.elevGainM, s.elevLossM); d += cada
        }
        return out
    }
}

/** A qué altura del tiempo total se pasa por cada punto (0 a 1), contando que subiendo se tarda más. */
object Ritmo {
    fun coste(p: List<TrackPt>, ac: List<Double> = TrackMath.cumulative(p)): DoubleArray {
        val c = DoubleArray(p.size)
        for (i in 1 until p.size) { val de = p[i].ele - p[i - 1].ele; c[i] = c[i - 1] + (ac[i] - ac[i - 1]) / 4000 + (if (de > 0) de / 600 else -de / 1200) }
        return c
    }

    /** Segundos desde la salida al pasar por [m] metros, si la ruta entera dura [total]. */
    fun segundosEn(p: List<TrackPt>, ac: List<Double>, coste: DoubleArray, m: Double, total: Long): Long {
        val fin = coste.lastOrNull() ?: return 0; if (fin <= 0) return 0
        val i = ac.binarySearch(m).let { if (it >= 0) it else -it - 1 }.coerceIn(1, p.size - 1)
        val t = if (ac[i] > ac[i - 1]) ((m - ac[i - 1]) / (ac[i] - ac[i - 1])).coerceIn(0.0, 1.0) else 1.0
        return ((coste[i - 1] + (coste[i] - coste[i - 1]) * t) / fin * total).toLong()
    }
}

/** Una jornada de una ruta de varios días. */
data class Jornada(val dia: Int, val puntos: List<TrackPt>, val desdeM: Double, val hastaM: Double, val stats: TrackStats, val segundos: Long)

object Jornadas {
    /**
     * Reparte la ruta en [dias] jornadas de esfuerzo parecido: no los mismos kilómetros, sino el mismo tiempo
     * contando la subida. Si cerca del corte hay un refugio o un pueblo de [finales] (metros del recorrido), acaba allí.
     */
    fun reparte(p: List<TrackPt>, dias: Int, actividad: String, finales: List<Double> = emptyList()): List<Jornada> {
        if (p.size < 2 || dias < 1) return emptyList()
        val ac = TrackMath.cumulative(p)
        val coste = Ritmo.coste(p, ac)
        val cortes = ArrayList<Double>(); cortes += 0.0
        for (k in 1 until dias) {
            val meta = coste.last() * k / dias
            val i = coste.indexOfFirst { it >= meta }.coerceAtLeast(1)
            val t = if (coste[i] > coste[i - 1]) (meta - coste[i - 1]) / (coste[i] - coste[i - 1]) else 0.0
            val m = ac[i - 1] + (ac[i] - ac[i - 1]) * t
            val margen = ac.last() / dias * 0.22
            cortes += finales.filter { kotlin.math.abs(it - m) < margen && it > cortes.last() + 500 }.minByOrNull { kotlin.math.abs(it - m) } ?: m
        }
        cortes += ac.last()
        return cortes.zipWithNext().mapIndexed { k, (a, b) ->
            val t = Edita.tramo(p, a, b); val s = TrackMath.stats(t)
            Jornada(k + 1, t, a, b, s, Tiempo.estimado(s.distanceM, s.elevGainM, s.elevLossM, actividad))
        }
    }

    /** Días que hacen falta para no pasar de [horas] al día. */
    fun dias(p: List<TrackPt>, horas: Double, actividad: String): Int {
        val s = TrackMath.stats(p)
        return kotlin.math.ceil(Tiempo.estimado(s.distanceM, s.elevGainM, s.elevLossM, actividad) / 3600.0 / horas).toInt().coerceIn(1, 60)
    }
}

/** Un cambio de dirección que conviene avisar. [grados]: positivo a la derecha, negativo a la izquierda. */
data class Giro(val metros: Double, val lat: Double, val lon: Double, val grados: Double) {
    val texto: String get() {
        val g = kotlin.math.abs(grados); val lado = if (grados > 0) "a la derecha" else "a la izquierda"
        return when { g > 150 -> "da la vuelta $lado"; g > 100 -> "giro cerrado $lado"; g > 60 -> "gira $lado"; else -> "sigue $lado" }
    }
}

object Giros {
    private const val VENTANA = 28.0

    /**
     * Giros de una ruta a partir de su dibujo: compara hacia dónde se va 28 m antes y 28 m después de cada punto.
     * En los zigzags solo se avisa del primero: decir diez giros seguidos no ayuda a nadie.
     */
    fun de(puntos: List<TrackPt>, minimo: Double = 50.0): List<Giro> {
        val p = TrackMath.simplify(puntos, 4.0)
        if (p.size < 3) return emptyList()
        val ac = TrackMath.cumulative(p)
        val cand = ArrayList<Giro>()
        for (i in 1 until p.size - 1) {
            if (ac[i] < 15 || ac.last() - ac[i] < 25) continue
            val a = Edita.enDistancia(p, ac, ac[i] - VENTANA); val b = Edita.enDistancia(p, ac, ac[i] + VENTANA)
            var g = TrackMath.bearing(p[i].lat, p[i].lon, b.lat, b.lon) - TrackMath.bearing(a.lat, a.lon, p[i].lat, p[i].lon)
            if (g > 180) g -= 360; if (g < -180) g += 360
            if (kotlin.math.abs(g) >= minimo) cand += Giro(ac[i], p[i].lat, p[i].lon, g)
        }
        // De los que están pegados, el más marcado
        val sueltos = ArrayList<Giro>()
        for (g in cand) {
            val u = sueltos.lastOrNull()
            if (u != null && g.metros - u.metros < 2 * VENTANA) { if (kotlin.math.abs(g.grados) > kotlin.math.abs(u.grados)) sueltos[sueltos.size - 1] = g } else sueltos += g
        }
        val out = ArrayList<Giro>(); var i = 0
        while (i < sueltos.size) {
            var j = i
            while (j + 1 < sueltos.size && sueltos[j + 1].metros - sueltos[j].metros < 130 && sueltos[j + 1].grados * sueltos[j].grados < 0) j++
            out += sueltos[i]
            i = if (j - i >= 2) j + 1 else i + 1
        }
        return out
    }
}

/** Va diciendo los giros mientras se sigue una ruta: una vez al acercarse y otra al llegar si hace falta. */
class Guia(puntos: List<TrackPt>) {
    val giros = Giros.de(puntos)
    private val dichos = HashSet<Int>()

    /** Qué hay que decir al estar en [recorridoM] metros de la ruta, yendo a [velocidadKmh]. null si nada. */
    fun aviso(recorridoM: Double, velocidadKmh: Double): String? {
        // Andando se avisa a unos 40 m; en bici, con más margen
        val antes = (velocidadKmh / 3.6 * 9).coerceIn(35.0, 130.0)
        val i = giros.indexOfFirst { it.metros > recorridoM - 8 && it.metros - recorridoM <= antes }
        if (i < 0 || !dichos.add(i)) return null
        val g = giros[i]; val faltan = g.metros - recorridoM
        return if (faltan < 18) g.texto.replaceFirstChar { it.uppercase() } else "En ${(faltan / 10).toInt() * 10} metros, ${g.texto}"
    }
    /** El giro que viene, para enseñarlo en pantalla. */
    fun proximo(recorridoM: Double): Giro? = giros.firstOrNull { it.metros > recorridoM + 3 }
}
