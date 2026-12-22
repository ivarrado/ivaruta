package com.iparsan.maprog.util

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.util.UUID
import java.util.zip.GZIPInputStream
import kotlin.math.cos
import kotlin.math.floor

/**
 * Qué senderos oficiales pasan por cada sitio, no solo cuáles empiezan en él. Va dentro de la app (lo crea datos/pasos.py)
 * y cada casilla mide 0,005°, unos 500 m. Así la búsqueda no gasta datos ni manda a ningún sitio lo que miras.
 */
object Pasos {
    private class Datos(val ids: List<String>, val casillas: Map<Int, IntArray>)
    @Volatile private var datos: Datos? = null
    private fun clave(a: Int, b: Int) = a * 100_000 + b

    suspend fun prepara(ctx: Context) = withContext(Dispatchers.IO) { if (datos == null) datos = runCatching { ctx.assets.open("pasos.bin").use { lee(GZIPInputStream(it).readBytes()) } }.getOrNull() }
    internal fun prepara(crudo: ByteArray) { datos = lee(crudo) }

    private fun lee(crudo: ByteArray): Datos {
        val b = ByteBuffer.wrap(crudo)
        val ids = List(b.int) { UUID(b.long, b.long).toString() }; val n = b.int; val m = HashMap<Int, IntArray>(n * 2)
        repeat(n) { val k = clave(b.short.toInt(), b.short.toInt()); m[k] = IntArray(b.get().toInt() and 255) { b.short.toInt() and 0xFFFF } }
        return Datos(ids, m)
    }

    /** Rutas que pasan a menos de [radioM] metros (más o menos media casilla), sin orden. */
    fun por(lat: Double, lon: Double, radioM: Double = 450.0): Set<String> {
        val d = datos ?: return emptySet(); val g = radioM / 111_195.0; val gx = g / cos(Math.toRadians(lat)); val out = LinkedHashSet<String>()
        for (a in floor((lat - g) * 200).toInt()..floor((lat + g) * 200).toInt()) for (b in floor((lon - gx) * 200).toInt()..floor((lon + gx) * 200).toInt()) d.casillas[clave(a, b)]?.forEach { out += d.ids[it] }
        return out
    }
}
