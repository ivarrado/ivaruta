package com.iparsan.maprog

import com.iparsan.maprog.recording.*
import com.iparsan.maprog.util.Wpt
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GrabacionTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var carpeta: File
    @Before fun limpia() { Recorder.reset(); carpeta = tmp.newFolder() }

    private fun anda(desde: Int, hasta: Int, t0: Long, ele: Double? = 1200.0) {
        for (i in desde..hasta) { val p = pt(i * 5.0, 0.0); Recorder.onLocation(p.lat, p.lon, ele, 6f, 1.4f, t0 + i * 3500L, ahora = t0 + i * 3500L) }
    }
    private fun espera() { val f = File(carpeta, "en_curso.txt"); var n = -1L; repeat(100) { Thread.sleep(30); if (f.length() == n && n > 0) return; n = f.length() } }

    @Test fun `si Android cierra la app se recupera todo`() {
        val t0 = System.currentTimeMillis() - 400_000
        Recorder.init(carpeta); Recorder.setActivity("trekking"); Recorder.start(t0)
        anda(0, 100, t0)
        Recorder.addWaypoint(Wpt(37.0, -3.3, name = "Fuente | del \"Moro\"", type = "fountain"))
        val antes = Recorder.state.value; espera()
        val archivo = File(carpeta, "en_curso.txt").readText()
        // La app muere: nada de la memoria sobrevive. Y además se cortó a mitad de escribir una línea
        val otra = tmp.newFolder(); File(otra, "en_curso.txt").writeText(archivo + "P|37.01|-3.")
        Recorder.init(otra)
        val s = Recorder.state.value
        assertTrue(s.recuperada); assertEquals(RecStatus.RECORDING, s.status); assertEquals("trekking", s.activity)
        assertEquals(antes.points.size, s.points.size); assertEquals(antes.stats.distanceM, s.stats.distanceM, 0.01)
        assertEquals("Fuente | del \"Moro\"", s.waypoints.single().name)
        assertEquals(t0, s.startedAt)
    }

    @Test fun `si ha pasado mucho rato queda en pausa y el hueco no cuenta`() {
        val t0 = System.currentTimeMillis() - 3 * 3_600_000
        Recorder.init(carpeta); Recorder.start(t0); anda(0, 200, t0); espera()
        val texto = File(carpeta, "en_curso.txt").readText(); val dist = Recorder.state.value.stats.distanceM
        val otra = tmp.newFolder(); File(otra, "en_curso.txt").writeText(texto); Recorder.init(otra)
        assertEquals(RecStatus.PAUSED, Recorder.state.value.status)
        assertEquals(700.0, Recorder.state.value.elapsedMs() / 1000.0, 3.0) // lo grabado, no las tres horas
        val ahora = System.currentTimeMillis(); Recorder.resume(ahora)
        val lejos = pt(9000.0, 0.0); Recorder.onLocation(lejos.lat, lejos.lon, 1200.0, 6f, 1f, ahora + 2000, ahora = ahora + 2000)
        assertEquals(dist, Recorder.state.value.stats.distanceM, 0.5)
    }

    @Test fun `al guardar se borra el diario`() {
        Recorder.init(carpeta); Recorder.start(); anda(0, 20, System.currentTimeMillis()); Recorder.reset(); Thread.sleep(300)
        assertFalse(File(carpeta, "en_curso.txt").exists()); Recorder.init(carpeta)
        assertFalse(Recorder.state.value.active)
    }

    @Test fun `la altitud que llega tarde no cuenta como subida`() {
        Recorder.init(carpeta); val t0 = System.currentTimeMillis(); Recorder.start(t0)
        anda(0, 5, t0, ele = null); anda(6, 30, t0, ele = 1500.0)
        val s = Recorder.state.value
        assertEquals(0.0, s.stats.elevGainM, 0.1); assertEquals(1500.0, s.stats.minEleM, 0.1)
    }

    @Test fun `las posiciones de las antenas y los saltos imposibles no entran en la grabacion`() {
        Recorder.init(carpeta); val t0 = System.currentTimeMillis(); Recorder.start(t0); anda(0, 20, t0)
        val n = Recorder.state.value.points.size; val lejos = pt(100.0, 700.0)
        Recorder.onLocation(lejos.lat, lejos.lon, null, 20f, 0f, t0 + 72_000, gps = false, ahora = t0 + 72_000)
        Recorder.onLocation(lejos.lat, lejos.lon, 1200.0, 6f, 1f, t0 + 73_000, ahora = t0 + 73_000)
        assertEquals(n, Recorder.state.value.points.size)
        anda(22, 30, t0); assertEquals(150.0, Recorder.state.value.stats.distanceM, 6.0)
    }

    @Test fun `en pausa no se graba`() {
        Recorder.init(carpeta); val t0 = System.currentTimeMillis(); Recorder.start(t0); anda(0, 10, t0); Recorder.pause(t0 + 40_000)
        val n = Recorder.state.value.points.size; anda(11, 60, t0); assertEquals(n, Recorder.state.value.points.size)
        Recorder.resume(t0 + 240_000); assertEquals(200_000L, Recorder.state.value.pausedTotalMs)
    }

    @Test fun `deshacer el camino sigue lo grabado al reves`() {
        Recorder.init(carpeta); val t0 = System.currentTimeMillis(); Recorder.start(t0); anda(0, 100, t0)
        assertTrue(Recorder.volverAlInicio())
        val f = Recorder.state.value.follow!!
        assertTrue(com.iparsan.maprog.util.TrackMath.distance(f.points.last(), pt(0.0, 0.0)) < 5)
    }
}
