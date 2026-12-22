package com.iparsan.maprog.ui.components

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import com.iparsan.maprog.BuildConfig
import com.iparsan.maprog.MaprogApp
import com.iparsan.maprog.util.TrackPt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.osmdroid.tileprovider.modules.SqlTileWriter
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.MapTileIndex
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/**
 * Mapas del Instituto Geográfico Nacional (IGN) mediante su servicio WMTS.
 * Licencia CC BY 4.0: hay que mostrar «CC BY 4.0 ign.es» junto al mapa (lo hace la capa de créditos del mapa).
 */
/** Mapa Topográfico Nacional (el de toda la vida de montaña). Es el que se descarga para usar sin conexión. */
object IgnTopo : OnlineTileSourceBase(
    "IGN-MTN", 4, 17, 256, ".jpg", arrayOf("https://www.ign.es/wmts/mapa-raster"), "Mapa: CC BY 4.0 ign.es",
) {
    override fun getTileURLString(index: Long): String =
        baseUrl + "?service=WMTS&request=GetTile&version=1.0.0&layer=MTN&style=default" +
            "&tilematrixset=GoogleMapsCompatible&format=image/jpeg" +
            "&TileMatrix=${MapTileIndex.getZoom(index)}&TileCol=${MapTileIndex.getX(index)}&TileRow=${MapTileIndex.getY(index)}"
}

/** Ortofoto del PNOA (vista aérea oficial). */
object IgnOrto : OnlineTileSourceBase(
    "IGN-PNOA", 4, 19, 256, ".jpg", arrayOf("https://www.ign.es/wmts/pnoa-ma"), "Ortofoto PNOA: CC BY 4.0 scne.es",
) {
    override fun getTileURLString(index: Long): String =
        baseUrl + "?service=WMTS&request=GetTile&version=1.0.0&layer=OI.OrthoimageCoverage&style=default" +
            "&tilematrixset=GoogleMapsCompatible&format=image/jpeg" +
            "&TileMatrix=${MapTileIndex.getZoom(index)}&TileCol=${MapTileIndex.getX(index)}&TileRow=${MapTileIndex.getY(index)}"
}

/** ¿Hay conexión a internet? Se actualiza solo cuando cambia la red. */
object Connectivity {
    val online = mutableStateOf(true)
    /** Lo que hay que hacer cuando vuelve la conexión (publicar lo pendiente, cerrar enlaces…) */
    @Volatile var alVolver: (() -> Unit)? = null

    fun init(context: Context) {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        online.value = cm.getNetworkCapabilities(cm.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { online.value = true; alVolver?.invoke() }
            override fun onLost(network: Network) { online.value = false }
        })
    }
}

/**
 * Mapas para usar sin conexión: descarga el mapa topográfico del IGN (zoom 11 a 16) o la ortofoto
 * del PNOA, la vista satélite (zoom 11 a 17), de una franja de 1,5 km a cada lado de una ruta,
 * y lo guarda en la caché de mapas del móvil. Los dos son del IGN con licencia CC BY 4.0, que permite usarlos sin conexión.
 */
object OfflineMaps {
    data class Info(val name: String, val tiles: Int, val bytes: Long, val date: Long)
    data class Progress(val done: Int, val total: Int, val finished: Boolean = false, val failed: Int = 0)

    /** Descargas en curso o acabadas en esta sesión, por clave de ruta («trail:<id>») */
    val progress = mutableStateMapOf<String, Progress>()
    /** Rutas con el mapa descargado (se guarda en el móvil) */
    val downloaded = mutableStateMapOf<String, Info>()

    /** Qué mapa se descarga: el topográfico o la vista satélite (ortofoto PNOA). */
    enum class Kind(val source: OnlineTileSourceBase, val zMax: Int, val mediaBytes: Long, val prefix: String) {
        TOPO(IgnTopo, 16, 22_000L, "trail:"),
        SATELITE(IgnOrto, 17, 38_000L, "orto:"),
    }

    private const val Z_MIN = 11
    private const val CORREDOR_M = 1500.0
    private const val MAX_TESELAS = 4000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var prefs: SharedPreferences? = null
    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    }

    fun init(context: Context) {
        val p = context.getSharedPreferences("mapas_sin_conexion", Context.MODE_PRIVATE)
        prefs = p
        p.all.forEach { (k, v) ->
            val parts = (v as? String)?.split('\u0001') ?: return@forEach
            if (k.startsWith(A_MEDIAS)) { if (parts.size == 5) aMedias[k.removePrefix(A_MEDIAS)] = Zona(parts[0], DoubleArray(4) { parts[it + 1].toDouble() }); return@forEach }
            if (parts.size == 4) downloaded[k] = Info(parts[0], parts[1].toInt(), parts[2].toLong(), parts[3].toLong())
        }
    }

    /** Hay alguna foto aérea descargada: sin conexión se puede enseñar. Si no, se enseña el topográfico. */
    val hayFotos: Boolean get() = downloaded.keys.any { it.startsWith(Kind.SATELITE.prefix) || it.startsWith("zona${Kind.SATELITE.ordinal}:") }

    fun key(localId: Long, kind: Kind = Kind.TOPO) = kind.prefix + localId

    /** Teselas que cubren la franja de la ruta, desde zoom 11 (si es enorme, se baja el zoom máximo). */
    fun tilesFor(points: List<TrackPt>, zMaxInicial: Int = Kind.TOPO.zMax): Set<Long> {
        if (points.size < 2) return emptySet()
        var zMax = zMaxInicial
        while (true) {
            val set = LinkedHashSet<Long>()
            for (z in Z_MIN..zMax) {
                val n = 1 shl z
                val tileM = 40_075_016.0 * cos(Math.toRadians(points[0].lat)) / n
                val r = ceil(CORREDOR_M / tileM).toInt()
                val paso = tileM / 2 // puntos intermedios cada media tesela
                var prev: TrackPt? = null
                for (p in points) {
                    val a = prev
                    val muestras = if (a == null) listOf(p) else {
                        val k = maxOf(1, (distanciaM(a, p) / paso).toInt())
                        (1..k).map { i -> TrackPt(a.lat + (p.lat - a.lat) * i / k, a.lon + (p.lon - a.lon) * i / k) }
                    }
                    for (m in muestras) {
                        val x = floor((m.lon + 180.0) / 360.0 * n).toInt()
                        val latR = Math.toRadians(m.lat)
                        val y = floor((1.0 - ln(tan(latR) + 1.0 / cos(latR)) / PI) / 2.0 * n).toInt()
                        for (dx in -r..r) for (dy in -r..r) {
                            val tx = x + dx; val ty = y + dy
                            if (tx in 0 until n && ty in 0 until n) set.add(MapTileIndex.getTileIndex(z, tx, ty))
                        }
                    }
                    prev = p
                }
            }
            if (set.size <= MAX_TESELAS || zMax <= 14) return set
            zMax-- // rutas muy largas (GR enteros): se quita el zoom más cercano
        }
    }

    /** Teselas de un rectángulo. Para no pasar del máximo se renuncia a los niveles más cercanos. */
    fun tilesCaja(sur: Double, oeste: Double, norte: Double, este: Double, zMaxInicial: Int): Set<Long> {
        var zMax = zMaxInicial
        while (true) {
            val set = LinkedHashSet<Long>()
            for (z in Z_MIN..zMax) {
                val n = 1 shl z
                fun y(lat: Double) = floor((1.0 - ln(tan(Math.toRadians(lat)) + 1.0 / cos(Math.toRadians(lat))) / PI) / 2.0 * n).toInt().coerceIn(0, n - 1)
                fun x(lon: Double) = floor((lon + 180.0) / 360.0 * n).toInt().coerceIn(0, n - 1)
                if ((x(este) - x(oeste) + 1L) * (y(sur) - y(norte) + 1L) > MAX_ZONA) { set.clear(); break }
                for (i in x(oeste)..x(este)) for (j in y(norte)..y(sur)) set.add(MapTileIndex.getTileIndex(z, i, j))
            }
            if (set.isNotEmpty() && set.size <= MAX_ZONA) return set
            if (zMax <= 13) return emptySet()
            zMax--
        }
    }
    private const val MAX_ZONA = 9000

    fun estimatedMb(points: List<TrackPt>, kind: Kind = Kind.TOPO): Int =
        ((tilesFor(points, kind.zMax).size * kind.mediaBytes) / 1_000_000L).toInt().coerceAtLeast(1)

    /** Descarga (en segundo plano) el mapa de la ruta. Si ya está o se está descargando, no hace nada. */
    fun download(key: String, name: String, points: List<TrackPt>, kind: Kind = Kind.TOPO) = descarga(key, name, kind) { tilesFor(points, kind.zMax) }
    fun descargaZona(name: String, caja: DoubleArray, kind: Kind) = descargaZona("zona${kind.ordinal}:${System.currentTimeMillis()}", Zona(name, caja))
    private fun descargaZona(key: String, z: Zona) {
        val kind = Kind.entries[key.substring(4, 5).toInt()]
        aMedias[key] = z; prefs?.edit()?.putString(A_MEDIAS + key, (listOf(z.nombre) + z.caja.toList()).joinToString("\u0001"))?.apply()
        descarga(key, z.nombre, kind) { tilesCaja(z.caja[0], z.caja[1], z.caja[2], z.caja[3], kind.zMax) }
    }

    /** Una zona que se ha empezado a descargar. Se apunta para poder seguir si se corta la conexión o se cierra la app. */
    class Zona(val nombre: String, val caja: DoubleArray)
    val aMedias = mutableStateMapOf<String, Zona>()
    private const val A_MEDIAS = "media:"
    fun sigueZona(key: String) { aMedias[key]?.let { descargaZona(key, it) } }

    private fun descarga(key: String, name: String, kind: Kind, cuales: () -> Set<Long>) {
        val src = kind.source
        if (downloaded.containsKey(key) || progress[key]?.finished == false) return
        if (!Connectivity.online.value) return
        scope.launch {
            val tiles = cuales().toList()
            progress[key] = Progress(0, tiles.size)
            val writer = SqlTileWriter()
            val caducidad = System.currentTimeMillis() + 365L * 24 * 3600 * 1000 // se guardan un año
            val ua = "Ivaruta/${BuildConfig.VERSION_NAME} (https://ivaruta.app)"
            var hechas = 0; var fallos = 0; var bytes = 0L
            // De 4 en 4 para no saturar el servidor del IGN
            for (bloque in tiles.chunked(4)) {
                val res = bloque.map { idx ->
                    async {
                        // La foto va con su capa de nombres y caminos
                        if (kind == Kind.SATELITE) runCatching { baja(IgnNombres, idx, writer, caducidad) }
                        if (writer.exists(src, idx)) return@async 0L
                        runCatching {
                            http.newCall(Request.Builder().url(src.getTileURLString(idx)).header("User-Agent", ua).build()).execute().use { r ->
                                val body = r.body?.bytes()
                                if (!r.isSuccessful || body == null || body.isEmpty()) -1L
                                else { writer.saveFile(src, idx, ByteArrayInputStream(body), caducidad); body.size.toLong() }
                            }
                        }.getOrDefault(-1L)
                    }
                }.awaitAll()
                res.forEach { if (it < 0) fallos++ else bytes += it }
                hechas += bloque.size
                progress[key] = Progress(hechas, tiles.size, failed = fallos)
                if (!Connectivity.online.value) break // sin conexión: se deja lo descargado
            }
            val completa = hechas >= tiles.size && fallos <= tiles.size / 20
            progress[key] = Progress(hechas, tiles.size, finished = true, failed = fallos)
            if (completa) {
                val info = Info(name, tiles.size, bytes, System.currentTimeMillis())
                downloaded[key] = info; aMedias.remove(key)
                prefs?.edit()?.remove(A_MEDIAS + key)?.putString(key, listOf(info.name, info.tiles, info.bytes, info.date).joinToString("\u0001"))?.apply()
            }
        }
    }

    private fun baja(src: OnlineTileSourceBase, idx: Long, writer: SqlTileWriter, caducidad: Long) {
        if (writer.exists(src, idx)) return
        http.newCall(Request.Builder().url(src.getTileURLString(idx)).header("User-Agent", MaprogApp.USER_AGENT).build()).execute().use { r ->
            val b = r.body?.bytes(); if (r.isSuccessful && b != null && b.isNotEmpty()) writer.saveFile(src, idx, ByteArrayInputStream(b), caducidad)
        }
    }

    /** Al borrar una ruta se olvida su descarga (los mapas en sí se limpian solos cuando caducan). */
    fun olvida(localId: Long) = Kind.entries.forEach { k ->
        val c = key(localId, k)
        downloaded.remove(c); progress.remove(c); prefs?.edit()?.remove(c)?.apply()
    }

    /** Olvida una zona descargada. */
    fun olvidaZona(clave: String) { downloaded.remove(clave); progress.remove(clave); aMedias.remove(clave); prefs?.edit()?.remove(clave)?.remove(A_MEDIAS + clave)?.apply() }

    fun totalBytes(): Long = downloaded.values.sumOf { it.bytes }

    /** Borra todos los mapas descargados (las rutas guardadas siguen en el móvil). */
    fun deleteAll() {
        scope.launch {
            runCatching { SqlTileWriter().purgeCache(IgnTopo.name()) }
            runCatching { SqlTileWriter().purgeCache(IgnOrto.name()) }
            runCatching { SqlTileWriter().purgeCache(IgnNombres.name()) }
            prefs?.edit()?.clear()?.apply()
            downloaded.clear()
            progress.clear()
            aMedias.clear()
        }
    }

    private fun distanciaM(a: TrackPt, b: TrackPt): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon) * cos(Math.toRadians((a.lat + b.lat) / 2))
        return 6_371_000.0 * kotlin.math.sqrt(dLat * dLat + dLon * dLon)
    }
}
