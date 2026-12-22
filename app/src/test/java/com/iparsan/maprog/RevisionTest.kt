package com.iparsan.maprog

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.iparsan.maprog.data.Repo
import com.iparsan.maprog.recording.*
import com.iparsan.maprog.remote.EnVivo
import com.iparsan.maprog.remote.EtapaGr
import com.iparsan.maprog.remote.Modo
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.ui.gr.Gr
import com.iparsan.maprog.ui.gr.Grs
import com.iparsan.maprog.ui.plan.PlanViewModel
import com.iparsan.maprog.util.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

/** Un caso por cada fallo encontrado en la revisión de la 2.1. */
class RevisionCalculosTest {
    @get:Rule val tmp = TemporaryFolder()
    private var reloj = 0L
    private fun Seguidor.en(p: TrackPt): List<FollowEvent> { reloj += 2000; return posicion(p.lat, p.lon, 8f, 40.0, reloj) }
    private fun Seguidor.anda(a: TrackPt, b: TrackPt): List<FollowEvent> {
        val n = (TrackMath.distance(a, b) / 3).toInt().coerceAtLeast(1)
        return (0..n).flatMap { i -> en(TrackPt(a.lat + (b.lat - a.lat) * i / n, a.lon + (b.lon - a.lon) * i / n)) }
    }

    @Test fun `un error suelto del GPS no te lleva a otra parte de la ruta`() {
        // Dos tramos paralelos a 100 m: la ida y la vuelta de un valle
        val s = Seguidor(listOf(pt(0.0, 0.0), pt(1500.0, 0.0), pt(1500.0, 100.0), pt(0.0, 100.0)))
        s.anda(pt(0.0, 0.0), pt(700.0, 0.0))
        s.en(pt(700.0, 100.0))
        assertEquals(700.0, s.avance.recorridoM, 10.0)
        s.en(pt(703.0, 0.0)); assertEquals(703.0, s.avance.recorridoM, 10.0)
    }

    @Test fun `en una circular se puede aparcar junto a los ultimos metros`() {
        val v = listOf(pt(0.0, 0.0), pt(800.0, 0.0), pt(800.0, 800.0), pt(0.0, 800.0), pt(0.0, 5.0)); val s = Seguidor(v)
        s.en(pt(0.0, 60.0)); assertFalse(s.avance.empezada); assertEquals(60.0, s.avance.desvioM, 2.0)
        val ev = s.anda(pt(0.0, 60.0), v[0]) + v.zipWithNext().flatMap { (a, b) -> s.anda(a, b) }
        assertEquals(listOf(FollowEvent.FINISHED), ev)
    }

    @Test fun `el tiempo en marcha cuenta tambien las decimas`() {
        val p = (0..100).map { pt(it * 3.5, 0.0, 1000.0, 1_700_000_000_000L + it * 2_900L) }
        assertEquals(290, TrackMath.stats(p).movingTimeS)
    }

    @Test fun `una linea cortada del diario no se lleva la siguiente`() {
        val f = File(tmp.newFolder(), "en_curso.txt")
        f.writeText("H|1700000000000|hiking\nP|37.0|-3.3|1000.0|1700000002000|0\nP|37.0001|-3.3|1000.0|17000000")
        Diario(f).apply { punto(TrackPt(37.0002, -3.3, 1000.0, 1_700_000_009_000L), false); espera() }
        val s = Diario(f).lee()!!
        assertEquals(listOf(37.0, 37.0002), s.puntos.map { it.lat })
    }

    @Test fun `volver al inicio se recupera si Android cierra la app`() {
        val c = tmp.newFolder(); Recorder.reset(); Recorder.init(c); val t0 = System.currentTimeMillis() - 200_000; Recorder.start(t0)
        fun anda(r: IntProgression, k: Int) = r.forEachIndexed { i, m -> val p = pt(m * 5.0, 0.0); val t = t0 + (k + i) * 3500L; Recorder.onLocation(p.lat, p.lon, 1000.0, 6f, 1.4f, t, ahora = t) }
        anda(0..40, 0); assertTrue(Recorder.volverAlInicio()); anda(39 downTo 30, 41); Thread.sleep(400)
        val otra = tmp.newFolder(); File(c, "en_curso.txt").copyTo(File(otra, "en_curso.txt")); Recorder.init(otra)
        assertNull(Recorder.rutaPorRecuperar())
        val f = Recorder.state.value.follow!!
        // Vuelve por la ida, sin repetir lo que ya se ha desandado
        assertEquals(200.0, f.totalM, 5.0); assertTrue(TrackMath.distance(f.points.last(), pt(0.0, 0.0)) < 5); Recorder.reset()
    }

    @Test fun `un GPS con la fecha de hace veinte anos no estropea la ruta`() {
        Recorder.reset(); Recorder.init(tmp.newFolder()); val t0 = System.currentTimeMillis(); Recorder.start(t0); val atraso = 1024L * 7 * 86_400_000
        for (i in 0..20) { val p = pt(i * 5.0, 0.0); Recorder.onLocation(p.lat, p.lon, 1000.0, 6f, 1.4f, t0 + i * 3500L - atraso, ahora = t0 + i * 3500L) }
        assertEquals(t0, Recorder.state.value.points.first().time); assertEquals(70, Recorder.state.value.stats.movingTimeS); Recorder.reset()
    }

    @Test fun `una jornada de cuarenta kilometros cabe en el seguimiento en directo`() {
        val r = java.util.Random(3); val p = (0..10_000).map { pt(it * 4.0, 200 * Math.sin(it / 40.0) + r.nextGaussian() * 1.5, 1000.0, it * 3000L) }
        val enviados = p.chunked(9).sumOf { EnVivo.paquete(TrackMath.simplify(it, 4.0)).size }
        assertTrue("$enviados", enviados < 6000)
    }

    @Test fun `buscar un GR por palabras`() {
        fun gr(ref: String, prov: String) = Gr(ref, listOf(EtapaGr("1", ref, ref, 1000.0, province = prov)))
        assertTrue(Grs.coincide(gr("GR 7", "Granada"), "gr7")); assertTrue(Grs.coincide(gr("GR 7", "Granada"), "GR 7 granada")); assertTrue(Grs.coincide(gr("GR 223", "Illes Balears"), "cavalls"))
        assertFalse(Grs.coincide(gr("GR 247", "Jaén"), "GR 7")); assertTrue(Grs.coincide(gr("GR 11", "Huesca"), "pirenaica"))
    }

    @Test fun `solo se borran del servidor las fotos propias`() {
        val b = "https://x.supabase.co/storage/v1/object/public/photos/"
        assertEquals("yo/1_foto.jpg", Social.rutaDeFoto(b + "yo/1_foto.jpg", "yo")); assertNull(Social.rutaDeFoto(b + "otro/1_foto.jpg", "yo")); assertNull(Social.rutaDeFoto("https://upload.wikimedia.org/a.jpg", "yo")); assertNull(Social.rutaDeFoto(null, "yo"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class RevisionAndroidTest {
    @get:Rule val tmp = TemporaryFolder()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    @Before fun antes() { Recorder.reset(); Ajustes.init(ctx); Ajustes.cambia { Preferencias() } }
    @After fun despues() { Recorder.reset() }

    private fun gpx(cuerpo: String) = "<?xml version=\"1.0\"?><gpx version=\"1.1\" xmlns=\"http://www.topografix.com/GPX/1/1\">$cuerpo</gpx>"
    private fun lee(s: String) = Gpx.parse(s.byteInputStream())

    @Test fun `un GPX con la ruta y el track no sale dos veces`() {
        val g = lee(gpx("<rte><rtept lat='37' lon='-3'/><rtept lat='37.1' lon='-3'/></rte><trk><name>A</name><type>Mountain Biking</type><trkseg><trkpt lat='37' lon='-3'><ele>10</ele></trkpt><trkpt lat='37.01' lon='-3'><ele>20</ele></trkpt><trkpt lat='37.02' lon='-3'><ele>30</ele></trkpt></trkseg></trk>"))
        assertEquals(3, g.points.size); assertEquals("mtb", g.activity)
        assertEquals(2, lee(gpx("<rte><rtept lat='37' lon='-3'/><rtept lat='37.1' lon='-3'/></rte>")).points.size)
    }

    @Test fun `los puntos sin coordenadas se descartan`() {
        val g = lee(gpx("<trk><trkseg><trkpt lat='37' lon='-3'/><trkpt lat='0' lon='0'/><trkpt lon='-3'/><trkpt lat='370' lon='-3'/><trkpt lat='37.01' lon='-3'/></trkseg></trk>"))
        assertEquals(listOf(37.0, 37.01), g.points.map { it.lat })
    }

    @Test fun `un nombre con caracteres raros da un GPX valido`() {
        val g = lee(Gpx.write("Pico\u0001 <Alto> & \u000bFuente", "", "mtb", listOf(pt(0.0, 0.0), pt(10.0, 0.0)), emptyList()))
        assertEquals("Pico <Alto> & Fuente", g.name); assertEquals("mtb", g.activity)
    }

    private fun archivo(nombre: String, texto: String) = Uri.fromFile(File(tmp.root, nombre).apply { writeText(texto) })
    private fun ruta(n: String, este: Double, t: Long = 1_700_000_000_000L) = Gpx.write(n, "", "running", (0..200).map { pt(it * 10.0, este, 1000.0 + it, t + it * 5000L) }, listOf(Wpt(37.0, -3.3, name = "Fuente", type = "fountain")))

    @Test fun `la copia de todas las rutas se puede volver a importar sin repetir ninguna`() = runBlocking<Unit> {
        val repo = Repo(ctx)
        val a = repo.importGpx(archivo("a.gpx", ruta("Subida: al/pico", 0.0))); val b = repo.importGpx(archivo("b.gpx", ruta("Subida: al/pico", 500.0)))
        assertNotEquals(a, b); assertEquals("running", repo.trails.trail(a)!!.activity)
        repo.exportaTodo(); val zip = File(ctx.cacheDir, "exports").listFiles()!!.single { it.extension == "zip" }
        ZipFile(zip).use { z -> assertEquals(2, z.size()); assertTrue(z.entries().toList().all { it.name.endsWith(".gpx") && '/' !in it.name && ':' !in it.name }) }
        assertEquals(setOf(a, b), repo.importa(Uri.fromFile(zip)).toSet())
        repo.borra(a); val otra = repo.importa(Uri.fromFile(zip)); assertEquals(2, otra.size); assertFalse(a in otra); assertTrue(b in otra)
        assertEquals("Fuente", repo.trails.waypoints(otra.first { it != b }).single().name)
    }

    @Test fun `lo que no es un GPX se explica`() = runBlocking<Unit> {
        for ((texto, espera) in listOf("hola" to "No es un archivo GPX", gpx("<wpt lat='37' lon='-3'/>") to "ningún recorrido", "PK\u0003\u0004nada" to "ZIP"))
            try { Repo(ctx).importGpx(archivo("x.gpx", texto)); fail() } catch (e: Repo.NoImportable) { assertTrue(e.message, espera in e.message!!) }
    }

    @Test fun `las fotos que ya no son de ninguna ruta se borran`() = runBlocking<Unit> {
        val repo = Repo(ctx); val dir = File(ctx.filesDir, "photos").apply { mkdirs() }; val viejo = System.currentTimeMillis() - 3 * 86_400_000L
        fun foto(n: String, ms: Long) = File(dir, n).apply { writeText("x"); setLastModified(ms) }
        val suya = foto("suya.jpg", viejo); val suelta = foto("suelta.jpg", viejo); val grabando = foto("grabando.jpg", viejo); val hoy = foto("hoy.jpg", System.currentTimeMillis())
        repo.saveRecorded("Con foto", "", "hiking", 1, false, listOf(pt(0.0, 0.0), pt(50.0, 0.0)), listOf(Wpt(37.0, -3.3, name = "F", photo = Uri.fromFile(suya).toString())), TrackStats(), 10)
        repo.limpiaFotos(listOf(Uri.fromFile(grabando).toString()))
        assertTrue(suya.exists()); assertTrue(grabando.exists()); assertTrue(hoy.exists()); assertFalse(suelta.exists())
    }

    // ---- Servicio de grabación ----

    private fun avisos() = shadowOf(ctx.getSystemService(NotificationManager::class.java)).allNotifications.map { it.extras.getString(Notification.EXTRA_TITLE).orEmpty() to it.actions?.map { a -> a.title.toString() }.orEmpty() }
    private fun servicio(): RecordingService {
        shadowOf(ctx as android.app.Application).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        shadowOf(ctx.getSystemService(LocationManager::class.java)).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        Recorder.init(tmp.newFolder()); Recorder.start()
        return Robolectric.buildService(RecordingService::class.java, Intent()).create().startCommand(0, 1).get()
    }
    private fun RecordingService.va(norte: Double, i: Int, kmh: Double = 4.0) { val p = pt(norte, 0.0); onLocationChanged(Location(LocationManager.GPS_PROVIDER).apply { latitude = p.lat; longitude = p.lon; accuracy = 6f; speed = (kmh / 3.6).toFloat(); altitude = 1000.0; time = System.currentTimeMillis() + i * 2000L }) }

    @Test fun `avisa si echas a andar con la grabacion en pausa`() {
        val s = servicio(); (0..10).forEach { s.va(it * 5.0, it) }; Recorder.pause()
        (11..30).forEach { s.va(it * 5.0, it) }; assertTrue(avisos().none { "pausa" in it.first && it.second == listOf("Reanudar") && "sigue" in it.first })
        (31..70).forEach { s.va(it * 5.0, it) }
        assertEquals(listOf("Reanudar"), avisos().single { it.first == "La grabación sigue en pausa" }.second)
        s.onStartCommand(Intent(RecordingService.ACTION_RESUME), 0, 2); assertEquals(RecStatus.RECORDING, Recorder.state.value.status); assertTrue(avisos().none { it.first == "La grabación sigue en pausa" })
    }

    @Test fun `avisa si vuelves en coche sin parar la grabacion`() {
        val s = servicio(); (0..10).forEach { s.va(it * 5.0, it) }
        (0..12).forEach { s.va(100 + it * 40.0, 11 + it, 72.0) }; assertTrue(avisos().none { it.first == "¿Vas en coche?" })
        (13..25).forEach { s.va(100 + it * 40.0, 11 + it, 72.0) }; assertEquals(listOf("Pausar"), avisos().single { it.first == "¿Vas en coche?" }.second)
    }

    @Test fun `el servicio mantiene despierto el movil solo mientras graba`() {
        servicio(); val pm = org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock(); assertTrue(pm.isHeld)
        Recorder.pause(); shadowOf(android.os.Looper.getMainLooper()).idle(); assertFalse(pm.isHeld)
        Recorder.resume(); shadowOf(android.os.Looper.getMainLooper()).idle(); assertTrue(pm.isHeld)
    }

    @Test fun `borrar el plano para tambien lo que estaba en cola`() {
        val vm = PlanViewModel(ctx as android.app.Application); vm.modo = Modo.RECTA
        vm.marca(37.0, -3.3); vm.marca(37.01, -3.3); vm.marca(37.02, -3.3); vm.vacia()
        repeat(40) { shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(20) }
        assertTrue(vm.plano.vacio); assertFalse(vm.trabajando)
        vm.marca(37.0, -3.3); repeat(20) { shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(20) }; assertEquals(1, vm.plano.puntos.size)
    }

    @Test fun `el GPS y las antenas no comparten oyente`() {
        // Si lo comparten, en Android 11 sin ubicación por red el fallo de la segunda petición anula también la del GPS
        shadowOf(ctx as android.app.Application).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        val lm = ctx.getSystemService(android.location.LocationManager::class.java)
        shadowOf(lm).setProviderEnabled("gps", true); shadowOf(lm).setProviderEnabled("network", true)
        Recorder.start()
        val s = Robolectric.buildService(com.iparsan.maprog.recording.RecordingService::class.java, android.content.Intent()).create().startCommand(0, 1)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val gps = shadowOf(lm).getLocationUpdateListeners("gps"); val red = shadowOf(lm).getLocationUpdateListeners("network")
        assertEquals(1, gps.size); assertEquals(1, red.size); assertTrue(gps.single() !== red.single())
        s.destroy()
        assertTrue(shadowOf(lm).getLocationUpdateListeners("gps").isEmpty() && shadowOf(lm).getLocationUpdateListeners("network").isEmpty())
    }

    @Test fun `lo que se pide antes de que el mapa este listo se hace al estarlo`() {
        val z = com.iparsan.maprog.ui.components.MapZoom; val idas = ArrayList<com.iparsan.maprog.util.Vista?>(); val mas = {}
        z.va(37.18, -3.6, 14.5)
        z.attach(mas, {}, {}) { idas += it(400.0, 800.0) }
        assertEquals(37.18, idas.single()!!.lat, 1e-9)
        z.va(37.0, -3.0, 12.0); assertEquals(2, idas.size)
        z.detach(mas); z.attach(mas, {}, {}) { idas += it(400.0, 800.0) }; assertEquals(2, idas.size); z.detach(mas)
    }
}
