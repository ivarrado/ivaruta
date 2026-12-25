package com.iparsan.maprog.recording

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Cada cuánto se pide la posición al GPS: más a menudo es más preciso y gasta más batería. */
enum class ModoGps(val label: String, val detalle: String, val intervaloMs: Long, val distanciaM: Float) {
    PRECISO("Preciso", "Un punto cada 2 segundos. Lo mejor para correr, ir en bici o rutas cortas.", 2000L, 2f),
    EQUILIBRADO("Equilibrado", "Un punto cada 4 segundos. Suficiente para caminar.", 4000L, 4f),
    AHORRO("Ahorro", "Un punto cada 10 segundos. Para jornadas largas con poca batería.", 10_000L, 8f),
}

enum class Tema(val label: String) { SISTEMA("Como el móvil"), CLARO("Claro"), OSCURO("Oscuro") }

/** Preferencias del usuario (pantalla Ajustes). Se guardan en el móvil. */
data class Preferencias(
    /** Avisar al salirse de la ruta que se sigue */
    val avisarDesvio: Boolean = true,
    /** El aviso hace vibrar el móvil */
    val vibrar: Boolean = true,
    /** A cuántos metros de la ruta se considera que te has salido */
    val desvioM: Int = 40,
    /** Avisos hablados: desvíos y cada kilómetro */
    val voz: Boolean = false,
    val vozCadaKm: Boolean = true,
    /** «En 50 metros, gira a la derecha» */
    val vozGiros: Boolean = true,
    /** Kilómetros que te propones cada semana (0 = sin meta) */
    val metaSemanaKm: Int = 0,
    val pantallaEncendida: Boolean = false,
    val modoGps: ModoGps = ModoGps.PRECISO,
    val tema: Tema = Tema.SISTEMA,
    /** Metros que se ocultan al principio y al final de las rutas que se publican */
    val ocultarM: Int = 200,
    val bienvenidaVista: Boolean = false,
    /** Avisar cuando hay una versión nueva de la app */
    val avisarVersion: Boolean = true,
)

object Ajustes {
    /** Distancias que se pueden elegir para el aviso de «te has salido de la ruta». */
    val DESVIOS = listOf(15, 20, 30, 40, 50, 75, 100, 150, 200)
    val OCULTAR = listOf(0, 100, 200, 500, 1000)

    private var prefs: SharedPreferences? = null
    private val _estado = MutableStateFlow(Preferencias())
    val estado: StateFlow<Preferencias> = _estado.asStateFlow()
    val actual get() = _estado.value

    fun init(context: Context) {
        val p = context.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
        // La distancia del aviso se guardaba en otro archivo hasta la versión 1.4
        val desvioAntiguo = context.getSharedPreferences("seguir_ruta", Context.MODE_PRIVATE).getInt("aviso_m", 40)
        prefs = p
        val d = Preferencias()
        _estado.value = Preferencias(
            avisarDesvio = p.getBoolean("avisarDesvio", d.avisarDesvio),
            vibrar = p.getBoolean("vibrar", d.vibrar),
            desvioM = p.getInt("desvioM", desvioAntiguo).coerceIn(DESVIOS.first(), DESVIOS.last()),
            voz = p.getBoolean("voz", d.voz),
            vozCadaKm = p.getBoolean("vozCadaKm", d.vozCadaKm),
            vozGiros = p.getBoolean("vozGiros", d.vozGiros),
            metaSemanaKm = p.getInt("metaSemanaKm", d.metaSemanaKm),
            pantallaEncendida = p.getBoolean("pantallaEncendida", d.pantallaEncendida),
            modoGps = enumOr(p.getString("modoGps", null), d.modoGps),
            tema = enumOr(p.getString("tema", null), d.tema),
            ocultarM = p.getInt("ocultarM", d.ocultarM),
            bienvenidaVista = p.getBoolean("bienvenidaVista", d.bienvenidaVista),
            avisarVersion = p.getBoolean("avisarVersion", d.avisarVersion),
        )
    }

    fun cambia(f: (Preferencias) -> Preferencias) {
        val n = f(_estado.value)
        _estado.value = n
        prefs?.edit()?.apply {
            putBoolean("avisarDesvio", n.avisarDesvio); putBoolean("vibrar", n.vibrar); putInt("desvioM", n.desvioM)
            putBoolean("voz", n.voz); putBoolean("vozCadaKm", n.vozCadaKm); putBoolean("vozGiros", n.vozGiros); putInt("metaSemanaKm", n.metaSemanaKm)
            putBoolean("pantallaEncendida", n.pantallaEncendida)
            putString("modoGps", n.modoGps.name); putString("tema", n.tema.name)
            putInt("ocultarM", n.ocultarM); putBoolean("bienvenidaVista", n.bienvenidaVista)
            putBoolean("avisarVersion", n.avisarVersion)
        }?.apply()
    }

    private inline fun <reified T : Enum<T>> enumOr(s: String?, def: T): T =
        enumValues<T>().firstOrNull { it.name == s } ?: def
}
