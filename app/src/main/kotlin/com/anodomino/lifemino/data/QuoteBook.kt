package com.anodomino.lifemino.data

import android.content.Context
import com.anodomino.lifemino.core.*
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/** The collections of quotations that come with the app. A collection is read when it is first needed. */
class QuoteBook(private val context: Context) {
    private val read = ConcurrentHashMap<QuoteTopic, List<Quote>>()
    fun list(topic: QuoteTopic): List<Quote> = read.getOrPut(topic) { context.assets.open("quotes/${topic.id}.tsv").use { Quote.parse(it.readBytes().decodeToString()) } }
    fun ofTheDay(settings: Settings.Values, day: LocalDate, step: Int = 0, maximum: Int = Int.MAX_VALUE): Quote =
        (Quote.ofTheDay(settings.quoteTopics, ::list, day, step, maximum, settings.hiddenQuotes) ?: Quote.ofTheDay(QuoteTopic.usual(false), ::list, day, step, maximum)!!).inLanguage(settings.quranLanguage)
}
