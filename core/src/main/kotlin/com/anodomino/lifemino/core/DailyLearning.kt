package com.anodomino.lifemino.core

import java.time.LocalDate

/** A question with one right and three wrong answers. */
data class Trivia(val prompt: String, val answer: String, val wrong: List<String>) {
    /** The answers in an order that stays the same for this question. */
    val options: List<String> get() = (wrong + answer).sortedBy { (it + prompt).hashCode() }
}

/** What Learn shows by itself. It follows from the topics of quotations that a person has chosen, so nobody has to look for a pack first. */
object DailyLearning {
    /** Collections of questions from the Open Trivia Database, with the numbers of its categories. Such a number is all that the site is told. */
    val sites = linkedMapOf("science" to listOf(17, 19), "tech" to listOf(18, 30), "film" to listOf(11, 14), "books" to listOf(10), "history" to listOf(23), "arts" to listOf(25, 12), "sport" to listOf(21), "geography" to listOf(22), "myths" to listOf(20), "general" to listOf(9), "nature" to listOf(27))

    private fun questions(topic: QuoteTopic) = when (topic) {
        QuoteTopic.PHILOSOPHERS -> listOf("myths"); QuoteTopic.SCIENCE -> listOf("science", "nature"); QuoteTopic.TECH -> listOf("tech"); QuoteTopic.FILM -> listOf("film"); QuoteTopic.WRITERS -> listOf("books")
        QuoteTopic.LEADERS -> listOf("history"); QuoteTopic.ARTISTS -> listOf("arts"); QuoteTopic.SPORT -> listOf("sport"); QuoteTopic.AFRICA -> listOf("geography"); QuoteTopic.BUSINESS -> listOf("general")
        QuoteTopic.FAITH, QuoteTopic.BIBLE, QuoteTopic.QURAN -> emptyList()
    }
    private fun packs(topic: QuoteTopic) = when (topic) {
        QuoteTopic.PHILOSOPHERS -> listOf("philosophy"); QuoteTopic.TECH, QuoteTopic.SCIENCE -> listOf("technology"); QuoteTopic.WRITERS -> listOf("english"); QuoteTopic.LEADERS -> listOf("history"); QuoteTopic.AFRICA -> listOf("africa", "history"); QuoteTopic.BUSINESS -> listOf("finance")
        QuoteTopic.BIBLE -> listOf("christian"); QuoteTopic.FAITH -> listOf("christian", "faith"); QuoteTopic.QURAN -> listOf("islam"); QuoteTopic.FILM, QuoteTopic.ARTISTS, QuoteTopic.SPORT -> emptyList()
    }
    /** A pack about a religion is offered only where the person chose words of that religion. */
    private val religious = setOf("christian", "faith", "islam")

    fun questionsFor(topics: List<QuoteTopic>): List<String> = topics.flatMap(::questions).distinct().ifEmpty { listOf("general") }
    fun packsFor(topics: List<QuoteTopic>): List<String> = topics.flatMap(::packs).distinct().ifEmpty { listOf("english") }
    fun mayShow(pack: String, topics: List<QuoteTopic>) = pack !in religious || pack in packsFor(topics)

    /** One thing of all, moving on by one each day. */
    fun <T> ofTheDay(all: List<T>, day: LocalDate): T? = if (all.isEmpty()) null else all[Math.floorMod(day.toEpochDay(), all.size.toLong()).toInt()]

    /**
     * [count] questions for a day. The collections take turns, and each goes through all of its questions before one comes back.
     * New questions are added at the end of a collection, so the order of the others does not change.
     */
    fun questions(collections: List<List<Trivia>>, day: LocalDate, count: Int = 5): List<Trivia> {
        val full = collections.filter { it.isNotEmpty() }; if (full.isEmpty()) return emptyList()
        val first = day.toEpochDay() * count
        return (first until first + count).map { n -> full[Math.floorMod(n, full.size.toLong()).toInt()].let { list -> list[Math.floorMod(Math.floorDiv(n, full.size.toLong()), list.size.toLong()).toInt()] } }.distinct()
    }
}
