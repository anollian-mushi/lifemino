package com.anodomino.lifemino

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import com.anodomino.lifemino.ui.ShareCard
import java.io.File
import java.net.InetSocketAddress
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class BooksTest {
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val core get() = app.core
    private val db get() = core.db
    private val today = LocalDate.now()

    /** Every book in the app can be read from its first to its last line. */
    @Test fun allBooksAreThere() = runBlocking {
        val all = core.library.entries; assertEquals(35, all.size); assertEquals(35, all.map { it.id }.distinct().size); assertTrue(all.all { it.shelf == "philosophy" || it.shelf == "self" })
        for (entry in all) { val cover = app.assets.open("books/covers/${entry.id}.webp").use { android.graphics.BitmapFactory.decodeStream(it) }; assertEquals("${entry.id}: cover", 480, cover.width); assertTrue(entry.id, core.library.credits.getValue(entry.id).length > 10); val text = core.library.text(entry)
            assertTrue("${entry.id}: chapters", text.chapters.isNotEmpty() && text.chapters.first().block == 0); assertTrue("${entry.id}: length", text.blocks.sumOf { it.text.length } > 25_000)
            assertTrue("${entry.id}: headings", text.blocks.filter { it.isHeading }.all { it.text.length in 1..400 })
            val whole = text.blocks.joinToString("\n") { it.text }; for (bad in listOf("Project Gutenberg", "www.", "\u0002", "\u0003", "\uFFFD", "Ludovici", "Transcriber")) assertFalse("${entry.id}: $bad", bad in whole) }
    }

    @Test fun marksBelongToTheirBook() = runBlocking {
        val entry = core.library.entry("free:meditations")!!; val book = core.store.openFree(entry, 700); core.store.moveTo(book, 44)
        core.store.save(Mark(bookId = book.id, kind = Mark.HIGHLIGHT, place = 44, start = 0, end = 5, text = "words", note = " think "))
        assertEquals("opening it again keeps the place", 44, core.store.openFree(entry, 700).place); assertEquals("think", db.books().allMarks().single().note)
        val drawing = Mark(bookId = book.id, kind = Mark.DRAWING, place = 3, shape = "1;40;1,1 5,5"); core.store.save(drawing); assertEquals(2, db.books().allMarks().size)
        core.store.save(drawing.copy(shape = "")); assertEquals("an empty drawing is not kept", 1, db.books().allMarks().size)
        core.store.deleteBook(book.id); assertTrue(db.books().allMarks().isEmpty())
    }

    @Test fun anOwnPdfIsCopiedAndBackedUp() = runBlocking {
        val source = File(app.cacheDir, "mine.pdf").apply { writeText("%PDF-1.4 not really") }
        val media = core.media.addPdf(Uri.fromFile(source), "b1"); core.store.addPdf(Book(id = "b1", title = " My book ", kind = Book.PDF, pages = 3), media); source.delete()
        assertEquals("My book", db.books().book("b1")!!.title); assertTrue(core.media.file(media).exists())
        core.media.clean(db.diary().allMedia().map { it.fileName }.toSet(), -1000); assertTrue("cleaning up leaves it", core.media.file(media).exists())
        val backup = core.backup.prepare(core.backup.create(null)); assertEquals(1, backup.counts["books"])
        val picture = File(app.cacheDir, "c.png").apply { outputStream().use { Bitmap.createBitmap(20, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) } }
        core.store.setCover("b1", core.media.add(picture, Media.PHOTO, Media.COVER, "b1")); assertEquals(2, db.diary().allMedia().size)
        core.store.deleteBook("b1"); assertTrue("the cover goes with the book", db.diary().allMedia().isEmpty()); core.backup.restore(backup); assertEquals("pdf", db.diary().mediaOf(Media.BOOK, "b1").single().type)
    }

    @Test fun episodes() = runBlocking {
        val series = Film(id = "tmdb:tv:7", tmdbId = 7, title = "A series")
        core.store.save(series, Episode(filmId = series.id, season = 1, number = 2, title = "Two", stars = 5, note = " Good ", watchedDay = today))
        assertEquals("the series is kept because of it", 1, db.films().allFilms().size); assertEquals("Good", db.films().allEpisodes().single().note)
        core.store.save(series, Episode(filmId = series.id, season = 1, number = 2, stars = 3)); assertEquals("one line for each episode", 3, db.films().allEpisodes().single().stars)
        core.store.setWatched(series, (1..3).map { Episode(filmId = series.id, season = 1, number = it) }, today); assertEquals(3, db.films().allEpisodes().size); assertEquals("stars stay", 3, db.films().episode(series.id, 1, 2)!!.stars)
        assertThrows(InputProblem::class.java) { runBlocking { core.store.save(series, Episode(filmId = series.id, season = 1, number = 1, stars = 6)) } }
        db.films().allEpisodes().forEach { core.store.deleteEpisode(it) }; assertTrue("without anything the series goes again", db.films().allFilms().isEmpty())
        val own = Film(id = Film.OWN_SERIES + "x", title = "Own"); core.store.save(own); core.store.save(own, Episode(filmId = own.id, season = 1, number = 1, title = "Only a title")); assertEquals(1, db.films().allEpisodes().size)
        core.store.save(own, Episode(filmId = own.id, season = 1, number = 1)); assertTrue(db.films().allEpisodes().isEmpty()); assertEquals(1, db.films().allFilms().size)
    }

    @Test fun seasonsComeFromTmdb() = runBlocking {
        val server = com.sun.net.httpserver.HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { createContext("/") { x -> val body = when (x.requestURI.path) {
            "/tv/7" -> """{"id":7,"name":"A series","number_of_seasons":2,"number_of_episodes":3,"seasons":[{"season_number":0},{"season_number":2},{"season_number":1}]}"""
            "/tv/7/season/1" -> """{"episodes":[{"episode_number":1,"name":"First","air_date":"2020-01-05","overview":"It begins."},{"episode_number":2,"name":"Second","air_date":""}]}""" else -> "{}" }.encodeToByteArray(); x.sendResponseHeaders(200, body.size.toLong()); x.responseBody.use { it.write(body) } }; start() }
        val tmdb = Tmdb(app, { "k" }, { }, "http://127.0.0.1:${server.address.port}")
        assertEquals("specials come last", listOf(1, 2, 0), tmdb.details("tv/7").seasonNumbers)
        tmdb.season("tv/7", 1).run { assertEquals(listOf("First", "Second"), map { it.title }); assertEquals(LocalDate.of(2020, 1, 5), first().day); assertNull(last().day) }
        server.stop(0)
    }

    @Test fun cards() {
        val folder = System.getProperty("screenshots").orEmpty(); val poster = Bitmap.createBitmap(300, 450, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF1F5B5C.toInt()) }
        val film = Film(id = "Q1", title = "The Shawshank Redemption", year = 1994, minutes = 142, directors = "Frank Darabont", stars = 5, review = "Hope is a good thing, and this film gives a lot of it.")
        val series = Film(id = "tmdb:tv:7", title = "Stories from the lake", year = 2024); val seen = listOf(Episode(filmId = "x", season = 1, number = 1, stars = 5, watchedDay = today), Episode(filmId = "x", season = 1, number = 2, stars = 3, watchedDay = today))
        for ((name, card) in listOf("film" to ShareCard.draw(app, film, emptyList(), poster, true), "series" to ShareCard.draw(app, series, seen, null, false), "plain" to ShareCard.draw(app, Film(id = "Q2", title = "Dr. Strangelove or: How I Learned to Stop Worrying and Love the Bomb"), emptyList(), null, false),
            "long" to ShareCard.draw(app, film.copy(review = "A very long opinion that goes on. ".repeat(20)), emptyList(), poster, true))) {
            assertEquals(1080, card.width); if (folder.isNotEmpty()) File(folder, "card-$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { card.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
}
