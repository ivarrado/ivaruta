package com.iparsan.maprog.ui.cimas

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.iparsan.maprog.recording.Recorder
import com.iparsan.maprog.util.Horizonte
import com.iparsan.maprog.util.Panorama
import com.iparsan.maprog.util.Sitios
import com.iparsan.maprog.util.Terreno
import com.iparsan.maprog.util.TrackMath
import com.iparsan.maprog.util.Ubicacion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Calcula el horizonte desde donde estás o desde un punto elegido en el mapa. */
class CimasViewModel(private val app: Application) : AndroidViewModel(app) {
    var horizonte by mutableStateOf<Horizonte?>(null); private set
    var error by mutableStateOf<String?>(null); private set
    var paso by mutableStateOf<String?>(null); private set
    /** El sitio desde el que se mira no es donde estás: la brújula del móvil no sirve */
    var elegido by mutableStateOf(false); private set
    private var trabajo: Job? = null
    private var mirando: Job? = null

    fun desdeAqui() {
        elegido = false; trabajo?.cancel()
        trabajo = viewModelScope.launch {
            error = null; paso = "Buscando tu posición"
            val s = Recorder.state.value
            val p = if (s.lastLat != null && s.active) Triple(s.lastLat!!, s.lastLon!!, s.lastEle.takeIf { s.hayAltitud })
            else Ubicacion.actual(app)?.let { Triple(it.latitude, it.longitude, null) }
            if (p == null) { paso = null; error = if (Ubicacion.alguna(app)) "No se sabe dónde estás. Enciende la ubicación del móvil y vuelve a probar." else "Para saber qué montañas tienes delante hace falta tu ubicación. Solo se usa en el móvil."; if (horizonte != null) horizonte = null; return@launch }
            calcula(p.first, p.second, p.third)
        }
    }

    /** Al volver a la pantalla: si te has movido medio kilómetro, lo que se ve ya no es lo mismo. */
    fun alDia() {
        val h = horizonte ?: return; if (elegido || trabajo?.isActive == true || mirando?.isActive == true) return
        mirando = viewModelScope.launch {
            val s = Recorder.state.value
            val p = if (s.active && s.lastLat != null && s.lastLon != null) s.lastLat to s.lastLon else Ubicacion.actual(app)?.let { it.latitude to it.longitude } ?: return@launch
            if (TrackMath.distance(h.lat, h.lon, p.first, p.second) > 500) desdeAqui()
        }
    }

    fun desde(lat: Double, lon: Double) { elegido = true; trabajo?.cancel(); trabajo = viewModelScope.launch { error = null; calcula(lat, lon, null) } }

    private suspend fun calcula(lat: Double, lon: Double, altura: Double?) {
        paso = "Cargando el relieve"
        Sitios.prepara(app)
        // Los primeros 14 km con más detalle; el resto, hasta 90 km, con menos: son unos 3 MB la primera vez y luego quedan guardados
        val cerca = Terreno.zona(lat, lon, CERCA_M, 11) { a, b -> paso = "Cargando el relieve, ${a * 100 / (b * 3)} %" }
        val lejos = Terreno.zona(lat, lon, ALCANCE_M, 9) { a, b -> paso = "Cargando el relieve, ${33 + a * 67 / b} %" }
        if (cerca.vacio || lejos.vacio) { paso = null; error = "Hace falta conexión para cargar el relieve de esta zona. Después funciona sin cobertura."; return }
        paso = "Buscando las cimas"
        horizonte = withContext(Dispatchers.Default) {
            Panorama.calcula(lat, lon, altura, cerca, lejos, CERCA_M, ALCANCE_M, Sitios.cerca(lat, lon, ALCANCE_M, "C").filter { it.nombre.isNotEmpty() })
        }
        paso = null
    }

    companion object {
        const val CERCA_M = 14_000.0
        const val ALCANCE_M = 90_000.0

        /** Guarda el relieve de una ruta, para usar las cimas en ella sin cobertura. */
        suspend fun guarda(lat: Double, lon: Double) { Terreno.zona(lat, lon, CERCA_M, 11); Terreno.zona(lat, lon, ALCANCE_M, 9) }
    }
}
