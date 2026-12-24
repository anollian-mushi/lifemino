package com.anodomino.lifemino.core

import com.anodomino.lifemino.core.Recurrence.Frequency.*
import java.time.*
import org.junit.Assert.*
import org.junit.Test

private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d)
private val zone = ZoneId.of("Africa/Dar_es_Salaam")
private fun at(m: Int, d: Int, h: Int, min: Int = 0) = LocalDateTime.of(2026, m, d, h, min).atZone(zone).toInstant()

class PlanningTest {
    @Test fun storedRecurrence() {
        for (rule in listOf(Recurrence(DAILY), Recurrence(MONTHLY, 2, 31))) assertEquals(rule, Recurrence.parse(rule.stored))
        for (bad in listOf(null, "", "hourly/1", "daily", "daily/0", "daily/x", "daily/31")) assertNull(bad, Recurrence.parse(bad))
    }

    @Test fun onTimeEarlyAndOverdue() {
        val weekly = Recurrence(WEEKLY)
        assertEquals(day(2026, 3, 9), weekly.next(day(2026, 3, 2), day(2026, 3, 2)))
        assertEquals("done early", day(2026, 3, 16), weekly.next(day(2026, 3, 9), day(2026, 3, 5)))
        assertEquals("missed repetitions are skipped", day(2026, 3, 23), weekly.next(day(2026, 3, 2), day(2026, 3, 19)))
        assertEquals(day(2026, 3, 7), Recurrence(DAILY, 3).next(day(2026, 3, 1), day(2026, 3, 4)))
        assertEquals(day(2026, 3, 5), Recurrence(DAILY).next(day(2016, 1, 1), day(2026, 3, 4)))
    }

    @Test fun monthEndAndLeapDay() {
        val monthly = Recurrence(MONTHLY).anchoredAt(day(2026, 1, 31))
        val february = monthly.next(day(2026, 1, 31), day(2026, 1, 31))
        assertEquals(day(2026, 2, 28), february)
        assertEquals(day(2026, 3, 31), monthly.next(february, february))
        assertEquals(day(2026, 3, 31), monthly.following(february))
        val yearly = Recurrence(YEARLY, 1, 29)
        assertEquals(day(2025, 2, 28), yearly.next(day(2024, 2, 29), day(2024, 2, 29)))
        assertEquals(day(2028, 2, 29), yearly.next(day(2027, 2, 28), day(2027, 2, 28)))
    }

    @Test fun plannedTimeCountsOverlapsOnceAndClipsToTheDay() {
        val spans = listOf(at(3, 10, 9) to at(3, 10, 11), at(3, 10, 10) to at(3, 10, 12), at(3, 10, 10) to at(3, 10, 10, 30),
            at(3, 10, 23) to at(3, 11, 2), at(3, 12, 9) to at(3, 12, 10))
        assertEquals(Duration.ofHours(4), Planner.plannedTime(spans, day(2026, 3, 10), zone))
        assertEquals(Duration.ofHours(2), Planner.plannedTime(spans, day(2026, 3, 11), zone))
        assertEquals(Duration.ZERO, Planner.plannedTime(emptyList(), day(2026, 3, 11), zone))
    }

    @Test fun occursOn() {
        fun occurs(a: Instant, b: Instant) = Planner.occurs(a, b, day(2026, 3, 11), zone)
        assertTrue(occurs(at(3, 10, 23), at(3, 11, 1)))
        assertFalse(occurs(at(3, 10, 23), at(3, 11, 0)))
        assertTrue("zero length at midnight", occurs(at(3, 11, 0), at(3, 11, 0)))
        assertFalse(occurs(at(3, 12, 0), at(3, 12, 1)))
    }

    @Test fun weekProgressTitlesAndPractices() {
        assertEquals(day(2026, 3, 9), Planner.week(day(2026, 3, 11), DayOfWeek.MONDAY).first())
        assertEquals(day(2026, 3, 8), Planner.week(day(2026, 3, 11), DayOfWeek.SUNDAY).first())
        assertEquals(0.25f, Planner.progress(1, 4, false))
        assertEquals(0f, Planner.progress(0, 0, false))
        assertEquals(1f, Planner.progress(1, 4, true))
        assertEquals("x", validTitle("  x "))
        assertThrows(InputProblem::class.java) { validTitle(" ") }
        assertThrows(InputProblem::class.java) { validTitle("x".repeat(201)) }
        val noSunday = Practices.toggle(DayOfWeek.SUNDAY, Practices.EVERY_DAY)
        assertFalse(Practices.includes(DayOfWeek.SUNDAY, noSunday))
        assertTrue(Practices.includes(DayOfWeek.MONDAY, noSunday))
    }

    @Test fun searchAndTags() {
        assertTrue(TextSearch.matches("elan ART", "History of art", "Élan"))
        assertTrue(TextSearch.matches("MARKET cafe", "Buy café beans", "at the market", null))
        assertFalse(TextSearch.matches("music", "art"))
        assertTrue(TextSearch.matches("  ", "art"))
        assertEquals(listOf("Swift", "iOS", "history of art"), Tags.parse("#Swift, iOS ,swift,, history of art"))
    }

    @Test fun reminders() {
        val plan = ReminderPlan.loan("a", "Asha", day(2026, 5, 10), 2, zone)
        assertEquals(listOf("Due in 2 days", "Due today", "Three days overdue"), plan.map { it.text })
        assertEquals(listOf(8, 10, 13), plan.map { it.at.atZone(zone).dayOfMonth })
        assertEquals(setOf(9), plan.map { it.at.atZone(zone).hour }.toSet())
        assertEquals(3, plan.map { it.key }.toSet().size)
        assertEquals(2, ReminderPlan.loan("a", "", day(2026, 5, 10), 0, zone).size)
        assertTrue(ReminderPlan.loan("a", "", day(2026, 5, 10), null, zone).isEmpty())
        val today = day(2026, 3, 9)
        val reviews = ReminderPlan.reviews(listOf(day(2026, 3, 1), day(2026, 3, 11)), LocalTime.of(18, 0), today, zone)
        assertEquals(listOf("1 card is ready to review", "1 card is ready to review", "2 cards are ready to review"), reviews.take(3).map { it.text })
        val practice = ReminderPlan.practice("p", "Walk", 0b11, LocalTime.of(7, 0), setOf(today), today, zone)
        assertEquals("only Tuesday: Monday is done", listOf(DayOfWeek.TUESDAY), practice.map { it.at.atZone(zone).dayOfWeek })
        val (now, next) = ReminderPlan.split(plan, at(5, 7, 0), at(5, 8, 9))
        assertEquals(listOf("Due in 2 days"), now.map { it.text })
        assertEquals(at(5, 10, 9), next)
        assertTrue("shown once", ReminderPlan.split(plan, at(5, 8, 9), at(5, 8, 10)).first.isEmpty())
        assertTrue("not days later", ReminderPlan.split(plan, at(5, 1, 0), at(5, 20, 0)).first.isEmpty())
    }
}
