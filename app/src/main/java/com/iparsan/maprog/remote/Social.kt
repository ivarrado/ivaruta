package com.iparsan.maprog.remote

import com.iparsan.maprog.BuildConfig
import com.iparsan.maprog.util.TrackPt
import com.iparsan.maprog.util.Wpt
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// ---------- Tablas de Supabase (ver supabase/schema.sql) ----------

@Serializable
data class Profile(
    val id: String,
    val username: String,
    val bio: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** Fila de la vista `trail_feed`: la ruta con el nombre del autor y los contadores sociales. */
@Serializable
data class RemoteTrail(
    val id: String,
    /** null en los senderos oficiales (GR, PR, SL y Caminos de Santiago) importados de fuentes abiertas */
    @SerialName("user_id") val userId: String? = null,
    val username: String? = null,
    val name: String,
    val description: String = "",
    val activity: String = "hiking",
    val difficulty: Int = 2,
    @SerialName("distance_m") val distanceM: Double = 0.0,
    @SerialName("elev_gain_m") val elevGainM: Double = 0.0,
    @SerialName("elev_loss_m") val elevLossM: Double = 0.0,
    @SerialName("max_ele_m") val maxEleM: Double = 0.0,
    @SerialName("min_ele_m") val minEleM: Double = 0.0,
    @SerialName("moving_time_s") val movingTimeS: Long = 0,
    @SerialName("total_time_s") val totalTimeS: Long = 0,
    val circular: Boolean = false,
    @SerialName("start_lat") val startLat: Double = 0.0,
    @SerialName("start_lon") val startLon: Double = 0.0,
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("photo_count") val photoCount: Int = 0,
    @SerialName("waypoint_count") val waypointCount: Int = 0,
    @SerialName("claps_count") val clapsCount: Int = 0,
    @SerialName("comments_count") val commentsCount: Int = 0,
    @SerialName("trail_rank") val trailRank: Int = 0,
    @SerialName("created_at") val createdAt: String? = null,
    /** "user" = ruta de un usuario; "osm" = sendero homologado importado de OpenStreetMap; "camino" = etapa de un Camino de Santiago */
    val source: String = "user",
    @SerialName("trail_type") val trailType: String? = null,
    val ref: String? = null,
    val province: String? = null,
    val community: String? = null,
    val town: String? = null,
    val operator: String? = null,
    @SerialName("source_url") val sourceUrl: String? = null,
    val attribution: String? = null,
    /** Crédito de la foto de portada (autor y licencia) y su página de origen */
    @SerialName("cover_attribution") val coverAttribution: String? = null,
    @SerialName("cover_page") val coverPage: String? = null,
    /** Nota media (1 a 5) y cuántas personas han votado */
    val rating: Double? = null,
    @SerialName("ratings_count") val ratingsCount: Int = 0,
) {
    val official: Boolean get() = source != "user"
    /** «Moclín, Granada» */
    val lugar: String? get() = listOfNotNull(town, province).distinct().joinToString(", ").ifEmpty { null }
}

/** Pueblo o ciudad (para el filtro "Cerca de"). */
@Serializable
data class Place(
    val id: Long,
    val name: String,
    val lat: Double,
    val lon: Double,
    val province: String? = null,
)

/** Datos pesados de la ruta (el track completo y los waypoints), en la tabla `trails`. */
@Serializable
data class RemoteTrailGeometry(
    val id: String,
    val points: List<TrackPt> = emptyList(),
    val waypoints: List<Wpt> = emptyList(),
)

@Serializable
data class NewTrail(
    @SerialName("user_id") val userId: String,
    val name: String,
    val description: String,
    val activity: String,
    val difficulty: Int,
    @SerialName("distance_m") val distanceM: Double,
    @SerialName("elev_gain_m") val elevGainM: Double,
    @SerialName("elev_loss_m") val elevLossM: Double,
    @SerialName("max_ele_m") val maxEleM: Double,
    @SerialName("min_ele_m") val minEleM: Double,
    @SerialName("moving_time_s") val movingTimeS: Long,
    @SerialName("total_time_s") val totalTimeS: Long,
    val circular: Boolean,
    @SerialName("start_lat") val startLat: Double,
    @SerialName("start_lon") val startLon: Double,
    @SerialName("is_public") val isPublic: Boolean,
    @SerialName("cover_url") val coverUrl: String?,
    val points: List<TrackPt>,
    val waypoints: List<Wpt>,
)

@Serializable
data class IdOnly(val id: String)

@Serializable
data class Comment(
    val id: String? = null,
    @SerialName("trail_id") val trailId: String,
    @SerialName("user_id") val userId: String,
    val username: String? = null,
    val text: String,
    @SerialName("created_at") val createdAt: String? = null,
    /** Cómo estaba el camino (claves de [Estado]) */
    val conditions: List<String> = emptyList(),
)

@Serializable
data class NewComment(@SerialName("trail_id") val trailId: String, @SerialName("user_id") val userId: String, val text: String)

@Serializable
data class NewCommentEstado(@SerialName("trail_id") val trailId: String, @SerialName("user_id") val userId: String, val text: String, val conditions: List<String>)

/** Estado del camino que se puede marcar al comentar. */
enum class Estado(val clave: String, val label: String, val malo: Boolean = true) {
    BIEN("bien", "En buen estado", false), BARRO("barro", "Barro"), NIEVE("nieve", "Nieve"), HIELO("hielo", "Hielo"), CORTADO("cortado", "Camino cortado"),
    MALEZA("maleza", "Mucha maleza"), SENALES("mal_senalizado", "Mal señalizado"), FUENTE("fuente_seca", "Fuente seca"), PIEDRAS("desprendimiento", "Desprendimientos");
    companion object { fun de(c: String) = entries.firstOrNull { it.clave == c } }
}

@Serializable
data class Valoracion(@SerialName("trail_id") val trailId: String, @SerialName("user_id") val userId: String, val stars: Int)

/** Una etapa de un sendero de Gran Recorrido, con lo justo para la lista. */
@Serializable
data class EtapaGr(
    val id: String, val name: String, val ref: String? = null, @SerialName("distance_m") val distanceM: Double = 0.0, @SerialName("elev_gain_m") val elevGainM: Double = 0.0,
    val difficulty: Int = 2, val province: String? = null, @SerialName("total_time_s") val totalTimeS: Long = 0, @SerialName("start_lat") val startLat: Double = 0.0, @SerialName("start_lon") val startLon: Double = 0.0,
    @SerialName("cover_url") val coverUrl: String? = null,
)

/** Una etapa de un Camino de Santiago. [codigo] es el oficial: «camino:ES03a-07a» es la etapa 7 del Camino del Norte, y «07b» una variante suya. */
@Serializable
data class EtapaCamino(
    val id: String, val name: String, val ref: String? = null, @SerialName("external_id") val codigo: String = "", @SerialName("distance_m") val distanceM: Double = 0.0,
    @SerialName("elev_gain_m") val elevGainM: Double = 0.0, val province: String? = null, val activity: String = "hiking",
)

@Serializable
data class Clap(@SerialName("trail_id") val trailId: String, @SerialName("user_id") val userId: String)

@Serializable
data class Follow(@SerialName("follower_id") val followerId: String, @SerialName("followee_id") val followeeId: String)

@Serializable
data class ProfileUpdate(val bio: String)

@Serializable
data class TrailUpdate(val name: String, val description: String, val activity: String, val difficulty: Int)

@Serializable
data class NewReport(
    @SerialName("reporter_id") val reporterId: String,
    /** "trail", "comment" o "profile" */
    val kind: String,
    @SerialName("target_id") val targetId: String,
    val reason: String,
)

@Serializable
data class Block(@SerialName("blocker_id") val blockerId: String, @SerialName("blocked_id") val blockedId: String)

/** Filtros del buscador de Explora. */
data class SearchQuery(
    val text: String = "",
    /** Actividades elegidas (vacío = todas) */
    val activities: Set<String> = emptySet(),
    val minDistanceKm: Int? = null,
    val maxDistanceKm: Int? = null,
    val maxDifficulty: Int? = null,
    val maxElevGainM: Int? = null,
    val maxHours: Int? = null,
    val onlyCircular: Boolean = false,
    /** Tipos elegidos: "GR", "PR", "SL", "CS" (Camino de Santiago) y/o "USUARIO" (vacío = todos). Se pueden elegir varios a la vez. */
    val trailKinds: Set<String> = emptySet(),
    /** Comunidades y provincias elegidas (vacío = toda España). Se pueden elegir varias. */
    val communities: Set<String> = emptySet(),
    val provinces: Set<String> = emptySet(),
    /** "Cerca de": pueblo elegido y radio en km */
    val near: Place? = null,
    val radiusKm: Int = 15,
    /** [near] es la posición del usuario, no un pueblo elegido en los filtros */
    val nearMe: Boolean = false,
    val sort: Sort = Sort.POPULAR,
    /** límites del mapa: sur, oeste, norte, este (opción "Buscar al mover el mapa") */
    val bbox: DoubleArray? = null,
    val authorId: String? = null,
    val followedOnly: Boolean = false,
    /** Rutas que pasan por un sitio marcado en el mapa: sus identificadores, y dónde se ha marcado */
    val ids: Set<String>? = null,
    val paso: Pair<Double, Double>? = null,
)

enum class Sort(val label: String) {
    NEAREST("Más cercanas"), POPULAR("Más populares"), TRAILRANK("Mejor puntuadas"), RECENT("Más recientes"),
    SHORTEST("Más cortas"), LONGEST("Más largas"), EASIEST("Más fáciles"),
}

/** Comunidades y provincias de España (para los filtros). */
object Spain {
    val communities: Map<String, List<String>> = linkedMapOf(
        "Andalucía" to listOf("Almería", "Cádiz", "Córdoba", "Granada", "Huelva", "Jaén", "Málaga", "Sevilla"),
        "Aragón" to listOf("Huesca", "Teruel", "Zaragoza"),
        "Asturias" to listOf("Asturias"),
        "Illes Balears" to listOf("Illes Balears"),
        "Canarias" to listOf("Las Palmas", "Santa Cruz de Tenerife"),
        "Cantabria" to listOf("Cantabria"),
        "Castilla-La Mancha" to listOf("Albacete", "Ciudad Real", "Cuenca", "Guadalajara", "Toledo"),
        "Castilla y León" to listOf("Ávila", "Burgos", "León", "Palencia", "Salamanca", "Segovia", "Soria", "Valladolid", "Zamora"),
        "Cataluña" to listOf("Barcelona", "Girona", "Lleida", "Tarragona"),
        "Comunitat Valenciana" to listOf("Alicante", "Castellón", "Valencia"),
        "Extremadura" to listOf("Badajoz", "Cáceres"),
        "Galicia" to listOf("A Coruña", "Lugo", "Ourense", "Pontevedra"),
        "Comunidad de Madrid" to listOf("Madrid"),
        "Región de Murcia" to listOf("Murcia"),
        "Navarra" to listOf("Navarra"),
        "País Vasco" to listOf("Álava", "Bizkaia", "Gipuzkoa"),
        "La Rioja" to listOf("La Rioja"),
        "Ceuta" to listOf("Ceuta"),
        "Melilla" to listOf("Melilla"),
        // Solo tienen etapas de los Caminos de Santiago que llegan a España
        "Francia" to listOf("Francia"),
        "Portugal" to listOf("Portugal"),
    )
}

/**
 * Toda la parte social de Ivaruta contra Supabase (Auth + Postgres + Storage).
 * Si la app se compila sin claves, [enabled] es false y la app funciona solo en local.
 */
object Social {
    val enabled: Boolean = BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()

    val client: SupabaseClient? by lazy {
        if (!enabled) null else createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY) {
            install(Auth)
            install(Postgrest)
            install(Storage)
        }
    }

    private fun c(): SupabaseClient = client ?: error("La parte social no está configurada")

    // ---------- Cuenta ----------

    fun currentUserId(): String? = client?.auth?.currentUserOrNull()?.id

    /** [sinRed]: hay una sesión guardada, pero no se ha podido renovar por falta de conexión. No es lo mismo que no tener cuenta. */
    data class Cuenta(val id: String? = null, val lista: Boolean = false, val sinRed: Boolean = false)
    fun cuentaAhora(): Cuenta = de(client?.auth?.sessionStatus?.value)
    /** La sesión se lee del disco un momento después de abrir la app: las pantallas tienen que estar atentas, no preguntar una vez. */
    val cuenta: Flow<Cuenta> get() = client?.auth?.sessionStatus?.map { de(it) }?.distinctUntilChanged() ?: flowOf(Cuenta(lista = true))
    private fun de(s: SessionStatus?) = when (s) {
        is SessionStatus.Authenticated -> Cuenta(currentUserId() ?: s.session.user?.id, true)
        is SessionStatus.RefreshFailure -> Cuenta(null, true, true)
        is SessionStatus.NotAuthenticated, null -> Cuenta(null, true)
        SessionStatus.Initializing -> Cuenta()
    }

    /** Mensaje para el usuario a partir de un error de red o del servidor. */
    fun explica(e: Throwable): String {
        val m = e.message.orEmpty()
        return when {
            // Los avisos propios ya están escritos para quien usa la app
            e is IllegalStateException && AVISOS.any { m.startsWith(it) } -> m
            e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.SocketTimeoutException ||
                "Unable to resolve host" in m || "timeout" in m.lowercase() || "HTTP request to" in m -> "No hay conexión con el servidor. Comprueba tu cobertura y vuelve a intentarlo."
            "PGRST202" in m || "PGRST204" in m || "PGRST205" in m || "Could not find" in m -> "Esta función todavía no está disponible. Si te corre prisa, escríbenos a yo@ivarrado.me."
            "row-level security" in m -> "No tienes permiso para hacer esto."
            "demasiad" in m -> m.lineSequence().first()
            m.isBlank() -> "Ha fallado algo. Vuelve a intentarlo."
            "Invalid login credentials" in m || "invalid_credentials" in m -> "El correo o la contraseña no son correctos."
            // Lo técnico no le sirve a quien usa la app: se queda en el registro
            else -> "Ha fallado algo. Vuelve a intentarlo dentro de un momento.".also { android.util.Log.w("Ivaruta", e) }
        }
    }

    private val AVISOS = listOf("Inicia sesión", "Esta ruta ya no está", "La ruta es demasiado corta", "No se puede leer la foto", "La parte social")

    fun currentEmail(): String? = client?.auth?.currentUserOrNull()?.email

    suspend fun signUp(email: String, password: String, username: String) {
        c().auth.signUpWith(Email) {
            this.email = email
            this.password = password
            data = buildJsonObject { put("username", username) }
        }
    }

    suspend fun signIn(email: String, password: String) {
        c().auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
    }

    suspend fun signOut() { bloqueados = emptySet(); client?.auth?.signOut() }

    /** Manda un correo con un enlace para elegir otra contraseña (se abre ivaruta.app). */
    suspend fun recuperarClave(email: String) { c().auth.resetPasswordForEmail(email) }

    /**
     * Borra la cuenta y todo lo publicado: rutas, comentarios, aplausos y fotos.
     * Las rutas guardadas en el móvil no se tocan.
     */
    suspend fun borrarCuenta() {
        val uid = currentUserId() ?: error("Inicia sesión")
        val bucket = c().storage.from("photos")
        while (true) {
            val fotos = bucket.list(uid) { limit = 100 }.map { "$uid/${it.name}" }
            if (fotos.isEmpty()) break
            bucket.delete(fotos)
        }
        c().postgrest.rpc("borrar_mi_cuenta")
        runCatching { signOut() }
    }

    // ---------- Moderación ----------

    /** Personas que has bloqueado: no ves sus rutas ni sus comentarios. */
    @Volatile var bloqueados: Set<String> = emptySet()
        private set

    suspend fun cargaBloqueados() {
        val uid = currentUserId() ?: return
        bloqueados = c().from("blocks").select { filter { eq("blocker_id", uid) } }.decodeList<Block>().map { it.blockedId }.toSet()
    }

    suspend fun bloquear(userId: String, si: Boolean) {
        val uid = currentUserId() ?: error("Inicia sesión para bloquear a alguien")
        if (si) c().from("blocks").insert(Block(uid, userId))
        else c().from("blocks").delete { filter { eq("blocker_id", uid); eq("blocked_id", userId) } }
        bloqueados = if (si) bloqueados + userId else bloqueados - userId
    }

    /** Denuncia un contenido para que se revise. */
    suspend fun denunciar(tipo: String, id: String, motivo: String) {
        val uid = currentUserId() ?: error("Inicia sesión para denunciar un contenido")
        c().from("reports").insert(NewReport(uid, tipo, id, motivo.take(500)))
    }

    suspend fun profile(userId: String): Profile? =
        c().from("profiles").select { filter { eq("id", userId) } }.decodeSingleOrNull<Profile>()

    suspend fun updateBio(bio: String) {
        val uid = currentUserId() ?: return
        c().from("profiles").update(ProfileUpdate(bio)) { filter { eq("id", uid) } }
    }

    // ---------- Explora ----------

    /** Una página de resultados. [quedan]: hay más rutas detrás; [siguiente]: por dónde seguir pidiendo. */
    data class Pagina(val rutas: List<RemoteTrail>, val quedan: Boolean, val siguiente: Int = 0)

    const val POR_PAGINA = 40

    suspend fun search(q: SearchQuery, limit: Long = POR_PAGINA.toLong()): List<RemoteTrail> = pagina(q, 0, limit.toInt()).rutas

    suspend fun pagina(q: SearchQuery, desde: Int = 0, cuantas: Int = POR_PAGINA): Pagina {
        val followed = if (q.followedOnly) following(currentUserId() ?: return Pagina(emptyList(), false)) else null
        if (followed != null && followed.isEmpty()) return Pagina(emptyList(), false)
        // Por cercanía ordena el móvil: se pide la zona entera de una vez
        val porCercania = q.near != null && q.sort == Sort.NEAREST
        val crudas = c().from("trail_feed").select {
            // Todo va dentro de un único «and»: fuera de él, la librería solo envía la primera condición de cada
            // columna. «latitud >= a» y «latitud <= b» se quedaba en la primera, y «Cerca de», el mapa y los
            // filtros con mínimo y máximo devolvían rutas de toda España.
            filter { and {
                gte("distance_m", 0.0) // siempre se cumple: un «and» vacío daría error
                // Cada palabra tiene que estar en el nombre, la matrícula (GR 7, PR-A 23…), el pueblo o la provincia
                com.iparsan.maprog.util.Nombres.palabras(q.text).forEach { w ->
                    val t = com.iparsan.maprog.util.Nombres.patron(w)
                    or {
                        ilike("name", t); ilike("ref", t); ilike("town", t); ilike("province", t)
                        // «camino de santiago», «camino portugués»: muchos no llevan esas palabras en el nombre (Vía de la Plata, Caminho Português…)
                        if (com.iparsan.maprog.util.Nombres.normaliza(w) in setOf("camino", "caminos", "santiago")) eq("trail_type", "CS")
                    }
                }
                if (q.activities.isNotEmpty()) isIn("activity", q.activities.toList())
                q.minDistanceKm?.let { gte("distance_m", it * 1000.0) }
                q.maxDistanceKm?.let { lte("distance_m", it * 1000.0) }
                q.maxDifficulty?.let { lte("difficulty", it) }
                q.maxElevGainM?.let { lte("elev_gain_m", it.toDouble()) }
                q.maxHours?.let { lte("total_time_s", it * 3600L) }
                if (q.onlyCircular) eq("circular", true)
                // trail_kind (campo calculado de trail_feed): GR, PR, SL, CS o USUARIO
                if (q.trailKinds.isNotEmpty()) isIn("trail_kind", q.trailKinds.toList())
                // Zona: provincias elegidas + todas las provincias de las comunidades en las que no se ha elegido ninguna
                if (q.provinces.isNotEmpty()) {
                    val todas = q.provinces + q.communities
                        .filter { c -> Spain.communities[c].orEmpty().none { it in q.provinces } }
                        .flatMap { Spain.communities[it].orEmpty() }
                    isIn("province", todas.toList())
                } else if (q.communities.isNotEmpty()) isIn("community", q.communities.toList())
                q.near?.let { p ->
                    // Caja alrededor del punto: 1° de latitud ≈ 111 km
                    val dLat = q.radiusKm / 111.0
                    val dLon = q.radiusKm / (111.0 * kotlin.math.cos(Math.toRadians(p.lat)))
                    gte("start_lat", p.lat - dLat); lte("start_lat", p.lat + dLat)
                    gte("start_lon", p.lon - dLon); lte("start_lon", p.lon + dLon)
                }
                q.ids?.let { isIn("id", it.take(150)) }
                q.authorId?.let { eq("user_id", it) }
                followed?.let { isIn("user_id", it) }
                if (q.near == null) q.bbox?.let { b ->
                    gte("start_lat", b[0]); lte("start_lat", b[2])
                    gte("start_lon", b[1]); lte("start_lon", b[3])
                }
            } }
            when (q.sort) {
                Sort.NEAREST, Sort.POPULAR -> { order("claps_count", Order.DESCENDING); order("trail_rank", Order.DESCENDING) }
                Sort.TRAILRANK -> order("trail_rank", Order.DESCENDING)
                Sort.RECENT -> order("created_at", Order.DESCENDING)
                Sort.SHORTEST -> order("distance_m", Order.ASCENDING)
                Sort.LONGEST -> order("distance_m", Order.DESCENDING)
                Sort.EASIEST -> { order("difficulty", Order.ASCENDING); order("distance_m", Order.ASCENDING) }
            }
            // Desempate fijo: sin él, al pedir la página siguiente se repetían o faltaban rutas
            order("id", Order.ASCENDING)
            if (porCercania) limit(1000) else range(desde.toLong(), desde.toLong() + cuantas) // una de más, para saber si quedan
        }.decodeList<RemoteTrail>()
        // Se quitan las de gente bloqueada y, con «Cerca de», las esquinas de la caja. Se cuenta antes de quitarlas:
        // contando después, con alguien bloqueado la lista se acababa a la primera página
        val p = q.near
        fun vale(t: RemoteTrail) = (t.userId == null || t.userId !in bloqueados) && (p == null || distKm(p.lat, p.lon, t.startLat, t.startLon) <= q.radiusKm)
        if (!porCercania) return Pagina(crudas.take(cuantas).filter(::vale), crudas.size > cuantas, desde + minOf(crudas.size, cuantas))
        val orden = crudas.filter(::vale).sortedBy { distKm(p!!.lat, p.lon, it.startLat, it.startLon) }
        return Pagina(orden.drop(desde).take(cuantas), orden.size > desde + cuantas, desde + cuantas)
    }

    /** Las rutas que empiezan más cerca de ti, ampliando el radio hasta reunir unas cuantas. */
    suspend fun cercaDe(lat: Double, lon: Double, minimo: Int = 12): Pair<List<RemoteTrail>, Int> {
        val aqui = Place(0, "tu posición", lat, lon)
        var ultimo = emptyList<RemoteTrail>()
        for (r in listOf(15, 40, 100)) {
            ultimo = pagina(SearchQuery(near = aqui, radiusKm = r, nearMe = true, sort = Sort.NEAREST)).rutas
            if (ultimo.size >= minimo) return ultimo to r
        }
        return ultimo to 100
    }

    fun distKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = Math.PI / 180
        val h = Math.sin((lat2 - lat1) * r / 2).let { it * it } +
            Math.cos(lat1 * r) * Math.cos(lat2 * r) * Math.sin((lon2 - lon1) * r / 2).let { it * it }
        return 12742 * Math.asin(Math.sqrt(h))
    }

    /** Pueblos y ciudades cuyo nombre empieza por (o contiene) el texto. */
    suspend fun places(text: String): List<Place> {
        if (text.trim().length < 2) return emptyList()
        return c().from("places").select {
            filter { ilike("name", com.iparsan.maprog.util.Nombres.patron(text.trim().filter { it.isLetterOrDigit() || it in " -'" })) }
            order("kind", Order.ASCENDING) // city, town, village
            limit(15)
        }.decodeList<Place>()
    }

    suspend fun trail(id: String): RemoteTrail? =
        c().from("trail_feed").select { filter { eq("id", id) } }.decodeSingleOrNull<RemoteTrail>()

    /** El trazado de varias rutas a la vez, para pintarlas en el mapa. */
    suspend fun trazados(ids: List<String>): Map<String, List<TrackPt>> =
        c().from("trails").select(io.github.jan.supabase.postgrest.query.Columns.list("id", "points")) { filter { isIn("id", ids) } }
            .decodeList<RemoteTrailGeometry>().associate { it.id to it.points }

    suspend fun geometry(id: String): RemoteTrailGeometry? =
        c().from("trails").select(io.github.jan.supabase.postgrest.query.Columns.list("id", "points", "waypoints")) {
            filter { eq("id", id) }
        }.decodeSingleOrNull<RemoteTrailGeometry>()

    // ---------- Subir rutas y fotos ----------

    suspend fun uploadPhoto(bytes: ByteArray, name: String): String {
        val uid = currentUserId() ?: error("Inicia sesión")
        val path = "$uid/${System.currentTimeMillis()}_$name"
        val bucket = c().storage.from("photos")
        bucket.upload(path, bytes) // el nombre lleva la hora: nunca pisa otra foto
        return bucket.publicUrl(path)
    }

    suspend fun uploadTrail(t: NewTrail): String =
        c().from("trails").insert(t) { select(io.github.jan.supabase.postgrest.query.Columns.list("id")) }.decodeSingle<IdOnly>().id

    suspend fun updateTrail(id: String, name: String, description: String, activity: String, difficulty: Int) {
        c().from("trails").update(TrailUpdate(name, description, activity, difficulty)) { filter { eq("id", id) } }
    }

    /** Borra una ruta tuya de la comunidad y, con ella, las fotos que se subieron con ella. */
    suspend fun deleteTrail(id: String) {
        val uid = currentUserId() ?: error("Inicia sesión para borrarla de la comunidad")
        val fotos = runCatching { geometry(id)?.waypoints.orEmpty().mapNotNull { rutaDeFoto(it.photo, uid) } }.getOrDefault(emptyList())
        c().from("trails").delete { filter { eq("id", id) } }
        if (fotos.isNotEmpty()) runCatching { c().storage.from("photos").delete(fotos) }
    }

    /** «…/public/photos/<usuario>/<archivo>» → «<usuario>/<archivo>», solo si es una foto de [uid]. */
    internal fun rutaDeFoto(url: String?, uid: String): String? = url?.substringAfter("/storage/v1/object/public/photos/", "")?.substringBefore('?')?.takeIf { it.startsWith("$uid/") }

    // ---------- Comunidad ----------

    suspend fun comments(trailId: String): List<Comment> =
        c().from("comment_feed").select {
            filter { eq("trail_id", trailId) }
            order("created_at", Order.ASCENDING)
        }.decodeList<Comment>().filter { it.userId !in bloqueados }

    suspend fun deleteComment(id: String) { c().from("comments").delete { filter { eq("id", id) } } }

    suspend fun addComment(trailId: String, text: String, estado: Set<Estado> = emptySet()) {
        val uid = currentUserId() ?: error("Inicia sesión para comentar")
        if (estado.isEmpty()) c().from("comments").insert(NewComment(trailId, uid, text))
        else c().from("comments").insert(NewCommentEstado(trailId, uid, text, estado.map { it.clave }))
    }

    /** Tu nota para esta ruta, o null si no la has puesto. */
    suspend fun miNota(trailId: String): Int? {
        val uid = currentUserId() ?: return null
        return c().from("ratings").select { filter { eq("trail_id", trailId); eq("user_id", uid) } }.decodeSingleOrNull<Valoracion>()?.stars
    }

    suspend fun valora(trailId: String, estrellas: Int) {
        val uid = currentUserId() ?: error("Inicia sesión para valorar")
        c().from("ratings").upsert(Valoracion(trailId, uid, estrellas)) { onConflict = "trail_id,user_id" }
    }

    /** Todas las etapas de los GR. El servidor da como mucho mil filas por petición. */
    suspend fun etapasGr(): List<EtapaGr> {
        val out = ArrayList<EtapaGr>(); val col = io.github.jan.supabase.postgrest.query.Columns.list("id", "name", "ref", "distance_m", "elev_gain_m", "difficulty", "province", "total_time_s", "start_lat", "start_lon", "cover_url")
        while (out.size < 6000) {
            val l = c().from("trail_feed").select(col) { filter { eq("trail_type", "GR") }; order("name", Order.ASCENDING); order("id", Order.ASCENDING); range(out.size.toLong(), out.size + 999L) }.decodeList<EtapaGr>()
            out += l; if (l.size < 1000) break
        }
        return out
    }

    /** Todas las etapas de los Caminos de Santiago. */
    suspend fun etapasCamino(): List<EtapaCamino> {
        val out = ArrayList<EtapaCamino>(); val col = io.github.jan.supabase.postgrest.query.Columns.list("id", "name", "ref", "external_id", "distance_m", "elev_gain_m", "province", "activity")
        while (out.size < 6000) {
            val l = c().from("trails").select(col) { filter { eq("source", "camino") }; order("external_id", Order.ASCENDING); range(out.size.toLong(), out.size + 999L) }.decodeList<EtapaCamino>()
            out += l; if (l.size < 1000) break
        }
        return out
    }

    /** La red que une unos Caminos con otros hasta Santiago. */
    suspend fun redCaminos(): List<com.iparsan.maprog.ui.gr.NodoRed> =
        c().from("caminos_red").select(io.github.jan.supabase.postgrest.query.Columns.list("datos")).decodeSingle<FilaRed>().datos
    @Serializable private class FilaRed(val datos: List<com.iparsan.maprog.ui.gr.NodoRed>)

    suspend fun hasClapped(trailId: String): Boolean {
        val uid = currentUserId() ?: return false
        return c().from("claps").select { filter { eq("trail_id", trailId); eq("user_id", uid) } }.decodeList<Clap>().isNotEmpty()
    }

    suspend fun toggleClap(trailId: String): Boolean {
        val uid = currentUserId() ?: error("Inicia sesión para aplaudir")
        return if (hasClapped(trailId)) {
            c().from("claps").delete { filter { eq("trail_id", trailId); eq("user_id", uid) } }
            false
        } else {
            c().from("claps").insert(Clap(trailId, uid))
            true
        }
    }

    suspend fun following(userId: String): List<String> =
        c().from("follows").select { filter { eq("follower_id", userId) } }.decodeList<Follow>().map { it.followeeId }

    suspend fun followers(userId: String): List<String> =
        c().from("follows").select { filter { eq("followee_id", userId) } }.decodeList<Follow>().map { it.followerId }

    suspend fun isFollowing(userId: String): Boolean {
        val me = currentUserId() ?: return false
        return following(me).contains(userId)
    }

    suspend fun toggleFollow(userId: String): Boolean {
        val me = currentUserId() ?: error("Inicia sesión para seguir a otros")
        return if (isFollowing(userId)) {
            c().from("follows").delete { filter { eq("follower_id", me); eq("followee_id", userId) } }
            false
        } else {
            c().from("follows").insert(Follow(me, userId))
            true
        }
    }

    suspend fun profiles(ids: List<String>): List<Profile> =
        if (ids.isEmpty()) emptyList() else c().from("profiles").select { filter { isIn("id", ids) } }.decodeList<Profile>()

    suspend fun searchPeople(text: String): List<Profile> =
        c().from("profiles").select {
            filter { ilike("username", "%" + text.trim().filter { it.isLetterOrDigit() || it in "._" } + "%") }
            limit(30)
        }.decodeList<Profile>()
}
