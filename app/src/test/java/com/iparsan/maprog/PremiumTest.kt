package com.iparsan.maprog

import com.iparsan.maprog.util.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class PremiumTest {
    private val recta = (0..100).map { pt(it * 100.0, 0.0, 1000.0 + it, 1_000_000L + it * 80_000L) } // 10 km

    @Test fun `recortar, partir y volver a unir da la misma ruta`() {
        val a = Edita.tramo(recta, 0.0, 3333.0); val b = Edita.tramo(recta, 3333.0, 99_999.0)
        assertEquals(3333.0, TrackMath.stats(a).distanceM, 1.0); assertEquals(6667.0, TrackMath.stats(b).distanceM, 12.0)
        val u = Edita.une(a, b)
        assertEquals(TrackMath.stats(recta).distanceM, TrackMath.stats(u).distanceM, 0.5); assertTrue(u.zipWithNext().all { (x, y) -> y.time > x.time })
        val v = Edita.une(a, Edita.invierte(b)) // la segunda estaba al revés: se le da la vuelta
        assertEquals(TrackMath.stats(recta).distanceM, TrackMath.stats(v).distanceM, 0.5); assertTrue(v.all { it.time == 0L })
    }

    @Test fun `limpiar quita los picos y respeta la ruta`() {
        val sucia = recta.toMutableList(); sucia.add(50, pt(4950.0, 900.0, 1049.0, 1_000_000L + 49 * 80_000L + 2000))
        assertEquals(recta, Edita.limpia(sucia)); assertEquals(recta, Edita.limpia(recta))
        val zigzag = (0..20).map { pt(it * 20.0, if (it % 2 == 0) 0.0 else 60.0) }; assertEquals(zigzag, Edita.limpia(zigzag))
    }

    @Test fun `parciales por kilometro`() {
        val p = Parciales.de(recta); assertEquals(10, p.size); assertTrue(p.all { abs(it.ritmoS - 800) <= 8 })
        assertTrue(Parciales.de(recta.map { it.copy(time = 0) }).isEmpty())
    }

    @Test fun `las jornadas reparten el esfuerzo y acaban en los refugios`() {
        // 10 km llanos y 10 km subiendo 1.500 m: la segunda jornada tiene que ser más corta
        val p = (0..200).map { pt(it * 100.0, 0.0, if (it < 100) 500.0 else 500.0 + (it - 100) * 15) }
        val j = Jornadas.reparte(p, 2, "hiking"); assertEquals(2, j.size)
        assertTrue(j[0].stats.distanceM > j[1].stats.distanceM * 1.3); assertEquals(20_000.0, j.sumOf { it.stats.distanceM }, 30.0)
        val r = Jornadas.reparte(p, 2, "hiking", listOf(j[0].hastaM - 900, 3000.0)); assertEquals(j[0].hastaM - 900, r[0].hastaM, 1.0)
        assertEquals(3, Jornadas.dias(p, 3.0, "hiking"))
    }

    @Test fun `giros a derecha e izquierda, y un solo aviso por zigzag`() {
        val p = listOf(pt(0.0, 0.0), pt(300.0, 0.0), pt(300.0, 300.0), pt(600.0, 300.0))
        val g = Giros.de(p); assertEquals(2, g.size); assertEquals(90.0, g[0].grados, 2.0); assertEquals(-90.0, g[1].grados, 2.0)
        assertEquals("gira a la derecha", g[0].texto); assertEquals(300.0, g[0].metros, 2.0)
        val z = listOf(pt(-300.0, 0.0), pt(0.0, 0.0)) + (1..8).map { pt(it * 15.0, if (it % 2 == 1) 80.0 else 0.0) }
        assertTrue(Giros.de(z).size <= 2)
        assertTrue(Giros.de((0..100).map { a -> pt(500 * Math.sin(a / 60.0), 500 - 500 * Math.cos(a / 60.0)) }).isEmpty()) // una curva amplia no es un giro
    }

    @Test fun `TCX y KML son XML valido con todos los puntos`() {
        val w = listOf(Wpt(recta[50].lat, recta[50].lon, 1050.0, "Fuente <\"&>", "fountain"))
        val f = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val t = f.parse(Exporta.tcx("Ruta & más", recta, w, 7200).byteInputStream())
        assertEquals(101, t.getElementsByTagName("Trackpoint").length); assertEquals("Water", t.getElementsByTagName("PointType").item(0).textContent)
        val k = f.parse(Exporta.kml("Ruta & más", "", recta, w).byteInputStream()); assertEquals(101, k.getElementsByTagName("coordinates").item(1).textContent.trim().split(" ").size)
    }

    @Test fun `se entienden coordenadas de varias formas`() {
        val m = 37.05333 to -3.31139
        fun ok(t: String, tol: Double = 2e-5) { val r = Coordenadas.lee(t); assertNotNull(t, r); assertEquals(t, m.first, r!!.first, tol); assertEquals(t, m.second, r.second, tol) }
        ok("37.05333, -3.31139"); ok("(37,05333; -3,31139)"); ok("37.05333 -3.31139"); ok(Coordenadas.sexagesimal(m.first, m.second), 3e-5); ok(Coordenadas.utm(m.first, m.second)); ok("37º 3' 12\" N, 3º 18' 41\" W", 3e-5)
        for (t in listOf("Lanjarón", "GR 7", "12", "95.0, 3.0", "")) assertNull(t, Coordenadas.lee(t))
    }

    @Test fun `los sitios de la app se leen y se encuentran en la ruta`() {
        Sitios.prepara(java.util.zip.GZIPInputStream(java.io.File("src/main/assets/sitios.bin").inputStream()).readBytes())
        val c = Sitios.cerca(37.0535, -3.3115, 3000.0, "C"); println("SITIOS " + c.map { it.nombre to it.ele })
        assertTrue(c.any { it.ele in 3470..3485 })
        val pen = Sitios.cerca(40.85, -3.956, 200.0, "C").single(); assertEquals("Peñalara", pen.nombre); assertEquals(2428, pen.ele)
        assertEquals(TrackMath.distance(pen.lat, pen.lon, 40.8500369, -3.9560669), 0.0, 0.3)
        val ruta = listOf(TrackPt(36.93, -3.34), TrackPt(36.94, -3.32), TrackPt(36.945, -3.29)); val e = Sitios.enRuta(ruta, "FM", 300.0)
        println("EN RUTA " + e.map { "${it.sitio.nombreVisible} ${it.metros.toInt()} ${it.desvioM.toInt()}" }); assertTrue(e.isNotEmpty()); assertEquals(e.map { it.metros }.sorted(), e.map { it.metros })
    }

    @Test fun `una montana tapa lo que hay detras y no lo que sobresale`() {
        // Mundo llano a 1.000 m con una sierra de 2.000 m a 10 km al norte
        val lat = 37.0; val lon = -3.3
        val r = Relieve { la, _ -> val d = (la - lat) * 111_195; maxOf(1000.0, 2000.0 - abs(d - 10_000)) }
        fun s(km: Double, alto: Int, n: String) = Panorama.destino(lat, lon, 0.0, km * 1000).let { (a, b) -> Sitio('C', a, b, alto, n) }
        val h = Panorama.calcula(lat, lon, null, r, r, 5000.0, 60_000.0, listOf(s(10.0, 2000, "Sierra"), s(20.0, 2500, "Tapada"), s(20.0, 3600, "Alta"), Sitio('C', 37.0, -3.1, 1500, "Este")))
        assertEquals(1000.0, h.altura, 0.5)
        assertEquals(mapOf("Sierra" to true, "Tapada" to false, "Alta" to true, "Este" to true), h.cimas.associate { it.sitio.nombre to it.visible })
        assertEquals(5.6, h.linea(0.0).toDouble(), 0.2); assertTrue(h.linea(90.0) < 0.1)
        assertEquals(90.0, h.cimas.first { it.sitio.nombre == "Este" }.azimut, 0.2)
        assertEquals("NE", Panorama.cardinal(50.0)); assertEquals(20.0, Panorama.diferencia(350.0, 10.0), 0.001)
    }
}
