package com.iparsan.maprog.ui.explore

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.iparsan.maprog.remote.Place
import com.iparsan.maprog.remote.Profile
import com.iparsan.maprog.remote.RemoteTrail
import com.iparsan.maprog.remote.SearchQuery
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.remote.Sort
import com.iparsan.maprog.util.Pasos
import com.iparsan.maprog.util.TrackMath
import com.iparsan.maprog.util.TrackPt
import com.iparsan.maprog.util.Ubicacion
import com.iparsan.maprog.util.Vista
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/** Las rutas que se enseñan abajo en el mapa. */
class Tarjetas(val rutas: List<RemoteTrail>, val que: Que, /** sur, oeste, norte, este del grupo tocado */ val caja: DoubleArray? = null, val serie: Int = siguiente++) {
    enum class Que { ZONA, CERCANAS, PASAN }
    val titulo: String get() = when (que) {
        Que.ZONA -> if (rutas.size == 1) "1 ruta en esta zona" else "${rutas.size} rutas en esta zona"
        Que.CERCANAS -> if (rutas.size == 1) "1 ruta" else "Esta y ${rutas.size - 1} cercanas"
        Que.PASAN -> if (rutas.size == 1) "1 ruta pasa por aquí" else "${rutas.size} rutas pasan por aquí"
    }
    /** Las mismas con alguna más al final */
    fun mas(l: List<RemoteTrail>) = Tarjetas((rutas + l).distinctBy { it.id }, que, caja, serie)
    private companion object { var siguiente = 0 }
}

/** Estado del buscador. Sobrevive a girar el móvil y a cambiar de pestaña. */
class ExploreViewModel(app: Application) : AndroidViewModel(app) {
    var query by mutableStateOf(SearchQuery()); private set
    var texto by mutableStateOf("")
    var rutas by mutableStateOf<List<RemoteTrail>>(emptyList()); private set
    var personas by mutableStateOf<List<Profile>>(emptyList()); private set
    var cargando by mutableStateOf(false); private set
    var cargandoMas by mutableStateOf(false); private set
    var quedan by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    /** Lo que se ve es lo último que se cargó, porque no hay conexión */
    var guardadas by mutableStateOf(false); private set
    var modoMapa by mutableStateOf(false)
    var posicion by mutableStateOf<Pair<Double, Double>?>(null); private set

    // ---------- Mapa ----------

    /** Dónde se dejó el mapa: al volver de ver una ruta sigue en el mismo sitio */
    var vista: Vista? = null
    /** Rutas de las tarjetas de abajo del mapa, y cuál de ellas está elegida */
    var tarjetas by mutableStateOf<Tarjetas?>(null)
    /** Trazados ya descargados, para pintar las rutas en el mapa */
    val trazos = mutableStateMapOf<String, List<TrackPt>>()
    private val pidiendo = HashSet<String>()
    private var antesDePaso: SearchQuery? = null

    fun abreTarjetas(rutas: List<RemoteTrail>, que: Tarjetas.Que, caja: DoubleArray? = null) { if (rutas.isNotEmpty()) tarjetas = Tarjetas(rutas.distinctBy { it.id }, que, caja) }

    fun pideTrazos(l: List<RemoteTrail>) {
        val faltan = l.map { it.id }.filter { it !in trazos && it !in pidiendo }
        if (faltan.isEmpty()) return
        pidiendo += faltan
        viewModelScope.launch {
            faltan.chunked(40).forEach { ids ->
                runCatching { withContext(Dispatchers.Default) { Social.trazados(ids).mapValues { (_, p) -> TrackMath.simplify(p, 6.0) } } }.onSuccess { nuevos ->
                    if (trazos.size > 400) { val seQuedan = (rutas + tarjetas?.rutas.orEmpty()).map { it.id }.toSet(); trazos.keys.filter { it !in seQuedan }.forEach { trazos.remove(it) } }
                    trazos.putAll(nuevos)
                }
                pidiendo -= ids.toSet()
            }
        }
    }

    /** Busca dónde estás y lo pone en el mapa, sin cambiar la búsqueda. */
    fun ubica(listo: (Pair<Double, Double>?) -> Unit) { viewModelScope.launch { listo(Ubicacion.actual(getApplication())?.let { (it.latitude to it.longitude).also { p -> posicion = p } }) } }

    private val copia = File(app.filesDir, "explora.json")
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private var trabajo: Job? = null
    private var iniciado = false
    /** Por dónde va la lista en el servidor. No es lo mismo que cuántas se ven: las de gente bloqueada no salen */
    private var siguiente = 0

    /** Primera carga: las rutas de tu zona si se sabe dónde estás; si no, las de toda España. */
    fun inicia() {
        if (iniciado || !Social.enabled) return
        iniciado = true
        viewModelScope.launch {
            // Mientras llega lo nuevo se enseña lo de la última vez
            leeCopia()?.let { if (rutas.isEmpty()) rutas = it }
            if (texto.isBlank()) { if (Ubicacion.alguna(getApplication())) cercaDeMi() else busca(query) }
        }
        // Aparte: con mala cobertura, esperar a esto dejaba la lista en blanco un buen rato
        viewModelScope.launch {
            Social.cuenta.map { it.id }.distinctUntilChanged().collect { id ->
                if (id != null) runCatching { Social.cargaBloqueados() }.onSuccess { rutas = rutas.filter { it.userId == null || it.userId !in Social.bloqueados } }
            }
        }
    }

    /** Ha vuelto la conexión: si lo que se ve es viejo o un error, se vuelve a pedir solo. */
    fun vuelveLaRed() { if (iniciado && !cargando && (guardadas || error != null)) busca(query) }

    fun cercaDeMi() {
        // Es una búsqueda más: si mientras te sitúa escribes un nombre, manda lo que has escrito
        trabajo?.cancel()
        trabajo = viewModelScope.launch {
            cargando = true
            val p = Ubicacion.actual(getApplication())
            if (p == null) {
                cargando = false
                if (rutas.isEmpty() || guardadas) lanza(query)
                else error = "No se sabe dónde estás. Enciende la ubicación del móvil y vuelve a probar."
                return@launch
            }
            posicion = p.latitude to p.longitude
            // Al servidor va la posición redondeada a 1 km: para buscar rutas no hace falta saber en qué calle estás
            val lat = Math.round(p.latitude * 100) / 100.0; val lon = Math.round(p.longitude * 100) / 100.0
            // Radio que reúna unas cuantas rutas
            val (cercanas, radio) = try { Social.cercaDe(lat, lon) } catch (e: CancellationException) { throw e } catch (e: Exception) { null to 40 }
            if (cercanas?.isEmpty() == true) {
                // De viaje fuera de España, mejor todas que una lista vacía
                android.widget.Toast.makeText(getApplication(), "No hay rutas a menos de $radio km de ti", android.widget.Toast.LENGTH_LONG).show()
                lanza(query.copy(near = null, nearMe = false, sort = if (query.sort == Sort.NEAREST) Sort.POPULAR else query.sort, bbox = null))
                return@launch
            }
            lanza(query.copy(near = Place(0, "tu posición", lat, lon), nearMe = true, radiusKm = radio, sort = Sort.NEAREST, bbox = null))
        }
    }

    /** Rutas que pasan por el sitio que se ha mantenido pulsado en el mapa, empiecen donde empiecen. */
    fun buscaPaso(lat: Double, lon: Double) {
        trabajo?.cancel()
        if (query.paso == null) antesDePaso = query
        tarjetas = null
        trabajo = viewModelScope.launch {
            Pasos.prepara(getApplication())
            val ids = Pasos.por(lat, lon).ifEmpty { Pasos.por(lat, lon, 1200.0) }
            lanza(SearchQuery(ids = ids.ifEmpty { setOf("00000000-0000-0000-0000-000000000000") }, paso = lat to lon), 150)
        }
    }
    /** Vuelve a lo que se estaba buscando antes de mantener pulsado. */
    fun quitaPaso() { val q = antesDePaso ?: SearchQuery(); antesDePaso = null; trabajo?.cancel(); trabajo = viewModelScope.launch { lanza(q) } }

    fun quitaCerca() = busca(query.copy(near = null, nearMe = false, sort = if (query.sort == Sort.NEAREST) Sort.POPULAR else query.sort))

    /** Mientras se escribe: espera a que pares un momento antes de buscar. */
    fun escribe(t: String) {
        texto = t
        trabajo?.cancel()
        trabajo = viewModelScope.launch {
            delay(450)
            if (t.isBlank() || t.trim().length >= 3) lanza(conTexto(t))
            else if (cargando) lanza(query) // se ha cortado una búsqueda a medias para escribir: hay que terminarla
        }
    }

    fun buscaTexto() = busca(conTexto(texto))

    /** Al buscar por nombre se busca en toda España, no solo cerca de ti. */
    private fun conTexto(t: String): SearchQuery {
        val q = query.copy(text = t.trim(), bbox = null, ids = null, paso = null)
        return if (t.isNotBlank() && q.nearMe) q.copy(near = null, nearMe = false, sort = Sort.POPULAR) else q
    }

    fun busca(q: SearchQuery) {
        trabajo?.cancel() // la respuesta de una búsqueda anterior ya no puede pisar a la nueva
        trabajo = viewModelScope.launch { lanza(q) }
    }

    fun buscaEnMapa(caja: DoubleArray) {
        if (query.paso != null) return // se están viendo las de un sitio: mover el mapa no las cambia
        trabajo?.cancel()
        trabajo = viewModelScope.launch { delay(500); lanza(query.copy(bbox = caja, near = null, nearMe = false, sort = if (query.sort == Sort.NEAREST) Sort.POPULAR else query.sort), 200) }
    }

    private suspend fun lanza(q: SearchQuery, cuantas: Int = if (modoMapa && q.bbox != null) 200 else Social.POR_PAGINA) {
        query = q
        cargando = true; error = null
        try {
            val p = Social.pagina(q, 0, cuantas)
            rutas = p.rutas; quedan = p.quedan; siguiente = p.siguiente; guardadas = false
            personas = if (q.text.length >= 3) runCatching { Social.searchPeople(q.text) }.getOrDefault(emptyList()) else emptyList()
            currentCoroutineContext().ensureActive() // una búsqueda cortada no toca lo que está haciendo la siguiente
            if (q.text.isEmpty() && q.bbox == null && q.ids == null && p.rutas.isNotEmpty()) escribeCopia(p.rutas)
            cargando = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = Social.explica(e); cargando = false
            if (rutas.isEmpty()) leeCopia()?.let { rutas = it }
            guardadas = rutas.isNotEmpty()
        }
    }

    fun mas() {
        if (!quedan || cargando || cargandoMas) return
        cargandoMas = true
        viewModelScope.launch {
            val q = query; var vueltas = 0
            try {
                // Una página puede venir entera de rutas que no se enseñan: entonces se pide otra
                while (q == query && quedan && vueltas++ < 5) {
                    val p = Social.pagina(q, siguiente); if (q != query) break
                    val antes = rutas.size; rutas = (rutas + p.rutas).distinctBy { it.id }; quedan = p.quedan; siguiente = p.siguiente
                    if (rutas.size > antes) break
                }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { } finally { cargandoMas = false }
        }
    }

    /** Metros desde donde estás hasta la salida de la ruta. */
    fun distanciaA(r: RemoteTrail): Double? = posicion?.takeIf { query.nearMe }?.let { Social.distKm(it.first, it.second, r.startLat, r.startLon) * 1000 }

    private suspend fun leeCopia(): List<RemoteTrail>? = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString(ListSerializer(RemoteTrail.serializer()), copia.readText()) }.getOrNull()
    }
    private suspend fun escribeCopia(l: List<RemoteTrail>) = withContext(Dispatchers.IO) {
        runCatching { copia.writeText(json.encodeToString(ListSerializer(RemoteTrail.serializer()), l)) }
    }
}
