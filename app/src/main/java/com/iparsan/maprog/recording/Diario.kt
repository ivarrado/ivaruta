package com.iparsan.maprog.recording

import com.iparsan.maprog.util.TrackPt
import com.iparsan.maprog.util.Wpt
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Diario de la grabación en curso: cada punto se escribe en un archivo según llega.
 *
 * Android puede cerrar la app para liberar memoria, el móvil puede quedarse sin batería o la app puede fallar.
 * Antes la ruta estaba solo en la memoria y se perdía entera; con el diario se recupera al volver a abrirla.
 *
 * Una línea por suceso, para que un corte a mitad de escritura solo estropee la última:
 *   H|inicio|actividad                 empieza la grabación
 *   F|idRuta|invertida|puntos          se sigue (o se deja de seguir) una ruta. Al volver al inicio, por los [puntos] que se llevaban
 *   P|lat|lon|altitud|hora|tramoNuevo  punto
 *   W|json                             waypoint
 *   E|pausa o sigue|hora               se pausa o se reanuda
 */
class Diario(private val archivo: File) {
    private val hilo = Executors.newSingleThreadExecutor { r -> Thread(r, "diario").apply { isDaemon = true } }
    private var salida: FileOutputStream? = null
    private var sinAsegurar = 0

    data class Sesion(
        val inicio: Long,
        val actividad: String,
        val rutaSeguida: Long?,
        val invertida: Boolean,
        /** Se estaba volviendo al inicio por los primeros [volverPor] puntos de la grabación */
        val volverPor: Int,
        val puntos: List<TrackPt>,
        /** Índices de los puntos que empiezan tramo (tras una pausa) */
        val cortes: Set<Int>,
        val waypoints: List<Wpt>,
        val pausada: Boolean,
        val pausadaDesde: Long,
        val pausadoTotal: Long,
        val ultimaSenal: Long,
    )

    private fun escribe(linea: String, asegurar: Boolean = false) = hilo.execute {
        runCatching {
            val s = salida ?: run {
                // Si la vez anterior se cortó a mitad de una línea, lo nuevo no puede pegarse a ella
                val rota = archivo.length() > 0 && java.io.RandomAccessFile(archivo, "r").use { it.seek(it.length() - 1); it.read() != '\n'.code }
                FileOutputStream(archivo, true).also { salida = it; if (rota) it.write('\n'.code) }
            }
            s.write((linea + "\n").toByteArray())
            // write() basta si muere la app; sync() protege además de un apagón, pero gasta: cada 15 puntos
            if (asegurar || ++sinAsegurar >= 15) { s.fd.sync(); sinAsegurar = 0 }
        }
    }

    fun empieza(inicio: Long, actividad: String) {
        hilo.execute {
            runCatching { salida?.close() }; salida = null
            archivo.parentFile?.mkdirs(); archivo.delete()
        }
        escribe("H|$inicio|$actividad", true)
    }

    fun ruta(id: Long?, invertida: Boolean, volverPor: Int = 0) = escribe("F|${id ?: ""}|${if (invertida) 1 else 0}|$volverPor", true)
    fun punto(p: TrackPt, corte: Boolean) = escribe("P|${p.lat}|${p.lon}|${p.ele}|${p.time}|${if (corte) 1 else 0}")
    fun waypoint(w: Wpt) = escribe("W|" + json.encodeToString(w).replace("\n", " "), true)
    fun pausa(ms: Long) = escribe("E|pausa|$ms", true)
    fun sigue(ms: Long) = escribe("E|sigue|$ms", true)
    fun actividad(a: String) = escribe("A|$a")

    /** Se llama cuando la ruta ya está guardada en la base de datos (o descartada). */
    fun borra() = hilo.execute { runCatching { salida?.close() }; salida = null; archivo.delete() }

    /** Espera a que esté todo escrito (para las pruebas y al cerrar). */
    fun espera() { hilo.submit {}.get(5, TimeUnit.SECONDS) }

    fun lee(): Sesion? = if (archivo.exists()) runCatching { archivo.useLines { interpreta(it) } }.getOrNull() else null

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun interpreta(lineas: Sequence<String>): Sesion? {
            var inicio = 0L; var act = "hiking"; var ruta: Long? = null; var inv = false; var volver = 0
            val pts = ArrayList<TrackPt>(); val cortes = HashSet<Int>(); val wps = ArrayList<Wpt>()
            var pausada = false; var desde = 0L; var total = 0L; var ultima = 0L
            for (l in lineas) runCatching {
                val c = l.split('|')
                when (c[0]) {
                    "H" -> { inicio = c[1].toLong(); act = c[2]; ultima = inicio }
                    "A" -> act = c[1]
                    "F" -> { ruta = c[1].toLongOrNull(); inv = c[2] == "1"; volver = c.getOrNull(3)?.toIntOrNull() ?: 0 }
                    "P" -> if (c.size == 6 && (c[5] == "0" || c[5] == "1")) { // si no, es una línea cortada
                        val p = TrackPt(c[1].toDouble(), c[2].toDouble(), c[3].toDouble(), c[4].toLong())
                        if (c[5] == "1") cortes += pts.size
                        pts += p; ultima = maxOf(ultima, p.time)
                    }
                    "W" -> wps += json.decodeFromString<Wpt>(l.substring(2))
                    "E" -> {
                        val t = c[2].toLong(); ultima = maxOf(ultima, t)
                        if (c[1] == "pausa") { pausada = true; desde = t } else { if (pausada) total += t - desde; pausada = false }
                    }
                }
            }
            if (inicio == 0L) return null
            // Los puntos anteriores a la primera altitud se anotaron con 0: heredan la primera buena
            val k = pts.indexOfFirst { it.ele != 0.0 }
            if (k > 0) for (i in 0 until k) pts[i] = pts[i].copy(ele = pts[k].ele)
            return Sesion(inicio, act, ruta, inv, volver, pts, cortes, wps, pausada, desde, total, ultima)
        }
    }
}
