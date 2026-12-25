package com.iparsan.maprog.util

import kotlinx.serialization.Serializable

/** Un punto del track. */
@Serializable
data class TrackPt(val lat: Double, val lon: Double, val ele: Double = 0.0, val time: Long = 0L)

/** Un punto de interés (waypoint) con foto opcional. */
@Serializable
data class Wpt(
    val lat: Double,
    val lon: Double,
    val ele: Double = 0.0,
    val name: String,
    val type: String = "generic",
    val description: String = "",
    val photo: String? = null,
)

/** Actividades más habituales. */
enum class Activity(val key: String, val label: String) {
    HIKING("hiking", "Senderismo"),
    TREKKING("trekking", "Trekking"),
    RUNNING("running", "Carrera"),
    TRAIL_RUNNING("trail_running", "Trail running"),
    MTB("mtb", "Bicicleta de montaña"),
    ROAD_BIKE("road_bike", "Ciclismo"),
    WALKING("walking", "Paseo"),
    MOUNTAINEERING("mountaineering", "Alpinismo"),
    SKI("ski", "Esquí de montaña"),
    SNOWSHOE("snowshoe", "Raquetas de nieve"),
    KAYAK("kayak", "Kayak"),
    HORSE("horse", "A caballo"),
    CAR("car", "Coche / 4x4"),
    MOTO("moto", "Moto"),
    BARCO("boat", "En barco");

    companion object {
        /** En las que tiene sentido hablar de ritmo y en las que nadie va a 40 km/h */
        val A_PIE = setOf("hiking", "trekking", "running", "trail_running", "walking", "mountaineering", "snowshoe")
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: HIKING

        /** La actividad de un GPX de otra app («Hiking», «cycling», «running»…); null si no se reconoce. */
        fun deGpx(t: String?): String? {
            val s = t?.trim()?.lowercase()?.replace('-', '_')?.replace(' ', '_') ?: return null
            return entries.firstOrNull { it.key == s || it.label.lowercase().replace(' ', '_') == s }?.key ?: when {
                "trail" in s && "run" in s -> "trail_running"
                "mountain_bik" in s || "mtb" in s -> "mtb"
                "cycl" in s || "bik" in s || "cicl" in s -> "road_bike"
                "run" in s || "carrera" in s -> "running"
                "hik" in s || "sender" in s -> "hiking"
                "walk" in s || "paseo" in s -> "walking"
                "mountaineer" in s || "alpin" in s -> "mountaineering"
                "snowshoe" in s || "raqueta" in s -> "snowshoe"
                "ski" in s || "esqu" in s -> "ski"
                "kayak" in s || "canoe" in s || "piragua" in s -> "kayak"
                else -> null
            }
        }
    }
}

/** Dificultad técnica en 5 niveles. */
object Difficulty {
    val labels = listOf("Fácil", "Moderado", "Difícil", "Muy difícil", "Solo expertos")
    fun label(level: Int) = labels.getOrElse(level - 1) { labels[1] }
}

/** Tipos de waypoint para elegir al marcar un punto, como en la pantalla de grabación. */
object WaypointTypes {
    val all = listOf(
        "generic" to "Punto", "summit" to "Cima", "pass" to "Collado", "viewpoint" to "Mirador", "fountain" to "Fuente",
        "intersection" to "Cruce", "bridge" to "Puente", "river" to "Río", "lake" to "Lago", "waterfall" to "Cascada",
        "shelter" to "Refugio", "parking" to "Aparcamiento", "picnic" to "Merendero", "monument" to "Monumento",
        "camping" to "Camping", "cave" to "Cueva", "danger" to "Peligro", "photo" to "Foto",
    )
    fun label(type: String) = all.firstOrNull { it.first == type }?.second ?: "Punto"
}
