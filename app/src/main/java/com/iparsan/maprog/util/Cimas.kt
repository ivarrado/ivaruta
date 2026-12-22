package com.iparsan.maprog.util

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.zip.GZIPInputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Un sitio de OpenStreetMap que va dentro de la app: cimas, fuentes, refugios… Se puede consultar sin conexión. */
data class Sitio(val tipo: Char, val lat: Double, val lon: Double, val ele: Int, val nombre: String) {
    val nombreVisible: String get() = nombre.ifEmpty { Sitios.etiqueta(tipo) }
}

/**
 * Unos ciento ochenta mil puntos de España (© colaboradores de OpenStreetMap, ODbL) en un archivo de la app.
 * Formato: por cada casilla de 0,1°, su esquina, cuántos hay y los puntos con la posición relativa (lo crea datos/sitios.py).
 */
object Sitios {
    const val CIMA = 'C'; const val FUENTE = 'F'; const val MANANTIAL = 'M'; const val REFUGIO = 'R'; const val TECHO = 'T'
    const val MIRADOR = 'V'; const val CAMPING = 'A'; const val MERENDERO = 'P'; const val CASCADA = 'W'; const val COLLADO = 'O'; const val CUEVA = 'U'
    private val nombres = mapOf(
        CIMA to "Cima", FUENTE to "Agua potable", MANANTIAL to "Manantial", REFUGIO to "Refugio", TECHO to "Refugio abierto", MIRADOR to "Mirador",
        CAMPING to "Camping", MERENDERO to "Merendero", CASCADA to "Cascada", COLLADO to "Collado", CUEVA to "Cueva",
    )
    fun etiqueta(t: Char) = nombres[t] ?: "Punto"
    /** El tipo de punto de la app con el que se dibuja en el mapa. */
    fun waypoint(t: Char) = when (t) {
        CIMA -> "summit"; FUENTE, MANANTIAL -> "fountain"; REFUGIO, TECHO -> "shelter"; MIRADOR -> "viewpoint"; CAMPING -> "camping"; MERENDERO -> "picnic"
        CASCADA -> "waterfall"; COLLADO -> "pass"; CUEVA -> "cave"; else -> "generic"
    }

    /** El archivo descomprimido ocupa 3 MB. Solo se convierten en objetos las casillas que se miran. */
    private class Datos(val b: java.nio.ByteBuffer, val donde: Map<Int, Int>)
    @Volatile private var datos: Datos? = null
    private val leidas = android.util.LruCache<Int, List<Sitio>>(400)
    private fun clave(a: Int, b: Int) = a * 10_000 + b

    suspend fun prepara(ctx: Context) = withContext(Dispatchers.IO) { if (datos == null) datos = runCatching { ctx.assets.open("sitios.bin").use { indexa(GZIPInputStream(it).readBytes()) } }.getOrNull() }
    internal fun prepara(crudo: ByteArray) { datos = indexa(crudo); leidas.evictAll() }

    private fun indexa(crudo: ByteArray): Datos {
        val b = java.nio.ByteBuffer.wrap(crudo); val n = b.int; val d = HashMap<Int, Int>(n * 2)
        repeat(n) {
            val inicio = b.position(); val k = clave(b.short.toInt(), b.short.toInt()); d[k] = inicio
            repeat(b.short.toInt() and 0xFFFF) { b.position(b.position() + 7); b.position(b.position() + 2 + (b.getShort(b.position()).toInt() and 0xFFFF)) }
        }
        return Datos(b, d)
    }

    private fun casilla(k: Int): List<Sitio> {
        val d = datos ?: return emptyList(); val pos = d.donde[k] ?: return emptyList()
        leidas.get(k)?.let { return it }
        val b = d.b.duplicate(); b.position(pos); val la = b.short / 10.0; val lo = b.short / 10.0; val n = b.short.toInt() and 0xFFFF
        fun u() = b.short.toInt() and 0xFFFF
        return List(n) {
            val t = (b.get().toInt() and 255).toChar(); val y = la + u() / 600_000.0; val x = lo + u() / 600_000.0; val e = b.short.toInt()
            val txt = ByteArray(u()); b.get(txt); Sitio(t, y, x, e, String(txt, Charsets.UTF_8))
        }.also { leidas.put(k, it) }
    }

    fun cerca(lat: Double, lon: Double, radioM: Double, tipos: String): List<Sitio> {
        val g = radioM / 111_195.0; val gx = g / cos(Math.toRadians(lat)); val out = ArrayList<Sitio>()
        var a = Math.floor((lat - g) * 10).toInt()
        while (a <= Math.floor((lat + g) * 10)) {
            var b = Math.floor((lon - gx) * 10).toInt()
            while (b <= Math.floor((lon + gx) * 10)) { casilla(clave(a, b)).forEach { if (it.tipo in tipos && TrackMath.distance(lat, lon, it.lat, it.lon) <= radioM) out += it }; b++ }
            a++
        }
        return out
    }

    /** Sitios a menos de [margenM] del recorrido, con los metros desde la salida y lo que hay que desviarse, en orden de paso. */
    fun enRuta(p: List<TrackPt>, tipos: String, margenM: Double = 120.0): List<EnRuta> {
        if (p.size < 2) return emptyList()
        val claves = HashSet<Int>()
        for (q in p) for (i in -1..1) for (j in -1..1) claves += clave(Math.floor((q.lat + i * 0.02) * 10).toInt(), Math.floor((q.lon + j * 0.02) * 10).toInt())
        val ac = TrackMath.cumulative(p); val out = ArrayList<EnRuta>()
        val sur = p.minOf { it.lat } - 0.01; val norte = p.maxOf { it.lat } + 0.01; val oeste = p.minOf { it.lon } - 0.01; val este = p.maxOf { it.lon } + 0.01
        for (k in claves) casilla(k).forEach { s ->
            if (s.tipo !in tipos || s.lat !in sur..norte || s.lon !in oeste..este) return@forEach
            var mejor = Double.MAX_VALUE; var m = 0.0
            for (i in 0 until p.size - 1) {
                // Descarte rápido antes de proyectar
                if (abs(p[i].lat - s.lat) > 0.03 && abs(p[i + 1].lat - s.lat) > 0.03) continue
                val q = Segmento.proyecta(s.lat, s.lon, p[i], p[i + 1])
                if (q.distanciaM < mejor) { mejor = q.distanciaM; m = ac[i] + (ac[i + 1] - ac[i]) * q.t }
            }
            if (mejor <= margenM) out += EnRuta(s, m, mejor)
        }
        // El mismo manantial suele estar dos veces: con nombre y sin él
        return out.sortedBy { it.metros }.fold(ArrayList()) { l, e ->
            val u = l.lastOrNull { TrackMath.distance(it.sitio.lat, it.sitio.lon, e.sitio.lat, e.sitio.lon) < 25 && waypoint(it.sitio.tipo) == waypoint(e.sitio.tipo) }
            if (u == null) l += e else if (u.sitio.nombre.isEmpty() && e.sitio.nombre.isNotEmpty()) l[l.indexOf(u)] = e
            l
        }
    }
}

data class EnRuta(val sitio: Sitio, val metros: Double, val desvioM: Double)

/** En un pueblo puede haber diez fuentes seguidas: se deja una cada [cadaM] metros de camino, mejor si tiene nombre. */
fun List<EnRuta>.sinRepetir(cadaM: Double = 400.0): List<EnRuta> {
    val out = ArrayList<EnRuta>()
    for (e in sortedBy { it.metros }) {
        val agua = e.sitio.tipo in "FM"; val i = if (agua) out.indexOfLast { it.sitio.tipo in "FM" && e.metros - it.metros < cadaM } else -1
        if (i < 0) out += e else if (out[i].sitio.nombre.isEmpty() && e.sitio.nombre.isNotEmpty()) out[i] = e
    }
    return out.sortedBy { it.metros }
}

/** Una cima en el horizonte: hacia dónde queda, a qué distancia y con qué ángulo sobre la horizontal. */
data class CimaVista(val sitio: Sitio, val distanciaM: Double, val azimut: Double, val angulo: Double, val visible: Boolean)

/**
 * Horizonte que se ve desde un punto. Las crestas se guardan por franjas de distancia, de cerca a lejos: así se
 * dibujan como en la realidad, unas sierras delante de otras.
 */
class Horizonte(val lat: Double, val lon: Double, val altura: Double, val franjas: List<FloatArray>, val limites: DoubleArray, val cimas: List<CimaVista>) {
    companion object { const val N = 1440; const val NADA = -90f }
    /** Ángulo de la línea del horizonte en un azimut. */
    fun linea(az: Double): Float { val i = (az / 360 * N).toInt().mod(N); return franjas.maxOf { it[i] } }
}

object Panorama {
    private const val R = 6_371_000.0
    /** La refracción del aire «curva» la luz: se ve un 13 % más lejos de lo que diría la curvatura de la Tierra. */
    private const val CURVA = (1 - 0.13) / (2 * R)
    val LIMITES = doubleArrayOf(400.0, 1500.0, 4000.0, 9000.0, 18_000.0, 35_000.0, 60_000.0, 100_000.0)

    fun destino(lat: Double, lon: Double, az: Double, d: Double): Pair<Double, Double> {
        val a = Math.toRadians(lat); val b = Math.toRadians(az); val e = d / R
        val la = asin(sin(a) * cos(e) + cos(a) * sin(e) * cos(b))
        return Math.toDegrees(la) to lon + Math.toDegrees(atan2(sin(b) * sin(e) * cos(a), cos(e) - sin(a) * sin(la)))
    }

    fun angulo(ojo: Double, h: Double, d: Double) = Math.toDegrees(atan2(h - ojo - d * d * CURVA, d))

    /**
     * [cerca] y [lejos]: relieve con más detalle para los primeros kilómetros y con menos para el resto.
     * [alturaM]: la del GPS, si se fía uno de ella; el ojo nunca queda por debajo del suelo.
     */
    fun calcula(lat: Double, lon: Double, alturaM: Double?, cerca: Relieve, lejos: Relieve, corteM: Double, alcanceM: Double, sitios: List<Sitio>): Horizonte {
        val suelo = cerca.altura(lat, lon) ?: lejos.altura(lat, lon) ?: alturaM ?: 0.0
        val ojo = maxOf(suelo, alturaM?.takeIf { abs(it - suelo) < 60 } ?: suelo) + 2.0
        val lim = LIMITES.filter { it < alcanceM }.toDoubleArray() + alcanceM
        val franjas = List(lim.size) { FloatArray(Horizonte.N) { Horizonte.NADA } }
        fun h(la: Double, lo: Double, d: Double) = if (d < corteM) cerca.altura(la, lo) ?: lejos.altura(la, lo) else lejos.altura(la, lo)
        val rayo = IntRange(0, Horizonte.N - 1)
        java.util.stream.IntStream.rangeClosed(rayo.first, rayo.last).parallel().forEach { i ->
            val az = i * 360.0 / Horizonte.N; var d = 40.0; var f = 0
            while (d < alcanceM) {
                while (d > lim[f]) f++
                val (la, lo) = destino(lat, lon, az, d)
                h(la, lo, d)?.let { val a = angulo(ojo, it, d).toFloat(); if (a > franjas[f][i]) franjas[f][i] = a }
                d += maxOf(25.0, d * 0.006)
            }
        }
        val vistas = sitios.mapNotNull { s ->
            val d = TrackMath.distance(lat, lon, s.lat, s.lon); if (d < 150 || d > alcanceM) return@mapNotNull null
            val dem = h(s.lat, s.lon, d); val alto = maxOf(s.ele.toDouble(), dem ?: 0.0); if (alto <= 0.0) return@mapNotNull null
            val az = TrackMath.bearing(lat, lon, s.lat, s.lon); val a = angulo(ojo, alto, d)
            // ¿Hay algo delante que la tape? El modelo redondea las cimas, así que se deja un poco de margen
            val margen = Math.toDegrees(atan2(18.0, d)) + 0.03; var tapada = false; var x = 60.0; val fin = d - maxOf(250.0, d * 0.02)
            while (x < fin && !tapada) {
                val (la, lo) = destino(lat, lon, az, x)
                h(la, lo, x)?.let { if (angulo(ojo, it, x) > a + margen) tapada = true }
                x += maxOf(30.0, x * 0.008)
            }
            CimaVista(s, d, az, a, !tapada)
        }
        return Horizonte(lat, lon, ojo - 2, franjas, lim, vistas.sortedBy { it.azimut })
    }

    /** Las cimas que caben en pantalla sin pisarse, primero las que más destacan. [grados]: ancho mínimo de cada nombre. */
    fun elige(c: List<CimaVista>, grados: Double, maximo: Int = 400): List<CimaVista> {
        val out = ArrayList<CimaVista>()
        for (v in c.filter { it.visible && it.sitio.nombre.isNotEmpty() }.sortedByDescending { importancia(it) }) {
            if (out.size >= maximo) break
            if (out.none { diferencia(it.azimut, v.azimut) < grados }) out += v
        }
        return out.sortedBy { it.azimut }
    }

    /** Destaca lo alto y lo que levanta más en el horizonte; a igualdad, lo que está más cerca. */
    private fun importancia(v: CimaVista) = v.sitio.ele / 100.0 + v.angulo * 4 - v.distanciaM / 9000.0

    fun diferencia(a: Double, b: Double): Double { val d = abs(a - b) % 360; return if (d > 180) 360 - d else d }
    fun cardinal(az: Double) = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")[Math.round(az / 45).toInt() % 8]
}
