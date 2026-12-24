package com.anodomino.lifemino.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.anodomino.lifemino.core.TextSearch
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The film list inside the app, made from Wikidata (CC0) by scripts/films. It is separate from the
 * user's data and only read, so a newer list can simply replace it.
 */
class Catalogue(private val context: Context) {
    private val lock = Mutex()
    private var file: SQLiteDatabase? = null

    private suspend fun <T> read(block: (SQLiteDatabase) -> T): T = withContext(Dispatchers.IO) {
        val db = lock.withLock { file ?: open().also { file = it } }
        block(db)
    }

    private fun open(): SQLiteDatabase {
        val folder = File(context.noBackupFilesDir, "films").apply { mkdirs() }
        val target = File(folder, NAME)
        if (!target.exists()) {
            val part = File(folder, "$NAME.part")
            context.assets.open(NAME).use { input -> part.outputStream().use { input.copyTo(it, 1 shl 16) } }
            part.renameTo(target)
            folder.listFiles().orEmpty().filter { it.name != NAME }.forEach { it.delete() }
        }
        return SQLiteDatabase.openDatabase(target.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
    }

    private fun Cursor.films() = use { c ->
        buildList {
            while (c.moveToNext()) add(Film(
                id = "Q${c.getLong(0)}", title = c.getString(1), originalTitle = c.getString(2).orEmpty(), year = if (c.isNull(3)) null else c.getInt(3),
                minutes = if (c.isNull(4)) null else c.getInt(4), genres = c.getString(5).orEmpty(), directors = c.getString(6).orEmpty(),
                actors = c.getString(7).orEmpty(), tmdbId = if (c.isNull(8)) null else c.getInt(8), fame = c.getInt(9),
            ))
        }
    }

    /** Titles first, then films with these people. Every word must fit; the best known come first. */
    suspend fun search(query: String, limit: Int = 60): List<Film> {
        val words = TextSearch.fold(query).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        val year = words.singleOrNull { it.length == 4 && it.toIntOrNull() in 1880..2100 }?.takeIf { words.size > 1 }
        val text = words - setOfNotNull(year)
        if (text.sumOf { it.length } < 2) return emptyList()
        return read { db ->
            fun find(column: String) = db.rawQuery(
                "SELECT $COLUMNS FROM film WHERE id IN (SELECT docid FROM film_text WHERE film_text MATCH ?)" + (if (year != null) " AND year = $year" else "") + " ORDER BY fame DESC LIMIT $limit",
                arrayOf(text.joinToString(" ") { "$column:$it*" })).films()
            val folded = text.joinToString(" ")
            val titles = find("title").sortedByDescending { TextSearch.fold(it.title) == folded }
            (titles + if (titles.size < limit) find("people") else emptyList()).distinctBy { it.id }.take(limit)
        }
    }

    suspend fun film(id: String): Film? = id.removePrefix("Q").toLongOrNull()?.takeIf { id.startsWith("Q") }?.let { number -> read { it.rawQuery("SELECT $COLUMNS FROM film WHERE id = $number", null).films().firstOrNull() } }
    suspend fun byTmdb(id: Int): Film? = read { it.rawQuery("SELECT $COLUMNS FROM film WHERE tmdb = $id", null).films().firstOrNull() }

    suspend fun genres(): List<String> = read { db -> db.rawQuery("SELECT name FROM genre ORDER BY films DESC LIMIT 40", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } } }

    /** Well-known films of a genre and decade, for browsing and for “Pick one for me”. */
    suspend fun browse(genre: String? = null, decade: Int? = null, limit: Int = 60): List<Film> = read { db ->
        val where = listOfNotNull(genre?.let { "('|' || genres || '|') LIKE ?" }, decade?.let { "year BETWEEN $it AND ${it + 9}" })
        db.rawQuery("SELECT $COLUMNS FROM film" + (if (where.isEmpty()) "" else " WHERE " + where.joinToString(" AND ")) + " ORDER BY fame DESC LIMIT $limit", genre?.let { arrayOf("%|$it|%") }).films()
    }

    suspend fun byPerson(name: String, limit: Int = 60): List<Film> = read { db ->
        val words = TextSearch.fold(name).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) emptyList()
        else db.rawQuery("SELECT $COLUMNS FROM film WHERE id IN (SELECT docid FROM film_text WHERE film_text MATCH ?) ORDER BY fame DESC LIMIT $limit", arrayOf(words.joinToString(" ") { "people:$it" })).films()
    }

    suspend fun size(): Int = read { it.rawQuery("SELECT count(*) FROM film", null).use { c -> c.moveToFirst(); c.getInt(0) } }

    companion object {
        /** Raise the number with every new list. */
        const val NAME = "films-1.db"
        private const val COLUMNS = "id, title, original, year, minutes, genres, directors, actors, tmdb, fame"
    }
}
