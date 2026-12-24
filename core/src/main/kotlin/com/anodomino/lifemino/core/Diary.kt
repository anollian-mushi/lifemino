package com.anodomino.lifemino.core

import java.time.LocalDate

/** A plain label for the day. It is not a health measurement, and the app draws no conclusions from it. */
enum class Mood(val key: String, val title: String) {
    GREAT("great", "Great"), GOOD("good", "Good"), OKAY("okay", "Okay"), LOW("low", "Low"), HARD("hard", "Hard");

    companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } }
}

/** What happened on a day, as far as Lifemino knows. */
data class DayFacts(
    val tasksDone: List<String> = emptyList(), val activities: List<String> = emptyList(), val films: List<String> = emptyList(),
    val milestones: List<String> = emptyList(), val goalsReached: List<String> = emptyList(), val learned: Boolean = false,
)

object DiaryQuestions {
    /** A question from the user's own day if there is something to ask about, otherwise a general one. */
    fun of(day: LocalDate, facts: DayFacts): String {
        val own = buildList {
            facts.goalsReached.forEach { add("You reached your goal “$it”. How does that feel?") }
            facts.milestones.forEach { add("You took a step: “$it”. What helped you get there?") }
            facts.films.forEach { add("You watched “$it”. What stayed with you?") }
            facts.activities.forEach { add("How was “$it” today?") }
            facts.tasksDone.forEach { add("You finished “$it”. How did it go?") }
            if (facts.tasksDone.size >= 4) add("You finished ${facts.tasksDone.size} things today. Which one mattered most?")
            if (facts.learned) add("What is one thing you learned today?")
        }
        // Special moments first, then a fair choice among the rest.
        if (facts.goalsReached.isNotEmpty()) return own.first()
        return DailyPick.of(own, day) { it } ?: general[Math.floorMod(day.toEpochDay(), general.size.toLong()).toInt()]
    }

    val general = listOf(
        "What made you smile today?", "What is one thing you want to remember about today?", "Who did you enjoy talking to?",
        "What was the best thing you ate today?", "What surprised you today?", "What are you grateful for right now?",
        "What was harder than you expected?", "Which song or sound belongs to today?", "What did you see today that was beautiful?",
        "What would you do again tomorrow?", "What gave you energy today?", "What can wait until tomorrow?",
        "Where were you when you felt most calm?", "What did you do just for yourself?", "Whom did you help, or who helped you?",
        "What made you laugh?", "What is on your mind tonight?", "If today had a title, what would it be?",
        "What did you notice on your way today?", "What are you looking forward to?", "What did you learn about yourself?",
        "What is a small thing that went well?", "What did the sky look like today?", "What would you like to tell yourself in a year?",
        "What was the quietest moment of the day?", "Which moment would you photograph again?", "What did you leave out, and was that good?",
        "What was new today?", "Who were you thinking of today?", "What made today different from yesterday?",
    )
}

object Memories {
    data class Memory(val day: LocalDate, val label: String)

    /** Days worth looking back at, the oldest anniversary first. */
    fun of(today: LocalDate, days: Collection<LocalDate>): List<Memory> {
        val set = days.toSet()
        val years = set.filter { it < today && it.year < today.year && isAnniversary(it, today) }.sorted().map { day ->
            val n = today.year - day.year
            Memory(day, if (n == 1) "A year ago today" else "$n years ago today")
        }
        if (years.isNotEmpty()) return years
        return listOf(6L to "Six months ago", 3L to "Three months ago", 1L to "A month ago")
            .map { (months, label) -> Memory(today.minusMonths(months), label) }.filter { it.day in set }.take(1)
    }

    private fun isAnniversary(day: LocalDate, today: LocalDate) = day.withYear(today.year) == today
}
