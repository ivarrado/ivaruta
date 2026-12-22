package com.iparsan.maprog.ui.plan

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.iparsan.maprog.remote.Modo
import com.iparsan.maprog.remote.Rutero
import com.iparsan.maprog.util.Sitios
import com.iparsan.maprog.util.Terreno
import com.iparsan.maprog.util.Tiempo
import com.iparsan.maprog.util.TrackMath
import com.iparsan.maprog.util.TrackPt
import com.iparsan.maprog.util.TrackStats
import com.iparsan.maprog.ui.components.Connectivity
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Un trozo entre dos puntos marcados. */
data class Tramo(val modo: Modo, val puntos: List<TrackPt>)

/** Lo que hay dibujado. Con [puntos] n hay n-1 [tramos], salvo en una circular automática, que tiene un punto y un tramo. */
data class Plano(val puntos: List<TrackPt> = emptyList(), val tramos: List<Tramo> = emptyList()) {
    val vacio get() = puntos.isEmpty()
    val recorrido: List<TrackPt> by lazy { tramos.fold(ArrayList<TrackPt>()) { l, t -> l.addAll(if (l.isEmpty()) t.puntos else t.puntos.drop(1)); l } }
}

class PlanViewModel(private val app: Application) : AndroidViewModel(app) {
    var plano by mutableStateOf(Plano()); private set
    var modo by mutableStateOf(Modo.SENDERO)
    var trabajando by mutableStateOf(false); private set
    var aviso by mutableStateOf<String?>(null)
    /** Punto tocado, para moverlo o quitarlo */
    var elegido by mutableStateOf<Int?>(null)
    var stats by mutableStateOf(TrackStats()); private set
    val segundos: Long get() = Tiempo.estimado(stats.distanceM, stats.elevGainM, stats.elevLossM, modo.actividad)

    private val atras = ArrayDeque<Plano>(); private val delante = ArrayDeque<Plano>()
    var puedeDeshacer by mutableStateOf(false); private set
    var puedeRehacer by mutableStateOf(false); private set
    private var trabajo: Job? = null
    /** Todo lo pedido y sin acabar: «Borrar» tiene que pararlo entero, no solo lo último */
    private val enCola = LinkedHashSet<Job>()

    companion object { /** Para las pruebas */ internal var ultimo: PlanViewModel? = null }
    init { if (com.iparsan.maprog.BuildConfig.DEBUG) ultimo = this; viewModelScope.launch { Sitios.prepara(app) } }

    private fun pon(n: Plano, historial: Boolean = true) {
        if (historial) { atras.addLast(plano); if (atras.size > 60) atras.removeFirst(); delante.clear() }
        plano = n; stats = TrackMath.stats(n.recorrido); elegido = null
        puedeDeshacer = atras.isNotEmpty(); puedeRehacer = delante.isNotEmpty()
    }

    fun deshace() { if (trabajando) return; atras.removeLastOrNull()?.let { delante.addLast(plano); pon(it, false); puedeRehacer = true } }
    fun rehace() { if (trabajando) return; delante.removeLastOrNull()?.let { atras.addLast(plano); pon(it, false); puedeDeshacer = true } }
    fun vacia() { enCola.toList().forEach { it.cancel() }; enCola.clear(); trabajo = null; trabajando = false; aviso = null; if (!plano.vacio) pon(Plano()) }

    /** Un cálculo cada vez: si se toca otra vez mientras tanto, se espera a que acabe el anterior. */
    private fun calcula(f: suspend () -> Unit) {
        val previo = trabajo
        val j = viewModelScope.launch(start = CoroutineStart.LAZY) {
            previo?.join(); trabajando = true; aviso = null
            try { f() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Rutero.SinCamino) { aviso = e.message }
            catch (e: Exception) { aviso = if (Connectivity.online.value) "El servidor de caminos no responde. Prueba dentro de un rato o traza en línea recta." else "Para seguir los caminos hace falta conexión. En línea recta funciona sin ella." }
            // Solo el último de la cola lo da por acabado
            finally { if (trabajo == null || trabajo === currentCoroutineContext()[Job]) trabajando = false }
        }
        enCola += j; j.invokeOnCompletion { viewModelScope.launch { enCola -= j } }
        trabajo = j; j.start()
    }

    private suspend fun une(a: TrackPt, b: TrackPt, m: Modo): Tramo {
        val p = Rutero.tramo(a, b, m)
        val alto = if (m == Modo.RECTA) runCatching { Terreno.conAltura(p) }.getOrDefault(p) else p
        // Si mientras tanto se ha pulsado «Borrar», aquí se para: si no, el tramo volvía a aparecer en el mapa vacío
        currentCoroutineContext().ensureActive()
        return Tramo(m, alto)
    }

    fun marca(lat: Double, lon: Double) = calcula {
        val p = TrackPt(lat, lon); val s = plano
        if (s.vacio) { pon(Plano(listOf(p))); return@calcula }
        val desde = s.recorrido.lastOrNull() ?: s.puntos.last()
        val t = une(desde, p, modo); val fin = t.puntos.last()
        // El camino puede quedar a unos metros de donde se ha tocado: el punto se pone sobre él
        pon(if (s.tramos.size == s.puntos.size) Plano(listOf(s.puntos[0], s.puntos[0], fin), s.tramos + t)
        else Plano((if (s.tramos.isEmpty()) listOf(t.puntos.first()) else s.puntos) + fin, s.tramos + t))
    }

    fun mueve(i: Int, lat: Double, lon: Double) = calcula {
        val s = plano; if (i !in s.puntos.indices || s.tramos.size != s.puntos.size - 1) return@calcula
        val p = s.puntos.toMutableList(); p[i] = TrackPt(lat, lon); val t = s.tramos.toMutableList()
        if (i > 0) { t[i - 1] = une(p[i - 1], p[i], t[i - 1].modo); p[i] = t[i - 1].puntos.last() }
        if (i < p.size - 1) { t[i] = une(p[i], p[i + 1], t[i].modo); if (i == 0) p[0] = t[0].puntos.first() }
        pon(Plano(p, t))
    }

    fun quita(i: Int) = calcula {
        val s = plano; if (i !in s.puntos.indices) return@calcula
        if (s.puntos.size <= 1 || s.tramos.size == s.puntos.size) { pon(Plano()); return@calcula }
        val p = s.puntos.toMutableList().also { it.removeAt(i) }; val t = s.tramos.toMutableList()
        when (i) { 0 -> t.removeAt(0); s.puntos.size - 1 -> t.removeAt(t.size - 1); else -> { val u = une(p[i - 1], p[i], t[i].modo); t.removeAt(i); t[i - 1] = u } }
        pon(Plano(p, t))
    }

    /** Vuelve a la salida por el camino más directo (que puede ser otro). */
    fun cierra() = calcula {
        val s = plano; if (s.puntos.size < 2) return@calcula
        val t = une(s.recorrido.last(), s.recorrido.first(), modo); pon(Plano(s.puntos + t.puntos.last(), s.tramos + t))
    }

    /** Vuelve por donde ha venido. */
    fun regresa() { val s = plano; if (s.puntos.size < 2 || trabajando) return; pon(Plano(s.puntos + s.puntos[0], s.tramos + Tramo(s.tramos.last().modo, s.recorrido.reversed()))) }

    fun invierte() { val s = plano; if (s.tramos.isEmpty() || trabajando) return; pon(Plano(s.puntos.reversed(), s.tramos.reversed().map { it.copy(puntos = it.puntos.reversed()) })) }

    private var rumbo = 40
    /** Una ruta circular de los kilómetros que se pidan. Cada vez que se pulsa sale hacia otro lado. */
    fun circular(lat: Double, lon: Double, km: Double) = calcula {
        rumbo = (rumbo + 100) % 360
        val m = if (modo == Modo.RECTA) Modo.SENDERO else modo
        val p = Rutero.circular(TrackPt(lat, lon), km, rumbo, m)
        pon(Plano(listOf(p.first()), listOf(Tramo(m, p))))
    }
}
