package com.iparsan.maprog

import com.iparsan.maprog.util.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.cos

/** Coordenadas a [n] metros al norte y [e] al este de un punto de Sierra Nevada. */
fun pt(n: Double, e: Double, ele: Double = 1000.0, t: Long = 0) = TrackPt(37.0 + n / 111_195.0, -3.3 + e / (111_195.0 * cos(Math.toRadians(37.0))), ele, t)

class CalculosTest {
    @Test fun `el acumulador da lo mismo que recorrer la ruta entera`() {
        val pts = (0..500).map { pt(it * 10.0, 0.0, 1000 + 100 * Math.sin(it / 20.0), it * 8000L + 1) }
        val a = Acumulador(); pts.forEach { a.add(it) }
        assertEquals(TrackMath.stats(pts), a.stats())
        assertEquals(5000.0, a.stats().distanceM, 5.0)
    }

    @Test fun `el hueco de una pausa no suma distancia ni subida`() {
        val a = Acumulador()
        a.add(pt(0.0, 0.0, 1000.0, 1000)); a.add(pt(100.0, 0.0, 1000.0, 60_000))
        a.add(pt(5000.0, 0.0, 1800.0, 3_600_000), nuevoTramo = true) // sube en coche con la grabación en pausa
        a.add(pt(5100.0, 0.0, 1800.0, 3_660_000))
        assertEquals(200.0, a.stats().distanceM, 1.0)
        assertEquals(0.0, a.stats().elevGainM, 0.1)
        assertTrue(a.stats().movingTimeS < 180)
    }

    @Test fun `el ruido del GPS no infla el desnivel`() {
        val r = java.util.Random(1)
        val llano = (0..2000).map { pt(it * 5.0, 0.0, 1000 + r.nextDouble() * 3) }
        assertTrue(TrackMath.stats(llano).elevGainM < 10)
    }

    @Test fun `simplificar conserva las curvas y quita lo que sobra`() {
        val recta = (0..1000).map { pt(it.toDouble(), 0.0) }
        val curva = (1..1000).map { pt(1000.0, it.toDouble()) }
        val s = TrackMath.simplify(recta + curva, 3.0)
        assertEquals(3, s.size)
        assertTrue(TrackMath.distance(s[1], pt(1000.0, 0.0)) < 3)
    }

    @Test fun `distancia a un tramo y no a sus puntos`() {
        val p = Segmento.proyecta(pt(50.0, 12.0).lat, pt(50.0, 12.0).lon, pt(0.0, 0.0), pt(100.0, 0.0))
        assertEquals(12.0, p.distanciaM, 0.2); assertEquals(0.5, p.t, 0.01)
    }

    @Test fun `amanecer y anochecer en Granada`() {
        // Valores de referencia calculados aparte con el algoritmo solar completo de la NOAA
        val z = ZoneId.of("Europe/Madrid")
        val d = Sol.dia(37.18, -3.6, LocalDate.of(2026, 12, 21))!!
        fun min(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(z).let { it.hour * 60 + it.minute }
        assertEquals(8 * 60 + 24.0, min(d.amaneceMs).toDouble(), 2.0)
        assertEquals(18 * 60 + 0.0, min(d.anocheceMs).toDouble(), 2.0)
        val v = Sol.dia(37.18, -3.6, LocalDate.of(2026, 6, 21))!!
        assertEquals(14.72, (v.anocheceMs - v.amaneceMs) / 3_600_000.0, 0.05)
        assertNull(Sol.dia(78.0, 15.0, LocalDate.of(2026, 6, 21)))
    }

    @Test fun `coordenadas UTM y sexagesimales`() {
        // Mulhacén: 37° 03' 12" N, 3° 18' 41" O → 30S 472 3xx, 4 100 8xx
        val u = Coordenadas.utm(37.05333, -3.31139)
        assertTrue(u, u.startsWith("30S"))
        val (x, y) = u.substring(3).trim().split(Regex("\\s+")).map { it.toDouble() }
        // Ida: distancia al meridiano central (3° O) y al ecuador, con el factor de escala 0,9996
        assertEquals(500000 - 0.31139 * 111_319.49 * cos(Math.toRadians(37.05333)) * 1.00122 * 0.9996, x, 40.0)
        assertEquals(4_100_770.0, y, 250.0)
        assertEquals("37° 03′ 12,0″ N  3° 18′ 41,0″ O", Coordenadas.sexagesimal(37.05333, -3.31139))
    }

    @Test fun `la altitud se corrige con el geoide`() {
        assertEquals(50.3, Altimetro.geoideDe("\$GNGGA,101530.00,3703.2,N,00318.7,W,1,12,0.8,2890.1,M,50.3,M,,*5A")!!, 0.01)
        assertNull(Altimetro.geoideDe("\$GNGGA,101530.00,,,,,0,00,99.9,,,,,,*5A"))
        assertNull(Altimetro.geoideDe("\$GNRMC,101530.00,A,3703.2,N,00318.7,W,,,,,,"))
        val a = Altimetro(); a.nmea("\$GNGGA,101530.00,3703.2,N,00318.7,W,1,12,0.8,2890.1,M,50.3,M,,*5A")
        assertEquals(3479.0, a.gps(3529.3, false, 5f, 1000, 37.05, -3.31), 0.1)
        assertEquals(700.0, Altimetro().gps(750.0, false, 5f, 1000, 37.18, -3.6), 0.1) // sin NMEA, valor medio de España
    }

    @Test fun `con barometro la subida es la real aunque el GPS baile`() {
        val r = java.util.Random(3); val a = Altimetro(); val ac = Acumulador()
        fun hPa(h: Double) = (1013.25 * Math.pow(1 - h / 44330.0, 5.255)).toFloat()
        for (i in 0..1800) { // una hora subiendo 300 m
            val h = 1000 + 300.0 * i / 1800
            repeat(2) { a.presion(hPa(h + r.nextGaussian() * 0.15)) }
            val e = a.gps(h + 50 + r.nextGaussian() * 8, false, 8f, i * 2000L + 1, 37.0, -3.3)
            ac.add(pt(i * 2.0, 0.0, e, i * 2000L + 1))
        }
        assertEquals(300.0, ac.stats().elevGainM, 20.0); assertTrue(ac.stats().elevLossM < 10)
    }

    @Test fun `tiempo estimado con el metodo MIDE`() {
        // 8 km y 400 m de subida: 2 h en horizontal, 1 h en vertical → 2 h 30 min
        assertEquals(2.5 * 3600, Tiempo.estimado(8000.0, 400.0, 0.0, "hiking").toDouble(), 1.0)
    }

    @Test fun `se oculta el principio y el final de lo que se publica`() {
        val pts = (0..300).map { pt(it * 10.0, 0.0, 1000.0, 1000L * it + 1) }
        val v = Privacidad.recorta(pts, 200)!!
        assertTrue(TrackMath.distance(v.first(), pts.first()) >= 199); assertTrue(TrackMath.distance(v.last(), pts.last()) >= 199)
        assertTrue(Privacidad.sinHoras(v).all { it.time == 0L })
        assertNull(Privacidad.recorta(pts.take(50), 200)) // 490 m: no se puede ocultar, así que no se publica
        assertEquals(pts, Privacidad.recorta(pts, 0))
        val casa = Wpt(pts[2].lat, pts[2].lon, name = "Casa"); val fuente = Wpt(pts[150].lat, pts[150].lon, name = "Fuente")
        assertEquals(listOf(fuente), Privacidad.waypointsVisibles(listOf(casa, fuente), pts, 200))
    }

    @Test fun `nombres de los senderos homologados`() {
        assertEquals(NombreRuta("Pitres – Soportújar", "GR 7", "Etapa 75S"), Nombres.de("GR-7. Etapa 75S. Pitres-Soportújar"))
        assertEquals(NombreRuta("Ruta del Gollizno", "PR-A 84", null), Nombres.de("PR-A-084. Ruta del Gollizno"))
        assertEquals(NombreRuta("Circular de Benalúa", "PR-A 156", null), Nombres.de("PR-A-156. Benalúa-Benalúa"))
        assertEquals(NombreRuta("Albuñuelas – Prado Lopera", "GR 7", "Etapa 79S"), Nombres.de("GR-7. Etapa 79S Albuñuelas-Prado Lopera"))
        assertEquals(NombreRuta("Cádiar – Alquería de Morayma", "PR-A 32", null), Nombres.de("PR-A-032.Cádiar-Alquería de Morayma"))
        assertEquals("Paseo por Granada", Nombres.de("Paseo por Granada").titulo)
        assertEquals("Vuelta al trabajo - tarde", Nombres.de("Vuelta al trabajo - tarde").titulo)
    }

    @Test fun `buscar sin acentos`() {
        assertEquals("%l_nj_r_n%", Nombres.patron("Lanjarón"))
        assertEquals(listOf("GR", "7", "Pitres"), Nombres.palabras("GR-7, (Pitres)%"))
    }
}
