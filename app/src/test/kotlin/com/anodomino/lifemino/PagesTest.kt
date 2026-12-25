package com.anodomino.lifemino

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.anodomino.lifemino.data.*
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** Opens every page with sample data at the size of a Pixel 7. With LIFEMINO_SCREENSHOTS it also takes pictures. */
abstract class Pages(private val route: String) {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<App>()

    protected fun open(theme: String, name: String = theme, more: suspend (App) -> Unit = {}) {
        runBlocking {
            SampleData.fill(app.core.db)
            app.core.settings.set("theme", theme); app.core.settings.set("learnOnline", "0"); 
            if (route == "quotes" && theme == "dark") { app.core.settings.set("quoteTopics", "quran"); app.core.settings.set("quranLanguage", "both") }
            Packs.first(app).let { app.core.store.install(it) }; more(app)
        }
        rule.waitUntil(10_000) { app.core.settings.values.value?.onboarded == true }
        rule.runOnUiThread { rule.activity.asked.value = route }
        rule.waitForIdle()
        Thread.sleep(700)
        rule.waitForIdle()
        // A busy computer needs longer than the usual moment.
        rule.waitUntil(10_000) { rule.onAllNodes(isHeading()).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        rule.onAllNodes(isHeading()).onFirst().assertExists()
        val folder = System.getProperty("screenshots").orEmpty()
        if (folder.isNotEmpty()) File(folder, "$name-${route.replace('/', '_')}.png").apply { parentFile!!.mkdirs() }.outputStream().use {
            rule.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    companion object {
        val all = listOf("today", "plan", "task/new", "task/t2", "activity/a2", "goal/g1", "goal-edit/g1", "diary", "write", "write/d1", "entry/d1", "look-back",
            "money", "transactions", "transaction/x3", "transaction/opening", "repeating", "repeating/r1", "budgets", "savings", "saving/s1", "investments", "investment/i1", "growth", "loans", "loan/l1", "loan-edit/l2",
            "more", "computer", "learn", "subject/sub1", "note/n1", "note-edit/n1", "cards", "card-list", "card/k1", "quiz/q1", "quiz-edit/q1", "packs", "daily", "lesson/islam-1", "lesson/philosophy-3",
            "films", "film-search", "film/Q172241", "film-list/watch", "film-list/seen", "film-own", "film-settings", "film/own:tv:lake", "books", "read/free:meditations", "read/free:the-prophet", "read/mybook", "marks", "marks/free:meditations", "reflect", "practice/pr1", "practice/days", "pray/pr1", "pray/pr2", "reflection/re1", "reflection/new-prayer", "reflection/pra1", "quotes", "categories", "settings", "backup", "widgets", "privacy", "about", "task/gone")
        fun part(n: Int) = all.filterIndexed { i, _ -> i % 3 == n }
    }
}
private object Packs { fun first(app: App) = com.anodomino.lifemino.ui.Packs.all(app).first { it.id == "finance" } }

private const val PIXEL7 = "w411dp-h890dp-420dpi"

@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [36], qualifiers = PIXEL7)
class PagesTestA(route: String) : Pages(route) { @Test fun light() = open("light"); companion object { @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun routes() = part(0) } }
@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [36], qualifiers = PIXEL7)
class PagesTestB(route: String) : Pages(route) { @Test fun light() = open("light"); companion object { @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun routes() = part(1) } }
@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [36], qualifiers = PIXEL7)
class PagesTestC(route: String) : Pages(route) { @Test fun light() = open("light"); companion object { @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun routes() = part(2) } }
@RunWith(ParameterizedRobolectricTestRunner::class) @Config(sdk = [36], qualifiers = PIXEL7)
class PagesDarkTest(route: String) : Pages(route) { @Test fun dark() = open("dark"); companion object { @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}") fun routes() = listOf("today", "quotes", "books", "read/free:meditations", "marks", "film/own:tv:lake", "pray/pr1", "plan", "diary", "money", "learn", "films", "reflect", "settings", "write") } }

/** Pictures of the film pages with real posters. Runs only by hand, where TMDB can be reached. */
@RunWith(org.robolectric.RobolectricTestRunner::class) @Config(sdk = [36], qualifiers = PIXEL7)
class CinemaPictures : Pages("films") {
    @Test fun real() {
        Assume.assumeTrue(System.getProperty("tmdb").orEmpty().isNotEmpty())
        // Robolectric's drawing library must be used once on this thread before posters are read on others.
        Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).run { val data = java.nio.ByteBuffer.allocateDirect(64); copyPixelsToBuffer(data); data.rewind(); copyPixelsFromBuffer(data) }
        java.io.ByteArrayOutputStream().also { Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray().let { android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(it))); android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }
        val app = ApplicationProvider.getApplicationContext<App>()
        app.core.tmdb = Tmdb(app, { "0".repeat(32) }, { })
        runBlocking { SampleData.fill(app.core.db); app.core.settings.set("theme", "light")
            for (id in listOf("Q44578", "Q172241", "Q25188", "Q47703", "Q184843")) app.core.catalogue.film(id)?.let { app.core.store.save(it.copy(watchlist = true)) } }
        rule.waitUntil(10_000) { app.core.settings.values.value?.onboarded == true }
        for (page in listOf("films", "film-list/watch", "film-search", "film/tmdb:tv:1396")) {
            rule.runOnUiThread { rule.activity.asked.value = page }
            repeat(24) { rule.waitForIdle(); Thread.sleep(500) }
            File(System.getProperty("screenshots"), "tmdb-${page.replace('/', '_')}.png").outputStream().use { rule.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
            if ("tv:" in page) { rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(6); repeat(8) { rule.waitForIdle(); Thread.sleep(500) }
                File(System.getProperty("screenshots"), "tmdb-episodes.png").outputStream().use { rule.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) } }
            if (page == "films") { rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(4); repeat(8) { rule.waitForIdle(); Thread.sleep(500) }
                File(System.getProperty("screenshots"), "tmdb-films-2.png").outputStream().use { rule.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
    }
}
