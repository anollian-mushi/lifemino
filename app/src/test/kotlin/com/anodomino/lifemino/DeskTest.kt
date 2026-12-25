package com.anodomino.lifemino

import android.graphics.*
import androidx.test.core.app.ApplicationProvider
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import com.anodomino.lifemino.link.DeskCalls
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

/** What a connected computer may see and change. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class DeskTest {
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val core get() = app.core
    private val db get() = core.db
    private val calls by lazy { DeskCalls(core) }
    private val today = LocalDate.now()
    @Before fun fill() = runBlocking { SampleData.fill(db); core.settings.set("learnOnline", "0") }

    private fun ask(what: String, vararg with: Pair<String, Any?>): JsonObject = runBlocking { calls.answer(what, JsonObject(with.associate { (k, v) -> k to json(v) })) } as JsonObject
    private fun json(v: Any?): JsonElement = when (v) { null -> JsonNull; is Boolean -> JsonPrimitive(v); is Number -> JsonPrimitive(v); is List<*> -> JsonArray(v.map(::json)); else -> JsonPrimitive(v.toString()) }
    private fun refused(text: String, what: String, vararg with: Pair<String, Any?>) { val problem = assertThrows(InputProblem::class.java) { ask(what, *with) }; assertTrue("$what: ${problem.message}", text in problem.message!!) }
    private fun JsonObject.items(name: String) = getValue(name).jsonArray.map { it.jsonObject }
    private fun JsonObject.s(name: String) = getValue(name).jsonPrimitive.contentOrNull

    @Test fun aChangedTaskKeepsWhatTheComputerDoesNotShow() = runBlocking {
        val old = db.plan().task("t2")!!.copy(reminderAt = SampleData.at(today.minusDays(1), 9)); db.plan().save(old)
        val seen = ask("tasks").items("tasks").first { it.s("id") == "t2" }.getValue("seen").jsonPrimitive.long
        ask("save-task", "id" to "t2", "seen" to seen, "title" to "Pay the bill", "day" to today.plusDays(2), "priority" to "2", "category" to "Home", "notes" to "")
        val new = db.plan().task("t2")!!
        assertEquals("Pay the bill", new.title); assertEquals(today.plusDays(2), new.dueDay); assertEquals("monthly", new.recurrence!!.substringBefore('/'))
        assertEquals("the reminder moves along", SampleData.at(today.plusDays(2), 9), new.reminderAt)
        refused("changed on the phone", "save-task", "id" to "t2", "seen" to seen, "title" to "Something else")
        assertEquals("Pay the bill", db.plan().task("t2")!!.title)
        ask("save-task", "id" to "t2", "seen" to seen, "anyway" to true, "title" to "Something else"); assertEquals("Something else", db.plan().task("t2")!!.title)
        refused("title", "save-task", "title" to " "); refused("no longer here", "save-task", "id" to "nothing", "title" to "x")
    }

    @Test fun ticksWork() = runBlocking {
        ask("tick-task", "id" to "t1", "done" to true); assertTrue(db.plan().task("t1")!!.done)
        assertFalse(ask("today").items("tasks").any { it.s("id") == "t1" })
        val prayer = ask("prayer").items("times").first(); ask("tick-prayer", "id" to prayer.s("id"), "done" to true)
        assertTrue(db.reflect().allDays().any { it.practiceId == prayer.s("id") && it.day == today })
    }

    @Test fun aLockedDiaryStaysLocked() {
        core.lock.setEnabled(true); core.lock.javaClass.getDeclaredField("unlocked").apply { isAccessible = true }.let { @Suppress("UNCHECKED_CAST") (it.get(core.lock) as kotlinx.coroutines.flow.MutableStateFlow<Boolean>).value = false }
        assertEquals("false", ask("state").s("diary"))
        for (what in listOf("diary", "save-diary", "delete-diary", "picture", "add-picture")) refused("locked", what, "id" to "d1", "text" to "x", "data" to "AA==")
        assertFalse("nothing of it is shown on Today", "sunrise" in ask("today").toString())
        core.lock.unlock(); assertEquals("d1", ask("diary").items("list").first().s("id"))
        core.lock.setEnabled(false)
    }

    @Test fun switchedOffSectionsStayClosed() = runBlocking {
        for (name in listOf("money", "learn", "prayer")) core.settings.set(name, "0")
        for (what in listOf("money", "save-money", "delete-money", "notes", "save-note", "delete-note", "prayer", "save-prayer", "save-thought", "tick-prayer", "delete-reflection")) refused("switched off", what, "id" to "x1")
        assertFalse("prayer" in ask("today"))
    }

    @Test fun aDiaryEntryWithAPicture() = runBlocking {
        val id = Crypto.base64(picture(600, 400)).let { runBlocking { calls.answer("add-picture", JsonObject(mapOf("data" to JsonPrimitive(it)))) }.jsonPrimitive.content }
        val entry = ask("save-diary", "text" to "From the big keyboard", "day" to today, "mood" to "good", "add" to listOf(id)).s("id")!!
        val media = db.diary().mediaOf(Media.DIARY, entry).single(); assertTrue(core.media.file(media).exists())
        val small = Crypto.unbase64(runBlocking { calls.answer("picture", JsonObject(mapOf("id" to JsonPrimitive(media.id)))) }.jsonPrimitive.content)
        assertEquals(420, BitmapFactory.decodeByteArray(small, 0, small.size).width)
        val seen = db.diary().entry(entry)!!.updatedAt.toEpochMilli()
        ask("save-diary", "id" to entry, "seen" to seen, "text" to "Without it", "day" to today, "remove" to listOf(media.id)); assertTrue(db.diary().mediaOf(Media.DIARY, entry).isEmpty())
        refused("not a picture", "add-picture", "data" to Crypto.base64("text".encodeToByteArray())); refused("still ahead", "save-diary", "text" to "x", "day" to today.plusDays(1)); refused("Add one line", "save-diary", "text" to " ")
        ask("save-diary", "id" to "d1", "seen" to db.diary().entry("d1")!!.updatedAt.toEpochMilli(), "text" to "Shorter", "day" to today)
        assertEquals("the place stays", "Oyster Bay", db.diary().entry("d1")!!.placeName)
    }

    @Test fun moneyAndWords() = runBlocking {
        ask("save-money", "kind" to "expense", "amount" to "1200", "currency" to "TZS", "category" to "Tea", "day" to today)
        val shown = ask("money", "currency" to "TZS").items("list").first { it.s("category") == "Tea" }; assertEquals("−TZS 1,200", shown.s("shown"))
        ask("save-money", "id" to shown.s("id"), "seen" to shown.getValue("seen").jsonPrimitive.long, "kind" to "expense", "amount" to shown.s("amount")!!, "currency" to "TZS", "category" to "Coffee", "day" to today)
        assertEquals("Coffee", db.money().transaction(shown.s("id")!!)!!.category); refused("amount", "save-money", "amount" to "abc", "currency" to "TZS")
        val prayer = ask("save-prayer", "title" to "For my family", "text" to "Line one\nLine two").s("id")!!
        assertEquals("For my family\nLine one\nLine two", db.reflect().allReflections().first { it.id == prayer }.text)
        ask("delete-reflection", "id" to prayer); assertTrue(db.reflect().allReflections().none { it.id == prayer })
        val note = ask("save-note", "title" to "Plan", "text" to "<b>words</b>").s("id"); assertEquals("<b>words</b>", ask("notes").items("list").first { it.s("id") == note }.s("text"))
        refused("load this page", "settings"); refused("load this page", "delete-task")
    }

    private fun picture(w: Int, h: Int): ByteArray { val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); Canvas(b).apply { drawColor(Color.rgb(240, 150, 60)); drawCircle(w / 2f, h / 2f, h / 4f, Paint().apply { color = Color.rgb(255, 230, 160) }); drawRect(0f, h * .65f, w.toFloat(), h.toFloat(), Paint().apply { color = Color.rgb(40, 60, 110) }) }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray() }

    /** By hand: keeps the connection open, so that a real browser can use it. Ends when a file named "stop" appears. */
    @Test fun serve() = runBlocking {
        val folder = System.getProperty("desk").orEmpty(); Assume.assumeTrue(folder.isNotEmpty())
        val pic = core.media.newFile("jpg").apply { writeBytes(picture(1200, 800)) }; val entry = db.diary().entry("d1")!!
        core.store.save(entry, listOf(core.media.add(pic, Media.PHOTO, Media.DIARY, "d1")))
        core.desk.start()
        val end = System.currentTimeMillis() + 15 * 60_000
        while (!File(folder, "stop").exists() && System.currentTimeMillis() < end) { core.desk.refresh(); core.desk.state.value?.let { File(folder, "desk.txt").writeText("${it.port} ${it.code} ${it.connected}") }; Thread.sleep(300) }
        core.desk.stop()
    }
}
