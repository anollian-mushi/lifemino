package com.anodomino.lifemino.link

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import com.anodomino.lifemino.Core
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.time.*
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.*

/**
 * Everything a connected computer may ask for. It works on the same data as the screens and saves through the same
 * [Store], so there is never a second copy that would have to be brought together again.
 * Sections that are switched off, and a locked diary, stay closed here as well.
 */
class DeskCalls(private val core: Core) {
    private val db get() = core.db
    private val shelf = DeskShelf(core, ::smaller)
    fun close() = shelf.close()
    /** Pictures that arrived and wait for their diary entry to be saved. */
    private val waiting = ConcurrentHashMap<String, Media>()

    suspend fun answer(what: String, w: JsonObject): JsonElement = when (what) {
        "state" -> state()
        "today" -> today()
        "tasks" -> buildJsonObject { putJsonArray("tasks") { db.plan().allTasks().filter { !it.done || it.completedAt!! > Instant.now().minus(Duration.ofDays(30)) }.sortedWith(compareBy<Task> { it.dueDay ?: LocalDate.MAX }.thenByDescending { it.priority }.thenBy { it.createdAt }).forEach { add(json(it)) } }
            putJsonArray("categories") { core.store.categories().forEach { add(it) } } }
        "save-task" -> { val old = w.id()?.let { db.plan().task(it) ?: gone() }; unchanged(w, old?.updatedAt)
            val day = w.day("day")
            core.store.save((old ?: Task(title = "")).copy(title = w.text("title"), notes = w.text("notes"), category = w.text("category"), priority = Priority.of(w.text("priority").toIntOrNull() ?: 1).code, dueDay = day,
                // A reminder keeps its distance to the day of the task.
                reminderAt = old?.reminderAt?.let { at -> if (old.dueDay != null && day != null) at.atZone(ZoneId.systemDefault()).plusDays(java.time.temporal.ChronoUnit.DAYS.between(old.dueDay, day)).toInstant() else at })); done() }
        "tick-task" -> { core.store.setDone(w.need("id"), w.on("done")); done() }
        "delete-task" -> { core.store.deleteTask(w.need("id")); done() }
        "tick-plan" -> { core.store.setDone(db.plan().activity(w.need("id")) ?: gone(), w.on("done")); done() }
        "diary" -> { diaryOpen(); val media = db.diary().allMedia().filter { it.owner == Media.DIARY }.groupBy { it.ownerId }
            buildJsonObject { putJsonArray("list") { db.diary().all().forEach { e -> addJsonObject {
                put("id", e.id); put("day", e.day.toString()); put("time", e.writtenAt.atZone(ZoneId.systemDefault()).toLocalTime().toString().take(5)); put("text", e.text); put("mood", e.mood); put("question", e.question); put("place", e.placeName); put("seen", e.updatedAt.toEpochMilli())
                putJsonArray("media") { media[e.id].orEmpty().forEach { m -> addJsonObject { put("id", m.id); put("type", m.type) } } } } } } } }
        "save-diary" -> { diaryOpen(); val old = w.id()?.let { db.diary().entry(it) ?: gone() }; unchanged(w, old?.updatedAt)
            val remove = w.list("remove"); val new = w.list("add").map { waiting[it] ?: throw InputProblem("A picture did not arrive. Please add it again.") }
            val entry = (old ?: DiaryEntry(day = LocalDate.now(), question = w.text("question").ifEmpty { null })).copy(text = w.text("text"), day = w.day("day") ?: LocalDate.now(), mood = Mood.of(w.text("mood"))?.key)
            if (entry.day > LocalDate.now()) throw InputProblem("This day is still ahead.")
            core.store.save(entry, db.diary().mediaOf(Media.DIARY, entry.id).filterNot { it.id in remove } + new.map { it.copy(ownerId = entry.id) })
            w.list("add").forEach(waiting::remove); done(entry.id) }
        "delete-diary" -> { diaryOpen(); core.store.deleteEntry(w.need("id")); done() }
        "picture" -> { diaryOpen(); val media = db.diary().allMedia().firstOrNull { it.id == w.need("id") && it.owner == Media.DIARY && it.type == Media.PHOTO } ?: gone(); JsonPrimitive(Crypto.base64(small(media, if (w.on("large")) 1800 else 420))) }
        "add-picture" -> { diaryOpen(); if (waiting.size >= 40) waiting.clear()
            val data = Crypto.unbase64(w.need("data")); val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(data, 0, data.size, size)
            val ending = when (size.outMimeType) { "image/jpeg" -> "jpg"; "image/png" -> "png"; "image/webp" -> "webp"; else -> throw InputProblem("This file is not a picture that Lifemino can keep.") }
            val file = core.media.newFile(ending).apply { writeBytes(data) }; val media = core.media.add(file, Media.PHOTO, Media.DIARY, ""); waiting[media.id] = media; JsonPrimitive(media.id) }
        "notes" -> { section { showLearn }; val subjects = db.learn().allSubjects().sortedBy { it.title.lowercase() }
            buildJsonObject { putJsonArray("subjects") { subjects.forEach { s -> addJsonObject { put("id", s.id); put("title", s.title) } } }
                putJsonArray("list") { db.learn().allNotes().sortedByDescending { it.updatedAt }.forEach { n -> addJsonObject { put("id", n.id); put("title", n.title); put("text", n.text); put("tags", n.tags); put("subject", n.subjectId); put("seen", n.updatedAt.toEpochMilli()) } } } } }
        "save-note" -> { section { showLearn }; val old = w.id()?.let { db.learn().note(it) ?: gone() }; unchanged(w, old?.updatedAt)
            val note = (old ?: Note(title = "")).copy(title = w.text("title"), text = w.text("text"), tags = w.text("tags"), subjectId = w.text("subject").ifEmpty { null }); core.store.save(note); done(note.id) }
        "delete-note" -> { section { showLearn }; core.store.deleteNote(w.need("id")); done() }
        "money" -> { section { showMoney }; money(w) }
        "save-money" -> { section { showMoney }; val old = w.id()?.let { db.money().transaction(it) ?: gone() }; unchanged(w, old?.updatedAt)
            val currency = w.text("currency"); val kind = w.text("kind").takeIf { k -> MoneyKind.entries.any { it.key == k } } ?: "expense"
            core.store.save((old ?: Transaction(kind = kind, amount = BigDecimal.ZERO, currency = currency, day = LocalDate.now())).copy(kind = kind, amount = Amounts.parse(Amounts.checked(w.text("amount"), currency))!!, currency = currency,
                category = if (kind == "opening") "" else w.text("category"), notes = w.text("notes"), day = w.day("day") ?: LocalDate.now())); done() }
        "delete-money" -> { section { showMoney }; core.store.deleteTransaction(w.need("id")); done() }
        "prayer" -> { section { showReflect }; val list = db.reflect().allReflections().sortedByDescending { it.createdAt }
            buildJsonObject { putJsonArray("times") { practices().forEach { add(it) } }; put("question", ReflectionQuestions.of(LocalDate.now()))
                putJsonArray("prayers") { list.filter { it.kind == "prayer" }.forEach { r -> addJsonObject { put("id", r.id); put("title", OwnPrayer.name(r.text)); put("text", OwnPrayer.words(r.text)); put("seen", r.updatedAt.toEpochMilli()) } } }
                putJsonArray("thoughts") { list.filter { it.kind in KINDS }.forEach { r -> addJsonObject { put("id", r.id); put("kind", r.kind); put("text", r.text); put("day", r.createdAt.atZone(ZoneId.systemDefault()).toLocalDate().toString()) } } } } }
        "tick-prayer" -> { section { showReflect }; val practice = db.reflect().allPractices().firstOrNull { it.id == w.need("id") } ?: gone(); core.store.setDone(practice, LocalDate.now(), w.on("done")); done() }
        "save-prayer" -> { section { showReflect }; val old = w.id()?.let { reflection(it, "prayer") }; unchanged(w, old?.updatedAt)
            val prayer = (old ?: Reflection(kind = "prayer", text = "")).copy(text = OwnPrayer.join(validTitle(w.text("title"), "a name"), w.text("text"))); core.store.save(prayer); done(prayer.id) }
        "save-thought" -> { section { showReflect }; val thought = Reflection(kind = w.text("kind").takeIf { it in KINDS } ?: "reflection", text = w.text("text")); core.store.save(thought); done(thought.id) }
        "delete-reflection" -> { section { showReflect }; val r = db.reflect().allReflections().firstOrNull { it.id == w.need("id") } ?: gone(); if (r.kind != "prayer" && r.kind !in KINDS) gone(); core.store.deleteReflection(r.id); done() }
        else -> shelf.answer(what, w) ?: throw InputProblem("Please load this page again.")
    }

    private suspend fun state() = core.settings.now().let { s -> buildJsonObject {
        put("changes", core.changes.get()); put("name", s.name); put("theme", s.theme); put("day", LocalDate.now().toString()); put("hour", LocalTime.now().hour); put("currency", s.currency)
        put("money", s.showMoney); put("notes", s.showLearn); put("prayer", s.showReflect); put("books", s.showBooks); put("films", s.showFilms); put("diary", core.lock.isOpen)
    } }

    private suspend fun today(): JsonObject { val day = LocalDate.now(); val zone = ZoneId.systemDefault(); val s = core.settings.now(); val tasks = db.plan().allTasks()
        return buildJsonObject {
            putJsonArray("tasks") { tasks.filter { !it.done && it.dueDay != null && it.dueDay <= day }.sortedWith(compareBy<Task> { it.dueDay }.thenByDescending { it.priority }.thenBy { it.createdAt }).forEach { add(json(it)) } }
            put("finished", tasks.count { it.completedAt?.atZone(zone)?.toLocalDate() == day })
            putJsonArray("plan") { db.plan().allActivities().filter { Planner.occurs(it.startAt, it.endAt, day, zone) }.forEach { a -> addJsonObject { put("id", a.id); put("title", a.title); put("done", a.completedAt != null)
                put("from", a.startAt.atZone(zone).toLocalTime().toString().take(5)); put("to", a.endAt.atZone(zone).toLocalTime().toString().take(5)) } } }
            if (s.showReflect) putJsonArray("prayer") { practices().forEach { add(it) } }
            putJsonObject("quote") { val q = core.quotes.ofTheDay(s, day); put("text", q.text); put("author", q.author) }
            put("question", DiaryQuestions.of(day, core.store.factsOf(day))); put("written", db.diary().countOn(day) > 0)
        }
    }

    private suspend fun practices(): List<JsonObject> { val day = LocalDate.now(); val ticked = db.reflect().allDays().filter { it.day == day }.map { it.practiceId }.toSet()
        return db.reflect().allPractices().filter { Practices.isOn(day, it.weekdays, it.firstDay, it.lastDay) }.sortedWith(compareBy({ it.reminderMinute ?: Int.MAX_VALUE }, { it.createdAt })).map { p -> buildJsonObject {
            put("id", p.id); put("title", p.title); put("time", p.reminderMinute?.let { "%02d:%02d".format(java.util.Locale.ROOT, it / 60, it % 60) }); put("done", p.id in ticked)
            put("place", Practices.position(day, p.weekdays, p.firstDay, p.lastDay)?.let { (n, all) -> "day $n of $all" })
        } } }

    private suspend fun money(w: JsonObject): JsonObject { val m = db.money(); val all = m.allTransactions(); val s = core.settings.now(); val today = LocalDate.now()
        val savings = m.allSavings(); val holdings = m.allInvestments(); val loans = m.allLoans(); val contributions = m.allContributions(); val repayments = m.allRepayments()
        val used = (listOf(s.currency) + all.map { it.currency } + savings.map { it.currency } + holdings.map { it.currency } + loans.map { it.currency }).distinct()
        val currency = w.text("currency").takeIf { it in used } ?: s.currency; val month = w.day("month")?.withDayOfMonth(1) ?: today.withDayOfMonth(1)
        val aside = savings.filter { it.currency == currency }.flatMap { g -> contributions.filter { it.savingId == g.id } }.map { it.amount }.total()
        val entries = all.map { it.entry() }
        val position = MoneyPosition(entries, currency, aside, holdings.filter { it.currency == currency }.map { Holding(it.cost, it.value, it.returns, it.paidFromBalance) }, loans.filter { it.currency == currency }.map { it.status(repayments, today) })
        val report = MoneyReport(entries, currency, month..month.plusMonths(1).minusDays(1))
        return buildJsonObject {
            put("currency", currency); putJsonArray("currencies") { used.forEach { add(it) } }; put("month", month.toString()); put("balance", Amounts.show(position.balance, currency))
            put("in", Amounts.show(report.income, currency)); put("out", Amounts.show(report.expenses, currency)); put("left", Amounts.show(report.balance, currency))
            putJsonArray("by") { report.byCategory.forEach { (name, amount) -> addJsonObject { put("name", name.ifEmpty { "Without category" }); put("amount", Amounts.show(amount, currency)); put("part", amount.divide(report.byCategory.first().second.max(BigDecimal.ONE), java.math.MathContext.DECIMAL32).toFloat()) } } }
            putJsonArray("categories") { all.map { it.category }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.forEach { add(it) } }
            putJsonArray("list") { all.filter { it.currency == currency && it.day >= month && it.day < month.plusMonths(1) }.forEach { t -> addJsonObject { put("id", t.id); put("kind", t.kind); put("day", t.day.toString()); put("category", t.category); put("notes", t.notes)
                put("shown", (if (t.kind == "expense") "−" else "+") + Amounts.show(t.amount, t.currency)); put("amount", java.text.NumberFormat.getNumberInstance().apply { isGroupingUsed = false; maximumFractionDigits = 8 }.format(t.amount)); put("currency", t.currency); put("seen", t.updatedAt.toEpochMilli()) } } }
        }
    }

    private fun json(t: Task) = buildJsonObject { put("id", t.id); put("title", t.title); put("notes", t.notes); put("category", t.category); put("priority", t.priority); put("day", t.dueDay?.toString()); put("done", t.done)
        put("repeats", Recurrence.parse(t.recurrence)?.title); put("reminder", t.reminderAt?.atZone(ZoneId.systemDefault())?.let { "${it.toLocalDate()} ${it.toLocalTime().toString().take(5)}" }); put("seen", t.updatedAt.toEpochMilli()) }

    /** A smaller copy, turned the right way up. The file on the phone stays as it is. */
    private fun small(media: Media, side: Int): ByteArray { val file = core.media.file(media); if (!file.exists()) throw InputProblem("This picture is not on the phone."); return smaller(file, side) }
    private fun smaller(file: java.io.File, side: Int): ByteArray {
        val picture = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ -> decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val part = side.toFloat() / maxOf(info.size.width, info.size.height); if (part < 1) decoder.setTargetSize((info.size.width * part).toInt().coerceAtLeast(1), (info.size.height * part).toInt().coerceAtLeast(1)) }
        return ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 84, it); picture.recycle() }.toByteArray()
    }

    private suspend fun reflection(id: String, kind: String) = db.reflect().allReflections().firstOrNull { it.id == id && it.kind == kind } ?: gone()
    private suspend fun section(on: Settings.Values.() -> Boolean) { if (!core.settings.now().on()) throw InputProblem("This section is switched off on the phone.") }
    private fun diaryOpen() { if (!core.lock.isOpen) throw InputProblem("Your diary is locked. Open it on the phone first.") }
    private fun gone(): Nothing = throw InputProblem("This is no longer here. It may have been deleted on the phone.")
    /** Somebody may have changed the same thing on the phone meanwhile. Nothing is ever overwritten silently. */
    private fun unchanged(w: JsonObject, at: Instant?) { if (at != null && !w.on("anyway") && w["seen"]?.jsonPrimitive?.longOrNull != at.toEpochMilli()) throw InputProblem(CHANGED) }
    private fun done(id: String = "") = buildJsonObject { put("id", id) }

    private fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonObject.need(name: String) = text(name).ifEmpty { throw InputProblem("Please load this page again.") }
    private fun JsonObject.id() = text("id").ifEmpty { null }
    private fun JsonObject.on(name: String) = text(name) == "true"
    private fun JsonObject.list(name: String) = (this[name] as? JsonArray).orEmpty().map { it.jsonPrimitive.content }
    private fun JsonObject.day(name: String) = text(name).ifEmpty { null }?.let { runCatching { LocalDate.parse(it) }.getOrNull() ?: throw InputProblem("Please choose a day.") }

    companion object { val KINDS = listOf("gratitude", "intention", "reflection"); const val CHANGED = "This was changed on the phone meanwhile." }
}
