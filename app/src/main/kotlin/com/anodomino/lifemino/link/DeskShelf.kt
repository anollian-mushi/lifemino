package com.anodomino.lifemino.link

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.anodomino.lifemino.Core
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import com.anodomino.lifemino.data.Film.Companion.names
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.*
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.json.*

/** Books and cinema for a connected computer. Posters are fetched by the phone, so the computer itself never asks anybody for them. */
class DeskShelf(private val core: Core, private val small: (File, Int) -> ByteArray) {
    private val db get() = core.db
    private var pdf: Pair<String, PdfFile>? = null
    fun close() { pdf?.second?.close(); pdf = null }

    /** Null when this is not a question about books or films. */
    suspend fun answer(what: String, w: JsonObject): JsonElement? = when (what) {
        "books" -> { on { showBooks }; books() }
        "cover" -> { on { showBooks }; cover(w.need("id"))?.let { JsonPrimitive(Crypto.base64(it)) } ?: JsonNull }
        "book" -> { on { showBooks }; book(w.need("id")) }
        "page" -> { on { showBooks }; val file = open(w.need("id")); val number = w.number("page"); val picture = file.picture(number, w.number("width").coerceIn(300, 2200)) ?: gone()
            buildJsonObject { put("shape", picture.height.toFloat() / picture.width); put("data", Crypto.base64(ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 82, it); picture.recycle() }.toByteArray())) } }
        "move-book" -> { on { showBooks }; val book = db.books().book(w.need("id")) ?: gone(); core.store.moveTo(book, w.number("place").coerceIn(0, (book.pages - 1).coerceAtLeast(0))); JsonNull }
        "save-mark" -> { on { showBooks }; val book = db.books().book(w.need("book")) ?: gone(); val old = w.text("id").ifEmpty { null }?.let { id -> db.books().allMarks().firstOrNull { it.id == id && it.bookId == book.id } ?: gone() }
            val kind = w.text("kind").takeIf { it in Mark.KINDS } ?: Mark.HIGHLIGHT; val shape = w.text("shape"); val place = w.number("place"); val start = w.number("start"); val end = w.number("end")
            if (old == null) { try { if (kind == Mark.DRAWING) Stroke.read(shape) else Area.read(shape) } catch (_: Exception) { throw InputProblem("This could not be saved. Please load the page again.") }; if (place !in 0 until book.pages || start < 0 || end < start) gone() }
            val mark = old?.copy(color = w.number("color").coerceIn(0, 3), note = w.text("note"), shape = if (old.kind == Mark.DRAWING) shape.also { runCatching { Stroke.read(it) }.onFailure { gone() } } else old.shape)
                ?: Mark(bookId = book.id, kind = kind, place = place, start = start, end = end, text = w.text("text").take(20_000), color = w.number("color").coerceIn(0, 3), note = w.text("note"), shape = shape)
            core.store.save(mark); buildJsonObject { put("id", mark.id) } }
        "delete-mark" -> { on { showBooks }; core.store.deleteMark(w.need("id")); JsonNull }

        "cinema" -> { on { showFilms }; cinema() }
        "poster" -> { on { showFilms }; poster(w.need("id"))?.let { JsonPrimitive(Crypto.base64(it)) } ?: JsonNull }
        "find-films" -> { on { showFilms }; val words = w.text("words").trim(); val online = if (core.tmdb.active && words.length > 2) runCatching { core.tmdb.search(words) }.getOrDefault(emptyList()).filter { it.poster != null } else emptyList()
            val twice = online.filter { !it.series }.map { it.tmdbId }.toSet(); val list = core.catalogue.search(words).filter { it.tmdbId !in twice }.take(if (online.isEmpty()) 40 else 20)
            buildJsonArray { online.take(30).forEach { add(row(it)) }; list.forEach { add(row(it)) } } }
        "film" -> { on { showFilms }; film(w.need("id")) }
        "season" -> { on { showFilms }; val film = known(w.need("id")); val season = w.number("season"); val mine = db.films().allEpisodes().filter { it.filmId == film.id && it.season == season }
            val parts = film.tmdbKey?.takeIf { core.tmdb.active }?.let { runCatching { core.tmdb.season(it, season) }.getOrNull() }.orEmpty()
            buildJsonArray { (parts.map { it.number } + mine.map { it.number }).distinct().sorted().forEach { n -> val p = parts.firstOrNull { it.number == n }; val m = mine.firstOrNull { it.number == n }
                addJsonObject { put("season", season); put("number", n); put("title", p?.title ?: m?.title.orEmpty()); put("day", p?.day?.toString()); put("about", p?.overview.orEmpty()); put("stars", m?.stars); put("note", m?.note.orEmpty()); put("watched", m?.watchedDay?.toString()); put("mine", m != null) } } } }
        "save-film" -> { on { showFilms }; val film = known(w.need("id")); val stars = w.text("stars").toIntOrNull()?.takeIf { it in 1..5 }
            core.store.save(film.copy(watchlist = w.text("list") == "true", favourite = w.text("favourite") == "true", stars = stars, review = w.text("review"))); JsonNull }
        "watched-film" -> { on { showFilms }; val day = w.day("day") ?: LocalDate.now(); if (day > LocalDate.now()) throw InputProblem("This day is still ahead."); core.store.addViewing(known(w.need("id")), day); JsonNull }
        "save-episode" -> { on { showFilms }; val film = known(w.need("id")); val day = w.day("watched"); if (day != null && day > LocalDate.now()) throw InputProblem("This day is still ahead.")
            core.store.save(film, Episode(filmId = film.id, season = w.number("season"), number = w.number("number"), title = w.text("title"), stars = w.text("stars").toIntOrNull(), note = w.text("note"), watchedDay = day)); JsonNull }
        else -> null
    }

    // ---------- books ----------

    private suspend fun books() = buildJsonObject { val all = db.books().allBooks(); val marks = db.books().allMarks().groupBy { it.bookId }
        putJsonArray("list") {
            all.filter { it.isPdf }.sortedByDescending { it.openedAt }.forEach { b -> addJsonObject { put("id", b.id); put("title", b.title); put("author", b.author); put("shelf", "own"); put("pdf", true); put("pages", b.pages); put("place", b.place); put("opened", b.openedAt.toEpochMilli()); put("finished", b.finishedAt != null); put("marks", marks[b.id]?.size ?: 0) } }
            core.library.entries.forEach { e -> val b = all.firstOrNull { it.id == e.bookId }; addJsonObject { put("id", e.bookId); put("title", e.title); put("author", e.author); put("shelf", e.shelf); put("pdf", false); put("pages", b?.pages ?: 0); put("place", b?.place ?: 0); put("opened", b?.openedAt?.toEpochMilli() ?: 0); put("finished", b?.finishedAt != null); put("marks", marks[e.bookId]?.size ?: 0) } }
        } }

    private suspend fun cover(id: String): ByteArray? { core.library.entry(id)?.let { e -> return core.context.assets.open("books/covers/${e.id}.webp").use { it.readBytes() } }
        db.diary().mediaOf(Media.COVER, id).firstOrNull()?.let(core.media::file)?.takeIf { it.exists() }?.let { return small(it, 480) }
        val picture = runCatching { open(id).picture(0, 360) }.getOrNull() ?: return null
        return ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray() }

    /** A whole book as text, packed: about a third of its size, which matters over Bluetooth. */
    private suspend fun book(id: String): JsonObject { val entry = core.library.entry(id)
        val book = if (entry != null) core.store.openFree(entry, core.library.text(entry).blocks.size) else (db.books().book(id) ?: gone()).also { core.store.moveTo(it, it.place) }
        return buildJsonObject { put("id", book.id); put("title", book.title); put("author", book.author); put("pdf", book.isPdf); put("pages", book.pages); put("place", book.place)
            putJsonArray("marks") { db.books().allMarks().filter { it.bookId == id }.forEach { m -> addJsonObject { put("id", m.id); put("kind", m.kind); put("place", m.place); put("start", m.start); put("end", m.end); put("text", m.text); put("color", m.color); put("note", m.note); put("shape", m.shape) } } }
            if (entry != null) { val raw = core.context.assets.open("books/${entry.id}.txt").use { it.readBytes() }; put("words", Crypto.base64(ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(raw) } }.toByteArray()))
                put("end", (if (entry.translator.isEmpty()) "" else "Translated by ${entry.translator}. ") + "In the public domain. The text comes from Project Gutenberg's volunteers. On the cover: ${core.library.credits[entry.id]}.") } } }

    private suspend fun open(id: String): PdfFile { pdf?.takeIf { it.first == id }?.let { return it.second }; close()
        val file = db.diary().mediaOf(Media.BOOK, id).firstOrNull()?.let(core.media::file)?.takeIf { it.exists() } ?: throw InputProblem("The PDF is not on the phone. Bring it back under Backup.")
        return PdfFile.open(file).also { pdf = id to it } }

    // ---------- films ----------

    private suspend fun cinema() = buildJsonObject { val films = db.films().allFilms().sortedByDescending { it.updatedAt }; val seen = db.films().allViewings().groupBy { it.filmId }.mapValues { e -> e.value.maxOf { it.day } }; val active = core.tmdb.active
        putJsonArray("watch") { films.filter { it.watchlist }.forEach { add(row(it)) } }
        putJsonArray("seen") { films.filter { it.id in seen || it.stars != null || it.favourite }.sortedByDescending { seen[it.id] ?: LocalDate.MIN }.forEach { add(row(it)) } }
        put("tmdb", active)
        putJsonArray("shelves") { suspend fun shelf(title: String, ask: suspend () -> List<Tmdb.Movie>) { val list = runCatching { ask() }.getOrDefault(emptyList()).filter { it.poster != null }.take(18); if (list.isNotEmpty()) addJsonObject { put("title", title); putJsonArray("list") { list.forEach { add(row(it)) } } } }
            if (active) { shelf("Popular this week") { core.tmdb.trending() }; shelf("Popular series") { core.tmdb.series() }; shelf("Documentaries") { core.tmdb.documentaries() } }
            else { val mine = films.map { it.id }.toSet(); addJsonObject { put("title", "Well-known films"); putJsonArray("list") { core.catalogue.browse(limit = 30).filter { it.id !in mine }.take(18).forEach { add(row(it)) } } } } } }

    private fun row(f: Film) = buildJsonObject { put("id", f.id); put("title", f.title); put("year", f.year); put("series", f.isSeries); put("stars", f.stars) }
    private fun row(m: Tmdb.Movie) = buildJsonObject { put("id", m.id); put("title", m.title); put("year", m.year); put("series", m.series); put("stars", null as Int?) }

    /** The film the user has, or the one from the list in the app, or from TMDB. The same one is never kept twice. */
    private suspend fun known(id: String): Film { db.films().film(id)?.let { return it }; core.catalogue.film(id)?.let { return it }
        val key = if (id.startsWith("tmdb:tv:")) "tv/" + id.removePrefix("tmdb:tv:") else if (id.startsWith("tmdb:")) "movie/" + id.removePrefix("tmdb:") else gone()
        db.films().allFilms().firstOrNull { it.tmdbKey == key }?.let { return it }
        if (key.startsWith("movie/")) key.removePrefix("movie/").toIntOrNull()?.let { core.catalogue.byTmdb(it) }?.let { return it }
        return core.tmdb.details(key).film() }

    private suspend fun film(id: String): JsonObject { val f = known(id); val details = f.tmdbKey?.takeIf { core.tmdb.active }?.let { runCatching { core.tmdb.details(it) }.getOrNull() }; val mine = db.films().allEpisodes().filter { it.filmId == f.id }
        return buildJsonObject { row(f).forEach { (k, v) -> put(k, v) }; put("minutes", f.minutes); put("genres", f.genres.names().take(3).joinToString(", ")); put("directors", f.directors.names().joinToString(", ")); put("actors", f.actors.names().joinToString(", "))
            put("list", f.watchlist); put("favourite", f.favourite); put("review", f.review); put("about", details?.movie?.overview.orEmpty()); put("total", details?.episodes)
            putJsonArray("viewings") { db.films().allViewings().filter { it.filmId == f.id }.sortedByDescending { it.day }.forEach { add(it.day.toString()) } }
            if (f.isSeries) { putJsonArray("seasons") { (details?.seasonNumbers.orEmpty() + mine.map { it.season }).distinct().sortedBy { if (it == 0) Int.MAX_VALUE else it }.forEach { add(it) } }; put("seen", mine.count { it.watchedDay != null }); put("last", mine.filter { it.season > 0 }.maxOfOrNull { it.season }) } } }

    private suspend fun poster(id: String): ByteArray? { val film = db.films().film(id)
        db.diary().mediaOf(Media.FILM, id).firstOrNull()?.let(core.media::file)?.takeIf { it.exists() }?.let { return small(it, 480) }
        if (!core.tmdb.active) return null
        val key = film?.tmdbKey ?: if (id.startsWith("tmdb:")) (if (id.startsWith("tmdb:tv:")) "tv/" else "movie/") + id.substringAfterLast(':') else core.catalogue.film(id)?.tmdbKey ?: return null
        val path = core.tmdb.posters(listOf(key))[key] ?: return null
        val picture = runCatching { core.context.imageLoader.execute(ImageRequest.Builder(core.context).data(core.tmdb.picture(path)).allowHardware(false).build()).image?.toBitmap() }.getOrNull() ?: return null
        return ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 84, it) }.toByteArray() }

    private suspend fun on(section: Settings.Values.() -> Boolean) { if (!core.settings.now().section()) throw InputProblem("This section is switched off on the phone.") }
    private fun gone(): Nothing = throw InputProblem("This is no longer here. It may have been deleted on the phone.")
    private fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonObject.need(name: String) = text(name).ifEmpty { throw InputProblem("Please load this page again.") }
    private fun JsonObject.number(name: String) = text(name).toDoubleOrNull()?.toInt() ?: 0
    private fun JsonObject.day(name: String) = text(name).ifEmpty { null }?.let { runCatching { LocalDate.parse(it) }.getOrNull() ?: throw InputProblem("Please choose a day.") }
}
