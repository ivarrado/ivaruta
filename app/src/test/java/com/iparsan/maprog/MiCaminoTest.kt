package com.iparsan.maprog

import com.iparsan.maprog.remote.EtapaCamino
import com.iparsan.maprog.ui.gr.MiCamino
import com.iparsan.maprog.ui.gr.NodoRed
import com.iparsan.maprog.ui.gr.Propuesta
import com.iparsan.maprog.ui.gr.RedCaminos
import com.iparsan.maprog.util.TrackMath
import com.iparsan.maprog.util.TrackPt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** El Camino desde casa, con los datos oficiales de los Caminos mozárabes, la Vía de la Plata, Cádiz, Gran Canaria y Fisterra. */
class MiCaminoTest {
    @Serializable private class Muestra(val nodos: List<NodoRed>, val etapas: List<EtapaCamino>)
    private fun red(t: String) = Json { ignoreUnknownKeys = true }.decodeFromString<Muestra>(t).let { RedCaminos(it.nodos, it.etapas) }
    private val red by lazy { red(javaClass.getResource("/red_caminos.json")!!.readText()) }
    private fun Propuesta.empalman() = jornadas.flatMap { it.trozos }.zipWithNext().maxOf { (a, b) -> TrackMath.distance(a.linea.last(), b.linea.first()) }
    private fun Propuesta.llega() = jornadas.last().trozos.last().linea.last().let { TrackMath.distance(it.lat, it.lon, 42.8806, -8.5447) }

    @Test fun `de Granada a Santiago por el Mozarabe y la Via de la Plata`() {
        val p = red.propone(37.1765, -3.5979).first() // catedral
        assertEquals(listOf("Camino Mozárabe de Granada", "Camino Mozárabe de Málaga", "Camino Mozárabe de Córdoba", "Vía de la Plata - Camino Mozárabe"), p.caminos.map { it.first })
        assertEquals(1180.0, p.metros / 1000, 15.0); assertTrue(p.jornadas.size in 42..47); assertTrue(p.entrada.lejos < 1500); assertTrue(p.llega() < 700); assertTrue(p.empalman() < 1000)
        assertEquals("Santiago de Compostela", p.jornadas.last().hasta); assertTrue(p.jornadas.all { it.metros > 3000 })
        // Las enteras se apuntan igual que en la lista de su Camino, y tienen su ficha
        val j = p.jornadas.last(); assertNotNull(j.oficial); assertEquals(j.oficial!!.id, j.clave); assertTrue(j.hecha(setOf(j.clave))); assertFalse(j.hecha(emptySet()))
    }

    @Test fun `desde mitad de una etapa se anda lo que falta de ella`() {
        val medio = red.propone(37.1765, -3.5979).first().jornadas[11].trozos[0].linea.let { it[it.size / 2] } // entre Villaharta y Alcaracejos
        val p = red.propone(medio.lat, medio.lon).first(); val t = p.jornadas.first().trozos.first()
        assertTrue(t.de > 0); assertNull(p.jornadas.first().oficial); assertTrue("@" in p.jornadas.first().trozos.first().clave)
        assertEquals(t.metros, TrackMath.cumulative(t.linea).last(), t.metros * 0.06); assertTrue(TrackMath.distance(t.linea.first().lat, t.linea.first().lon, p.entrada.lat, p.entrada.lon) < 300)
    }

    @Test fun `el plan guardado sale igual que la propuesta`() {
        val p = red.propone(37.1765, -3.5979).first(); val plan = red.plan(p, MiCamino.Sitio(37.1765, -3.5979, MiCamino.CASA))
        assertEquals(p, red.repite(plan)); assertEquals(p.caminos, red.repite(plan.copy(etapa = "ya no existe"))!!.caminos)
    }

    @Test fun `Fisterra, Gran Canaria y Santiago`() {
        val f = red.propone(42.9050, -9.2630).first(); assertTrue(f.jornadas.all { j -> j.trozos.all { it.alReves } && j.oficial == null }); assertTrue(f.llega() < 700); assertTrue(f.metros < 100_000)
        assertTrue(f.jornadas.last().hasta.startsWith("Santiago"))
        val c = red.propone(27.7606, -15.5860).first(); assertEquals("Camino de Santiago de Gran Canaria", c.caminos.first().first); assertTrue(c.empalman() > 1_000_000); assertTrue(c.llega() < 700)
        assertTrue(red.propone(42.8806, -8.5447).isEmpty())
        // Desde Tenerife, lo que se dice que hay hasta el Camino es lo que hay hasta donde empieza
        val t = red.propone(28.4636, -16.2518).first(); val ini = t.jornadas.first().trozos.first().linea.first(); assertEquals(t.entrada.lejos, TrackMath.distance(28.4636, -16.2518, ini.lat, ini.lon), 500.0)
    }

    @Test fun `corta una linea por donde toca`() {
        val l = listOf(TrackPt(0.0, 0.0), TrackPt(0.0, 1.0), TrackPt(0.0, 2.0)); assertEquals(l, RedCaminos.corta(l, 0.0))
        val c = RedCaminos.corta(l, 0.75); assertEquals(2, c.size); assertEquals(1.5, c[0].lon, 1e-6); assertEquals(1.0, RedCaminos.corta(l, 0.5)[0].lon, 1e-6)
    }

    /** Solo si está la red entera a mano: recorre media España y dice por dónde va cada uno. */
    @Test fun `toda la red`() {
        val f = File("/tmp/red_entera.json"); assumeTrue(f.exists()); val r = red(f.readText())
        for ((n, la, lo) in listOf(Triple("Granada", 37.1765, -3.5979), Triple("Sevilla", 37.3886, -5.9823), Triple("Málaga", 36.7213, -4.4214), Triple("Madrid", 40.4168, -3.7038), Triple("Barcelona", 41.3874, 2.1686), Triple("Valencia", 39.4699, -0.3763), Triple("Bilbao", 43.2630, -2.9350), Triple("Zaragoza", 41.6488, -0.8891),
            Triple("Murcia", 37.9922, -1.1307), Triple("Pamplona", 42.8125, -1.6458), Triple("Salamanca", 40.9701, -5.6635), Triple("Cuenca", 40.0704, -2.1374), Triple("Palma", 39.5696, 2.6502), Triple("Tenerife", 28.4636, -16.2518), Triple("Lugo", 43.0121, -7.5558), Triple("Badajoz", 38.8794, -6.9707), Triple("Lisboa", 38.7223, -9.1393), Triple("Soria", 41.7640, -2.4688), Triple("Baza", 37.4906, -2.7726), Triple("Vigo", 42.2406, -8.7207))) {
            val t0 = System.nanoTime(); val ps = r.propone(la, lo)
            println("CAMINO $n (${(System.nanoTime() - t0) / 1_000_000} ms)"); for (p in ps) println("   a ${"%.1f".format(p.entrada.lejos / 1000)} km, ${"%.0f".format(p.metros / 1000)} km, ${p.jornadas.size} días, andando ${p.andando}: " + p.caminos.joinToString(" > ") { "${it.first} ${"%.0f".format(it.second / 1000)}" })
            assertTrue(n, ps.isNotEmpty() && ps.all { it.llega() < 700 }); assertTrue(n, ps.all { p -> p.jornadas.all { it.metros < 60_000 || it.enBarco || it.oficial != null } })
        }
        r.propone(37.1765, -3.5979).first().jornadas.forEachIndexed { i, j -> println("DIA ${i + 1} ${j.desde} – ${j.hasta} ${"%.1f".format(j.metros / 1000)} ${j.trozos.joinToString("+") { it.etapa.codigo.drop(7) + if (it.de > 0) "@" + it.de else "" }}") }
    }
}
