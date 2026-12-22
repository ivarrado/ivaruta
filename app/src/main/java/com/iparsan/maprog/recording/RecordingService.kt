package com.iparsan.maprog.recording

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.OnNmeaMessageListener
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.BatteryManager
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.iparsan.maprog.R
import com.iparsan.maprog.remote.EnVivo
import com.iparsan.maprog.ui.MainActivity
import com.iparsan.maprog.util.Activity
import com.iparsan.maprog.util.Altimetro
import com.iparsan.maprog.util.Fmt
import com.iparsan.maprog.util.FollowEvent
import com.iparsan.maprog.util.Guia
import com.iparsan.maprog.util.Seguidor
import com.iparsan.maprog.util.TrackMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Servicio en primer plano que recibe el GPS mientras grabas o sigues una ruta,
 * aunque la app esté en segundo plano o con la pantalla apagada.
 * Usa el LocationManager de Android (sin servicios de Google) para que funcione en cualquier móvil.
 */
class RecordingService : Service(), LocationListener, SensorEventListener {

    private lateinit var lm: LocationManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val altimetro = Altimetro()
    private val voz by lazy { Voz(this) }
    private var enMarcha = false
    private var kmAnunciado = 0
    private var guia: Pair<FollowTarget, Guia>? = null
    private val nmea = OnNmeaMessageListener { frase, _ -> altimetro.nmea(frase) }
    /**
     * Las posiciones de las antenas y el wifi van con su propio oyente. Con el mismo del GPS, en los móviles que no
     * tienen esa ubicación (sin servicios de Google) la segunda petición falla y Android anula también la del GPS:
     * la grabación se quedaba en «Buscando GPS» para siempre.
     */
    private val antenas = object : LocationListener {
        override fun onLocationChanged(location: Location) = this@RecordingService.onLocationChanged(location)
        @Deprecated("Deprecated in Java") override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }
    private var tareas: Job? = null
    /** Sin esto, algunos móviles se duermen con la pantalla apagada y dejan huecos en la ruta. Caduca solo si la app falla. */
    private val despierto by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ivaruta:grabacion").apply { setReferenceCounted(false) } }
    private var avisadaPausa = false
    private var avisadaBateria = false
    private var avisadoCoche = false
    private var deprisa = 0
    private var vueltas = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        lm = getSystemService(LOCATION_SERVICE) as LocationManager
        createChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopEverything(); return START_NOT_STICKY }
            ACTION_PAUSE -> { Recorder.pause(); quitaAviso() }
            ACTION_RESUME -> { Recorder.resume(); quitaAviso() }
            ACTION_AHORRO -> { Ajustes.cambia { it.copy(modoGps = ModoGps.AHORRO) }; quitaAviso() }
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        try {
            ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), type)
        } catch (e: Exception) {
            // Android ha reiniciado el servicio en segundo plano y no le deja usar el GPS: se pide al usuario que abra la app.
            // Lo grabado está a salvo en el diario.
            Recorder.pause()
            avisa(getString(R.string.aviso_interrumpida), getString(R.string.aviso_interrumpida_texto))
            stopSelf()
            return START_NOT_STICKY
        }
        // Android reinicia el servicio si lo cerró por falta de memoria. Sin grabación que continuar, se apaga.
        if (!Recorder.state.value.active) { stopEverything(); return START_NOT_STICKY }
        arranca()
        actualizaNotificacion()
        return START_STICKY
    }

    private fun arranca() {
        if (enMarcha) return
        enMarcha = true
        activo = true
        kmAnunciado = (Recorder.state.value.stats.distanceM / 1000).toInt()
        pideGps()
        getSystemService(SensorManager::class.java)?.let { sm ->
            sm.getDefaultSensor(Sensor.TYPE_PRESSURE)?.let { sm.registerListener(this, it, 1_000_000) }
        }
        tareas?.cancel()
        tareas = scope.launch {
            launch {
                while (isActive) {
                    if (vueltas++ % 12 == 0) { mantenDespierto(); compruebaBateria() } // una vez por minuto
                    delay(5000)
                    Recorder.compruebaSenal(); actualizaNotificacion()
                    launch(Dispatchers.IO) { EnVivo.avanza(this@RecordingService, Recorder.state.value) }
                }
            }
            // Si se cambia el modo de GPS en Ajustes, se aplica sin parar la grabación
            launch { Ajustes.estado.map { it.modoGps }.distinctUntilChanged().drop(1).collect { pideGps(); mantenDespierto() } }
            launch { Recorder.state.map { it.status }.distinctUntilChanged().drop(1).collect { mantenDespierto() } }
        }
    }

    /** Solo mientras se graba, y no en el modo de ahorro: entre punto y punto pasan diez segundos y el móvil puede descansar. */
    private fun mantenDespierto() {
        val si = enMarcha && Recorder.state.value.status == RecStatus.RECORDING && Ajustes.actual.modoGps != ModoGps.AHORRO
        runCatching { if (si) despierto.acquire(3 * 60_000L) else if (despierto.isHeld) despierto.release() }
    }

    /** Con poca batería, propone gastar menos: lo peor que puede pasar en el monte es quedarse sin móvil. */
    private fun compruebaBateria() {
        val b = getSystemService(BatteryManager::class.java) ?: return
        val n = b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (b.isCharging || n > 20) { avisadaBateria = false; return }
        if (avisadaBateria || n !in 1..15 || Recorder.state.value.status != RecStatus.RECORDING || Ajustes.actual.modoGps == ModoGps.AHORRO) return
        avisadaBateria = true
        avisa("Te queda un $n % de batería", "En modo Ahorro la grabación gasta bastante menos", "Pasar a Ahorro" to ACTION_AHORRO)
    }

    @SuppressLint("MissingPermission")
    private fun pideGps() {
        val modo = Ajustes.actual.modoGps
        try {
            lm.removeUpdates(this)
            lm.removeUpdates(antenas)
            lm.removeNmeaListener(nmea)
            // Se pide aunque el GPS esté apagado: así empieza a grabar en cuanto se enciende
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, modo.intervaloMs, modo.distanciaM, this, Looper.getMainLooper())
            lm.addNmeaListener(nmea, Handler(Looper.getMainLooper()))
            if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) onProviderDisabled(LocationManager.GPS_PROVIDER)
        } catch (_: SecurityException) {
            Recorder.pause(); stopEverything(); return
        } catch (_: IllegalArgumentException) {
            // El móvil no tiene GPS
            Recorder.senal(SenalGps.APAGADO)
        }
        // Las antenas y el wifi solo sirven para situarte en el mapa hasta que haya GPS
        try { if (LocationManager.NETWORK_PROVIDER in lm.allProviders) lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 10_000L, 20f, antenas, Looper.getMainLooper()) }
        catch (_: SecurityException) {} catch (_: IllegalArgumentException) {}
    }

    override fun onLocationChanged(location: Location) {
        val gps = location.provider == LocationManager.GPS_PROVIDER
        val ele: Double? = if (!gps || !location.hasAltitude()) null else {
            val msl = Build.VERSION.SDK_INT >= 34 && location.hasMslAltitude()
            val h = if (msl) location.mslAltitudeMeters else location.altitude
            altimetro.gps(h, msl, if (location.hasVerticalAccuracy()) location.verticalAccuracyMeters else null,
                location.time, location.latitude, location.longitude)
        }
        val ev = Recorder.onLocation(
            location.latitude, location.longitude, ele, location.accuracy,
            if (location.hasSpeed()) location.speed else 0f, location.time, gps,
            if (location.hasBearing()) location.bearing.toDouble() else null,
        )
        ev.forEach { avisaEvento(it) }
        if (ev.isEmpty()) anunciaGiro()
        anunciaKm()
        if (gps) olvidos(location)
    }

    /** Los dos despistes de siempre: echar a andar con la grabación en pausa, y volver en coche sin haberla parado. */
    private fun olvidos(l: Location) {
        val s = Recorder.state.value
        if (l.accuracy > 30) return
        if (s.status == RecStatus.PAUSED) {
            val u = s.points.lastOrNull() ?: return
            val d = TrackMath.distance(u.lat, u.lon, l.latitude, l.longitude)
            if (!avisadaPausa && d > 200) {
                avisadaPausa = true
                if (Ajustes.actual.vibrar) vibrate(longArrayOf(0, 200, 150, 200))
                avisa("La grabación sigue en pausa", "Te has movido ${Fmt.km(d)} desde que la paraste", "Reanudar" to ACTION_RESUME)
            }
            return
        }
        avisadaPausa = false
        // Medio minuto largo a más de 40 km/h en una ruta a pie
        deprisa = if (s.activity in Activity.A_PIE && l.hasSpeed() && l.speed * 3.6 > 40) deprisa + 1 else 0
        if (deprisa == 0) return
        if (!avisadoCoche && deprisa * Ajustes.actual.modoGps.intervaloMs >= 40_000) {
            avisadoCoche = true
            if (Ajustes.actual.vibrar) vibrate(longArrayOf(0, 200, 150, 200))
            avisa("¿Vas en coche?", "Ivaruta sigue grabando la ruta", "Pausar" to ACTION_PAUSE)
        }
    }

    private fun quitaAviso() = getSystemService(NotificationManager::class.java).cancel(NOTIF_AVISO)

    override fun onSensorChanged(e: SensorEvent) { altimetro.presion(e.values[0]) }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}

    override fun onProviderEnabled(provider: String) {
        if (provider != LocationManager.GPS_PROVIDER) return
        Recorder.senal(SenalGps.BUSCANDO)
        getSystemService(NotificationManager::class.java).cancel(NOTIF_AVISO)
    }

    override fun onProviderDisabled(provider: String) {
        if (provider != LocationManager.GPS_PROVIDER || Recorder.state.value.senal == SenalGps.APAGADO) return
        Recorder.senal(SenalGps.APAGADO)
        avisa(getString(R.string.aviso_gps_apagado), getString(R.string.aviso_gps_apagado_texto))
    }

    // ---------- Avisos ----------

    private fun avisaEvento(ev: FollowEvent) {
        val s = Recorder.state.value
        val a = Ajustes.actual
        val esDesvio = ev == FollowEvent.OFF_ROUTE || ev == FollowEvent.STILL_OFF_ROUTE
        if ((esDesvio || ev == FollowEvent.BACK_ON_ROUTE) && !a.avisarDesvio) return
        val lado = s.rumbo?.let { r ->
            val la = s.avance.cercanoLat; val lo = s.avance.cercanoLon
            if (la != null && lo != null && s.lastLat != null && s.lastLon != null)
                Seguidor.lado(r, TrackMath.bearing(s.lastLat, s.lastLon, la, lo)) else null
        }
        val (titulo, texto) = when (ev) {
            FollowEvent.OFF_ROUTE, FollowEvent.STILL_OFF_ROUTE ->
                (if (ev == FollowEvent.OFF_ROUTE) "Te has salido de la ruta" else "Sigues fuera de la ruta") to
                    ("Está a ${Fmt.hablado(s.avance.desvioM)}" + (lado?.let { ", $it" } ?: ""))
            FollowEvent.BACK_ON_ROUTE -> "Has vuelto a la ruta" to ""
            FollowEvent.NEAR_WAYPOINT -> (s.avance.waypoint ?: "Punto de interés") to "Estás llegando"
            FollowEvent.FINISHED -> "Has llegado al final" to "Pulsa «Terminar» para guardar tu grabación"
            FollowEvent.WRONG_WAY -> "¿Vas en sentido contrario?" to "Puedes invertir la ruta en la pantalla de grabación"
        }
        if (a.vibrar) vibrate(
            when (ev) {
                FollowEvent.OFF_ROUTE, FollowEvent.STILL_OFF_ROUTE -> longArrayOf(0, 400, 200, 400, 200, 400)
                FollowEvent.BACK_ON_ROUTE -> longArrayOf(0, 150)
                FollowEvent.NEAR_WAYPOINT, FollowEvent.WRONG_WAY -> longArrayOf(0, 200, 150, 200)
                FollowEvent.FINISHED -> longArrayOf(0, 600)
            },
        )
        if (a.voz) voz.di(if (texto.isEmpty()) titulo else "$titulo. $texto")
        // Con la app cerrada, el aviso sale también como notificación (y así llega al reloj, si llevas uno enlazado)
        if (ev == FollowEvent.BACK_ON_ROUTE) getSystemService(NotificationManager::class.java).cancel(NOTIF_AVISO)
        else avisa(titulo, texto)
    }

    /** El siguiente cruce, si se sigue una ruta con la voz puesta. */
    private fun anunciaGiro() {
        val s = Recorder.state.value; val f = s.follow ?: return
        if (!Ajustes.actual.voz || !Ajustes.actual.vozGiros || s.status != RecStatus.RECORDING || !s.avance.empezada || s.avance.fuera || s.avance.terminada) return
        val g = guia?.takeIf { it.first === f || it.first.points === f.points }?.second ?: Guia(f.points).also { guia = f to it }
        g.aviso(s.avance.recorridoM, s.speedKmh)?.let { voz.di(it) }
    }

    private fun anunciaKm() {
        val s = Recorder.state.value
        val a = Ajustes.actual
        val km = (s.stats.distanceM / 1000).toInt()
        if (km <= kmAnunciado) return
        kmAnunciado = km
        if (!a.voz || !a.vozCadaKm || s.status != RecStatus.RECORDING) return
        val min = s.elapsedMs() / 60_000
        val tiempo = if (min >= 60) "${min / 60} ${if (min / 60 == 1L) "hora" else "horas"} y ${min % 60} minutos" else "$min minutos"
        val quedan = if (s.follow != null && s.avance.empezada && s.quedaM > 200) ". Quedan ${Fmt.hablado(s.quedaM)}" else ""
        voz.di("Kilómetro $km. $tiempo$quedan")
    }

    private fun vibrate(pattern: LongArray) {
        val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
            (getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION") getSystemService(VIBRATOR_SERVICE) as Vibrator
        }
        v.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    // ---------- Notificaciones ----------

    private fun abrirApp() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_GRABAR).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun accion(que: String) = PendingIntent.getService(
        this, que.hashCode(), Intent(this, RecordingService::class.java).setAction(que), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun buildNotification(): Notification {
        val s = Recorder.state.value
        val title = when {
            s.senal == SenalGps.APAGADO -> "Enciende la ubicación para seguir grabando"
            s.status == RecStatus.PAUSED -> "Grabación en pausa"
            s.isOffRoute -> "Fuera de la ruta, a ${Fmt.km(s.avance.desvioM)}"
            s.follow != null -> s.follow.name
            else -> "Grabando ruta"
        }
        val partes = listOfNotNull(
            Fmt.kmExacto(s.stats.distanceM), "${Fmt.m(s.stats.elevGainM)} de subida",
            if (s.follow != null && s.avance.empezada) "quedan ${Fmt.km(s.quedaM)}" else null,
        )
        return NotificationCompat.Builder(this, CANAL_GRABACION)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setColor(ContextCompat.getColor(this, R.color.granada))
            .setContentTitle(title)
            .setContentText(partes.joinToString(", "))
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setContentIntent(abrirApp())
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .apply {
                if (s.status == RecStatus.RECORDING) {
                    // Cronómetro en la propia notificación: se actualiza solo, sin despertar a la app
                    setUsesChronometer(true); setWhen(System.currentTimeMillis() - s.elapsedMs()); setShowWhen(true)
                    addAction(0, "Pausar", accion(ACTION_PAUSE))
                } else {
                    setShowWhen(false)
                    addAction(0, "Reanudar", accion(ACTION_RESUME))
                }
            }
            .build()
    }

    private fun actualizaNotificacion() = getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())

    private fun avisa(titulo: String, texto: String, boton: Pair<String, String>? = null) {
        val n = NotificationCompat.Builder(this, CANAL_AVISOS)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setColor(ContextCompat.getColor(this, R.color.granada))
            .setContentTitle(titulo).setContentText(texto.ifEmpty { null })
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setAutoCancel(true).setTimeoutAfter(10 * 60_000)
            .setContentIntent(abrirApp())
            .apply { boton?.let { (que, orden) -> addAction(0, que, accion(orden)) } }
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIF_AVISO, n)
    }

    private fun stopEverything() {
        suelta()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun suelta() {
        if (!enMarcha) return
        enMarcha = false; activo = false
        tareas?.cancel(); tareas = null
        runCatching { if (despierto.isHeld) despierto.release() }
        runCatching { lm.removeUpdates(this); lm.removeUpdates(antenas); lm.removeNmeaListener(nmea) }
        getSystemService(SensorManager::class.java)?.unregisterListener(this)
        voz.cierra()
    }

    override fun onDestroy() {
        suelta()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CANAL_GRABACION = "recording"
        private const val CANAL_AVISOS = "avisos"
        private const val NOTIF_ID = 42
        private const val NOTIF_AVISO = 43
        const val ACTION_STOP = "stop"
        const val ACTION_PAUSE = "pausa"
        const val ACTION_RESUME = "sigue"
        const val ACTION_AHORRO = "ahorro"

        /** El servicio está recibiendo el GPS en este momento */
        @Volatile var activo = false
            private set

        fun createChannel(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CANAL_GRABACION, "Grabación en curso", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(
                NotificationChannel(CANAL_AVISOS, "Avisos de la ruta", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Te has salido de la ruta, llegas a un punto, el GPS está apagado…"
                    enableVibration(false) // la vibración la decide el usuario en Ajustes
                    setSound(null, null)
                },
            )
        }

        fun start(ctx: Context) = ContextCompat.startForegroundService(ctx, Intent(ctx, RecordingService::class.java))

        fun stop(ctx: Context) { runCatching { ctx.startService(Intent(ctx, RecordingService::class.java).setAction(ACTION_STOP)) } }
    }
}
