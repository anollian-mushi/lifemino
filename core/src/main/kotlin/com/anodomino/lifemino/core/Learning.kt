package com.anodomino.lifemino.core

import java.time.LocalDate
import kotlinx.serialization.Serializable

/** When to show a flashcard again: a simplified SM-2. Ease is in thousandths, 2500 means ×2.5. */
data class CardSchedule(val streak: Int = 0, val interval: Int = 0, val ease: Int = 2500) {
    enum class Rating(val title: String, val change: Int) {
        AGAIN("Again", -200), HARD("Hard", -150), GOOD("Good", 0), EASY("Easy", 150)
    }

    fun rated(rating: Rating, maximum: Int = 365): CardSchedule {
        val newEase = (ease + rating.change).coerceIn(1300, 3500)
        if (rating == Rating.AGAIN) return CardSchedule(0, 0, newEase)
        val next = when (streak) {
            0 -> if (rating == Rating.EASY) 3 else 1
            1 -> when (rating) { Rating.HARD -> 3; Rating.EASY -> 8; else -> 6 }
            else -> when (rating) {
                Rating.HARD -> interval * 12 / 10
                Rating.EASY -> interval * newEase / 1000 * 13 / 10
                else -> interval * newEase / 1000
            }
        }
        // A known card always moves further away, up to the user's limit.
        return CardSchedule(streak + 1, minOf(maxOf(next, interval + 1), maxOf(1, maximum)), newEase)
    }

    fun due(today: LocalDate): LocalDate = today.plusDays(interval.toLong())
}

object LearningStats {
    /** Days in a row, ending today or yesterday, so nothing is lost before the day is over. */
    fun streak(days: Collection<LocalDate>, today: LocalDate): Int {
        val set = days.toSet()
        var day = if (today in set) today else today.minusDays(1)
        var count = 0
        while (day in set) { count++; day = day.minusDays(1) }
        return count
    }
}

/** The same choice all day, whatever order the material comes in. */
object DailyPick {
    fun <T> of(items: List<T>, day: LocalDate, key: (T) -> String): T? = items.minByOrNull { score(day.toString() + key(it)) }

    /** FNV-1a, because it gives the same answer on every phone. */
    private fun score(text: String): ULong =
        text.encodeToByteArray().fold(0xcbf29ce484222325uL) { hash, byte -> (hash xor (byte.toULong() and 0xffuL)) * 0x100000001b3uL }
}

data class QuizDraft(val prompt: String, val answer: String, val wrong: List<String>) {
    fun checked(): QuizDraft {
        val clean = QuizDraft(prompt.trim(), answer.trim(), wrong.map { it.trim() }.filter { it.isNotEmpty() })
        if (clean.prompt.isEmpty() || clean.answer.isEmpty() || clean.wrong.isEmpty())
            throw InputProblem("Please fill in the question, the right answer and at least one wrong answer.")
        val all = (clean.wrong + clean.answer).map { it.lowercase() }
        if (all.toSet().size != all.size) throw InputProblem("Two of the answers are the same.")
        return clean
    }
}

@Serializable
data class LearningPack(
    val id: String, val title: String, val summary: String, val lessons: List<Lesson>, val cards: List<Card>,
    val quiz: List<Question>, val sources: List<Source>,
) {
    @Serializable data class Lesson(val title: String, val text: String)
    @Serializable data class Card(val front: String, val back: String)
    @Serializable data class Question(val prompt: String, val answer: String, val wrong: List<String>)
    @Serializable data class Source(val title: String, val url: String)

    /** Problems that would confuse a learner. A test checks every pack. */
    val problems: List<String> get() = buildList {
        fun repeated(values: List<String>) = values.groupBy { it.lowercase() }.filter { it.value.size > 1 }.keys
        if (lessons.isEmpty() || cards.isEmpty() || quiz.isEmpty() || sources.isEmpty()) add("a part is missing")
        repeated(cards.map { it.front }).forEach { add("repeated card: $it") }
        repeated(quiz.map { it.prompt }).forEach { add("repeated question: $it") }
        cards.filter { it.front.isBlank() || it.back.isBlank() }.forEach { add("empty card: $it") }
        for (q in quiz) {
            val draft = QuizDraft(q.prompt, q.answer, q.wrong)
            if (runCatching { draft.checked() }.getOrNull() != draft || q.wrong.size != 3) add("bad question: ${q.prompt}")
        }
        sources.filterNot { it.url.startsWith("https://") }.forEach { add("bad source: ${it.url}") }
    }
}

/** Flashcards from a text file: one card per line, front and back separated by a tab, semicolon or comma. */
object DeckText {
    const val MAX_CARDS = 5000

    fun parse(text: String): List<Pair<String, String>> {
        val clean = text.removePrefix("\uFEFF").lineSequence().filterNot { it.startsWith("#") }.joinToString("\n")
        val first = clean.lineSequence().firstOrNull { it.isNotBlank() } ?: throw InputProblem("This file is empty.")
        val separator = listOf('\t', ';', ',').firstOrNull { it in first }
            ?: throw InputProblem("No cards found. Put the front and the back on one line, separated by a tab, a semicolon or a comma.")
        val cards = Csv.parse(clean, separator).filter { it.size >= 2 }.map { it[0].trim() to it[1].trim() }
            .filter { it.first.isNotEmpty() && it.second.isNotEmpty() }.distinct()
        if (cards.isEmpty()) throw InputProblem("No cards with a front and a back were found.")
        if (cards.size > MAX_CARDS) throw InputProblem("This file has more than $MAX_CARDS cards. Please split it.")
        return cards
    }
}
