package com.iparsan.maprog

import com.iparsan.maprog.util.*
import org.junit.Assert.*
import org.junit.Test

class SeguidorTest {
    private var reloj = 0L
    private fun Seguidor.en(p: TrackPt, limite: Double = 40.0, precision: Float = 8f): List<FollowEvent> { reloj += 2000; return posicion(p.lat, p.lon, precision, limite, reloj) }
    /** Camina de un punto a otro con una posición cada [paso] metros. */
    private fun Seguidor.anda(a: TrackPt, b: TrackPt, paso: Double = 3.0, limite: Double = 40.0): List<FollowEvent> {
        val n = (TrackMath.distance(a, b) / paso).toInt().coerceAtLeast(1)
        return (0..n).flatMap { i -> en(TrackPt(a.lat + (b.lat - a.lat) * i / n, a.lon + (b.lon - a.lon) * i / n), limite) }
    }

    @Test fun `con puntos cada 200 m no avisa si vas por el camino`() {
        // Es lo que pasaba con los senderos oficiales: a mitad de tramo el punto más cercano está a 100 m
        val ruta = (0..10).map { pt(it * 200.0, 0.0) }
        val s = Seguidor(ruta)
        val ev = s.anda(ruta.first(), ruta.last())
        assertFalse(FollowEvent.OFF_ROUTE in ev)
        assertEquals(1, ev.count { it == FollowEvent.FINISHED })
    }

    @Test fun `una circular no se da por terminada al empezar`() {
        val v = listOf(pt(0.0, 0.0), pt(800.0, 0.0), pt(800.0, 800.0), pt(0.0, 800.0), pt(0.0, 5.0))
        val s = Seguidor(v)
        assertTrue(s.en(v[0]).isEmpty()); assertEquals(0.0, s.avance.recorridoM, 10.0)
        val ev = v.zipWithNext().flatMap { (a, b) -> s.anda(a, b) }
        assertEquals(listOf(FollowEvent.FINISHED), ev)
        assertTrue(s.quedaM() < 40)
    }

    @Test fun `avisa al salirse, insiste y avisa al volver`() {
        val ruta = listOf(pt(0.0, 0.0), pt(2000.0, 0.0)); val s = Seguidor(ruta)
        s.anda(pt(0.0, 0.0), pt(500.0, 0.0))
        val fuera = s.anda(pt(500.0, 0.0), pt(500.0, 120.0))
        assertEquals(listOf(FollowEvent.OFF_ROUTE), fuera)
        assertEquals(120.0, s.avance.desvioM, 1.0)
        val quieto = (1..60).flatMap { s.en(pt(500.0, 120.0)) } // dos minutos parado fuera
        assertEquals(listOf(FollowEvent.STILL_OFF_ROUTE), quieto)
        assertEquals(listOf(FollowEvent.BACK_ON_ROUTE), s.anda(pt(500.0, 120.0), pt(500.0, 0.0)))
    }

    @Test fun `la distancia del aviso es la que elige el usuario`() {
        val ruta = listOf(pt(0.0, 0.0), pt(2000.0, 0.0))
        for ((limite, avisa) in listOf(15.0 to true, 50.0 to false, 200.0 to false)) {
            val s = Seguidor(ruta); s.anda(pt(0.0, 0.0), pt(100.0, 0.0), limite = limite)
            val ev = s.anda(pt(100.0, 30.0), pt(400.0, 30.0), limite = limite)
            assertEquals("con $limite m", avisa, FollowEvent.OFF_ROUTE in ev)
        }
    }

    @Test fun `un salto suelto del GPS no hace saltar el aviso`() {
        val ruta = listOf(pt(0.0, 0.0), pt(2000.0, 0.0)); val s = Seguidor(ruta)
        s.anda(pt(0.0, 0.0), pt(300.0, 0.0))
        assertTrue((s.en(pt(303.0, 150.0)) + s.en(pt(306.0, 140.0)) + s.en(pt(309.0, 0.0))).isEmpty())
        assertTrue((1..10).flatMap { s.en(pt(320.0, 90.0), precision = 120f) }.isEmpty()) // y con mala señal tampoco
    }

    @Test fun `ida y vuelta por el mismo camino avanza hasta el final`() {
        val v = listOf(pt(0.0, 0.0), pt(1000.0, 0.0), pt(0.0, 3.0)); val s = Seguidor(v)
        s.anda(v[0], pt(600.0, 0.0)); assertEquals(600.0, s.avance.recorridoM, 20.0)
        s.anda(pt(600.0, 0.0), v[1]); s.anda(v[1], pt(500.0, 1.5))
        assertEquals(1500.0, s.avance.recorridoM, 30.0)
        assertTrue(FollowEvent.FINISHED in s.anda(pt(500.0, 1.5), v[2]))
    }

    @Test fun `avisa si la recorres al reves`() {
        val s = Seguidor(listOf(pt(0.0, 0.0), pt(3000.0, 0.0)))
        assertTrue(FollowEvent.WRONG_WAY in s.anda(pt(2000.0, 0.0), pt(1500.0, 0.0)))
    }

    @Test fun `empezar lejos no es salirse`() {
        val s = Seguidor(listOf(pt(0.0, 0.0), pt(2000.0, 0.0)))
        assertTrue(s.anda(pt(0.0, 5000.0), pt(0.0, 1000.0), 50.0).isEmpty())
        assertFalse(s.avance.empezada); assertEquals(1000.0, s.avance.desvioM, 5.0)
    }

    @Test fun `atajar por el monte y retomarla mas adelante`() {
        val v = listOf(pt(0.0, 0.0), pt(1500.0, 0.0), pt(1500.0, 300.0), pt(0.0, 300.0)); val s = Seguidor(v)
        s.anda(v[0], pt(400.0, 0.0)); s.anda(pt(400.0, 0.0), pt(400.0, 300.0)); s.anda(pt(400.0, 300.0), pt(300.0, 300.0))
        assertEquals(3000.0, s.avance.recorridoM, 40.0); assertFalse(s.avance.fuera)
    }

    @Test fun `subida que queda y punto de interes una sola vez`() {
        val ruta = listOf(pt(0.0, 0.0, 1000.0), pt(500.0, 0.0, 1300.0), pt(1000.0, 0.0, 1100.0), pt(1500.0, 0.0, 1200.0))
        val s = Seguidor(ruta, listOf(Wpt(ruta[1].lat, ruta[1].lon, name = "Cima", type = "summit")))
        assertEquals(400.0, s.quedaSubidaM(), 0.1); assertEquals(200.0, s.quedaBajadaM(), 0.1)
        val ev = s.anda(ruta[0], ruta[2]); assertEquals(1, ev.count { it == FollowEvent.NEAR_WAYPOINT })
        assertEquals("Cima", s.avance.waypoint); assertEquals(100.0, s.quedaSubidaM(), 0.1)
    }

    @Test fun `hacia que lado queda la ruta`() {
        assertEquals("a tu derecha", Seguidor.lado(0.0, 90.0)); assertEquals("a tu izquierda", Seguidor.lado(90.0, 0.0))
        assertEquals("delante de ti", Seguidor.lado(350.0, 10.0)); assertEquals("detrás de ti", Seguidor.lado(10.0, 190.0))
    }
}
