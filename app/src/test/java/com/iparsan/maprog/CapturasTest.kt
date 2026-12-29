package com.iparsan.maprog

import android.Manifest
import android.location.Location
import android.location.LocationManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.iparsan.maprog.recording.Ajustes
import com.iparsan.maprog.recording.FollowTarget
import com.iparsan.maprog.recording.Recorder
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.ui.MainActivity
import com.iparsan.maprog.ui.components.MapLayer
import com.iparsan.maprog.ui.components.MapPrefs
import com.iparsan.maprog.util.TrackMath
import com.iparsan.maprog.util.TrackPt
import com.iparsan.maprog.util.Wpt
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Capturas de las pantallas reales de la app, con rutas, fotos y mapas de verdad. Necesita internet, así que
 * solo se ejecuta si se pide: ./gradlew testWebDebugUnitTest --tests '*CapturasTest*' -Pcapturas
 * Las imágenes quedan en app/build/capturas.
 */
@OptIn(ExperimentalTestApi::class, com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = MaprogApp::class, qualifiers = "es-rES-w392dp-h850dp-normal-long-notround-any-440dpi-keyshidden-nonav")
class CapturasTest {
    @get:Rule val pantalla = createEmptyComposeRule()
    private lateinit var escena: ActivityScenario<MainActivity>
    private val app get() = ApplicationProvider.getApplicationContext<MaprogApp>()

    @Before fun prepara() {
        Assume.assumeTrue(System.getProperty("capturas") != null)
        // Robolectric no pasa por androidx.startup
        for (c in listOf("com.russhwolf.settings.SettingsInitializer", "io.github.jan.supabase.auth.SupabaseInitializer", "io.github.jan.supabase.storage.SupabaseInitializer"))
            @Suppress("UNCHECKED_CAST") androidx.startup.AppInitializer.getInstance(app).initializeComponent(Class.forName(c) as Class<out androidx.startup.Initializer<Any>>)
        com.iparsan.maprog.ui.components.Connectivity.online.value = true
        Recorder.reset()
        Ajustes.cambia { it.copy(bienvenidaVista = true) }
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS)
        val lm = app.getSystemService(LocationManager::class.java)
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) shadowOf(lm).setLastKnownLocation(p, Location(p).apply { latitude = 37.135; longitude = -3.47; accuracy = 8f; time = System.currentTimeMillis() })
    }
    @After fun cierra() { if (::escena.isInitialized) escena.close(); Recorder.reset() }

    private fun abre() { escena = ActivityScenario.launch(MainActivity::class.java) }
    /** Deja pasar tiempo de verdad (red, mapas, fotos) mientras la app sigue dibujando. */
    private fun espera(ms: Long = 6000) { val fin = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < fin) { pantalla.waitForIdle(); shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(60)); Thread.sleep(50) } }
    private fun hasta(m: SemanticsMatcher, ms: Long = 30_000) { val fin = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < fin && pantalla.onAllNodes(m).fetchSemanticsNodes().isEmpty()) espera(200) }
    private fun foto(nombre: String) {
        // Robolectric solo dibuja al capturar, y osmdroid solo pide las teselas al dibujar: se dibuja varias veces
        repeat(3) { captureScreenRoboImage("build/capturas/$nombre.png"); espera(3500) }
        escena.onActivity { a -> fun v(x: android.view.View) { x.invalidate(); (x as? android.view.ViewGroup)?.let { g -> for (i in 0 until g.childCount) v(g.getChildAt(i)) } }; v(a.window.decorView) }
        espera(300); captureScreenRoboImage("build/capturas/$nombre.png")
    }
    private fun toca(texto: String) { pantalla.onAllNodes(hasText(texto) and hasClickAction()).onFirst().performClick(); espera(600) }

    private fun graba(id: String, nombre: String, hastaFraccion: Double = 1.0, dias: Int = 1, foto: Boolean = false): Long = runBlocking {
        val t = app.repo.loadRemote(id)!!
        val pts = densa(t.points, hastaFraccion, System.currentTimeMillis() - dias * 86_400_000L)
        val st = TrackMath.stats(pts)
        app.repo.saveRecorded(nombre, "", t.activity, 2, false, pts, if (foto) t.waypoints else emptyList(), st, st.movingTimeS + 1200)
    }
    /** Convierte los puntos separados de la ruta oficial en una caminata con un punto cada 12 m. */
    private fun densa(p: List<TrackPt>, fraccion: Double, inicio: Long): List<TrackPt> {
        val tope = TrackMath.cumulative(p).last() * fraccion; val out = ArrayList<TrackPt>(); var m = 0.0; var ms = inicio
        for ((a, b) in p.zipWithNext()) { val d = TrackMath.distance(a, b); val n = (d / 12).toInt().coerceAtLeast(1)
            for (i in 0 until n) { val f = i.toDouble() / n; if (m > tope) return out
                val sube = (b.ele - a.ele) / d.coerceAtLeast(1.0); ms += ((d / n) / (1.35 - 2.2 * sube.coerceIn(0.0, 0.35)) * 1000).toLong(); m += d / n
                out += TrackPt(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f, a.ele + (b.ele - a.ele) * f, ms) } }
        return out
    }

    private fun explora(sufijo: String) {
        abre(); hasta(hasText("Difícil", substring = true) and hasClickAction()); espera(9000); foto("explora-$sufijo")
        toca("Mapa"); espera(9000); foto("explora-mapa-$sufijo")
    }
    @Test fun explora_claro() = explora("claro")
    @Test @Config(qualifiers = "+night") fun explora_oscuro() = explora("oscuro")

    private fun mapa(): org.osmdroid.views.MapView { var m: org.osmdroid.views.MapView? = null
        escena.onActivity { a -> fun v(x: android.view.View) { if (x is org.osmdroid.views.MapView) m = x; (x as? android.view.ViewGroup)?.let { g -> for (i in 0 until g.childCount) v(g.getChildAt(i)) } }; v(a.window.decorView) }
        return m!! }
    /** Toca con el dedo el marcador del mapa cuyo título cumpla la condición (el mayor de los grupos si hay varios). */
    private fun tocaMarcador(cual: (String) -> Boolean) {
        val m = mapa(); val k = m.overlays.filterIsInstance<org.osmdroid.views.overlay.Marker>().filter { cual(it.title ?: "") && m.boundingBox.contains(it.position) }.maxBy { it.title.substringBefore(' ').toIntOrNull() ?: 0 }
        val p = m.projection.toPixels(k.position, null); val w = IntArray(2); m.getLocationInWindow(w); println("TOCA ${k.title} en ${p.x + w[0]},${p.y + w[1]}, zoom ${m.zoomLevelDouble}")
        val sube = if (k.title.endsWith(" rutas")) 0f else 60f
        pantalla.onAllNodes(isRoot()).onFirst().performTouchInput { click(androidx.compose.ui.geometry.Offset(p.x + w[0].toFloat(), p.y + w[1] - sube)) }; espera(2500)
    }
    private fun mapaTipos(sufijo: String) {
        abre(); hasta(hasText("Difícil", substring = true) and hasClickAction()); espera(3000); toca("Mapa"); espera(9000); foto("mapa-1-$sufijo")
        val grupo = Regex("\\d+ rutas"); val antes = mapa().zoomLevelDouble
        tocaMarcador { grupo.matches(it) }; espera(6000); foto("mapa-2-$sufijo")
        println("ZOOM $antes -> ${mapa().zoomLevelDouble}"); org.junit.Assert.assertTrue(mapa().zoomLevelDouble > antes + 0.5)
        org.junit.Assert.assertTrue(pantalla.onAllNodes(hasText("rutas en esta zona", substring = true)).fetchSemanticsNodes().isNotEmpty())
        toca("Ver lista"); espera(1500); foto("mapa-3-$sufijo"); toca("Ver una a una"); espera(800)
        tocaMarcador { !grupo.matches(it) && it.length > 8 }; espera(6000); foto("mapa-4-$sufijo")
    }
    @Test fun mapa_claro() = mapaTipos("claro")
    @Test @Config(qualifiers = "+night") fun mapa_oscuro() = mapaTipos("oscuro")

    @Test fun mapa_busca() {
        abre(); hasta(hasText("Difícil", substring = true) and hasClickAction()); espera(3000); toca("Mapa"); espera(8000)
        pantalla.onAllNodes(hasSetTextAction()).onFirst().performTextInput("cazorla"); espera(9000); foto("mapa-busca-1")
        val c = mapa().mapCenter; println("CENTRO ${c.latitude}, ${c.longitude}, zoom ${mapa().zoomLevelDouble}"); org.junit.Assert.assertTrue(c.latitude in 37.5..38.5 && c.longitude in -3.4..-2.4)
        pantalla.onNodeWithContentDescription("Borrar").performClick(); espera(4000); println("DESPUES ${mapa().mapCenter.latitude}")
        pantalla.onAllNodes(hasText("PR") and isToggleable()).onLast().performClick(); espera(7000); foto("mapa-busca-2")
        val m = mapa(); val caja = m.boundingBox.increaseByScale(0.5f)
        val k = m.overlays.filterIsInstance<org.osmdroid.views.overlay.Polyline>().flatMap { it.actualPoints }.first { caja.contains(it) }; val p = m.projection.toPixels(k, null)
        escena.onActivity { m.overlays.filterIsInstance<org.osmdroid.views.overlay.MapEventsOverlay>().first().onLongPress(android.view.MotionEvent.obtain(0L, 0L, 0, p.x.toFloat(), p.y.toFloat(), 0), m) }
        espera(9000); foto("mapa-busca-3")
        pantalla.onNodeWithContentDescription("Cerrar").performClick(); espera(6000); foto("mapa-busca-4")
    }

    @Test fun explora_busca() {
        abre(); hasta(hasText("Difícil", substring = true) and hasClickAction())
        toca("Filtros"); espera(1500); foto("filtros")
    }
    @Test fun busca() {
        abre(); hasta(hasText("Difícil", substring = true) and hasClickAction())
        pantalla.onAllNodes(hasSetTextAction()).onFirst().performTextInput("lanjaron"); espera(12000); foto("busca")
    }

    private fun detalle(sufijo: String) {
        // La función «tiempo» de supabase/functions, si se está ejecutando en local
        System.getenv("TIEMPO_LOCAL")?.let { com.iparsan.maprog.remote.Meteo.origen = it }
        escena = ActivityScenario.launch(android.content.Intent(app, MainActivity::class.java).setAction(android.content.Intent.ACTION_VIEW).setData(android.net.Uri.parse("https://ivaruta.app/ruta/?id=$PITRES")))
        hasta(hasText("Seguir ruta")); espera(9000); foto("detalle-$sufijo")
        pantalla.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.12f, durationMillis = 900) }; espera(6000); foto("detalle2-$sufijo")
        pantalla.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.1f, durationMillis = 900) }; espera(2500); foto("detalle3-$sufijo")
        pantalla.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.1f, durationMillis = 900) }; espera(1500); foto("detalle4-$sufijo")
    }
    @Test fun detalle_claro() = detalle("claro")
    @Test @Config(qualifiers = "+night") fun detalle_oscuro() = detalle("oscuro")

    private fun siguiendo(fraccion: Double, fueraM: Double) {
        val t = runBlocking { app.repo.loadRemote(PITRES)!! }
        val pts = densa(t.points, fraccion, 0L)
        val dura = pts.last().time; val inicio = System.currentTimeMillis() - dura
        Recorder.setActivity("hiking")
        Recorder.setFollow(FollowTarget(1, com.iparsan.maprog.util.Nombres.de(t.name).titulo, t.points, t.waypoints, t.activity)); Recorder.start(inicio)
        for (p in pts) Recorder.onLocation(p.lat, p.lon, p.ele, 6f, 1.2f, inicio + p.time, rumbo = 230.0, ahora = inicio + p.time)
        if (fueraM > 0) for (k in 1..12) { val u = pts.last(); Recorder.onLocation(u.lat - fueraM / 111_195 * k / 12, u.lon, u.ele, 6f, 1.2f, inicio + dura + k * 8000L, rumbo = 180.0, ahora = inicio + dura + k * 8000L) }
    }
    private fun graba(nombre: String, fraccion: Double = 0.62, fueraM: Double = 0.0, despues: () -> Unit = {}) {
        siguiendo(fraccion, fueraM); com.iparsan.maprog.recording.RecordingService::class.java.name
        abre(); espera(1500); if (pantalla.onAllNodes(hasText("Grabando") and hasClickAction()).fetchSemanticsNodes().isNotEmpty()) toca("Grabando"); espera(4000); foto(nombre); despues()
    }
    @Test fun graba_siguiendo() = graba("graba") { Recorder.pause(); espera(1500); foto("graba-pausa"); toca("Terminar"); espera(2500); foto("graba-guardar") }
    @Test fun graba_fuera() = graba("graba-fuera", 0.4, 90.0)
    @Test @Config(qualifiers = "+night") fun graba_oscuro() = graba("graba-oscuro")
    private fun cimas(nombre: String, lat: Double, lon: Double) {
        escena = ActivityScenario.launch(android.content.Intent(app, MainActivity::class.java).setAction("prueba.RUTA").putExtra("ruta", com.iparsan.maprog.ui.Routes.cimas(lat, lon)))
        hasta(hasText("cimas a la vista", substring = true), 90_000); espera(1500); foto(nombre)
    }
    @Test fun cimas_veleta() = cimas("cimas-1", 37.0559, -3.3658)
    @Test @Config(qualifiers = "+night") fun cimas_bubion() = cimas("cimas-2", 36.9489, -3.3560)
    @Test fun cimas_tecla() = cimas("cimas-3", 40.8500, -3.9560)
    @Test fun planificar() {
        escena = ActivityScenario.launch(android.content.Intent(app, MainActivity::class.java).setAction("prueba.RUTA").putExtra("ruta", "plan")); espera(3000)
        lateinit var vm: com.iparsan.maprog.ui.plan.PlanViewModel
        com.iparsan.maprog.ui.plan.PlanViewModel.ultimo!!.let { vm = it }
        escena.onActivity { vm.marca(36.9411, -3.3594); vm.marca(36.9489, -3.3553); vm.marca(36.9613, -3.3587) }
        val fin = System.currentTimeMillis() + 60_000; while (System.currentTimeMillis() < fin && vm.plano.tramos.size < 2) espera(300)
        println("PLAN ${vm.stats} ${vm.aviso}"); foto("plan-1")
        escena.onActivity { vm.cierra() }; while (System.currentTimeMillis() < fin && vm.plano.tramos.size < 3) espera(300)
        assert(vm.stats.circular); escena.onActivity { vm.quita(1) }; espera(9000); println("PLAN2 ${vm.plano.puntos.size} ${vm.plano.tramos.size} ${vm.stats}")
        escena.onActivity { vm.deshace(); vm.deshace(); vm.deshace(); vm.circular(36.9411, -3.3594, 12.0) }; espera(15000); println("PLAN3 ${vm.stats} ${vm.aviso}"); foto("plan-2")
    }
    @Test fun capas() { abre(); espera(2000); toca("Grabar"); espera(3000); pantalla.onAllNodes(hasContentDescription("Elegir mapa", substring = true)).onFirst().performClick(); espera(5000); foto("capas"); MapPrefs.alterna(com.iparsan.maprog.ui.components.Encima.PENDIENTES); MapPrefs.alterna(com.iparsan.maprog.ui.components.Encima.SENDEROS); espera(500)
        escena.close(); abre(); espera(1500); toca("Grabar"); espera(3000); foto("capas-puestas") }
    private fun baja(f: Float = 0.7f) { pantalla.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp(startY = height * 0.85f, endY = height * (0.85f - f), durationMillis = 900) }; espera(1200) }
    private fun abreRuta(id: String) { escena = ActivityScenario.launch(android.content.Intent(app, MainActivity::class.java).setAction(android.content.Intent.ACTION_VIEW).setData(android.net.Uri.parse("https://ivaruta.app/ruta/?id=$id"))); hasta(hasText("Seguir ruta")); espera(4000) }
    private fun va(ruta: String) { escena = ActivityScenario.launch(android.content.Intent(app, MainActivity::class.java).setAction("prueba.RUTA").putExtra("ruta", ruta)); espera(3000) }

    @Test fun herramientas() {
        abreRuta(PITRES); val l = pantalla.onAllNodes(hasScrollToNodeAction()).onFirst()
        l.performScrollToNode(hasText("Tiempo por horas")); baja(0.25f); foto("pre-1")
        toca("Tiempo por horas"); hasta(hasText("Llegada"), 25_000); espera(2000); foto("pre-tiempo"); pantalla.onAllNodes(isRoot()).onLast().performTouchInput { swipeDown(startY = height * 0.2f, endY = height * 0.99f, durationMillis = 300) }; espera(2500)
        toca("Hacerla en varios días"); espera(2500); foto("pre-jornadas"); pantalla.onAllNodes(isRoot()).onLast().performTouchInput { swipeDown(startY = height * 0.2f, endY = height * 0.99f, durationMillis = 300) }; espera(2500)
        l.performScrollToNode(hasText("En el camino")); baja(0.5f); foto("pre-camino"); l.performScrollToNode(hasText("Valoración")); baja(0.6f); foto("pre-valora")
    }
    @Test fun directo() = graba("directo-0") { pantalla.onAllNodes(hasContentDescription("Compartir dónde estoy")).onFirst().performClick(); espera(2000); foto("directo") }
    @Test fun papel() = runBlocking<Unit> {
        val t = app.repo.loadRemote(PITRES)!!; com.iparsan.maprog.util.Sitios.prepara(app); val s = com.iparsan.maprog.util.Sitios.enRuta(t.points, "FMRTVCAWOU", 130.0).filter { it.sitio.nombre.isNotEmpty() || it.sitio.tipo in "FMRT" }
        java.io.File("build/capturas").mkdirs()
        com.iparsan.maprog.util.Papel.postal(app, t).let { b -> java.io.FileOutputStream("build/capturas/postal.png").use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        com.iparsan.maprog.util.Papel.hojas(app, t, s) { i, dibuja -> val b = android.graphics.Bitmap.createBitmap(1190, 1684, android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); c.drawColor(-1); c.scale(2f, 2f); dibuja(c); java.io.FileOutputStream("build/capturas/hoja-$i.png").use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
    }
    @Test fun recorridos() { va("gr"); hasta(hasText("GR 7"), 30_000); runBlocking { val g = com.iparsan.maprog.ui.gr.Grs.todos(app).first { it.ref == "GR 240" }; g.etapas.take(5).forEach { app.repo.hechas.pon(com.iparsan.maprog.data.HechaEntity(it.id, it.name, it.ref, 1)) } }; espera(1500); foto("gr-1"); toca("GR 240"); espera(1500); foto("gr-2") }
    private fun caminos(sufijo: String) {
        va("caminos"); hasta(hasText("Camino Primitivo"), 30_000); runBlocking { com.iparsan.maprog.ui.gr.Caminos.todos(app).first { it.codigo == "ES01c" }.etapas.take(6).forEach { app.repo.hechas.pon(com.iparsan.maprog.data.HechaEntity(it.id, it.name, it.ref, 1)) } }
        espera(1500); foto("caminos-1-$sufijo"); toca("Camino Francés"); espera(1500); foto("caminos-2-$sufijo"); toca("Puente la Reina – Estella"); hasta(hasText("Seguir ruta")); espera(6000); foto("caminos-3-$sufijo"); escena.close()
        abre(); hasta(hasText("Difícil", substring = true) and hasClickAction()); espera(3000); foto("caminos-4-$sufijo"); pantalla.onAllNodes(hasText("Camino de Santiago") and hasClickAction()).onFirst().performScrollTo().performClick(); espera(7000); foto("caminos-5-$sufijo")
        toca("Mapa"); espera(9000); foto("caminos-6-$sufijo"); escena.close(); va("profile"); espera(2500); foto("caminos-7-$sufijo")
    }
    private fun version(sufijo: String) {
        com.iparsan.maprog.remote.Versiones.instalada = "2.2.0"
        com.iparsan.maprog.remote.Versiones.pide = { _, _ -> """{"version":"2.3.0","cambios":"${java.io.File("../novedades.txt").readText().trim()}"}""" }
        app.getSharedPreferences("versiones", 0).edit().clear().commit()
        abre(); hasta(hasText("Hay una versión nueva")); espera(6000); foto("version-$sufijo")
        toca("Hay una versión nueva"); espera(1500); foto("version-dialogo-$sufijo")
        escena.close(); va("ajustes"); hasta(hasText("Voz")); pantalla.onNode(hasText("Actualizar a la 2.3.0")).performScrollTo(); espera(1000); foto("version-ajustes-$sufijo")
    }
    @Test fun version_claro() = version("claro")
    @Test @Config(qualifiers = "+night") fun version_oscuro() = version("oscuro")
    /** Tu Camino a Santiago: elegir la salida, la propuesta, el mapa entero, y con dos días hechos. Usa los datos de verdad. */
    private fun miCamino(sufijo: String) {
        val m = com.iparsan.maprog.ui.gr.MiCamino; m.empieza(null); m.ponCasa(null)
        va("micamino"); hasta(hasText("Desde mi casa")); espera(1500); foto("micamino-1-salida-$sufijo")
        toca("Desde mi casa"); hasta(hasText("Esta es mi casa")); espera(5000); foto("micamino-2-casa-$sufijo")
        escena.close(); m.ponCasa(com.iparsan.maprog.ui.gr.MiCamino.Sitio(37.1870, -3.6060, com.iparsan.maprog.ui.gr.MiCamino.CASA))
        va("micamino"); hasta(hasText("Ya sabemos dónde está")); toca("Desde mi casa"); hasta(hasText("Hacer este Camino"), 40_000); espera(9000); foto("micamino-3-propuesta-$sufijo")
        pantalla.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("La app junta", substring = true, ignoreCase = true)); espera(500); pantalla.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Día a día")); espera(1500); foto("micamino-4-dias-$sufijo")
        val red = runBlocking { com.iparsan.maprog.ui.gr.RedCaminos.carga(app) }; val p = red.propone(37.1870, -3.6060).first(); m.empieza(red.plan(p, m.casa.value!!))
        runBlocking { p.jornadas.take(2).flatMap { it.trozos }.forEach { app.repo.hechas.pon(com.iparsan.maprog.data.HechaEntity(it.clave, it.etapa.name, it.etapa.ref, 0)) } }
        escena.close(); va("micamino"); hasta(hasText("Ver la etapa y seguirla"), 40_000); espera(9000); foto("micamino-5-empezado-$sufijo")
        escena.close(); va("caminos"); hasta(hasText("Tu Camino a Santiago"), 30_000); espera(1500); foto("micamino-6-lista-$sufijo")
        val id = runBlocking { m.abre(p.jornadas[0], 1, "Tu casa – ${p.jornadas[0].hasta}", m.casa.value) { println("SIN LLEGADA") } }
        println("DIA 1 guardado: " + runBlocking { app.repo.loadLocal(id)!!.let { "${it.name}, ${it.points.size} puntos, ${it.distanceM}" } })
        escena.close(); va("trail/local/$id"); espera(12000); foto("micamino-7-dia1-$sufijo")
        m.empieza(null); m.ponCasa(null)
    }
    @Test fun micamino_claro() = miCamino("claro")
    @Test @Config(qualifiers = "+night") fun micamino_oscuro() = miCamino("oscuro")
    @Test fun caminos_claro() = caminos("claro")
    @Test @Config(qualifiers = "+night") fun caminos_oscuro() = caminos("oscuro")
    @Test fun numeros() {
        graba(PITRES, "Pitres a Soportújar con el instituto", 1.0, 3); graba("9e755dc5-4d50-403e-8921-fe816d445064", "Gollizno con niebla", 1.0, 9); graba("ec50b40d-1bf1-4602-afc1-178664456ef0", "Vuelta por Padul", 1.0, 16); graba(PITRES, "Otra vez a Soportújar", 0.6, 40)
        Ajustes.cambia { it.copy(metaSemanaKm = 25) }; va("numeros"); espera(3000); foto("num-1"); baja(0.8f); baja(0.4f); foto("num-2"); val id = runBlocking { graba(PITRES, "Con parciales", 1.0, 1) }; escena.close(); va("trail/local/$id"); hasta(hasText("Seguir ruta")); espera(3000)
        val l = pantalla.onAllNodes(hasScrollToNodeAction()).onFirst(); l.performScrollToNode(hasText("Kilómetro a kilómetro")); baja(0.5f); foto("num-3"); l.performScrollToNode(hasText("Editar el recorrido")); toca("Editar el recorrido"); espera(6000); foto("num-4")
    }
    @Test fun zonas() { va("zonas"); espera(4000); foto("zonas"); escena.close(); abre(); hasta(hasText("Difícil", substring = true) and hasClickAction()); toca("Mapa"); espera(6000)
        escena.onActivity { a -> androidx.lifecycle.ViewModelProvider(a) }; pantalla.onAllNodes(hasContentDescription("Acercar", substring = true)).onFirst().let { b -> repeat(2) { b.performClick(); espera(1500) } }; foto("paso") }
    @Test fun graba_libre() { abre(); toca("Grabar"); espera(8000); foto("graba-antes") }

    @Test fun perfil() {
        graba(PITRES, "Pitres a Soportújar con el instituto", 1.0, 3); graba("9e755dc5-4d50-403e-8921-fe816d445064", "Gollizno con niebla", 1.0, 20); graba("ec50b40d-1bf1-4602-afc1-178664456ef0", "Vuelta por Padul", 1.0, 47)
        runBlocking { app.repo.loadRemote("9d9a6617-5c93-4a5d-8872-e534b6cca358")?.let { app.repo.saveRemote(it) } }
        abre(); toca("Perfil"); espera(5000); foto("perfil")
        pantalla.onAllNodes(hasContentDescription("Ajustes")).onFirst().performClick(); espera(2000); foto("ajustes")
        pantalla.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp(startY = height * 0.85f, endY = height * 0.1f, durationMillis = 900) }; espera(1500); foto("ajustes2")
    }
    @Test @Config(qualifiers = "+night") fun perfil_vacio() { abre(); toca("Perfil"); espera(3000); foto("perfil-vacio-oscuro") }
    @Test fun bienvenida() { Ajustes.cambia { it.copy(bienvenidaVista = false) }; abre(); espera(2500); foto("bienvenida1"); toca("Siguiente"); espera(1500); foto("bienvenida2"); toca("Siguiente"); espera(1500); foto("bienvenida3") }

    private companion object { const val PITRES = "044e4281-6b32-48da-8827-0b89af595fca" }
}
