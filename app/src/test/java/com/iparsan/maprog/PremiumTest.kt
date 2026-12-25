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

    @Test fun `la voz avisa de cada giro una sola vez y a tiempo`() {
        val p = listOf(pt(0.0, 0.0), pt(300.0, 0.0), pt(300.0, 300.0), pt(600.0, 300.0)); val g = Guia(p)
        val dichos = (0..840 step 4).mapNotNull { m -> g.aviso(m.toDouble(), 4.0)?.let { m to it } }
        assertEquals(2, dichos.size); assertTrue(dichos[0].first in 255..285); assertEquals("En 30 metros, gira a la derecha", dichos[0].second); assertTrue("izquierda" in dichos[1].second)
        assertTrue(Guia(p).let { b -> (0..840 step 4).first { b.aviso(it.toDouble(), 25.0) != null } } < 250) // en bici, antes
        assertEquals(600.0, g.proximo(310.0)!!.metros, 3.0)
    }

    @Test fun `la hora de paso cuenta que subiendo se tarda mas`() {
        val p = (0..200).map { pt(it * 100.0, 0.0, if (it < 100) 500.0 else 500.0 + (it - 100) * 10) }; val ac = TrackMath.cumulative(p); val c = Ritmo.coste(p, ac)
        assertEquals(0, Ritmo.segundosEn(p, ac, c, 0.0, 36_000)); assertEquals(36_000, Ritmo.segundosEn(p, ac, c, ac.last(), 36_000)); assertTrue(Ritmo.segundosEn(p, ac, c, ac.last() / 2, 36_000) < 16_000)
    }

    @Test fun `el tiempo por horas se lee y da un consejo`() {
        val h = 500_000L
        val v = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString<com.iparsan.maprog.remote.Prevision>("""{"altitud":3400,"dias":[],"horas":[[$h,-6.5,45,0,"clearsky_day"],[${h + 1},-7,62,1.5,"heavysnow"]]}""")
        assertEquals(-6.5, v.a(h * 3_600_000 + 600_000)!!.grados, 0.0); assertEquals(62.0, v.a((h + 1) * 3_600_000 + 60_000)!!.viento, 0.0); assertNull(v.a((h + 9) * 3_600_000))
        assertTrue(v.porHoras[0].sensacion < -15); assertTrue("Viento muy fuerte" in com.iparsan.maprog.ui.trail.consejo(v.porHoras)!!); assertNull(com.iparsan.maprog.ui.trail.consejo(emptyList()))
        // El servidor antiguo no manda las horas
        assertTrue(kotlinx.serialization.json.Json.decodeFromString<com.iparsan.maprog.remote.Prevision>("""{"altitud":10,"dias":[]}""").porHoras.isEmpty())
    }

    @Test fun `rutas que pasan por un sitio`() {
        Pasos.prepara(java.util.zip.GZIPInputStream(java.io.File("src/main/assets/pasos.bin").inputStream()).readBytes())
        assertTrue(Pasos.por(36.9613, -3.3587).isNotEmpty()) // Capileira: GR 7 y GR 240 cerca
        assertTrue(Pasos.por(39.5, -9.9).isEmpty()) // el Atlántico
    }

    @Test fun `los GR se agrupan con sus variantes y las etapas van en orden`() {
        fun e(n: String, km: Double) = com.iparsan.maprog.remote.EtapaGr(n, n, n.substringBefore(". "), km * 1000)
        val g = com.iparsan.maprog.ui.gr.Grs.agrupa(listOf(e("GR-7. Etapa 10. A-B", 10.0), e("GR-7. Etapa 02. C-D", 12.0), e("GR-7.9. Etapa 01. E-F", 5.0), e("GR-70. Etapa 01. X-Y", 3.0)))
        assertEquals(listOf("GR 7", "GR 70"), g.map { it.ref }); assertEquals(listOf("GR-7. Etapa 02. C-D", "GR-7. Etapa 10. A-B", "GR-7.9. Etapa 01. E-F"), g[0].etapas.map { it.name })
    }

    @Test fun `semanas, racha y marcas`() {
        val z = java.time.ZoneId.of("Europe/Madrid"); val hoy = java.time.LocalDate.of(2026, 12, 22)
        fun r(dia: String, km: Double, sube: Double = 0.0) = com.iparsan.maprog.data.TrailEntity(name = dia, createdAt = java.time.LocalDate.parse(dia).atTime(12, 0).atZone(z).toInstant().toEpochMilli(), distanceM = km * 1000, elevGainM = sube, movingTimeS = (km * 900).toLong())
        val l = listOf(r("2026-12-20", 12.0, 900.0), r("2026-12-19", 5.0), r("2026-12-10", 20.0, 100.0), r("2026-11-01", 8.0))
        val s = com.iparsan.maprog.ui.stats.Resumen.semanas(l, 12, hoy, z); assertEquals(12, s.size); assertEquals(0.0, s.last().metros, 0.0); assertEquals(17_000.0, s[10].metros, 0.0); assertEquals(2, s[10].rutas)
        assertEquals(2, com.iparsan.maprog.ui.stats.Resumen.racha(l, hoy, z)) // la semana recién empezada no la rompe
        val m = com.iparsan.maprog.ui.stats.Resumen.marcas(l); assertEquals("2026-12-10", m[0].ruta.name); assertEquals("2026-12-20", m[1].ruta.name)
    }

    @Test fun `el envio en directo lleva puntos cortos`() {
        val p = com.iparsan.maprog.remote.EnVivo.paquete(listOf(TrackPt(37.1234567891, -3.1234567891, 1200.6, 1_700_000_000_999)))
        assertEquals("[[37.123457,-3.123457,1201,1700000000]]", p.toString())
    }

    @Test fun `una zona del mapa tiene las teselas justas`() {
        val o = com.iparsan.maprog.ui.components.OfflineMaps
        val t = o.tilesCaja(37.0, -3.4, 37.1, -3.3, 16); assertTrue(t.size in 400..900); assertEquals(16, t.maxOf { org.osmdroid.util.MapTileIndex.getZoom(it) })
        assertTrue(o.tilesCaja(36.0, -7.0, 43.0, 3.0, 17).isEmpty()); assertTrue(o.tilesCaja(36.7, -4.0, 37.4, -3.0, 17).size <= 9000)
    }

    @Test fun `el encuadre deja todos los puntos a la vista y libres de las tarjetas`() {
        val p = listOf(36.95 to -3.45, 37.10 to -3.20, 36.99 to -3.60); val w = 392.0; val h = 600.0
        val v = Encuadre.de(p, w, h, 72.0, 190.0)!!
        fun y(lat: Double) = (1 - kotlin.math.ln(kotlin.math.tan(Math.PI / 4 + Math.toRadians(lat) / 2)) / Math.PI) / 2
        val m = 256 * Math.pow(2.0, v.zoom)
        val xs = p.map { w / 2 + ((it.second - v.lon) / 360) * m }; val ys = p.map { h / 2 + (y(it.first) - y(v.lat)) * m }
        assertTrue("$xs", xs.all { it in 33.9..w - 71.9 }); assertTrue("$ys", ys.all { it in 71.9..h - 189.9 })
        assertTrue(xs.max() - xs.min() > w - 107 || ys.max() - ys.min() > h - 263) // y no más lejos de lo necesario
        val uno = Encuadre.de(listOf(37.0 to -3.4, 37.0 to -3.4), w, h)!!; assertEquals(15.5, uno.zoom, 0.001); assertEquals(37.0, uno.lat, 1e-6); assertTrue(uno.lon > -3.4)
        assertNull(Encuadre.de(p, 0.0, 0.0)); assertNull(Encuadre.de(emptyList(), w, h))
    }

    @Test fun `tocar una linea elige la mas cercana`() {
        val a = listOf(pt(0.0, 0.0), pt(1000.0, 0.0)); val b = listOf(pt(0.0, 300.0), pt(1000.0, 300.0)); val t = pt(500.0, 40.0)
        assertEquals(listOf("a"), Encuadre.tocadas(t.lat, t.lon, 100.0, mapOf("b" to b, "a" to a)))
        assertEquals(listOf("a", "b"), Encuadre.tocadas(t.lat, t.lon, 500.0, mapOf("b" to b, "a" to a)))
        assertTrue(Encuadre.tocadas(t.lat, t.lon, 20.0, mapOf("a" to a)).isEmpty())
    }

    @Test fun `cada ruta tiene su tipo`() {
        fun r(origen: String, tipo: String?, ref: String?, nombre: String = "Ruta") = com.iparsan.maprog.ui.components.TipoRuta.de(com.iparsan.maprog.remote.RemoteTrail("1", name = nombre, source = origen, trailType = tipo, ref = ref)).name
        assertEquals("GR", r("fedme", "GR", "GR 7")); assertEquals("PR", r("fedme", null, "PR-A 84")); assertEquals("SL", r("fedme", null, null, "SL-A 12 Los Cahorros"))
        assertEquals("COMUNIDAD", r("user", null, null, "GR 7 a mi manera"))
        // El nombre de un Camino no se confunde con una matrícula aunque empiece igual
        assertEquals("CS", r("camino", "CS", "Camino Primitivo")); assertEquals("CS", r("camino", "CS", "Grande Ruta")); assertEquals("CS", r("camino", "CS", null, "Etapa 1. Pravia-Salas"))
        assertNull(com.iparsan.maprog.util.Nombres.tipo("Primitivo")); assertNull(com.iparsan.maprog.util.Nombres.tipo("Slavia")); assertEquals("PR", com.iparsan.maprog.util.Nombres.tipo("pr-a 84"))
    }

    @Test fun `los Caminos de Santiago se ordenan por etapas y las variantes no cuentan`() {
        fun e(codigo: String, nombre: String, m: Double, ref: String, prov: String = "Navarra") = com.iparsan.maprog.remote.EtapaCamino(codigo, nombre, ref, "camino:$codigo", m, 100.0, prov)
        val l = listOf(e("ES01c-10a", "Etapa 10. Santo Domingo de la Calzada-Belorado", 22000.0, "Camino Francés", "La Rioja"), e("ES01c-05a", "Etapa 5. Puente la Reina-Estella", 21000.0, "Camino Francés"),
            e("ES01c-05b", "Etapa 5b. Variante Luquín", 9000.0, "Camino Francés"), e("PT01a-01a", "Etapa 1. Lisboa-Alverca", 30000.0, "Caminho Português Central", "Portugal"),
            e("ES99a-01a", "Etapa 1. Aquí-Allí", 5000.0, "Camino Nuevo", "Soria"), e("FR29a-01a", "Genève-Le Puy en Velay", 5000.0, "Via Gebennensis", "Francia"))
        val c = com.iparsan.maprog.ui.gr.Caminos.agrupa(l); val f = c.first { it.codigo == "ES01c" }
        assertEquals(listOf("ES01c-05a", "ES01c-10a"), f.etapas.map { it.id }); assertEquals(43000.0, f.metros, 0.1); assertEquals(listOf("ES01c-05b"), f.variantes[5]!!.map { it.id }); assertEquals("De Puente la Reina a Belorado", f.trayecto)
        fun titulos(hechas: Set<String>) = com.iparsan.maprog.ui.gr.Caminos.apartados(c, hechas).map { it.first }
        assertEquals(listOf("Los más conocidos", "Otros por España", "Desde Francia"), titulos(emptySet())); assertEquals("Los que llevas empezados", titulos(setOf("ES99a-01a"))[0])
        val pt = c.first { it.codigo == "PT01a" }
        for ((t, a, b) in listOf(Triple("camino francés", true, false), Triple("Camino de Santiago", true, true), Triple("camino portugues", false, true), Triple("belorado", true, false), Triple("", true, true), Triple("rioja frances", true, false))) {
            assertEquals(t, a, com.iparsan.maprog.ui.gr.Caminos.coincide(f, t)); assertEquals(t, b, com.iparsan.maprog.ui.gr.Caminos.coincide(pt, t)) }
    }

    @Test fun `nombres de las etapas de un Camino`() {
        fun n(s: String) = com.iparsan.maprog.util.Nombres.de(s, "Camino Francés").let { listOf(it.titulo, it.matricula, it.etapa) }
        assertEquals(listOf("Puente la Reina – Estella", "Camino Francés", "Etapa 5"), n("Etapa 5. Puente la Reina-Estella")); assertEquals(listOf("Variante Pradela", "Camino Francés", "Etapa 25b"), n("Etapa 25b. Variante Pradela"))
        assertEquals(listOf("Bergerac – Aiguillon", "Camino Francés", null), n("Bergerac-Aiguillon")); assertEquals(listOf("camino", "santiago"), com.iparsan.maprog.util.Nombres.palabras("camino de santiago")); assertEquals(listOf("de"), com.iparsan.maprog.util.Nombres.palabras("de"))
    }

    @Test fun `los grupos del mapa no se pisan y no se pierde ninguna ruta`() {
        val r = java.util.Random(4); val p = List(300) { 36.8 + r.nextDouble() * 0.6 to -3.9 + r.nextDouble() * 1.2 }
        for (z in listOf(8.0, 9.5, 11.0)) {
            val g = com.iparsan.maprog.ui.components.agrupa(p, z, { it.first }, { it.second })
            assertEquals(p.toSet(), g.flatten().toSet()); assertEquals(300, g.sumOf { it.size })
            val c = g.map { l -> l.map { it.second }.average() to l.map { Math.toDegrees(Math.log(Math.tan(Math.PI / 4 + Math.toRadians(it.first) / 2))) }.average() }
            val dp = 256 * Math.pow(2.0, z) / 360; val pisan = c.indices.sumOf { i -> (0 until i).count { j -> Math.hypot(c[i].first - c[j].first, c[i].second - c[j].second) * dp < 30 } }
            assertTrue("$pisan a zoom $z", pisan == 0)
        }
    }
}
