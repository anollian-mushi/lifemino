package com.anodomino.lifemino.data

import android.content.Context
import com.anodomino.lifemino.core.BookText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The free books that come with the app. Nothing about reading them leaves the phone. */
class Library(private val context: Context) {
    @Serializable data class Entry(val id: String, val shelf: String, val title: String, val author: String, val translator: String, val words: Int, val gutenberg: Int) {
        val bookId get() = "$PREFIX$id"
        /** At a quiet pace of 230 words a minute. */
        val hours get() = words / 230 / 60f
    }

    val entries: List<Entry> by lazy { Json.decodeFromString(context.assets.open("books/index.json").use { it.readBytes().decodeToString() }) }
    /** Which painting is on the cover, and which museum gave its picture away. */
    val credits: Map<String, String> by lazy { Json.decodeFromString(context.assets.open("books/covers/credits.json").use { it.readBytes().decodeToString() }) }
    fun entry(bookId: String) = entries.firstOrNull { it.bookId == bookId }

    private var last: Pair<String, BookText>? = null
    suspend fun text(entry: Entry): BookText = withContext(Dispatchers.IO) {
        last?.takeIf { it.first == entry.id }?.second ?: BookText.parse(context.assets.open("books/${entry.id}.txt").use { it.readBytes().decodeToString() }).also { last = entry.id to it }
    }

    companion object { const val PREFIX = "free:" }
}
