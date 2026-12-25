package com.iparsan.maprog

import com.iparsan.maprog.remote.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Búsquedas contra el servidor de verdad (solo lectura). Necesitan internet: ./gradlew testWebDebugUnitTest -Pred */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class BusquedaTest {
    @Before fun red() {
        Assume.assumeTrue(System.getProperty("red") != null && Social.enabled)
        @Suppress("UNCHECKED_CAST")
        androidx.startup.AppInitializer.getInstance(androidx.test.core.app.ApplicationProvider.getApplicationContext()).initializeComponent(Class.forName("com.russhwolf.settings.SettingsInitializer") as Class<out androidx.startup.Initializer<Any>>)
    }
    private fun busca(q: SearchQuery, n: Int = 200) = runBlocking { Social.pagina(q, 0, n) }

    @Test fun `el mapa solo trae lo que se ve`() {
        val r = busca(SearchQuery(bbox = doubleArrayOf(36.7, -3.9, 37.5, -3.0))).rutas
        println("RED mapa ${r.size}"); assertTrue(r.size > 20)
        assertTrue(r.all { it.startLat in 36.7..37.5 && it.startLon in -3.9..-3.0 })
    }
    @Test fun `cerca de un sitio salen todas las de alrededor`() {
        val r = busca(SearchQuery(near = Place(0, "Granada", 37.13, -3.47), radiusKm = 40, sort = Sort.NEAREST)).rutas
        println("RED cerca ${r.size}")
        val d = r.map { Social.distKm(37.13, -3.47, it.startLat, it.startLon) }
        assertEquals(d.sorted(), d); assertTrue(d.all { it <= 40 }); assertTrue(r.any { "Hortichuela-Centro" in it.name }); assertTrue(r.size > 25)
    }
    @Test fun `distancia con minimo y maximo, provincia, tipo y texto a la vez`() {
        val r = busca(SearchQuery(text = "etapa", minDistanceKm = 5, maxDistanceKm = 12, provinces = setOf("Granada", "Las Palmas"), trailKinds = setOf("GR"), maxDifficulty = 3)).rutas
        println("RED filtros ${r.size}"); assertTrue(r.isNotEmpty())
        assertTrue(r.all { it.distanceM in 5000.0..12000.0 && it.province in setOf("Granada", "Las Palmas") && it.name.startsWith("GR") && it.difficulty <= 3 })
    }
    @Test fun `sin acentos y por matricula`() {
        assertTrue(busca(SearchQuery(text = "lanjaron")).rutas.size >= 4)
        assertTrue(busca(SearchQuery(text = "GR-7 pitres")).rutas.all { it.name.startsWith("GR-7") })
        assertTrue(busca(SearchQuery(text = "zzzz")).rutas.isEmpty())
    }
    @Test fun `las paginas no repiten ni se saltan rutas`() = runBlocking {
        val a = Social.pagina(SearchQuery(), 0, 40); val b = Social.pagina(SearchQuery(), 40, 40)
        assertTrue(a.quedan); assertEquals(80, (a.rutas + b.rutas).map { it.id }.toSet().size)
    }
    @Test fun `los Caminos de Santiago se encuentran como los llama la gente`() = runBlocking {
        for (t in listOf("camino de santiago", "Camino del Norte", "camino portugues", "via de la plata", "camino de santiago sarria", "caminos de santiago francia")) {
            val r = Social.pagina(SearchQuery(text = t), 0, 40).rutas; println("RED «$t» ${r.size}: ${r.take(3).map { it.ref + " / " + it.name }}"); assertTrue(t, r.count { it.trailType == "CS" } > 2) }
        assertTrue(busca(SearchQuery(trailKinds = setOf("CS"), provinces = setOf("Portugal"))).rutas.let { l -> l.isNotEmpty() && l.all { it.province == "Portugal" } })
        val c = com.iparsan.maprog.ui.gr.Caminos.agrupa(Social.etapasCamino()); println("RED caminos ${c.size}, etapas ${c.sumOf { it.etapas.size }}"); assertEquals(70, c.size); assertTrue(c.none { it.metros < 10_000 })
    }
}
