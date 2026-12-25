package com.anodomino.lifemino.core

import com.anodomino.lifemino.core.CardSchedule.Rating.*
import java.time.LocalDate
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class LearningTest {
    private val today = LocalDate.of(2026, 3, 10)
    private fun intervals(vararg ratings: CardSchedule.Rating, maximum: Int = 365): List<Int> {
        var card = CardSchedule()
        return ratings.map { card = card.rated(it, maximum); card.interval }
    }

    @Test fun knownSequences() {
        assertEquals(listOf(1, 6, 15, 37), intervals(GOOD, GOOD, GOOD, GOOD))
        assertEquals(listOf(1, 6, 0, 1, 6), intervals(GOOD, GOOD, AGAIN, GOOD, GOOD))
        assertEquals(listOf(1, 6, 7), intervals(GOOD, GOOD, HARD))
        assertEquals(listOf(1, 6, 15, 30, 30), intervals(GOOD, GOOD, GOOD, GOOD, GOOD, maximum = 30))
    }

    @Test fun betterRatingsNeverComeBackSooner() {
        for (start in listOf(CardSchedule(), CardSchedule(1, 1), CardSchedule(4, 20, 1300), CardSchedule(9, 100, 3500))) {
            val next = CardSchedule.Rating.entries.map { start.rated(it).interval }
            assertEquals("$start", next.sorted(), next)
        }
    }

    @Test fun easeStaysInRange() {
        var card = CardSchedule()
        repeat(50) { card = card.rated(AGAIN) }
        assertEquals(1300, card.ease)
        repeat(50) { card = card.rated(EASY) }
        assertEquals(3500, card.ease); assertEquals(365, card.interval)
        assertEquals(today.plusDays(1), CardSchedule(1, 1).due(today))
    }

    @Test fun streak() {
        fun streak(vararg days: Int) = LearningStats.streak(days.map { today.withDayOfMonth(it) }, today)
        assertEquals(0, streak()); assertEquals(3, streak(10, 10, 9, 8, 6)); assertEquals("today can still be done", 2, streak(9, 8)); assertEquals(0, streak(8, 7))
    }

    @Test fun dailyPickIsStableAndVaries() {
        val items = List(20) { UUID.randomUUID().toString() }
        assertEquals(DailyPick.of(items, today) { it }, DailyPick.of(items.shuffled(), today) { it })
        assertTrue((0L..27).map { n -> DailyPick.of(items, today.plusDays(n)) { it } }.toSet().size > 5)
        assertNull(DailyPick.of(emptyList<String>(), today) { it })
    }

    @Test fun quizQuestions() {
        assertEquals(QuizDraft("2+2?", "4", listOf("3", "5")), QuizDraft(" 2+2? ", "4", listOf("3", " ", "5")).checked())
        assertThrows(InputProblem::class.java) { QuizDraft("x", "a", emptyList()).checked() }
        assertThrows(InputProblem::class.java) { QuizDraft("x", "A", listOf("a")).checked() }
    }

    @Test fun importedDecks() {
        assertEquals(listOf("dog" to "mbwa", "cat" to "paka"), DeckText.parse("\uFEFF#separator:tab\ndog\tmbwa\ncat\tpaka\ncat\tpaka\n\tx\n"))
        assertEquals(listOf("a, b" to "c"), DeckText.parse("\"a, b\",c,extra"))
        assertThrows(InputProblem::class.java) { DeckText.parse("") }
        assertThrows(InputProblem::class.java) { DeckText.parse("only one column") }
    }

    @Test fun quotesGoRound() {
        val a = List(7) { Quote("a$it", "A") }; val b = List(5) { Quote("b$it", "B") }; val book = { t: String -> if (t == "a") a else b }
        val shown = (0L..13L).map { Quote.ofTheDay(listOf("a", "b"), book, today.plusDays(it))!! }
        assertEquals("topics take turns", shown.map { it.author }.chunked(2).toSet().size, 1); assertEquals("none comes back too early", 7, shown.filter { it.author == "A" }.toSet().size)
        assertEquals("a hidden one never comes", 4, (0L..40L).map { Quote.ofTheDay(listOf("b"), book, today.plusDays(it), hidden = setOf(b[2].key))!! }.also { assertFalse(b[2] in it) }.toSet().size)
        assertNotEquals(Quote.ofTheDay(listOf("a"), book, today), Quote.ofTheDay(listOf("a"), book, today, step = 1))
        assertNull(Quote.ofTheDay(listOf("b"), book, today, hidden = b.map { it.key }.toSet())); assertNotNull(Quote.ofTheDay(listOf("a"), book, LocalDate.of(1999, 1, 1)))
        assertEquals(listOf(Quote("Be kind.", "Someone", "A book")), Quote.parse("Be kind.\tSomeone\tA book\n\n"))
        assertFalse("religion is a choice", QuoteTopic.FAITH in QuoteTopic.usual(false)); assertTrue(QuoteTopic.BIBLE in QuoteTopic.usual(true))
    }
}

class DailyLearningTest {
    private val day = LocalDate.of(2027, 1, 1)
    @Test fun followsTheInterests() {
        assertEquals(listOf("islam"), DailyLearning.packsFor(listOf(QuoteTopic.QURAN))); assertEquals(listOf("christian"), DailyLearning.packsFor(listOf(QuoteTopic.BIBLE)))
        assertFalse(DailyLearning.mayShow("islam", QuoteTopic.usual(false))); assertFalse(DailyLearning.mayShow("faith", listOf(QuoteTopic.QURAN))); assertTrue(DailyLearning.mayShow("finance", listOf(QuoteTopic.QURAN)))
        assertEquals("there is always something", listOf("general"), DailyLearning.questionsFor(listOf(QuoteTopic.QURAN)))
    }
    @Test fun fiveADayAndNoneTwiceTooEarly() {
        val a = List(20) { Trivia("a$it", "x", listOf("1", "2", "3")) }; val b = List(20) { Trivia("b$it", "x", listOf("1", "2", "3")) }
        val days = (0L..7L).map { DailyLearning.questions(listOf(a, b), day.plusDays(it)) }
        assertTrue(days.all { it.size == 5 }); assertEquals(40, days.flatten().toSet().size); assertTrue(days.all { d -> d.any { it in a } && d.any { it in b } })
        assertEquals(emptyList<Trivia>(), DailyLearning.questions(listOf(emptyList()), day)); assertEquals(4, a[0].options.toSet().size)
    }
}

class PrayerTest {
    private val monday = LocalDate.of(2027, 1, 4)
    @Test fun aNumberOfDays() {
        assertEquals(3 to 9, Practices.position(monday.plusDays(2), Practices.EVERY_DAY, monday, monday.plusDays(8)))
        assertEquals("only planned days count", 2 to 2, Practices.position(monday.plusDays(7), 1, monday, monday.plusDays(8)))
        assertNull(Practices.position(monday.minusDays(1), Practices.EVERY_DAY, monday, monday.plusDays(8))); assertNull(Practices.position(monday, Practices.EVERY_DAY, null, null))
        assertTrue(Practices.isOn(monday.plusDays(8), 127, monday, monday.plusDays(8))); assertFalse(Practices.isOn(monday.plusDays(9), 127, monday, monday.plusDays(8)))
        val zone = java.time.ZoneId.of("Africa/Dar_es_Salaam")
        val rings = ReminderPlan.practice("p", "Nine days", 127, java.time.LocalTime.of(20, 0), setOf(monday), monday, zone, monday, monday.plusDays(3))
        assertEquals(listOf("Day 2 of 4", "Day 3 of 4", "Day 4 of 4"), rings.map { it.text }); assertEquals("pray/p", rings.first().route)
    }
    @Test fun ownWords() { OwnPrayer.join(" For my family ", "Line one\nLine two\n").let { assertEquals("For my family", OwnPrayer.name(it)); assertEquals("Line one\nLine two", OwnPrayer.words(it)) } }
    @Test fun questions() { assertEquals(40, ReflectionQuestions.all.toSet().size); assertEquals(40, (0L..39L).map { ReflectionQuestions.of(monday.plusDays(it)) }.toSet().size) }
}

class FilmTasteTest {
    private fun film(id: String, genre: String, director: String, year: Int = 2001, fame: Int = 5) = FilmTaste.Film(id, year, listOf(genre), listOf(director), listOf("Actor $id"), fame)

    @Test fun suggestsWhatFits() {
        val seen = listOf(FilmTaste.Seen(film("1", "comedy", "Ann"), 5, true), FilmTaste.Seen(film("2", "horror", "Bob"), 1, false), FilmTaste.Seen(film("3", "comedy", "Cid"), 4, false))
        val taste = FilmTaste(seen)
        assertEquals("comedy", taste.bestGenres.first()); assertEquals("Ann", taste.bestDirectors.first())
        val result = taste.suggestions(listOf(film("4", "comedy", "Ann", 1950), film("5", "horror", "Bob", 1950, 300), film("6", "comedy", "Dee", 1950), film("7", "opera", "Eve", 1950, 300), film("1", "comedy", "Ann")), setOf("1", "2", "3"))
        assertEquals(listOf("4", "6"), result.map { it.film.id })
        assertEquals("Directed by Ann, whose work you liked", result[0].reason)
        assertEquals("Because you like comedy", result[1].reason)
    }

    @Test fun needsThreeFilmsAndDoesNotRepeatOneReason() {
        assertTrue(FilmTaste(listOf(FilmTaste.Seen(film("1", "comedy", "Ann"), 5, true))).suggestions(listOf(film("2", "comedy", "Ann")), emptySet()).isEmpty())
        val taste = FilmTaste(listOf(FilmTaste.Seen(film("1", "comedy", "Ann"), 5, true), FilmTaste.Seen(film("2", "drama", "Bob"), 5, false), FilmTaste.Seen(film("3", "war", "Cid"), 5, false)))
        val result = taste.suggestions(List(10) { film("a$it", "x", "Ann") } + film("b", "y", "Bob"), emptySet(), 4)
        assertTrue(result.any { it.film.id == "b" })
    }
}
