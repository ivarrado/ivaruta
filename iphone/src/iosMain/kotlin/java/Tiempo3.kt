package java.time.temporal

import java.time.DayOfWeek
import java.time.LocalDate

fun interface TemporalAdjuster { fun ajusta(d: LocalDate): LocalDate }
object TemporalAdjusters {
    fun previousOrSame(q: DayOfWeek) = TemporalAdjuster { d -> d.minusDays(((d.dayOfWeek.ordinal - q.ordinal + 7) % 7).toLong()) }
    fun firstDayOfMonth() = TemporalAdjuster { d -> d.minusDays((d.dayOfMonth - 1).toLong()) }
}
