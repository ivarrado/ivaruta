@file:Suppress("UNUSED_PARAMETER", "PropertyName")
package java.util

import compat.Cerrojo
import kotlin.random.Random

class Locale(val language: String, val country: String = "") {
    internal val es get() = language == "es"
    internal val coma: String get() = if (es) "," else "."
    internal val punto: String get() = if (es) "." else ","
    val identificador get() = if (country.isEmpty()) language else "${language}_$country"
    fun toLanguageTag() = if (country.isEmpty()) language else "$language-$country"
    override fun equals(other: Any?) = other is Locale && other.identificador == identificador
    override fun hashCode() = identificador.hashCode()
    companion object {
        val US = Locale("en", "US"); val ENGLISH = Locale("en"); val ROOT = Locale("", "")
        private val serie = Locale("es", "ES")
        fun getDefault() = serie
    }
}

class Date(val time: Long = compat.System.currentTimeMillis())

class UUID(val mostSignificantBits: Long, val leastSignificantBits: Long) {
    override fun toString(): String {
        val a = mostSignificantBits.toULong().toString(16).padStart(16, '0'); val b = leastSignificantBits.toULong().toString(16).padStart(16, '0')
        return a.substring(0, 8) + "-" + a.substring(8, 12) + "-" + a.substring(12) + "-" + b.substring(0, 4) + "-" + b.substring(4)
    }
    override fun equals(other: Any?) = other is UUID && other.mostSignificantBits == mostSignificantBits && other.leastSignificantBits == leastSignificantBits
    override fun hashCode() = (mostSignificantBits xor leastSignificantBits).hashCode()
    companion object { fun randomUUID() = UUID((Random.nextLong() and -0xF001L) or 0x4000L, (Random.nextLong() and 0x3FFFFFFFFFFFFFFFL) or Long.MIN_VALUE) }
}
