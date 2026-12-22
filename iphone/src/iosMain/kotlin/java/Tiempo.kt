@file:OptIn(kotlin.time.ExperimentalTime::class)
package java.time

import java.time.format.TextStyle
import java.time.temporal.TemporalAdjuster
import java.util.Locale
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import kotlin.time.Instant as I
import kotlinx.datetime.LocalDate as LD
import kotlinx.datetime.LocalDateTime as LDT

class DateTimeException(m: String?) : RuntimeException(m)
private fun <T> fecha(f: () -> T): T = try { f() } catch (e: IllegalArgumentException) { throw DateTimeException(e.message) }

class ZoneId internal constructor(internal val z: TimeZone) { companion object { fun systemDefault() = ZoneId(TimeZone.currentSystemDefault()); fun of(s: String) = ZoneId(TimeZone.of(s)) } }
object ZoneOffset { val UTC = ZoneId(TimeZone.UTC) }

enum class DayOfWeek {
    MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY;
    val value get() = ordinal + 1
    fun getDisplayName(e: TextStyle, l: Locale): String {
        val f = NSDateFormatter().apply { locale = NSLocale(l.identificador) }
        @Suppress("UNCHECKED_CAST") val n = (if (e == TextStyle.FULL) f.weekdaySymbols else f.shortWeekdaySymbols) as List<String>
        return n[(ordinal + 1) % 7]
    }
}

class Instant internal constructor(internal val i: I) : Comparable<Instant> {
    fun toEpochMilli() = i.toEpochMilliseconds()
    fun atZone(z: ZoneId) = ZonedDateTime(i.toLocalDateTime(z.z), z)
    fun plusSeconds(s: Long) = Instant(I.fromEpochMilliseconds(i.toEpochMilliseconds() + s * 1000))
    override fun compareTo(other: Instant) = i.compareTo(other.i)
    override fun equals(other: Any?) = other is Instant && other.i == i
    override fun hashCode() = i.hashCode()
    override fun toString() = i.toString()
    companion object {
        fun ofEpochMilli(ms: Long) = Instant(I.fromEpochMilliseconds(ms))
        fun now() = ofEpochMilli(compat.System.currentTimeMillis())
        fun parse(s: String) = fecha { if (!s.endsWith("Z") && !s.endsWith("z")) throw IllegalArgumentException(s); Instant(I.parse(s)) }
    }
}

class ZonedDateTime internal constructor(private val d: LDT, private val z: ZoneId) {
    fun toLocalDate() = LocalDate(d.date)
    fun toLocalTime() = LocalTime(d.hour, d.minute)
    fun toInstant() = Instant(d.toInstant(z.z))
    val year get() = d.year; val monthValue get() = d.month.ordinal + 1; val hour get() = d.hour; val minute get() = d.minute
}

class LocalDate internal constructor(internal val d: LD) : Comparable<LocalDate> {
    val year get() = d.year
    val monthValue get() = d.month.ordinal + 1
    val dayOfMonth get() = d.day
    val dayOfYear get() = d.dayOfYear
    val dayOfWeek get() = DayOfWeek.entries[d.dayOfWeek.isoDayNumber - 1]
    fun plusDays(n: Long) = LocalDate(d.plus(DatePeriod(days = n.toInt())))
    fun minusDays(n: Long) = plusDays(-n)
    fun plusWeeks(n: Long) = plusDays(7 * n)
    fun minusWeeks(n: Long) = plusDays(-7 * n)
    fun plusMonths(n: Long) = LocalDate(d.plus(DatePeriod(months = n.toInt())))
    fun with(a: TemporalAdjuster) = a.ajusta(this)
    fun atStartOfDay(z: ZoneId) = ZonedDateTime(LDT(d, kotlinx.datetime.LocalTime(0, 0)), z)
    fun atTime(h: Int, m: Int) = LocalDateTime(LDT(d, kotlinx.datetime.LocalTime(h, m)))
    fun isBefore(o: LocalDate) = d < o.d
    fun isAfter(o: LocalDate) = d > o.d
    override fun compareTo(other: LocalDate) = d.compareTo(other.d)
    override fun equals(other: Any?) = other is LocalDate && other.d == d
    override fun hashCode() = d.hashCode()
    override fun toString() = d.toString()
    companion object {
        fun now() = Instant.now().atZone(ZoneId.systemDefault()).toLocalDate()
        fun of(a: Int, m: Int, dia: Int) = LocalDate(LD(a, m, dia))
        fun parse(s: String) = fecha { LocalDate(LD.parse(s)) }
    }
}

class LocalTime internal constructor(val hour: Int, val minute: Int) { companion object { fun now() = Instant.now().atZone(ZoneId.systemDefault()).toLocalTime() } }

class LocalDateTime internal constructor(private val d: LDT) {
    fun atZone(z: ZoneId) = ZonedDateTime(d, z)
    fun toInstant(z: ZoneId) = Instant(d.toInstant(z.z))
    companion object { fun parse(s: String) = fecha { LocalDateTime(LDT.parse(s)) } }
}

class OffsetDateTime private constructor(private val i: Instant) {
    fun toInstant() = i
    companion object { fun parse(s: String) = fecha { OffsetDateTime(Instant(I.parse(s))) } }
}
