package com.anodomino.lifemino.core

import java.text.Normalizer
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Something the user typed that cannot be saved. The message is shown as it is. */
class InputProblem(message: String) : Exception(message)

const val MAX_TITLE = 200

fun validTitle(text: String, what: String = "a title"): String {
    val title = text.trim()
    if (title.isEmpty()) throw InputProblem("Please add $what.")
    if (title.length > MAX_TITLE) throw InputProblem("Please use at most $MAX_TITLE characters for $what.")
    return title
}

enum class Priority(val code: Int, val title: String) {
    LOW(0, "Low"), NORMAL(1, "Normal"), HIGH(2, "High");

    companion object { fun of(code: Int) = entries.firstOrNull { it.code == code } ?: NORMAL }
}

/** How something repeats. Stored as text, for example `weekly/2` or `monthly/1/31`. */
data class Recurrence(val frequency: Frequency, val interval: Int = 1, val anchorDay: Int? = null) {
    enum class Frequency(val key: String, val unit: String, val step: ChronoUnit) {
        DAILY("daily", "day", ChronoUnit.DAYS), WEEKLY("weekly", "week", ChronoUnit.WEEKS),
        MONTHLY("monthly", "month", ChronoUnit.MONTHS), YEARLY("yearly", "year", ChronoUnit.YEARS),
    }

    init { require(interval in INTERVALS) }

    val stored: String get() = listOfNotNull(frequency.key, interval, anchorDay).joinToString("/")
    val title: String get() = if (interval == 1) "Every ${frequency.unit}" else "Every $interval ${frequency.unit}s"

    /** The intended day of the month is kept, or "the 31st" would become the 28th for good after February. */
    fun anchoredAt(day: LocalDate) = copy(anchorDay = day.dayOfMonth)

    /**
     * The next day after both [due] and [today]. Missed repetitions are skipped, so finishing an
     * overdue task never creates another overdue one.
     */
    fun next(due: LocalDate, today: LocalDate): LocalDate {
        var step = 1L
        if (due < today) step = maxOf(1, frequency.step.between(due, today) / interval)
        while (true) {
            val day = anchored(due.plus(step * interval, frequency.step))
            if (day > due && day > today) return day
            step++
        }
    }

    /** The next day after [due], even in the past. For payments, where every missed one counts. */
    fun following(due: LocalDate): LocalDate = anchored(due.plus(interval.toLong(), frequency.step))

    private fun anchored(day: LocalDate): LocalDate {
        if (anchorDay == null || frequency == Frequency.DAILY || frequency == Frequency.WEEKLY) return day
        return day.withDayOfMonth(minOf(anchorDay, day.lengthOfMonth()))
    }

    companion object {
        val INTERVALS = 1..30

        fun parse(text: String?): Recurrence? {
            val parts = text.orEmpty().split("/")
            val frequency = Frequency.entries.firstOrNull { it.key == parts[0] } ?: return null
            val interval = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it in INTERVALS } ?: return null
            return Recurrence(frequency, interval, parts.getOrNull(2)?.toIntOrNull()?.takeIf { it in 1..31 })
        }
    }
}

object Planner {
    /** Time covered on one day. Overlaps count once, and only the part on that day counts. */
    fun plannedTime(spans: List<Pair<Instant, Instant>>, day: LocalDate, zone: ZoneId): Duration {
        val dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant()
        var covered = day.atStartOfDay(zone).toInstant()
        var total = Duration.ZERO
        for ((start, end) in spans.sortedBy { it.first }) {
            val from = maxOf(start, covered)
            val to = minOf(end, dayEnd)
            if (to > from) { total += Duration.between(from, to); covered = to }
        }
        return total
    }

    /** One that ends exactly at midnight does not belong to the next day. */
    fun occurs(start: Instant, end: Instant, day: LocalDate, zone: ZoneId): Boolean {
        val from = day.atStartOfDay(zone).toInstant()
        if (start >= from) return start < day.plusDays(1).atStartOfDay(zone).toInstant()
        return end > from
    }

    fun week(day: LocalDate, first: DayOfWeek): List<LocalDate> {
        val start = day.with(TemporalAdjusters.previousOrSame(first))
        return (0L..6L).map { start.plusDays(it) }
    }

    /** A goal without milestones is either finished or not. */
    fun progress(completed: Int, total: Int, finished: Boolean): Float = when {
        finished -> 1f
        total == 0 -> 0f
        else -> completed.toFloat() / total
    }
}

/** Finds text where every word appears somewhere. Case and accents are ignored. */
object TextSearch {
    private val marks = Regex("\\p{Mn}+")
    fun fold(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").lowercase()

    fun matches(query: String, vararg fields: String?): Boolean {
        val words = fold(query).split(' ', '\n', '\t').filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val text = fold(fields.filterNotNull().joinToString(" "))
        return words.all { it in text }
    }
}

object Tags {
    fun parse(text: String): List<String> =
        text.replace('#', ',').split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
}

/** Something the user wants to do regularly. One bit per weekday; the lowest is Monday. */
object Practices {
    const val EVERY_DAY = 0b111_1111
    fun includes(day: DayOfWeek, weekdays: Int) = weekdays and (1 shl (day.value - 1)) != 0
    fun toggle(day: DayOfWeek, weekdays: Int) = weekdays xor (1 shl (day.value - 1))

    /** Whether it is planned on this day. A first and a last day are only given for something like nine days of prayer. */
    fun isOn(day: LocalDate, weekdays: Int, first: LocalDate?, last: LocalDate?) = includes(day.dayOfWeek, weekdays) && (first == null || day >= first) && (last == null || day <= last)

    /** "Day 3 of 9", counted in planned days, or null without an end or outside of it. */
    fun position(day: LocalDate, weekdays: Int, first: LocalDate?, last: LocalDate?): Pair<Int, Int>? {
        if (first == null || last == null || day < first || day > last || java.time.temporal.ChronoUnit.DAYS.between(first, last) > 3660) return null
        val days = generateSequence(first) { it.plusDays(1) }.takeWhile { it <= last }.filter { includes(it.dayOfWeek, weekdays) }.toList()
        return days.count { it <= day } to days.size
    }
}
