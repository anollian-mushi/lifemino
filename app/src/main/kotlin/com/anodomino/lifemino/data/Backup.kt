package com.anodomino.lifemino.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.room3.*
import androidx.sqlite.SQLITE_DATA_FLOAT
import androidx.sqlite.SQLITE_DATA_INTEGER
import androidx.sqlite.SQLITE_DATA_NULL
import com.anodomino.lifemino.core.*
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

class BackupProblem(message: String) : Exception(message)
class PasswordNeeded(val wrong: Boolean) : Exception()

/**
 * The normal backup: everything except the photos, videos and recordings themselves.
 *
 * It holds the rows of every table and the version of the database they came from. An older backup is
 * put into a new, separate database of its own version, which is then upgraded by the same migrations
 * as the app itself. Only when all that has worked and been checked does it replace the current data.
 */
class Backup(private val context: Context, private val db: Db, private val appVersion: String) {
    class Summary(val createdAt: Instant, val counts: Map<String, Int>, internal val file: String)

    // ---------- writing ----------

    suspend fun create(password: String?, rounds: Int = Crypto.ROUNDS): ByteArray = withContext(Dispatchers.IO) {
        val schema = Schema.load(context, Db.VERSION)
        val tables = db.withReadTransaction { buildJsonObject { for (table in schema.tables) put(table.name, readTable(table)) } }
        val plain = buildJsonObject {
            put("format", FORMAT); put("version", Db.VERSION); put("createdAt", Instant.now().toString()); put("appVersion", appVersion); put("tables", tables)
        }.toString().encodeToByteArray()
        if (password.isNullOrEmpty()) return@withContext plain
        val salt = Crypto.random(16)
        val nonce = Crypto.random(12)
        buildJsonObject {
            put("format", LOCKED); put("version", 1); put("cipher", "AES-256-GCM"); put("kdf", "PBKDF2-HMAC-SHA256"); put("rounds", rounds)
            put("salt", Crypto.base64(salt)); put("nonce", Crypto.base64(nonce))
            put("data", Crypto.base64(Crypto.encrypt(plain, Crypto.key(password, salt, rounds), nonce, LOCKED)))
        }.toString().encodeToByteArray()
    }

    private suspend fun PooledConnection.readTable(table: Schema.Table): JsonArray =
        usePrepared("SELECT ${table.columns.joinToString { "`${it.name}`" }} FROM `${table.name}`") { row ->
            buildJsonArray {
                while (row.step()) addJsonObject {
                    table.columns.forEachIndexed { i, column ->
                        when (row.getColumnType(i)) {
                            SQLITE_DATA_NULL -> put(column.name, JsonNull)
                            SQLITE_DATA_INTEGER -> put(column.name, row.getLong(i))
                            SQLITE_DATA_FLOAT -> put(column.name, row.getDouble(i))
                            else -> put(column.name, row.getText(i))
                        }
                    }
                }
            }
        }

    /** Success is only reported after the file was read back and is the same. */
    suspend fun writeTo(uri: Uri, data: ByteArray) = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        (resolver.openOutputStream(uri, "wt") ?: throw BackupProblem("The backup file could not be written.")).use { it.write(data) }
        val written = resolver.openInputStream(uri)?.use { it.readBytes() }
        if (written == null || !written.contentEquals(data)) throw BackupProblem("The backup was not saved correctly. Please try again or choose another place.")
    }

    // ---------- reading ----------

    suspend fun read(uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: throw BackupProblem("This file could not be opened.")
        input.use { readLimited(it) }
    }

    private fun readLimited(input: InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(1 shl 16)
        while (true) {
            val n = input.read(buffer); if (n < 0) return out.toByteArray()
            out.write(buffer, 0, n)
            if (out.size() > MAX_SIZE) throw BackupProblem("This file is too large to be a Lifemino backup.")
        }
    }

    /** Checks a backup completely without changing anything. */
    suspend fun prepare(data: ByteArray, password: String? = null): Summary = withContext(Dispatchers.IO) {
        val document = open(data, password)
        val version = document["version"]?.jsonPrimitive?.intOrNull ?: damaged()
        if (version > Db.VERSION) throw BackupProblem("This backup comes from a newer Lifemino. Please update the app first.")
        val name = "restore-check.db"
        context.deleteDatabase(name)
        try {
            val tables = document["tables"] as? JsonObject ?: damaged()
            val schema = runCatching { Schema.load(context, version) }.getOrElse { damaged() }
            schema.create(context.getDatabasePath(name)) { file -> for (table in schema.tables) insert(file, table, tables[table.name] as? JsonArray ?: damaged()) }
            val copy = Db.open(context, name)
            val counts = try { check(copy); count(copy) } finally { copy.close() }
            Summary(Instant.parse(document["createdAt"]!!.jsonPrimitive.content), counts, name)
        } catch (problem: Exception) {
            context.deleteDatabase(name)
            if (problem is BackupProblem || problem is kotlinx.coroutines.CancellationException) throw problem
            throw BackupProblem("This backup is damaged, so nothing was changed. (${problem.javaClass.simpleName})")
        }
    }

    private fun open(data: ByteArray, password: String?): JsonObject {
        val outer = runCatching { Json.parseToJsonElement(data.decodeToString(throwOnInvalidSequence = true)).jsonObject }.getOrNull()
        fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull
        when (outer?.text("format")) {
            FORMAT -> return outer
            LOCKED -> {}
            else -> throw BackupProblem("This is not a Lifemino backup.")
        }
        if (outer.text("version") != "1") throw BackupProblem("This backup comes from a newer Lifemino. Please update the app first.")
        if (password.isNullOrEmpty()) throw PasswordNeeded(wrong = false)
        val plain = try {
            val key = Crypto.key(password, Crypto.unbase64(outer.text("salt")!!), outer.text("rounds")!!.toInt())
            Crypto.decrypt(Crypto.unbase64(outer.text("data")!!), key, Crypto.unbase64(outer.text("nonce")!!), LOCKED)
        } catch (_: GeneralSecurityException) { throw PasswordNeeded(wrong = true) } catch (_: Exception) { damaged() }
        return runCatching { Json.parseToJsonElement(plain.decodeToString()).jsonObject }.getOrNull()?.takeIf { it.text("format") == FORMAT } ?: damaged()
    }

    private fun insert(file: SQLiteDatabase, table: Schema.Table, rows: JsonArray) {
        val sql = "INSERT INTO `${table.name}` (${table.columns.joinToString { "`${it.name}`" }}) VALUES (${table.columns.joinToString { "?" }})"
        file.compileStatement(sql).use { statement ->
            for (row in rows) {
                val fields = row as? JsonObject ?: damaged()
                table.columns.forEachIndexed { i, column ->
                    val value = fields[column.name] as? JsonPrimitive ?: damaged()
                    when {
                        value is JsonNull -> if (column.notNull) damaged() else statement.bindNull(i + 1)
                        column.type == "INTEGER" -> statement.bindLong(i + 1, value.longOrNull ?: damaged())
                        column.type == "REAL" -> statement.bindDouble(i + 1, value.doubleOrNull ?: damaged())
                        else -> if (value.isString) statement.bindString(i + 1, value.content) else damaged()
                    }
                }
                statement.executeInsert()
            }
        }
    }

    /** Reads everything the way the app does. A value the app could not use stops the restore here. */
    private suspend fun check(copy: Db) {
        copy.useReaderConnection { connection ->
            connection.usePrepared("PRAGMA foreign_key_check") { if (it.step()) damaged() }
            connection.usePrepared("PRAGMA integrity_check") { if (!it.step() || it.getText(0) != "ok") damaged() }
        }
        val currencies = mutableListOf<String>()
        copy.plan().run {
            allTasks().forEach { require(it.priority in 0..2 && (it.recurrence == null || Recurrence.parse(it.recurrence) != null)) }
            allActivities().forEach { require(it.endAt >= it.startAt) }; allGoals(); allMilestones()
        }
        copy.diary().run {
            all().forEach { require(it.mood == null || Mood.of(it.mood) != null) }
            // Names of files come from here, so nothing but a hash and a plain ending is accepted.
            allMedia().forEach { require(SHA.matches(it.sha256) && EXTENSION.matches(it.extension) && it.type in MEDIA_TYPES) }
        }
        copy.money().run {
            allTransactions().forEach { it.entry(); currencies += it.currency }
            allRepeating().forEach { MoneyKind.of(it.kind); requireNotNull(Recurrence.parse(it.recurrence)); currencies += it.currency }
            allBudgets().forEach { currencies += it.currency }; allSavings().forEach { currencies += it.currency }; allContributions()
            allInvestments().forEach { currencies += it.currency }
            allLoans().forEach { InterestKind.of(it.interestKind); currencies += it.currency }; allRepayments()
        }
        require(currencies.all(Amounts::isCurrency))
        copy.learn().run {
            allSubjects(); allNotes(); allCards().forEach { require(it.ease in 1300..3500 && it.intervalDays >= 0) }
            allReviews().forEach { require(it.rating in 0..3) }; allQuizzes(); allQuestions(); allAttempts()
        }
        copy.films().run { allFilms().forEach { require(it.stars == null || it.stars in 1..5) }; allViewings(); allEpisodes().forEach { require((it.stars == null || it.stars in 1..5) && it.season >= 0 && it.number >= 0) } }
        copy.books().run { allBooks().forEach { require(it.kind == Book.PDF || it.kind == Book.FREE); require(it.pages >= 0 && it.place >= 0) }
            allMarks().forEach { require(it.kind in Mark.KINDS && it.place >= 0 && it.start >= 0 && it.end >= it.start); if (it.kind == Mark.DRAWING) Stroke.read(it.shape) else Area.read(it.shape) } }
        copy.reflect().run { allPractices().forEach { require(it.reminderMinute == null || it.reminderMinute in 0..1439); require(it.weekdays in 1..Practices.EVERY_DAY) }; allDays(); allReflections() }
        copy.settings().list()
    }

    private suspend fun count(copy: Db) = mapOf(
        "tasks" to copy.plan().allTasks().size, "diary entries" to copy.diary().all().size, "transactions" to copy.money().allTransactions().size,
        "notes" to copy.learn().allNotes().size, "flashcards" to copy.learn().allCards().size, "films" to copy.films().allFilms().size, "books" to copy.books().allBooks().size,
    ).filterValues { it > 0 }

    /** Replaces the current data with the prepared backup, in one step. A safety copy is made first. */
    suspend fun restore(prepared: Summary) = withContext(Dispatchers.IO) {
        saveSafetyCopy()
        val tables = Schema.load(context, Db.VERSION).tables
        SQLiteDatabase.openDatabase(context.getDatabasePath(prepared.file).path, null, SQLiteDatabase.OPEN_READWRITE).use { source ->
            db.withWriteTransaction {
                usePrepared("PRAGMA defer_foreign_keys = ON") { it.step() }
                for (table in tables) usePrepared("DELETE FROM `${table.name}`") { it.step() }
                for (table in tables) copyTable(source, table)
            }
        }
        db.invalidationTracker.refreshAsync()
        context.deleteDatabase(prepared.file)
        Unit
    }

    private suspend fun PooledConnection.copyTable(source: SQLiteDatabase, table: Schema.Table) {
        val columns = table.columns.joinToString { "`${it.name}`" }
        source.rawQuery("SELECT $columns FROM `${table.name}`", null).use { row ->
            usePrepared("INSERT INTO `${table.name}` ($columns) VALUES (${table.columns.joinToString { "?" }})") { statement ->
                while (row.moveToNext()) {
                    for (i in table.columns.indices) when (row.getType(i)) {
                        Cursor.FIELD_TYPE_NULL -> statement.bindNull(i + 1)
                        Cursor.FIELD_TYPE_INTEGER -> statement.bindLong(i + 1, row.getLong(i))
                        Cursor.FIELD_TYPE_FLOAT -> statement.bindDouble(i + 1, row.getDouble(i))
                        else -> statement.bindText(i + 1, row.getString(i))
                    }
                    statement.step()
                    statement.reset()
                }
            }
        }
    }

    // ---------- safety copies ----------

    val safetyFolder = File(context.filesDir, "safety")

    private suspend fun saveSafetyCopy() {
        safetyFolder.mkdirs()
        File(safetyFolder, fileName("Before-restore")).writeBytes(create(null))
        safetyFolder.listFiles().orEmpty().sortedByDescending { it.name }.drop(3).forEach { it.delete() }
    }

    companion object {
        const val FORMAT = "lifemino.backup"
        const val LOCKED = "lifemino.backup.locked"
        private const val MAX_SIZE = 200 shl 20
        private val SHA = Regex("[0-9a-f]{64}")
        private val EXTENSION = Regex("[A-Za-z0-9]{1,8}")
        private val MEDIA_TYPES = setOf(Media.PHOTO, Media.VIDEO, Media.AUDIO, Media.PDF)
        private fun damaged(): Nothing = throw BackupProblem("This backup is damaged, so nothing was changed.")
        fun fileName(prefix: String = "Lifemino", now: LocalDateTime = LocalDateTime.now()) = "$prefix-${now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss"))}.lifemino"
    }
}

/** The tables of one database version, from the schema file that Room wrote when it was published. */
class Schema private constructor(private val version: Int, val tables: List<Table>, private val setup: List<String>) {
    class Column(val name: String, val type: String, val notNull: Boolean)
    class Table(val name: String, val columns: List<Column>, val create: List<String>)

    fun create(path: File, fill: (SQLiteDatabase) -> Unit) {
        path.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(path, null).use { file ->
            file.beginTransaction()
            try {
                tables.forEach { table -> table.create.forEach(file::execSQL) }
                setup.forEach(file::execSQL)
                fill(file)
                file.version = version
                file.setTransactionSuccessful()
            } finally { file.endTransaction() }
        }
    }

    companion object {
        fun load(context: Context, version: Int): Schema {
            val text = context.assets.open("com.anodomino.lifemino.data.Db/$version.json").use { it.readBytes().decodeToString() }
            val database = Json.parseToJsonElement(text).jsonObject["database"]!!.jsonObject
            val tables = database["entities"]!!.jsonArray.map { it.jsonObject }.map { entity ->
                val name = entity["tableName"]!!.jsonPrimitive.content
                fun sql(o: JsonObject) = o["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", name)
                Table(name, entity["fields"]!!.jsonArray.map { it.jsonObject }.map {
                    Column(it["columnName"]!!.jsonPrimitive.content, it["affinity"]!!.jsonPrimitive.content, it["notNull"]?.jsonPrimitive?.booleanOrNull ?: false)
                }, listOf(sql(entity)) + entity["indices"]?.jsonArray.orEmpty().map { sql(it.jsonObject) })
            }
            return Schema(version, tables, database["setupQueries"]!!.jsonArray.map { it.jsonPrimitive.content })
        }
    }
}

/**
 * The media backup: a folder with one file for each photo, video or recording. A name that is
 * already there means that it was copied before, so only new ones are written.
 */
class MediaBackup(
    private val context: Context, private val db: Db, private val files: MediaFiles,
    private val openTree: (Uri) -> DocumentFile? = { DocumentFile.fromTreeUri(context, it) },
) {
    class Result(val copied: Int, val alreadyThere: Int, val missing: Int)

    private class Place(val folder: DocumentFile, val master: ByteArray?) {
        val existing: MutableMap<String, DocumentFile> by lazy { folder.listFiles().filter { it.name != null }.associateBy { it.name!! }.toMutableMap() }
        fun name(media: Media) = if (master == null) media.fileName else Crypto.hex(Crypto.hmac(master, "name:${media.sha256}")) + ".locked"
    }

    /** Whether this folder was locked with a password before. Null when it holds no backup yet. */
    suspend fun isLocked(tree: Uri): Boolean? = withContext(Dispatchers.IO) { root(tree).findFile(FOLDER)?.let { manifest(it) }?.let { it["salt"] != null } }

    private fun root(tree: Uri) = openTree(tree)?.takeIf { it.canRead() } ?: throw BackupProblem("This folder can no longer be opened. Please choose it again.")

    private fun manifest(folder: DocumentFile): JsonObject? {
        val file = folder.findFile(MANIFEST) ?: return null
        val text = context.contentResolver.openInputStream(file.uri)?.use { it.readBytes().decodeToString() }
        val json = runCatching { Json.parseToJsonElement(text!!).jsonObject }.getOrNull()
        if (json?.get("format")?.jsonPrimitive?.content != FORMAT) throw BackupProblem("The media backup in this folder is damaged.")
        if (json["version"]?.jsonPrimitive?.intOrNull != 1) throw BackupProblem("This media backup comes from a newer Lifemino. Please update the app first.")
        return json
    }

    private fun place(tree: Uri, password: String?, create: Boolean, rounds: Int): Place {
        val root = root(tree)
        val folder = root.findFile(FOLDER) ?: if (create) root.createDirectory(FOLDER) ?: throw BackupProblem("The folder could not be created.")
            else throw BackupProblem("There is no “$FOLDER” folder here. Choose the folder that contains it.")
        var json = manifest(folder)
        if (json == null) {
            if (!create) throw BackupProblem("There is no media backup in this folder.")
            json = buildJsonObject {
                put("format", FORMAT); put("version", 1)
                if (!password.isNullOrEmpty()) {
                    val salt = Crypto.random(16)
                    put("salt", Crypto.base64(salt)); put("rounds", rounds)
                    put("check", Crypto.hex(Crypto.hmac(Crypto.key(password, salt, rounds), "check")))
                }
            }
            val file = folder.createFile("application/json", MANIFEST) ?: throw BackupProblem("The backup could not be written to this folder.")
            // Some folders add an ending of their own.
            if (file.name != MANIFEST) file.renameTo(MANIFEST)
            context.contentResolver.openOutputStream(file.uri, "wt")!!.use { it.write(json.toString().encodeToByteArray()) }
        }
        val salt = json["salt"]?.jsonPrimitive?.content ?: return Place(folder, null)
        if (password.isNullOrEmpty()) throw PasswordNeeded(wrong = false)
        val master = Crypto.key(password, Crypto.unbase64(salt), json["rounds"]!!.jsonPrimitive.int)
        if (Crypto.hex(Crypto.hmac(master, "check")) != json["check"]!!.jsonPrimitive.content) throw PasswordNeeded(wrong = true)
        return Place(folder, master)
    }

    suspend fun save(tree: Uri, password: String?, rounds: Int = Crypto.ROUNDS, progress: (Int, Int) -> Unit = { _, _ -> }): Result = withContext(Dispatchers.IO) {
        val place = place(tree, password, create = true, rounds)
        val all = db.diary().allMedia().distinctBy { it.sha256 }
        var copied = 0; var there = 0; var missing = 0
        all.forEachIndexed { index, media ->
            kotlinx.coroutines.yield()
            progress(index, all.size)
            val name = place.name(media)
            val source = files.file(media)
            when {
                place.existing[name] != null -> there++
                !source.exists() -> missing++
                else -> { copyOut(place, media, source, name); copied++ }
            }
        }
        progress(all.size, all.size)
        Result(copied, there, missing)
    }

    private fun copyOut(place: Place, media: Media, source: File, name: String) {
        // An unfinished copy has another name, so it is never mistaken for a good one.
        place.existing["$name.part"]?.delete()
        val target = place.folder.createFile("application/octet-stream", "$name.part") ?: throw BackupProblem("The backup could not be written to this folder.")
        try {
            context.contentResolver.openOutputStream(target.uri, "w")!!.use { out ->
                source.inputStream().use { if (place.master == null) it.copyTo(out, 1 shl 16) else Crypto.encryptFile(it, out, place.master, media.sha256) }
            }
            if (!isGood(place, media, target)) throw BackupProblem("A file was not saved correctly. Is there enough space?")
            if (!target.renameTo(name)) throw BackupProblem("The backup could not be finished in this folder.")
        } catch (problem: Exception) { runCatching { target.delete() }; throw problem }
    }

    private fun copyIn(place: Place, media: Media, input: InputStream, out: OutputStream) {
        if (place.master == null) input.copyTo(out, 1 shl 16) else Crypto.decryptFile(input, out, place.master, media.sha256)
    }

    private fun isGood(place: Place, media: Media, copy: DocumentFile): Boolean {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val sink = java.security.DigestOutputStream(object : OutputStream() { override fun write(b: Int) {}; override fun write(b: ByteArray, off: Int, len: Int) {} }, digest)
        context.contentResolver.openInputStream(copy.uri)?.use { copyIn(place, media, it, sink) } ?: return false
        return Crypto.hex(digest.digest()) == media.sha256
    }

    /** Brings back what is missing on this phone. */
    suspend fun restore(tree: Uri, password: String?, progress: (Int, Int) -> Unit = { _, _ -> }): Result = withContext(Dispatchers.IO) {
        val place = place(tree, password, create = false, Crypto.ROUNDS)
        val all = db.diary().allMedia().distinctBy { it.sha256 }
        var copied = 0; var there = 0; var missing = 0
        all.forEachIndexed { index, media ->
            kotlinx.coroutines.yield()
            progress(index, all.size)
            val target = files.file(media)
            val source = place.existing[place.name(media)]
            if (target.exists()) there++ else if (source == null) missing++ else {
                val part = files.newFile("part")
                try {
                    context.contentResolver.openInputStream(source.uri)!!.use { input -> part.outputStream().use { copyIn(place, media, input, it) } }
                    if (part.inputStream().use(Crypto::sha256) == media.sha256 && part.renameTo(target)) copied++ else missing++
                } catch (_: GeneralSecurityException) { missing++ } finally { part.delete() }
            }
        }
        progress(all.size, all.size)
        Result(copied, there, missing)
    }

    /** Deletes backed-up files that no longer exist in the app. Only when the user asks for it. */
    suspend fun cleanUp(tree: Uri, password: String?): Int = withContext(Dispatchers.IO) {
        val place = place(tree, password, create = false, Crypto.ROUNDS)
        val wanted = db.diary().allMedia().map(place::name).toSet() + MANIFEST
        place.existing.filterKeys { it !in wanted }.values.count { it.delete() }
    }

    companion object {
        const val FOLDER = "Lifemino Media"
        private const val MANIFEST = "manifest.json"
        private const val FORMAT = "lifemino.media"
    }
}
