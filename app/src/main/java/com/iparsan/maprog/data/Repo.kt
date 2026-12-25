package com.iparsan.maprog.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.iparsan.maprog.remote.NewTrail
import com.iparsan.maprog.remote.RemoteTrail
import com.iparsan.maprog.remote.Social
import com.iparsan.maprog.recording.Ajustes
import com.iparsan.maprog.util.Exporta
import com.iparsan.maprog.util.Fotos
import com.iparsan.maprog.util.Gpx
import com.iparsan.maprog.util.Privacidad
import com.iparsan.maprog.util.Tiempo
import com.iparsan.maprog.util.TrackMath
import com.iparsan.maprog.util.TrackPt
import com.iparsan.maprog.util.TrackStats
import com.iparsan.maprog.util.Trazo
import com.iparsan.maprog.util.Wpt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Una ruta lista para pintar en la ficha, venga del móvil o de la comunidad. */
data class TrailFull(
    val localId: Long?,
    val remoteId: String?,
    val name: String,
    val description: String,
    val activity: String,
    val difficulty: Int,
    val authorId: String?,
    val authorName: String?,
    val createdAt: Long,
    val distanceM: Double,
    val elevGainM: Double,
    val elevLossM: Double,
    val maxEleM: Double,
    val minEleM: Double,
    val movingTimeS: Long,
    val totalTimeS: Long,
    val circular: Boolean,
    val isPublic: Boolean,
    val points: List<TrackPt>,
    val waypoints: List<Wpt>,
    val claps: Int = 0,
    val comments: Int = 0,
    val trailRank: Int = 0,
    val coverUrl: String? = null,
    /** Datos de los senderos homologados (null en las rutas de usuarios) */
    val official: OfficialInfo? = null,
    /** Crédito de la foto de portada (obligatorio por la licencia de la foto) */
    val coverAttribution: String? = null,
    val coverPage: String? = null,
    /** Matrícula y lugar, también en las rutas guardadas en el móvil */
    val ref: String? = null,
    val place: String? = null,
    val saved: Boolean = false,
    /** Trazada en el planificador */
    val planned: Boolean = false,
    val rating: Double? = null,
    val ratings: Int = 0,
)

enum class Formato(val extension: String, val mime: String) { GPX("gpx", "application/gpx+xml"), TCX("tcx", "application/vnd.garmin.tcx+xml"), KML("kml", "application/vnd.google-earth.kml+xml") }

data class OfficialInfo(
    val trailType: String?,
    val ref: String?,
    val town: String?,
    val province: String?,
    val community: String?,
    val operator: String?,
    val sourceUrl: String?,
    val attribution: String?,
)

fun PointEntity.toPt() = TrackPt(lat, lon, ele, time)
fun WaypointEntity.toWpt() = Wpt(lat, lon, ele, name, type, description, photo)

class Repo(private val ctx: Context) {
    private val db = AppDatabase.get(ctx)
    val trails = db.trails()
    val lists = db.lists()

    suspend fun loadLocal(id: Long): TrailFull? = withContext(Dispatchers.IO) {
        val t = trails.trail(id) ?: return@withContext null
        val pts = trails.points(id).map { it.toPt() }
        val wps = trails.waypoints(id).map { it.toWpt() }
        TrailFull(
            t.id, t.remoteId, t.name, t.description, t.activity, t.difficulty,
            if (t.saved) null else Social.currentUserId(), t.authorName, t.createdAt,
            t.distanceM, t.elevGainM, t.elevLossM, t.maxEleM, t.minEleM, t.movingTimeS, t.totalTimeS,
            t.circular, t.isPublic, pts, wps,
            trailRank = TrackMath.trailRank(t.description.length, wps.count { it.photo != null }, wps.size, 0, 0),
            coverUrl = t.coverUrl, coverAttribution = t.coverAttribution, coverPage = t.coverPage,
            ref = t.ref, place = t.place, saved = t.saved, planned = t.planned,
            // Solo los senderos oficiales tienen matrícula: guardados en el móvil lo siguen siendo, y su licencia pide citar la fuente
            official = if (t.saved && t.remoteId != null && t.ref != null) com.iparsan.maprog.util.Nombres.tipo(t.ref)?.let { OfficialInfo(it, t.ref, null, null, null, "FEDME", FUENTE_URL, FUENTE) }
                ?: OfficialInfo("CS", t.ref, null, null, null, "FEAACS", CAMINOS_URL, CAMINOS) else null,
        )
    }

    suspend fun loadRemote(id: String): TrailFull? = withContext(Dispatchers.IO) {
        val t = Social.trail(id) ?: return@withContext null
        val g = Social.geometry(id)
        t.toFull(g?.points ?: emptyList(), g?.waypoints ?: emptyList())
    }

    private fun RemoteTrail.toFull(points: List<TrackPt>, wps: List<Wpt>) = TrailFull(
        null, id, name, description, activity, difficulty, userId, username,
        createdAt?.let { parseIso(it) } ?: 0L,
        distanceM, elevGainM, elevLossM, maxEleM, minEleM, movingTimeS, totalTimeS, circular, true,
        points, wps, clapsCount, commentsCount, trailRank, coverUrl,
        official = if (official) OfficialInfo(trailType, ref, town, province, community, operator, sourceUrl, attribution) else null,
        coverAttribution = coverAttribution,
        coverPage = coverPage,
        ref = ref, place = lugar, rating = rating, ratings = ratingsCount,
    )

    private fun parseIso(s: String): Long = try {
        java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli()
    } catch (_: Exception) { 0L }

    companion object {
        private const val FUENTE = "Senderos homologados © FEDME, datos del Centro de Descargas del CNIG (IGN), CC BY 4.0"
        private const val CAMINOS = "Caminos de Santiago © FEAACS y asociaciones jacobeas europeas, datos del IGN, CC BY 4.0. Trazado simplificado"
        private const val CAMINOS_URL = "https://nco.ign.es/CaminoSantiago/"
        private const val FUENTE_URL = "https://centrodedescargas.cnig.es/CentroDescargas/senderos-fedme"
        private const val MAX_GPX = 60L * 1024 * 1024
    }

    /** El día en que se hizo la ruta, no el día en que se guarda o se importa. */
    private fun fecha(p: List<TrackPt>) = p.firstOrNull { it.time > 0 }?.time?.takeIf { it in 946_684_800_000L..System.currentTimeMillis() } ?: System.currentTimeMillis()

    private fun filas(points: List<TrackPt>) = points.map { PointEntity(trailId = 0, seq = 0, lat = it.lat, lon = it.lon, ele = it.ele, time = it.time) }
    private fun filasWpt(w: List<Wpt>) = w.map {
        WaypointEntity(trailId = 0, lat = it.lat, lon = it.lon, ele = it.ele, name = it.name, type = it.type, description = it.description, photo = it.photo)
    }

    /**
     * Guarda en el móvil una ruta recién grabada. Las estadísticas son las de la grabación, que ya
     * descuentan los huecos de las pausas.
     */
    suspend fun saveRecorded(
        name: String, description: String, activity: String, difficulty: Int, isPublic: Boolean,
        points: List<TrackPt>, waypoints: List<Wpt>, stats: TrackStats, totalS: Long,
    ): Long = withContext(Dispatchers.IO) {
        val entity = TrailEntity(
            name = name, description = description, activity = activity, difficulty = difficulty, createdAt = fecha(points),
            distanceM = stats.distanceM, elevGainM = stats.elevGainM, elevLossM = stats.elevLossM,
            maxEleM = stats.maxEleM, minEleM = stats.minEleM, movingTimeS = minOf(stats.movingTimeS, totalS), totalTimeS = totalS,
            circular = stats.circular, isPublic = isPublic, pendingUpload = isPublic,
            coverUrl = waypoints.firstNotNullOfOrNull { it.photo }, trazo = Trazo.de(points),
        )
        trails.insertFull(entity, filas(points), filasWpt(waypoints))
    }

    /** «Guardar» una ruta de la comunidad para tenerla sin conexión y poder seguirla. */
    suspend fun saveRemote(full: TrailFull): Long = withContext(Dispatchers.IO) {
        full.remoteId?.let { rid -> trails.byRemoteId(rid)?.let { return@withContext it.id } }
        val entity = TrailEntity(
            name = full.name, description = full.description, activity = full.activity, difficulty = full.difficulty,
            createdAt = System.currentTimeMillis(),
            distanceM = full.distanceM, elevGainM = full.elevGainM, elevLossM = full.elevLossM,
            maxEleM = full.maxEleM, minEleM = full.minEleM, movingTimeS = full.movingTimeS, totalTimeS = full.totalTimeS,
            circular = full.circular, saved = full.official != null || full.authorId != Social.currentUserId(),
            isPublic = full.official == null && full.authorId == Social.currentUserId(),
            remoteId = full.remoteId, authorName = full.authorName,
            coverUrl = full.coverUrl, coverAttribution = full.coverAttribution, coverPage = full.coverPage,
            ref = full.ref, place = full.place, trazo = Trazo.de(full.points),
        )
        trails.insertFull(entity, filas(full.points), filasWpt(full.waypoints))
    }

    /** Guarda una ruta trazada en el planificador (o un trozo de otra). Sale en «Guardadas», lista para seguirla. */
    suspend fun savePlan(name: String, description: String, activity: String, points: List<TrackPt>, waypoints: List<Wpt> = emptyList(), planned: Boolean = true): Long = withContext(Dispatchers.IO) {
        val s = TrackMath.stats(points)
        trails.insertFull(TrailEntity(
            name = name, description = description, activity = activity, difficulty = Tiempo.dificultad(s.distanceM, s.elevGainM),
            distanceM = s.distanceM, elevGainM = s.elevGainM, elevLossM = s.elevLossM, maxEleM = s.maxEleM, minEleM = s.minEleM,
            circular = s.circular, saved = planned, planned = planned, trazo = Trazo.de(points),
        ), filas(points), filasWpt(waypoints))
    }

    /** Cambia el recorrido de una ruta tuya. Si está publicada, la de la comunidad no cambia. */
    suspend fun cambiaRecorrido(localId: Long, points: List<TrackPt>, waypoints: List<Wpt>) = withContext(Dispatchers.IO) {
        val t = trails.trail(localId) ?: error("Esta ruta ya no está en el móvil"); val s = TrackMath.stats(points)
        trails.cambiaPuntos(t.copy(
            distanceM = s.distanceM, elevGainM = s.elevGainM, elevLossM = s.elevLossM, maxEleM = s.maxEleM, minEleM = s.minEleM,
            movingTimeS = s.movingTimeS, totalTimeS = s.totalTimeS, circular = s.circular, trazo = Trazo.de(points),
        ), filas(points), filasWpt(waypoints))
    }

    val hechas = db.hechas()

    /** Cambia los datos de una ruta tuya, y también en la comunidad si está publicada. */
    suspend fun edit(localId: Long, name: String, description: String, activity: String, difficulty: Int) = withContext(Dispatchers.IO) {
        val t = trails.trail(localId) ?: error("Esta ruta ya no está en el móvil")
        if (t.remoteId != null && !t.saved) Social.updateTrail(t.remoteId, name, description, activity, difficulty)
        trails.update(t.copy(name = name, description = description, activity = activity, difficulty = difficulty))
    }

    /** Las rutas de versiones anteriores no tienen silueta: se calcula la primera vez. */
    suspend fun completaTrazos() = withContext(Dispatchers.IO) {
        while (true) {
            val faltan = trails.sinTrazo()
            if (faltan.isEmpty()) break
            faltan.forEach { t -> trails.ponTrazo(t.id, Trazo.de(trails.points(t.id).map { it.toPt() }).ifEmpty { "0,0" }) }
        }
    }

    /** El archivo no se puede importar. El mensaje está escrito para quien usa la app. */
    class NoImportable(m: String) : Exception(m)

    /** Importa un GPX desde el selector de archivos o desde otra app. Si es un ZIP con varios, devuelve la primera ruta. */
    suspend fun importGpx(uri: Uri): Long = importa(uri).first()

    /** Importa un GPX, o todos los que haya dentro de un ZIP. Las rutas que ya estaban no se repiten. */
    suspend fun importa(uri: Uri): List<Long> = withContext(Dispatchers.IO) {
        val datos = try { ctx.contentResolver.openInputStream(uri)?.use { leeHasta(it, MAX_GPX) } } catch (e: java.io.IOException) { null } catch (e: SecurityException) { null }
            ?: throw NoImportable("No se ha podido abrir el archivo")
        if (datos.size < 4 || datos[0] != 'P'.code.toByte() || datos[1] != 'K'.code.toByte()) return@withContext listOf(importaDatos(datos, nombreDe(uri)))
        val ids = ArrayList<Long>(); var malas = 0
        try {
            ZipInputStream(ByteArrayInputStream(datos)).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory || !e.name.endsWith(".gpx", true)) continue
                    try { ids += importaDatos(leeHasta(zip, MAX_GPX), e.name.substringAfterLast('/')) } catch (x: NoImportable) { malas++ }
                }
            }
        } catch (e: java.io.IOException) { if (ids.isEmpty()) throw NoImportable("El archivo ZIP está dañado") }
        if (ids.isEmpty()) throw NoImportable(if (malas > 0) "Ninguno de los archivos del ZIP trae un recorrido" else "El ZIP no lleva ningún archivo GPX")
        ids
    }

    private fun leeHasta(e: java.io.InputStream, maximo: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val b = ByteArray(64 * 1024)
        while (true) { val n = e.read(b); if (n < 0) return out.toByteArray(); out.write(b, 0, n); if (out.size() > maximo) throw NoImportable("El archivo es demasiado grande para ser una ruta") }
    }

    /** El nombre del archivo tal como lo ve la persona: la dirección que dan otras apps suele ser solo un número. */
    private fun nombreDe(uri: Uri): String? = (if (uri.scheme == "content") runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() else null) ?: uri.lastPathSegment?.substringAfterLast('/')

    private suspend fun importaDatos(datos: ByteArray, archivo: String?): Long {
        val parsed = try { Gpx.parse(ByteArrayInputStream(datos)) } catch (e: CancellationException) { throw e } catch (e: Exception) { throw NoImportable("No es un archivo GPX o está dañado") }
        if (parsed.points.size < 2) throw NoImportable("El archivo no trae ningún recorrido")
        val s = TrackMath.stats(parsed.points)
        val name = (parsed.name?.trim()?.ifBlank { null } ?: archivo?.removeSuffix(".gpx")?.removeSuffix(".GPX")?.replace('_', ' ')?.trim()?.ifBlank { null } ?: "Ruta importada").take(120)
        val cuando = fecha(parsed.points)
        trails.repetida(name, s.distanceM, s.elevGainM, cuando, parsed.points[0].lat, parsed.points[0].lon)?.let { return it }
        return trails.insertFull(
            TrailEntity(name = name, description = (parsed.description ?: "").take(4000), activity = parsed.activity ?: "hiking", difficulty = Tiempo.dificultad(s.distanceM, s.elevGainM), createdAt = cuando, distanceM = s.distanceM,
                elevGainM = s.elevGainM, elevLossM = s.elevLossM, maxEleM = s.maxEleM, minEleM = s.minEleM,
                movingTimeS = s.movingTimeS, totalTimeS = s.totalTimeS, circular = s.circular, trazo = Trazo.de(parsed.points)),
            filas(parsed.points), filasWpt(parsed.waypoints),
        )
    }

    private fun limpio(nombre: String) = nombre.replace(Regex("[^\\p{L}\\p{N} _-]"), "").replace(Regex(" +"), " ").trim().take(60).ifBlank { "ruta" }

    /** Archivo en la caché con el nombre de la ruta, listo para compartirlo con otra app. */
    fun archivo(nombre: String, extension: String): Pair<File, Uri> {
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val f = File(dir, limpio(nombre) + "." + extension)
        return f to FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    }

    suspend fun exporta(full: TrailFull, formato: Formato): Uri = withContext(Dispatchers.IO) {
        val (f, uri) = archivo(full.name, formato.extension)
        val t = if (full.totalTimeS > 0) full.totalTimeS else Tiempo.estimado(full.distanceM, full.elevGainM, full.elevLossM, full.activity)
        f.writeText(when (formato) {
            Formato.GPX -> Gpx.write(full.name, full.description, full.activity, full.points, full.waypoints)
            Formato.TCX -> Exporta.tcx(full.name, full.points, full.waypoints, t)
            Formato.KML -> Exporta.kml(full.name, full.description, full.points, full.waypoints)
        })
        uri
    }
    suspend fun exportGpx(full: TrailFull): Uri = exporta(full, Formato.GPX)

    /** Todas las rutas propias en un ZIP con un GPX de cada una: la copia de seguridad que se puede llevar a cualquier sitio. */
    suspend fun exportaTodo(avance: (Int, Int) -> Unit = { _, _ -> }): Uri = withContext(Dispatchers.IO) {
        val todas = trails.propias(); check(todas.isNotEmpty()) { "No hay rutas que exportar" }
        val (f, uri) = archivo("Ivaruta ${java.time.LocalDate.now()}", "zip"); val usados = HashSet<String>()
        ZipOutputStream(f.outputStream().buffered()).use { zip ->
            todas.forEachIndexed { i, t ->
                val dia = java.time.Instant.ofEpochMilli(t.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                val base = "$dia " + limpio(t.name); var n = base; var k = 2
                while (!usados.add(n.lowercase())) n = "$base ${k++}"
                zip.putNextEntry(ZipEntry("$n.gpx"))
                zip.write(Gpx.write(t.name, t.description, t.activity, trails.points(t.id).map { it.toPt() }, trails.waypoints(t.id).map { it.toWpt() }).toByteArray())
                zip.closeEntry(); avance(i + 1, todas.size)
            }
        }
        uri
    }

    /**
     * Publica una ruta del móvil en la comunidad, con sus fotos. Antes se quitan las horas de cada punto y
     * el principio y el final del trazado (los metros elegidos en Ajustes), para no enseñar dónde vives ni cuándo sales.
     */
    suspend fun upload(localId: Long, ocultarM: Int = Ajustes.actual.ocultarM): String = withContext(Dispatchers.IO) { subiendo.withLock { sube(localId, ocultarM) } }

    /** De una en una: con dos subidas a la vez, la misma ruta salía publicada dos veces. */
    private val subiendo = Mutex()

    private suspend fun sube(localId: Long, ocultarM: Int): String {
        val uid = Social.currentUserId() ?: error("Inicia sesión en Perfil para publicar rutas")
        val t = trails.trail(localId) ?: error("Esta ruta ya no está en el móvil")
        t.remoteId?.let { if (t.pendingUpload) trails.update(t.copy(pendingUpload = false)); return it }
        val original = trails.points(localId).map { it.toPt() }
        val visibles = Privacidad.recorta(original, ocultarM)
            ?: error("La ruta es demasiado corta para ocultar $ocultarM m en cada extremo. Puedes cambiarlo en Ajustes.")
        val simplified = Privacidad.sinHoras(TrackMath.simplify(visibles, 3.0))
        // Sube las fotos de los waypoints y usa la primera como portada
        val wps = Privacidad.waypointsVisibles(trails.waypoints(localId).map { it.toWpt() }, original, ocultarM).map { w ->
            val photo = w.photo
            if (photo != null && photo.startsWith("file:")) {
                val file = File(Uri.parse(photo).path ?: "")
                w.copy(photo = if (file.exists()) Social.uploadPhoto(Fotos.prepara(file), "foto.jpg") else null)
            } else w
        }
        val id = Social.uploadTrail(
            NewTrail(
                userId = uid, name = t.name, description = t.description, activity = t.activity, difficulty = t.difficulty,
                distanceM = t.distanceM, elevGainM = t.elevGainM, elevLossM = t.elevLossM, maxEleM = t.maxEleM, minEleM = t.minEleM,
                movingTimeS = t.movingTimeS, totalTimeS = t.totalTimeS, circular = t.circular,
                startLat = simplified.first().lat, startLon = simplified.first().lon,
                isPublic = true, coverUrl = wps.firstOrNull { it.photo != null }?.photo,
                points = simplified, waypoints = wps,
            )
        )
        // Se vuelve a leer: mientras subía se ha podido cambiar el nombre o borrarla
        val ahora = trails.trail(localId)
        if (ahora == null) runCatching { Social.deleteTrail(id) } else trails.update(ahora.copy(remoteId = id, isPublic = true, pendingUpload = false))
        return id
    }

    /** Quita una ruta del móvil. Sus fotos las recoge [limpiaFotos]. */
    suspend fun borra(localId: Long) = withContext(Dispatchers.IO) { trails.trail(localId)?.let { trails.delete(it) }; limpiaFotos() }

    /** Borra las fotos que ya no son de ninguna ruta: puntos cancelados, grabaciones descartadas y rutas eliminadas. */
    suspend fun limpiaFotos(enUso: List<String?> = com.iparsan.maprog.recording.Recorder.state.value.waypoints.map { it.photo }, ahora: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        val nombres = (trails.fotos() + enUso.filterNotNull()).map { it.substringAfterLast('/') }.toSet()
        // Las de hoy se respetan: puede haber un punto a medio escribir
        File(ctx.filesDir, "photos").listFiles()?.filter { it.name !in nombres && ahora - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
    }

    /** Sube las rutas que se grabaron sin cobertura. */
    suspend fun uploadPending(): Int {
        if (Social.currentUserId() == null) return 0
        var n = 0
        for (t in trails.pending()) {
            try { upload(t.id); n++ } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
        return n
    }

    fun newPhotoFile(): Pair<File, Uri> {
        val dir = File(ctx.filesDir, "photos").apply { mkdirs() }
        val f = File(dir, "wpt_${System.currentTimeMillis()}.jpg")
        return f to FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    }
}
