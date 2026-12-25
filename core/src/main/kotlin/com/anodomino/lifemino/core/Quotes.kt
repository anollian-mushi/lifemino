package com.anodomino.lifemino.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** The collections a person can choose from. Each has a file of its own in the app. */
enum class QuoteTopic(val id: String, val title: String) {
    PHILOSOPHERS("philosophers", "Philosophers"), SCIENCE("science", "Scientists"), BUSINESS("business", "Business people"), TECH("tech", "Tech creators and inventors"),
    FILM("film", "Film and stage"), WRITERS("writers", "Writers and poets"), LEADERS("leaders", "Leaders and changemakers"), ARTISTS("artists", "Artists and musicians"),
    SPORT("sport", "Sport and adventure"), AFRICA("africa", "Voices of Africa"), FAITH("faith", "Saints and spiritual teachers"), BIBLE("bible", "Bible verses"), QURAN("quran", "Quran verses");

    companion object {
        /** Words of one religion are shown only to those who choose them. */
        fun usual(scripture: Boolean) = entries.filter { it != FAITH && it != BIBLE && it != QURAN || it == BIBLE && scripture }
    }
}

/** In which language verses of the Quran appear. The Arabic text must never be changed. */
enum class QuranLanguage(val id: String, val title: String) {
    ENGLISH("en", "English"), ARABIC("ar", "Arabic, العربية"), BOTH("both", "Both");
    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } ?: ENGLISH }
}

/** Every quotation comes from a named source. Never add one from memory. */
data class Quote(val text: String, val author: String, val work: String = "", val arabic: String = "") {
    fun inLanguage(language: QuranLanguage): Quote = if (arabic.isEmpty()) this else when (language) {
        QuranLanguage.ENGLISH -> copy(arabic = ""); QuranLanguage.ARABIC -> copy(text = arabic, arabic = "", work = "Tanzil"); QuranLanguage.BOTH -> this
    }
    val isArabic get() = text.any { it in '\u0600'..'\u06FF' }
    /** With the marks that belong to it: verses of the Quran in Arabic have their own. */
    val marked get() = if (isArabic) "\uFD3F$text\uFD3E" else "“$text”"

    val source get() = if (work.isEmpty() || work.length > 60) author else "$author, $work"
    /** Short name for the list of hidden quotations. */
    val key get() = Integer.toHexString(text.hashCode())

    companion object {
        private val start = LocalDate.of(2026, 1, 1)

        /** One line for each quotation: text, author and source, with tabs between them. */
        fun parse(file: String): List<Quote> = file.lineSequence().filter { it.isNotBlank() }.map { it.split('\t') }.map { Quote(it[0], it[1], it.getOrElse(2) { "" }, it.getOrElse(3) { "" }) }.toList()

        /**
         * The quotation of a day. The chosen topics take turns, and each topic goes through its whole list before one comes back.
         * [step] asks for another one on the same day.
         */
        fun <T> ofTheDay(topics: List<T>, list: (T) -> List<Quote>, day: LocalDate, step: Int = 0, maximum: Int = Int.MAX_VALUE, hidden: Set<String> = emptySet()): Quote? {
            if (topics.isEmpty()) return null
            val n = ChronoUnit.DAYS.between(start, day) + step
            for (offset in topics.indices) {
                val fitting = list(topics[Math.floorMod(n + offset, topics.size.toLong()).toInt()]).filter { it.text.length <= maximum && it.key !in hidden }
                // The best ones stand first in a file. More steps on one day must not show tomorrow's, so they start further on.
                if (fitting.isNotEmpty()) return fitting[Math.floorMod(Math.floorDiv(n, topics.size.toLong()) + (if (step == 0) 0 else fitting.size / 4), fitting.size.toLong()).toInt()]
            }
            return null
        }
    }
}
