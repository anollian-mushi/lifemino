package com.anodomino.lifemino.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** A notification to show at a moment. The key names the item, so planning again never repeats one. */
data class Reminder(val key: String, val at: Instant, val title: String, val text: String, val route: String, val channel: Channel) {
    enum class Channel(val id: String, val title: String) {
        PLAN("plan", "Tasks, plans and goals"), MONEY("money", "Payments and loans"), LEARN("learn", "Learning"),
        DIARY("diary", "Diary"), REFLECT("reflect", "Prayer and practices"),
    }
}

object ReminderPlan {
    val MORNING: LocalTime = LocalTime.of(9, 0)

    fun at(day: LocalDate, time: LocalTime, zone: ZoneId): Instant = day.atTime(time).atZone(zone).toInstant()

    /** Some days before, on the due day and three days after. */
    fun loan(id: String, title: String, due: LocalDate?, daysBefore: Int?, zone: ZoneId): List<Reminder> {
        if (due == null || daysBefore == null) return emptyList()
        return (if (daysBefore > 0) listOf(-daysBefore, 0, 3) else listOf(0, 3)).map { offset ->
            val text = when { offset < 0 -> "Due in ${-offset} ${if (offset == -1) "day" else "days"}"; offset == 0 -> "Due today"; else -> "Three days overdue" }
            Reminder("loan-$id-$offset", at(due.plusDays(offset.toLong()), MORNING, zone), title, text, "loan/$id", Reminder.Channel.MONEY)
        }
    }

    /** One a day for the coming week, on days when cards will be waiting. */
    fun reviews(due: List<LocalDate>, time: LocalTime, today: LocalDate, zone: ZoneId): List<Reminder> = (0L..6L).mapNotNull { offset ->
        val day = today.plusDays(offset)
        val count = due.count { it <= day }
        if (count == 0) null
        else Reminder("review-$day", at(day, time, zone), "Flashcards", "$count ${if (count == 1) "card is" else "cards are"} ready to review", "cards", Reminder.Channel.LEARN)
    }

    /** For the coming week, without days that are already done. */
    fun practice(id: String, title: String, weekdays: Int, time: LocalTime?, done: Set<LocalDate>, today: LocalDate, zone: ZoneId, first: LocalDate? = null, last: LocalDate? = null): List<Reminder> {
        if (time == null) return emptyList()
        return (0L..6L).map { today.plusDays(it) }.filter { Practices.isOn(it, weekdays, first, last) && it !in done }
            .map { day ->
                val text = Practices.position(day, weekdays, first, last)?.let { (n, all) -> "Day $n of $all" } ?: "It is time"
                Reminder("practice-$id-$day", at(day, time, zone), title, text, "pray/$id", Reminder.Channel.REFLECT)
            }
    }

    /** What to show now and when to wake up next. Anything older than a day is no longer announced. */
    fun split(all: List<Reminder>, since: Instant, now: Instant): Pair<List<Reminder>, Instant?> {
        val from = maxOf(since, now.minusSeconds(24 * 3600))
        return all.filter { it.at > from && it.at <= now }.sortedBy { it.at } to all.map { it.at }.filter { it > now }.minOrNull()
    }
}
