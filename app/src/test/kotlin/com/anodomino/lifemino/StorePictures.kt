package com.anodomino.lifemino

import com.anodomino.lifemino.data.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** Pictures for Google Play, exactly 9:16. Runs only by hand: LIFEMINO_STORE=1 LIFEMINO_SCREENSHOTS=<folder>. The people and entries are invented. */
abstract class StorePictures(private val size: String, private val route: String) : Pages(route) {
    @Test fun picture() { Assume.assumeTrue(System.getProperty("store").orEmpty().isNotEmpty()); open("light", size + "-light") { app ->
        val db = app.core.db; app.core.settings.set("quoteTopics", "philosophers")
        db.books().deleteBook("mybook"); db.books().deleteMark("bm4"); db.books().deleteMark("bm2")
        db.books().save(Book(id = "free:walden", title = "Walden", author = "Henry David Thoreau", kind = Book.FREE, pages = 1000, place = 340))
        if (!route.startsWith("read")) db.books().save(db.books().book("free:meditations")!!.copy(place = 176))
        db.plan().save(Task(id = "t5", title = "Sort old photos"))
        db.plan().save(Task(id = "t6", title = "Water the plants", category = "Home", dueDay = SampleData.today, reminderAt = SampleData.at(SampleData.today, 17, 30)))
        db.plan().save(Task(id = "t7", title = "Buy a birthday present for Juma", category = "Family", dueDay = SampleData.today.plusDays(2)))
        db.plan().save(Task(id = "t8", title = "Book the dentist", category = "Health", dueDay = SampleData.today.plusDays(5)))
        db.plan().save(Task(id = "t9", title = "Learn to bake bread"))
        db.films().deleteFilm("Q172241"); db.films().deleteFilm("Q44578")
        db.films().save(Episode("e3", "own:tv:lake", 1, 3, "The market", 4, "Everybody talks at once.", SampleData.today.minusDays(2))); db.films().save(Episode("e4", "own:tv:lake", 1, 4, "A letter", 5, "I did not see that coming.", SampleData.today.minusDays(1)))
        db.diary().save(DiaryEntry(id = "d4", day = SampleData.today.minusDays(5), writtenAt = SampleData.at(SampleData.today.minusDays(5), 20), text = "Rain all day. Soup, a good book and nothing else.", mood = "good"))
        db.diary().save(db.diary().entry("d3")!!.copy(text = "Everyone came to grandmother's house. We sang until late."))
        val visit = DiaryEntry(id = "d2", day = SampleData.today.minusDays(1), writtenAt = SampleData.at(SampleData.today.minusDays(1), 17), text = "An afternoon at the museum. I could have stood here for an hour.", mood = "great"); db.diary().save(visit)
        // A painting from the covers (CC0) stands in for the photo.
        val painting = app.assets.open("books/covers/the-way-of-peace.webp").use { android.graphics.BitmapFactory.decodeStream(it) }
        photo(app, painting, visit)
    } }
    private suspend fun photo(app: App, picture: android.graphics.Bitmap, entry: DiaryEntry) = app.core.media.newFile("jpg").let { file ->
        file.outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }; app.core.store.save(entry, listOf(app.core.media.add(file, Media.PHOTO, Media.DIARY, entry.id))) }
    companion object { val routes = listOf("today", "plan", "diary", "reflect", "books", "read/free:meditations", "film/own:tv:lake", "learn", "money") }
}
@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [36], qualifiers = "w432dp-h768dp-400dpi")
class StorePhone(route: String) : StorePictures("phone", route) { companion object { @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun routes() = StorePictures.routes } }
@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [36], qualifiers = "w603dp-h1072dp-320dpi")
class StoreTablet7(route: String) : StorePictures("tablet7", route) { companion object { @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun routes() = StorePictures.routes } }
@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [36], qualifiers = "w810dp-h1440dp-320dpi")
class StoreTablet10(route: String) : StorePictures("tablet10", route) { companion object { @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun routes() = StorePictures.routes } }
