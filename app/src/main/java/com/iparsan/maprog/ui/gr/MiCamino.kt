package com.iparsan.maprog.ui.gr

import android.content.Context
import android.content.SharedPreferences
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.remote.EtapaCamino
import com.iparsan.maprog.remote.Modo
import com.iparsan.maprog.remote.Rutero
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.util.Nombres
import com.iparsan.maprog.util.Segmento
import com.iparsan.maprog.util.TrackMath
import com.iparsan.maprog.util.TrackPt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Una etapa en la red de Caminos, que hace el servidor (supabase/functions/red-caminos/red.ts).
 * [m] metros, [p] trazado simplificado, [a] la que sigue (-1: ya es Santiago), [f] por dónde se entra en ella (0 a 1), [c] coste desde su final hasta Santiago, [r] 1 si se anda al revés.
 */
@Serializable
data class NodoRed(val i: String, val m: Double, val p: String, val a: Int, val f: Double = 0.0, val c: Double = -1.0, val r: Int = 0)

/** Una etapa oficial, o lo que se anda de ella si se entra por la mitad: desde [de] (0 a 1) hasta el final. */
data class Trozo(val etapa: EtapaCamino, val de: Double, val alReves: Boolean, val metros: Double, val linea: List<TrackPt>) {
    /** Con la que se apunta como hecha: las enteras, igual que en la lista de su Camino */
    val clave = if (de == 0.0) etapa.id else "${etapa.id}@${Math.round(de * 100)}"
    val camino = etapa.ref ?: "Camino de Santiago"
    val codigo = etapa.codigo.substringBefore('-')
    val enBarco get() = etapa.activity == "boat"
    private val pueblos = Nombres.de(etapa.name, etapa.ref).titulo.split(" – ").let { if (it.size < 2) emptyList() else if (alReves) it.reversed() else it }
    val desde = pueblos.firstOrNull(); val hasta = pueblos.lastOrNull()
}

/** Lo que se anda en un día: casi siempre una etapa oficial; donde se cambia de Camino, los trozos de dos. */
data class Jornada(val trozos: List<Trozo>, val desde: String, val hasta: String) {
    val metros = trozos.sumOf { it.metros }
    val desnivel = trozos.sumOf { it.etapa.elevGainM * (1 - it.de) }
    val enBarco = trozos.all { it.enBarco }
    /** La etapa oficial, si es una entera y en su sentido: entonces tiene su propia ficha */
    val oficial = trozos.singleOrNull()?.takeIf { it.de == 0.0 && !it.alReves }?.etapa
    val clave = trozos.joinToString("+") { it.clave }
    fun hecha(si: Set<String>) = trozos.all { it.clave in si }
}

/** Dónde se entra en la red: a [lejos] metros de la salida, por la parte [f] de la etapa [nodo]. */
data class Entrada(val nodo: Int, val f: Double, val lejos: Double, val lat: Double, val lon: Double)

/** Un recorrido entero hasta Santiago. */
data class Propuesta(val entrada: Entrada, val jornadas: List<Jornada>) {
    val metros = jornadas.sumOf { it.metros }
    val desnivel = jornadas.sumOf { it.desnivel }
    /** Los Caminos por los que pasa y lo que se anda de cada uno, en orden */
    val caminos: List<Pair<String, Double>> = ArrayList<Pair<String, Double>>().also { l -> for (t in jornadas.flatMap { it.trozos }) if (l.lastOrNull()?.first == t.camino) l[l.size - 1] = t.camino to l.last().second + t.metros else l += t.camino to t.metros }
    /** Desde la salida se llega andando, y se hace el primer día */
    val andando = entrada.lejos in CERCA_M..ANDANDO_M && jornadas.firstOrNull()?.let { !it.enBarco && it.metros + entrada.lejos * 1.3 <= DIA_M } == true

    companion object {
        /** Más cerca que esto, el Camino pasa por la puerta */
        const val CERCA_M = 150.0
        const val ANDANDO_M = 8_000.0
        /** Lo que se junta como mucho en un día cuando hay que unir dos trozos */
        const val DIA_M = 32_000.0
    }
}

/** La red entera, lista para preguntar por un sitio. */
class RedCaminos(private val nodos: List<NodoRed>, etapas: List<EtapaCamino>) {
    private val etapa = etapas.associateBy { it.id }
    private val lineas = nodos.map { Rutero.polilinea(it.p, 1e4) }
    private fun codigo(n: Int) = etapa[nodos[n].i]?.codigo.orEmpty()
    private fun camino(n: Int) = codigo(n).substringBefore('-')
    private fun variante(n: Int) = codigo(n).lastOrNull()?.let { it in 'b'..'z' } == true

    /** El punto más cercano de cada etapa desde la que se llega a Santiago. */
    private fun entradas(lat: Double, lon: Double): List<Entrada> = nodos.indices.mapNotNull { n ->
        val p = lineas[n]; if (nodos[n].c < 0 || p.size < 2 || nodos[n].i !in etapa) return@mapNotNull null
        var mejor: Segmento.Proyeccion? = null; var hasta = 0.0; var ac = 0.0
        for (k in 1 until p.size) {
            val s = Segmento.proyecta(lat, lon, p[k - 1], p[k]); val l = TrackMath.distance(p[k - 1], p[k])
            if (mejor == null || s.distanciaM < mejor.distanciaM) { mejor = s; hasta = ac + l * s.t }
            ac += l
        }
        // A punto de acabar ya no se entra en ella, sino en la siguiente. Y de lejos la distancia en plano engaña: se mide sobre la esfera
        mejor?.takeIf { ac - hasta >= MINIMO_M }?.let { Entrada(n, hasta / ac, TrackMath.distance(lat, lon, it.lat, it.lon), it.lat, it.lon) }
    }

    /**
     * El Camino más cercano a un sitio y, si los hay, otros dos que pasan cerca. Donde van varios juntos se coge el que antes llega,
     * con ventaja para los conocidos: en Bilbao, el del Norte. Vacío si ya se está en Santiago.
     */
    fun propone(lat: Double, lon: Double): List<Propuesta> {
        if (nodos.indices.any { nodos[it].a < 0 && nodos[it].c >= 0 && lineas[it].last().let { p -> TrackMath.distance(lat, lon, p.lat, p.lon) } < 1000 }) return emptyList()
        val todas = entradas(lat, lon); val minimo = todas.minOfOrNull { it.lejos } ?: return emptyList()
        fun queda(e: Entrada) = e.lejos * 1.3 + nodos[e.nodo].let { (1 - e.f) * it.m + it.c } + (if (variante(e.nodo)) 60_000 else 0) - if (Caminos.conocido(camino(e.nodo))) 40_000 else 0
        fun mejor(l: List<Entrada>): Propuesta? { val d = l.minOfOrNull { it.lejos } ?: return null; return l.filter { it.lejos <= d + (d * 0.15).coerceIn(400.0, 3000.0) }.sortedBy(::queda).firstNotNullOfOrNull { desde(it) } }
        val primera = mejor(todas) ?: return emptyList()
        val out = arrayListOf(primera); val usados = primera.codigos().toMutableSet()
        while (out.size < 3) {
            val otra = mejor(todas.filter { camino(it.nodo) !in usados && it.lejos <= maxOf(25_000.0, minimo + minOf(minimo / 2, 50_000.0)) }) ?: break
            // Dos Caminos que solo se distinguen en el primer trozo no son dos opciones
            if (otra.jornadas.flatMap { it.trozos }.sumOf { if (it.codigo !in usados) it.metros else 0.0 } > 10_000) out += otra
            usados += camino(otra.entrada.nodo)
        }
        return out
    }
    private fun Propuesta.codigos() = jornadas.flatMap { it.trozos }.map { it.codigo }.toSet()

    /** Vuelve a hacer el recorrido de un plan guardado. */
    fun repite(p: MiCamino.Plan): Propuesta? {
        val n = nodos.indices.firstOrNull { nodos[it].i == p.etapa && (nodos[it].r == 1) == p.alReves } ?: return propone(p.origen.lat, p.origen.lon).firstOrNull()
        return entradas(p.origen.lat, p.origen.lon).firstOrNull { it.nodo == n }?.let { desde(it) }
    }
    fun plan(p: Propuesta, origen: MiCamino.Sitio) = nodos[p.entrada.nodo].let { MiCamino.Plan(origen, it.i, it.r == 1) }

    /** Encadena las etapas desde [e] hasta Santiago. */
    fun desde(e: Entrada): Propuesta? {
        val trozos = ArrayList<Trozo>(); var n = e.nodo; var f = e.f; var vueltas = 0
        while (n >= 0) {
            val x = nodos[n]; val et = etapa[x.i] ?: return null
            if (vueltas++ > nodos.size) return null
            // Un par de cientos de metros al principio o al final no son un trozo aparte
            val de = if (f * x.m < MINIMO_M) 0.0 else f
            if ((1 - de) * x.m >= MINIMO_M) trozos += Trozo(et, de, x.r == 1, (1 - de) * x.m, corta(lineas[n], de))
            f = x.f; n = x.a
        }
        return if (trozos.isEmpty()) null else Propuesta(e, jornadas(trozos))
    }

    private fun jornadas(l: List<Trozo>): List<Jornada> {
        val dias = ArrayList<MutableList<Trozo>>()
        for (t in l) {
            val d = dias.lastOrNull(); val m = d?.sumOf { it.metros } ?: 0.0
            // Al cambiar de Camino quedan trozos sueltos: los cortos se andan con el día de antes o con el siguiente
            val corto = d != null && (t.de > 0 || d.any { it.de > 0 }) && (t.metros < 7000 || m < 7000)
            if (corto && m + t.metros <= Propuesta.DIA_M && !t.enBarco && d!!.none { it.enBarco } && TrackMath.distance(d.last().linea.last(), t.linea.first()) < 3000) d += t else dias += mutableListOf(t)
        }
        var antes: String? = null
        return dias.map { d ->
            val hasta = d.last().hasta ?: Nombres.de(d.last().etapa.name, d.last().etapa.ref).titulo
            Jornada(d, (if (d[0].de == 0.0) d[0].desde else null) ?: antes ?: "", hasta).also { antes = hasta }
        }
    }

    companion object {
        private const val MINIMO_M = 300.0
        /** El final de una línea, desde la parte [de] (0 a 1). */
        internal fun corta(p: List<TrackPt>, de: Double): List<TrackPt> {
            if (de <= 0 || p.size < 2) return p
            val c = TrackMath.cumulative(p); val m = c.last() * de; val k = c.indexOfFirst { it > m }.takeIf { it > 0 } ?: return p.takeLast(2)
            val a = p[k - 1]; val b = p[k]; val t = (m - c[k - 1]) / (c[k] - c[k - 1])
            return listOf(TrackPt(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t, a.ele + (b.ele - a.ele) * t)) + p.drop(k)
        }

        private var memoria: RedCaminos? = null
        private val json = Json { ignoreUnknownKeys = true }
        /** Lo guardado en el móvil; se vuelve a pedir si tiene más de una semana. */
        suspend fun carga(ctx: Context): RedCaminos = withContext(Dispatchers.IO) {
            memoria?.let { return@withContext it }
            val f = File(ctx.filesDir, "red_caminos.json"); val ser = ListSerializer(NodoRed.serializer())
            fun lee() = runCatching { json.decodeFromString(ser, f.readText()) }.getOrNull()?.takeIf { it.isNotEmpty() }
            val copia = if (f.exists() && System.currentTimeMillis() - f.lastModified() < 7 * 86_400_000L) lee() else null
            val nodos = copia ?: try { Social.redCaminos().also { f.writeText(json.encodeToString(ser, it)) } } catch (e: CancellationException) { throw e } catch (e: Exception) { lee() ?: throw e }
            val etapas = Caminos.todos(ctx).flatMap { c -> c.etapas + c.variantes.values.flatten() }
            RedCaminos(nodos, etapas).also { memoria = it }
        }
    }
}

/** Tu Camino: de dónde sales y lo que has decidido hacer. Se guarda en el móvil, y no entra en la copia de seguridad de Google porque dice dónde vives. */
object MiCamino {
    /** [nombre]: «tu casa», «Loja, Granada»… */
    @Serializable data class Sitio(val lat: Double, val lon: Double, val nombre: String)
    /** [abiertas]: las jornadas que no son una etapa oficial se guardan como ruta tuya la primera vez que se abren */
    @Serializable data class Plan(val origen: Sitio, val etapa: String, val alReves: Boolean = false, val abiertas: Map<String, Long> = emptyMap())
    const val CASA = "tu casa"

    private val json = Json { ignoreUnknownKeys = true }
    private var prefs: SharedPreferences? = null
    private val _plan = MutableStateFlow<Plan?>(null); private val _casa = MutableStateFlow<Sitio?>(null)
    val plan: StateFlow<Plan?> = _plan.asStateFlow()
    val casa: StateFlow<Sitio?> = _casa.asStateFlow()

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("mi_camino", Context.MODE_PRIVATE)
        _plan.value = prefs?.getString("plan", null)?.let { runCatching { json.decodeFromString<Plan>(it) }.getOrNull() }
        _casa.value = prefs?.getString("casa", null)?.let { runCatching { json.decodeFromString<Sitio>(it) }.getOrNull() }
    }
    fun empieza(p: Plan?) { _plan.value = p; prefs?.edit()?.putString("plan", p?.let { json.encodeToString(it) })?.apply() }
    fun ponCasa(s: Sitio?) { _casa.value = s; prefs?.edit()?.putString("casa", s?.let { json.encodeToString(it) })?.apply() }

    /** El trazado de verdad de una jornada. */
    private suspend fun recorrido(j: Jornada): List<TrackPt> {
        val t = Social.trazados(j.trozos.map { it.etapa.id }.distinct())
        val p = ArrayList<TrackPt>()
        for (x in j.trozos) p += RedCaminos.corta((t[x.etapa.id] ?: error("Falta el trazado de una etapa")).let { if (x.alReves) it.reversed() else it }.map { it.copy(time = 0) }, x.de)
        return p
    }

    /** Las que se abren antes de empezar un plan: así no se guardan dos veces */
    private val vistas = HashMap<String, Long>()

    /**
     * Guarda la jornada como ruta planificada, o encuentra la que ya se guardó. Con [desde], delante va el camino desde
     * la salida; si no se puede calcular, se guarda sin él y [sinLlegada] lo dice.
     */
    suspend fun abre(j: Jornada, n: Int, titulo: String, desde: Sitio?, sinLlegada: () -> Unit): Long {
        val repo = MaprogApp.instance.repo; val clave = (desde?.let { "${it.lat},${it.lon}+" } ?: "") + j.clave
        (_plan.value?.abiertas?.get(clave) ?: vistas[clave])?.let { id -> if (repo.trails.trail(id) != null) return id }
        val p = recorrido(j)
        val llegada = if (desde == null) emptyList() else try { Rutero.tramo(TrackPt(desde.lat, desde.lon), p.first(), Modo.SENDERO) } catch (e: CancellationException) { throw e } catch (e: Exception) { sinLlegada(); emptyList() }
        val que = j.trozos.joinToString(" y ") { t -> t.camino + (Nombres.de(t.etapa.name, t.etapa.ref).etapa?.let { ", " + it.lowercase() } ?: "") }
        val id = repo.savePlan("Camino a Santiago, día $n. $titulo", "$que. Sigue siempre las flechas y la señalización sobre el terreno. Etapas © FEAACS e IGN, CC BY 4.0.", "hiking", llegada + p)
        // Sin la llegada no se apunta: la próxima vez, con conexión, saldrá entera
        if (desde == null || llegada.isNotEmpty()) { vistas[clave] = id; _plan.value?.let { empieza(it.copy(abiertas = it.abiertas + (clave to id))) } }
        return id
    }
}
