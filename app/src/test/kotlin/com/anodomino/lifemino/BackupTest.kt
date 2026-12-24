package com.anodomino.lifemino

import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.test.core.app.ApplicationProvider
import com.anodomino.lifemino.core.Crypto
import com.anodomino.lifemino.data.*
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class BackupTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val db = Db.open(context)
    private val backup = Backup(context, db, "1.0.0")
    private val rounds = 1000

    @After fun close() = db.close()

    private fun tables(data: ByteArray) = Json.parseToJsonElement(data.decodeToString()).jsonObject["tables"]!!.jsonObject
    private fun changed(data: ByteArray, edit: (MutableMap<String, JsonElement>) -> Unit): ByteArray =
        JsonObject(Json.parseToJsonElement(data.decodeToString()).jsonObject.toMutableMap().also(edit)).toString().encodeToByteArray()
    private fun row(data: ByteArray, table: String, edit: (MutableMap<String, JsonElement>) -> Unit) = changed(data) { all ->
        val tables = all["tables"]!!.jsonObject.toMutableMap()
        val rows = tables[table]!!.jsonArray.toMutableList()
        rows[0] = JsonObject(rows[0].jsonObject.toMutableMap().also(edit))
        tables[table] = JsonArray(rows); all["tables"] = JsonObject(tables)
    }

    @Test fun everythingComesBackExactly() = runBlocking {
        SampleData.fill(db)
        val before = backup.create(null)
        assertTrue("every table has sample data", tables(before).filterKeys { it != "media" }.values.all { it.jsonArray.isNotEmpty() })
        db.plan().deleteTask("t1"); db.diary().delete("d1"); db.money().save(db.money().allTransactions().first().copy(id = "other"))
        val prepared = backup.prepare(before)
        assertEquals(4, prepared.counts["diary entries"])
        assertNull("checking changes nothing", db.plan().task("t1"))
        val screen = db.plan().tasks()
        backup.restore(prepared)
        assertEquals(tables(before), tables(backup.create(null)))
        assertEquals("open screens see it", 5, screen.first().size)
        assertEquals("a safety copy was made", 1, backup.safetyFolder.listFiles()!!.size)
        // The safety copy itself can be restored.
        backup.restore(backup.prepare(backup.safetyFolder.listFiles()!!.first().readBytes()))
        assertNull(db.plan().task("t1"))
    }

    @Test fun password() = runBlocking {
        SampleData.fill(db)
        val locked = backup.create("siri 123", rounds)
        assertFalse("grandmother" in locked.decodeToString())
        assertFalse(assertThrows(PasswordNeeded::class.java) { runBlocking { backup.prepare(locked) } }.wrong)
        assertTrue(assertThrows(PasswordNeeded::class.java) { runBlocking { backup.prepare(locked, "wrong") } }.wrong)
        backup.restore(backup.prepare(locked, "siri 123"))
        assertEquals(4, db.diary().all().size)
    }

    @Test fun badFilesChangeNothing() = runBlocking {
        SampleData.fill(db)
        val good = backup.create(null)
        val bad = mapOf(
            "empty" to ByteArray(0), "text" to "hello".encodeToByteArray(), "other json" to "{\"format\":\"x\"}".encodeToByteArray(),
            "cut off" to good.copyOf(good.size / 2),
            "newer" to changed(good) { it["version"] = JsonPrimitive(Db.VERSION + 1) },
            "version 0" to changed(good) { it["version"] = JsonPrimitive(0) },
            "missing table" to changed(good) { a -> a["tables"] = JsonObject(a["tables"]!!.jsonObject - "task") },
            "missing field" to row(good, "task") { it.remove("title") },
            "wrong type" to row(good, "task") { it["title"] = JsonPrimitive(5) },
            "null title" to row(good, "task") { it["title"] = JsonNull },
            "bad day" to row(good, "task") { it["dueDay"] = JsonPrimitive("2026-13-40") },
            "bad amount" to row(good, "money_transaction") { it["amount"] = JsonPrimitive("12abc") },
            "bad kind" to row(good, "money_transaction") { it["kind"] = JsonPrimitive("gift") },
            "bad currency" to row(good, "budget") { it["currency"] = JsonPrimitive("shilling") },
            "lost parent" to row(good, "milestone") { it["goalId"] = JsonPrimitive("nobody") },
            "same id twice" to changed(good) { a ->
                val t = a["tables"]!!.jsonObject; a["tables"] = JsonObject(t + ("task" to JsonArray(t["task"]!!.jsonArray + t["task"]!!.jsonArray[0])))
            },
            "bad stars" to row(good, "film") { it["stars"] = JsonPrimitive(9) },
        )
        for ((name, data) in bad) assertThrows(name, BackupProblem::class.java) { runBlocking { backup.prepare(data) } }
        assertEquals(tables(good), tables(backup.create(null)))
    }

    @Test fun aFileNameCannotLeaveTheFolder() = runBlocking {
        SampleData.fill(db)
        db.diary().save(listOf(Media(owner = "diary", ownerId = "d1", type = "photo", sha256 = "../../databases/x", extension = "db", size = 1)))
        val data = backup.create(null)
        assertThrows(BackupProblem::class.java) { runBlocking { backup.prepare(data) } }
        Unit
    }

    @Test fun mediaBackupCopiesOnlyWhatIsNew() = runBlocking {
        for (password in listOf(null, "siri")) {
            val files = MediaFiles(context)
            files.folder.listFiles()!!.forEach { it.delete() }
            db.clearAllTables()
            val target = File(context.cacheDir, "target-$password").apply { deleteRecursively(); mkdirs() }
            val tree = Uri.fromFile(target)
            val media = MediaBackup(context, db, files) { DocumentFile.fromFile(target) }
            suspend fun add(id: String, text: String) = File(context.cacheDir, "$id.jpg").run { writeText(text.repeat(100_000)); files.add(this, Media.PHOTO, Media.DIARY, id) }.also { db.diary().save(listOf(it)) }
            val first = add("a", "one"); add("b", "two"); add("same picture again", "one")
            assertNull(media.isLocked(tree))
            media.save(tree, password, rounds).run { assertEquals(2, copied); assertEquals(0, alreadyThere) }
            assertEquals(password != null, media.isLocked(tree))
            add("c", "three")
            media.save(tree, password, rounds).run { assertEquals(1, copied); assertEquals(2, alreadyThere) }
            val names = File(target, MediaBackup.FOLDER).list()!!
            assertEquals("three files and the manifest", 4, names.size)
            if (password != null) {
                assertTrue("names give nothing away", names.none { first.sha256 in it })
                assertTrue(assertThrows(PasswordNeeded::class.java) { runBlocking { media.save(tree, "no", rounds) } }.wrong)
                assertThrows(PasswordNeeded::class.java) { runBlocking { media.restore(tree, null) } }
            }
            files.folder.listFiles()!!.forEach { it.delete() }
            media.restore(tree, password).run { assertEquals(3, copied); assertEquals(0, missing) }
            assertEquals("one".repeat(100_000), files.file(first).readText())
            db.diary().deleteMedia("diary", "c")
            assertEquals(1, media.cleanUp(tree, password))
            // A damaged copy is never brought back.
            File(target, MediaBackup.FOLDER).listFiles()!!.filter { "manifest" !in it.name }.forEach { it.writeText("broken") }
            files.folder.listFiles()!!.forEach { it.delete() }
            media.restore(tree, password).run { assertEquals(0, copied); assertEquals(2, missing) }
            assertEquals(0, files.folder.listFiles()!!.size)
        }
    }

    @Test fun theSchemaFileMatchesTheApp() = runBlocking {
        // The way a database of any version is made for a restore or an upgrade test.
        for (version in 1..Db.VERSION) {
            context.deleteDatabase("old.db")
            Schema.load(context, version).create(context.getDatabasePath("old.db")) { }
            Db.open(context, "old.db").run { assertEquals(0, plan().allTasks().size); close() }
        }
    }
}
