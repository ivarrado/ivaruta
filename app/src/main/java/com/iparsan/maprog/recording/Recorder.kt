package com.iparsan.maprog.recording

import com.iparsan.maprog.util.Acumulador
import com.iparsan.maprog.util.Avance
import com.iparsan.maprog.util.FollowEvent
import com.iparsan.maprog.util.Seguidor
import com.iparsan.maprog.util.TrackMath
import com.iparsan.maprog.util.TrackPt
import com.iparsan.maprog.util.TrackStats
import com.iparsan.maprog.util.Wpt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import kotlin.math.max

enum class RecStatus { IDLE, RECORDING, PAUSED }

/** Ruta que se está siguiendo (modo «Seguir ruta»). */
data class FollowTarget(
    val trailId: Long,
    val name: String,
    val points: List<TrackPt>,
    val waypoints: List<Wpt>,
    val activity: String = "hiking",
) {
    val totalM: Double by lazy { TrackMath.cumulative(points).lastOrNull() ?: 0.0 }
}

/** Qué pasa con el GPS, para poder decírselo a quien está grabando. */
enum class SenalGps { BUSCANDO, BUENA, DEBIL, APAGADO }

data class RecState(
    val status: RecStatus = RecStatus.IDLE,
    val activity: String = "hiking",
    val points: List<TrackPt> = emptyList(),
    val waypoints: List<Wpt> = emptyList(),
    val startedAt: Long = 0L,
    val pausedAt: Long = 0L,
    val pausedTotalMs: Long = 0L,
    val stats: TrackStats = TrackStats(),
    val lastLat: Double? = null,
    val lastLon: Double? = null,
    val lastEle: Double = 0.0,
    val hayAltitud: Boolean = false,
    /** Hacia dónde te mueves (grados), si vas andando */
    val rumbo: Double? = null,
    val speedKmh: Double = 0.0,
    val accuracyM: Float = 0f,
    val senal: SenalGps = SenalGps.BUSCANDO,
    val follow: FollowTarget? = null,
    val avance: Avance = Avance(),
    val quedaM: Double = 0.0,
    val quedaSubidaM: Double = 0.0,
    val quedaBajadaM: Double = 0.0,
    val reversed: Boolean = false,
    /** La grabación venía de una sesión interrumpida: se avisa al usuario una vez */
    val recuperada: Boolean = false,
) {
    val active get() = status != RecStatus.IDLE
    fun elapsedMs(now: Long = System.currentTimeMillis()): Long {
        if (startedAt == 0L) return 0
        val end = if (status == RecStatus.PAUSED) pausedAt else now
        return (end - startedAt - pausedTotalMs).coerceAtLeast(0)
    }
    val isOffRoute get() = follow != null && avance.fuera
}

/**
 * Estado global de la grabación. El servicio en primer plano le pasa las posiciones GPS y la interfaz lo observa,
 * así que la grabación sigue aunque cierres la pantalla. Todo queda además en el [Diario], por si Android cierra la app.
 */
object Recorder {
    private val _state = MutableStateFlow(RecState())
    val state: StateFlow<RecState> = _state.asStateFlow()

    private var diario: Diario? = null
    private var suma = Acumulador()
    private var seguidor: Seguidor? = null
    private var corte = false          // el próximo punto empieza tramo
    private var ultimaGps = 0L         // hora de la última posición del GPS
    private var rechazadas = 0
    private var sesionPendiente: Diario.Sesion? = null
    private val cortes = HashSet<Int>() // puntos que empiezan tramo
    private var volverPor = 0          // al volver al inicio, por cuántos puntos se vuelve

    fun init(carpeta: File) {
        val d = Diario(File(carpeta, "en_curso.txt"))
        diario = d
        d.lee()?.let { restaura(it) }
    }

    /** Reconstruye la grabación que quedó a medias. */
    private fun restaura(s: Diario.Sesion, ahora: Long = System.currentTimeMillis()) {
        suma = Acumulador(); cortes.clear(); cortes += s.cortes
        s.puntos.forEachIndexed { i, p -> suma.add(p, i in s.cortes) }
        val u = s.puntos.lastOrNull()
        // Si el corte ha sido de segundos, sigue grabando; si ha sido largo, queda en pausa en el último punto
        val largo = ahora - s.ultimaSenal > 5 * 60_000
        val pausada = s.pausada || largo
        corte = true
        sesionPendiente = s
        _state.value = RecState(
            status = if (pausada) RecStatus.PAUSED else RecStatus.RECORDING,
            activity = s.actividad, points = s.puntos, waypoints = s.waypoints, startedAt = s.inicio,
            pausedAt = if (s.pausada) s.pausadaDesde else if (largo) s.ultimaSenal else 0L,
            pausedTotalMs = s.pausadoTotal, stats = suma.stats(),
            lastLat = u?.lat, lastLon = u?.lon, lastEle = u?.ele ?: 0.0, hayAltitud = u != null && u.ele != 0.0,
            recuperada = true,
        )
        if (!s.pausada && largo) diario?.pausa(s.ultimaSenal)
    }

    /**
     * Ruta que se seguía en la sesión recuperada, para cargarla de la base de datos. Si se estaba volviendo al inicio,
     * se rehace aquí mismo con los puntos que se llevaban entonces y devuelve null.
     */
    fun rutaPorRecuperar(): Pair<Long, Boolean>? {
        val s = sesionPendiente ?: return null
        sesionPendiente = null
        if (s.rutaSeguida == VOLVER) { vuelvePor(s.puntos.take(if (s.volverPor > 1) s.volverPor else s.puntos.size)); if (s.invertida) reverseFollow(); return null }
        return s.rutaSeguida?.let { it to s.invertida }
    }

    fun avisoRecuperadaVisto() = _state.update { it.copy(recuperada = false) }

    fun setActivity(key: String) {
        _state.update { it.copy(activity = key) }
        if (_state.value.active) diario?.actividad(key)
    }

    fun setFollow(target: FollowTarget?, invertida: Boolean = false) {
        val t = if (invertida && target != null) target.copy(points = target.points.reversed()) else target
        seguidor = t?.let { Seguidor(it.points, it.waypoints) }
        _state.update {
            it.copy(follow = t, avance = Avance(), reversed = invertida, quedaM = seguidor?.total ?: 0.0,
                quedaSubidaM = seguidor?.quedaSubidaM() ?: 0.0, quedaBajadaM = seguidor?.quedaBajadaM() ?: 0.0)
        }
        if (_state.value.active) diario?.ruta(t?.trailId, invertida, if (t?.trailId == VOLVER) volverPor else 0)
    }

    fun reverseFollow() {
        val s = _state.value
        val f = s.follow ?: return
        seguidor = Seguidor(f.points.reversed(), f.waypoints)
        _state.update {
            it.copy(follow = f.copy(points = f.points.reversed()), avance = Avance(), reversed = !s.reversed, quedaM = seguidor!!.total,
                quedaSubidaM = seguidor!!.quedaSubidaM(), quedaBajadaM = seguidor!!.quedaBajadaM())
        }
        if (s.active) diario?.ruta(f.trailId, !s.reversed, if (f.trailId == VOLVER) volverPor else 0)
    }

    /** Deshacer el camino: sigue lo que llevas grabado, del final al principio. */
    fun volverAlInicio(): Boolean = vuelvePor(_state.value.points)

    private fun vuelvePor(p: List<TrackPt>): Boolean {
        if (p.size < 2) return false
        volverPor = p.size
        setFollow(FollowTarget(VOLVER, "Volver al inicio", TrackMath.simplify(p, 4.0).reversed(), emptyList(), _state.value.activity))
        return true
    }

    fun start(ahora: Long = System.currentTimeMillis()) {
        suma = Acumulador(); corte = false; rechazadas = 0; cortes.clear()
        val s = _state.value
        diario?.empieza(ahora, s.activity)
        s.follow?.let { diario?.ruta(it.trailId, s.reversed) }
        _state.update {
            it.copy(status = RecStatus.RECORDING, points = emptyList(), waypoints = emptyList(),
                startedAt = ahora, pausedAt = 0, pausedTotalMs = 0, stats = TrackStats(), recuperada = false)
        }
    }

    fun pause(ahora: Long = System.currentTimeMillis()) {
        if (_state.value.status != RecStatus.RECORDING) return
        diario?.pausa(ahora)
        _state.update { it.copy(status = RecStatus.PAUSED, pausedAt = ahora) }
    }

    fun resume(ahora: Long = System.currentTimeMillis()) {
        if (_state.value.status != RecStatus.PAUSED) return
        corte = true
        diario?.sigue(ahora)
        _state.update { it.copy(status = RecStatus.RECORDING, pausedTotalMs = it.pausedTotalMs + (ahora - it.pausedAt), recuperada = false) }
    }

    fun addWaypoint(w: Wpt) {
        diario?.waypoint(w)
        _state.update { it.copy(waypoints = it.waypoints + w) }
    }

    /** Termina la sesión. Solo se llama con la ruta ya guardada o descartada: borra el diario. */
    fun reset() {
        diario?.borra()
        seguidor = null; suma = Acumulador(); corte = false; rechazadas = 0; cortes.clear(); sesionPendiente = null
        _state.update { RecState(activity = it.activity, lastLat = it.lastLat, lastLon = it.lastLon) }
    }

    fun senal(s: SenalGps) = _state.update { if (it.senal == s) it else it.copy(senal = s) }

    /** Sin posiciones buenas desde hace un rato: el móvil está bajo techo, en un barranco… */
    fun compruebaSenal(ahora: Long = System.currentTimeMillis()) {
        val s = _state.value
        if (s.active && s.senal == SenalGps.BUENA && ahora - ultimaGps > 30_000) senal(SenalGps.DEBIL)
    }

    /**
     * Llega una posición. Devuelve los avisos que hay que dar.
     * [gps]: viene del GPS y no de las antenas o el wifi, que pueden fallar por cientos de metros: esas solo
     * sirven para situarte en el mapa mientras no hay GPS y nunca entran en la grabación.
     */
    fun onLocation(
        lat: Double, lon: Double, ele: Double?, accuracy: Float, speedMs: Float, time: Long,
        gps: Boolean = true, rumbo: Double? = null, ahora: Long = System.currentTimeMillis(),
    ): List<FollowEvent> {
        val s = _state.value
        if (!gps) {
            if (ahora - ultimaGps > 20_000) _state.update { it.copy(lastLat = lat, lastLon = lon, accuracyM = accuracy) }
            return emptyList()
        }
        ultimaGps = ahora
        // Algunos móviles antiguos dan la hora del GPS con casi veinte años de retraso (el contador de semanas dio la vuelta)
        @Suppress("NAME_SHADOWING") val time = if (kotlin.math.abs(time - ahora) > 86_400_000L) ahora else time
        var n = s.copy(
            lastLat = lat, lastLon = lon, lastEle = ele ?: s.lastEle, hayAltitud = s.hayAltitud || ele != null, accuracyM = accuracy,
            speedKmh = speedMs * 3.6, rumbo = if (speedMs > 0.5f && rumbo != null) rumbo else s.rumbo,
            senal = if (accuracy <= 35f) SenalGps.BUENA else SenalGps.DEBIL,
        )
        if (s.status == RecStatus.RECORDING && accuracy < 35f) {
            val p = TrackPt(lat, lon, n.lastEle, time)
            val last = s.points.lastOrNull()
            // Parado, el GPS «baila» unos metros: con peor precisión hace falta moverse más para contar un punto
            val minimo = max(3.0, accuracy * 0.3)
            val d = last?.let { TrackMath.distance(it, p) } ?: 0.0
            val dt = last?.let { (time - it.time) / 1000.0 } ?: 0.0
            // Un salto imposible (300 m en 2 s) es un error del GPS, salvo que se repita: entonces es que es verdad
            val imposible = last != null && !corte && dt > 0 && d / dt > velocidadMaxima(s.activity) && ++rechazadas < 4
            if ((last == null || d >= minimo || corte) && !imposible) {
                val tramo = corte && last != null || rechazadas >= 4
                rechazadas = 0; corte = false
                // La primera altitud puede tardar unos segundos: los puntos de antes la heredan, para no
                // contar como subida el salto de 0 a la altura real
                val previos = if (!s.hayAltitud && ele != null && s.points.isNotEmpty()) {
                    suma = Acumulador()
                    s.points.map { it.copy(ele = ele) }.also { l -> l.forEachIndexed { i, q -> suma.add(q, i in cortes) } }
                } else s.points
                if (tramo) cortes += previos.size
                suma.add(p, tramo)
                diario?.punto(p, tramo)
                n = n.copy(points = previos + p, stats = suma.stats())
            }
        }
        var eventos = emptyList<FollowEvent>()
        val g = seguidor
        if (g != null) {
            eventos = g.posicion(lat, lon, accuracy, Ajustes.actual.desvioM.toDouble(), ahora)
            n = n.copy(avance = g.avance, quedaM = g.quedaM(), quedaSubidaM = g.quedaSubidaM(), quedaBajadaM = g.quedaBajadaM())
        }
        // Lo que haya cambiado la pantalla mientras tanto (pausa, waypoints…) se respeta
        _state.update {
            if (it === s) n
            else n.copy(status = it.status, waypoints = it.waypoints, pausedAt = it.pausedAt, pausedTotalMs = it.pausedTotalMs,
                activity = it.activity, follow = it.follow, reversed = it.reversed, recuperada = it.recuperada, startedAt = it.startedAt)
        }
        return eventos
    }

    /** Identificador de la «ruta» de volver al inicio, que no está en la base de datos */
    const val VOLVER = -1L

    /** Metros por segundo que no se superan en cada actividad. */
    private fun velocidadMaxima(act: String) = when (act) {
        "car", "moto" -> 70.0
        "road_bike", "mtb", "ski" -> 30.0
        "horse", "kayak" -> 18.0
        else -> 11.0
    }
}
