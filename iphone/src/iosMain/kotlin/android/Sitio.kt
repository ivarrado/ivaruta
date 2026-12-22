@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@file:Suppress("UNUSED_PARAMETER", "unused", "DEPRECATION")
package android.location

import android.os.Handler
import android.os.Looper
import compat.System
import compat.SecurityException
import kotlinx.cinterop.useContents
import platform.CoreLocation.CLActivityTypeFitness
import platform.CoreLocation.CLAuthorizationStatus
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.CoreLocation.kCLDistanceFilterNone
import platform.CoreLocation.kCLLocationAccuracyBest
import platform.CoreLocation.kCLLocationAccuracyHundredMeters
import platform.CoreLocation.kCLLocationAccuracyNearestTenMeters
import platform.Foundation.NSError
import platform.Foundation.timeIntervalSince1970
import platform.darwin.NSObject

class Location(val provider: String?) {
    var latitude = 0.0; var longitude = 0.0; var altitude = 0.0; var accuracy = 0f; var time = 0L; var speed = 0f; var bearing = 0f; var verticalAccuracyMeters = 0f
    internal var conAltura = false; internal var conVelocidad = false; internal var conRumbo = false
    fun hasAltitude() = conAltura
    /** iOS ya da la altura sobre el nivel del mar */
    fun hasMslAltitude() = conAltura
    val mslAltitudeMeters get() = altitude
    fun hasVerticalAccuracy() = conAltura
    fun hasSpeed() = conVelocidad
    fun hasBearing() = conRumbo
    internal fun copia(t: Long) = Location(provider).also { it.latitude = latitude; it.longitude = longitude; it.altitude = altitude; it.accuracy = accuracy; it.time = t; it.verticalAccuracyMeters = verticalAccuracyMeters; it.conAltura = conAltura }
}

interface LocationListener {
    fun onLocationChanged(location: Location)
    fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
    fun onProviderEnabled(provider: String) {}
    fun onProviderDisabled(provider: String) {}
}
class OnNmeaMessageListener(internal val f: (String, Long) -> Unit)

/** El GPS del iPhone (CoreLocation) con la forma del de Android. Un solo aparato para toda la app, que atiende a varios oyentes. */
class LocationManager internal constructor() {
    private class Oyente(val cada: Long, val metros: Float, val o: LocationListener) { var ultimo = 0L; var donde: Location? = null }
    private val oyentes = ArrayList<Oyente>(); private var ultima: Location? = null
    private var enFondo = false
    private val permisos = ArrayList<() -> Unit>()

    private val delegado = object : NSObject(), CLLocationManagerDelegateProtocol {
        override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) { didUpdateLocations.forEach { (it as? CLLocation)?.let(::llega) } }
        override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) {}
        override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
            miraSiEsta()
            if (estado != kCLAuthorizationStatusNotDetermined) { permisos.toList().forEach { it() }; permisos.clear() }
            if (conPermiso && oyentes.isNotEmpty()) arranca()
        }
    }
    private val lm = CLLocationManager().apply { delegate = delegado; activityType = CLActivityTypeFitness; pausesLocationUpdatesAutomatically = false; distanceFilter = kCLDistanceFilterNone }
    private val estado: CLAuthorizationStatus get() = lm.authorizationStatus
    internal val conPermiso get() = estado == kCLAuthorizationStatusAuthorizedAlways || estado == kCLAuthorizationStatusAuthorizedWhenInUse
    /** «Ubicación exacta» activada en los ajustes: con la aproximada (unos kilómetros) no se puede grabar */
    internal val exacta get() = conPermiso && lm.accuracyAuthorization == platform.CoreLocation.CLAccuracyAuthorization.CLAccuracyAuthorizationFullAccuracy
    internal val sinPreguntar get() = estado == kCLAuthorizationStatusNotDetermined
    internal fun pide(f: () -> Unit) { if (!sinPreguntar) f() else { permisos += f; lm.requestWhenInUseAuthorization() } }

    /** Si la ubicación está encendida en los ajustes. iOS no quiere que se pregunte desde el hilo de la pantalla: se guarda la última respuesta. */
    internal var encendida = true; private set
    private fun miraSiEsta() = platform.darwin.dispatch_async(platform.darwin.dispatch_get_global_queue(platform.posix.QOS_CLASS_UTILITY.toLong(), 0u)) {
        val si = CLLocationManager.locationServicesEnabled()
        platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) { if (si != encendida) { encendida = si; oyentes.toList().forEach { if (si) it.o.onProviderEnabled(GPS_PROVIDER) else it.o.onProviderDisabled(GPS_PROVIDER) } } }
    }
    init { miraSiEsta() }

    val allProviders: List<String> get() = listOf(GPS_PROVIDER)
    fun getProviders(soloEncendidos: Boolean): List<String> = if (conPermiso && encendida) allProviders else emptyList()
    fun isProviderEnabled(p: String) = p == GPS_PROVIDER && encendida
    fun getLastKnownLocation(p: String): Location? { if (!conPermiso) throw SecurityException("sin permiso"); return listOfNotNull(ultima, lm.location?.let(::pasa)).maxByOrNull { it.time } }
    fun addNmeaListener(o: OnNmeaMessageListener, h: Handler) = false
    fun removeNmeaListener(o: OnNmeaMessageListener) {}

    fun requestLocationUpdates(p: String, cada: Long, metros: Float, o: LocationListener, l: Looper) {
        if (!conPermiso) throw SecurityException("sin permiso")
        if (p != GPS_PROVIDER) throw IllegalArgumentException("No hay $p")
        val yaIba = oyentes.isNotEmpty(); oyentes.removeAll { it.o === o }; val nuevo = Oyente(cada, metros, o); oyentes += nuevo; miraSiEsta()
        // A quien llega con el GPS ya en marcha, iOS no le repite dónde está hasta que se mueve: se le da la última posición si es de ahora mismo, y si no, se pide otra
        val u = ultima
        if (yaIba && u != null && System.currentTimeMillis() - u.time < 5_000) compat.luego(0) { if (nuevo in oyentes && nuevo.donde == null) { nuevo.ultimo = u.time; nuevo.donde = u; o.onLocationChanged(u) } }
        else if (yaIba) lm.stopUpdatingLocation()
        arranca()
    }
    fun removeUpdates(o: LocationListener) { oyentes.removeAll { it.o === o }; if (oyentes.isEmpty()) lm.stopUpdatingLocation() else arranca() }

    /** Mientras se graba, el GPS sigue con la pantalla apagada y con otra app delante. Lo enciende y lo apaga el servicio de grabación. */
    internal fun segundoPlano(si: Boolean) { enFondo = si; lm.allowsBackgroundLocationUpdates = si; lm.showsBackgroundLocationIndicator = si }

    private fun arranca() {
        val cada = oyentes.minOf { it.cada }
        lm.desiredAccuracy = if (cada >= 10_000) kCLLocationAccuracyNearestTenMeters else kCLLocationAccuracyBest
        lm.startUpdatingLocation()
        if (simulador && !late) { late = true; late() }
    }
    /** Un iPhone de verdad dice dónde está cada segundo, aunque esté quieto. El simulado, solo al moverse: aquí se repite. */
    private val simulador = platform.Foundation.NSProcessInfo.processInfo.environment["SIMULATOR_DEVICE_NAME"] != null; private var late = false; private var visto = 0L
    private fun late() { compat.luego(1000) {
        if (oyentes.isEmpty()) late = false else { val u = ultima ?: lm.location?.let(::pasa); if (u != null && System.currentTimeMillis() - visto > 1500) reparte(u.copia(System.currentTimeMillis())); late() }
    } }

    private fun pasa(c: CLLocation) = Location(GPS_PROVIDER).apply {
        c.coordinate.useContents { this@apply.latitude = latitude; this@apply.longitude = longitude }
        accuracy = c.horizontalAccuracy.toFloat(); time = (c.timestamp.timeIntervalSince1970 * 1000).toLong()
        if (c.verticalAccuracy > 0) { conAltura = true; altitude = c.altitude; verticalAccuracyMeters = c.verticalAccuracy.toFloat() }
        if (c.speed >= 0) { conVelocidad = true; speed = c.speed.toFloat() }
        if (c.course >= 0) { conRumbo = true; bearing = c.course.toFloat() }
    }
    private fun llega(c: CLLocation) {
        if (c.horizontalAccuracy < 0) return
        val l = pasa(c); if (System.currentTimeMillis() - l.time > 15_000) { if (ultima == null) ultima = l; return } // una posición vieja que iOS tenía guardada
        visto = System.currentTimeMillis(); reparte(l)
    }
    private fun reparte(l: Location) {
        ultima = l
        // iOS avisa cada segundo: a cada oyente se le pasa solo cuando toca, como hace Android
        for (o in oyentes.toList()) {
            val d = o.donde
            // Quieto, iOS repite el mismo sitio exacto: si no se dejara pasar alguno, parecería que se ha perdido la señal
            val dt = l.time - o.ultimo
            if (d != null && (dt < o.cada - 300 || dt < 10_000 && com.iparsan.maprog.util.TrackMath.distance(d.latitude, d.longitude, l.latitude, l.longitude) < o.metros)) continue
            o.ultimo = l.time; o.donde = l; o.o.onLocationChanged(l)
        }
    }
    companion object { const val GPS_PROVIDER = "gps"; const val NETWORK_PROVIDER = "network" }
}
