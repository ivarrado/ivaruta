package com.iparsan.maprog.ui.explore

import android.app.Application
import androidx.compose.runtime.getValue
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
import com.iparsan.maprog.util.Ubicacion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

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

    private val copia = File(app.filesDir, "explora.json")
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private var trabajo: Job? = null
    private var iniciado = false

    /** Primera carga: las rutas de tu zona si se sabe dónde estás; si no, las de toda España. */
    fun inicia() {
        if (iniciado || !Social.enabled) return
        iniciado = true
        viewModelScope.launch {
            // Mientras llega lo nuevo se enseña lo de la última vez
            leeCopia()?.let { if (rutas.isEmpty()) rutas = it }
            runCatching { Social.cargaBloqueados() }
            if (Ubicacion.alguna(getApplication())) cercaDeMi() else busca(query)
        }
    }

    fun cercaDeMi() {
        viewModelScope.launch {
            cargando = true
            val p = Ubicacion.actual(getApplication())
            if (p == null) {
                cargando = false
                if (rutas.isEmpty() || guardadas) busca(query)
                else error = "No se sabe dónde estás. Enciende la ubicación del móvil y vuelve a probar."
                return@launch
            }
            posicion = p.latitude to p.longitude
            // Al servidor va la posición redondeada a 1 km: para buscar rutas no hace falta saber en qué calle estás
            val lat = Math.round(p.latitude * 100) / 100.0; val lon = Math.round(p.longitude * 100) / 100.0
            // Radio que reúna unas cuantas rutas
            val radio = runCatching { Social.cercaDe(lat, lon).second }.getOrDefault(40)
            busca(query.copy(near = Place(0, "tu posición", lat, lon), nearMe = true, radiusKm = radio, sort = Sort.NEAREST, bbox = null))
        }
    }

    /** Rutas que pasan por el sitio que se ha mantenido pulsado en el mapa, empiecen donde empiecen. */
    fun buscaPaso(lat: Double, lon: Double) {
        trabajo?.cancel()
        trabajo = viewModelScope.launch {
            Pasos.prepara(getApplication())
            val ids = Pasos.por(lat, lon).ifEmpty { Pasos.por(lat, lon, 1200.0) }
            lanza(SearchQuery(ids = ids.ifEmpty { setOf("00000000-0000-0000-0000-000000000000") }, paso = lat to lon), 150)
        }
    }
    fun quitaPaso() = busca(SearchQuery())

    fun quitaCerca() = busca(query.copy(near = null, nearMe = false, sort = if (query.sort == Sort.NEAREST) Sort.POPULAR else query.sort))

    /** Mientras se escribe: espera a que pares un momento antes de buscar. */
    fun escribe(t: String) {
        texto = t
        trabajo?.cancel()
        trabajo = viewModelScope.launch {
            delay(450)
            if (t.isBlank() || t.trim().length >= 3) lanza(conTexto(t))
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

    private suspend fun lanza(q: SearchQuery, cuantas: Int = Social.POR_PAGINA) {
        query = q
        cargando = true; error = null
        try {
            val p = Social.pagina(q, 0, cuantas)
            rutas = p.rutas; quedan = p.quedan; guardadas = false
            personas = if (q.text.length >= 3) runCatching { Social.searchPeople(q.text) }.getOrDefault(emptyList()) else emptyList()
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
            val q = query
            runCatching { Social.pagina(q, rutas.size) }.onSuccess { p ->
                if (q == query) { rutas = (rutas + p.rutas).distinctBy { it.id }; quedan = p.quedan }
            }
            cargandoMas = false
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
