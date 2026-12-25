package com.anodomino.lifemino

import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import com.anodomino.lifemino.work.*
import java.math.BigDecimal
import java.net.InetSocketAddress
import java.time.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StoreTest {
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val core get() = app.core
    private val db get() = core.db
    private val today: LocalDate = LocalDate.now()
    private fun problem(work: suspend () -> Unit) = assertThrows(InputProblem::class.java) { runBlocking { work() } }

    @Test fun repeatingTask() = runBlocking {
        val task = Task(title = " Water the plants ", dueDay = today.minusDays(10), recurrence = "weekly/1", reminderAt = today.minusDays(10).atTime(9, 0).moment())
        core.store.save(task)
        core.store.setDone(task.id, true); core.store.setDone(task.id, true)
        val next = db.plan().allTasks().single { !it.done }
        assertEquals("Water the plants", next.title)
        assertEquals("one that is still ahead", today.plusDays(4), next.dueDay)
        assertEquals("the reminder moves along", today.plusDays(4).atTime(9, 0).moment(), next.reminderAt)
        core.store.setDone(task.id, false)
        assertEquals("untick takes the next one away", listOf(task.id), db.plan().allTasks().map { it.id })
        core.store.setDone(task.id, true)
        val changed = db.plan().allTasks().single { !it.done }
        Thread.sleep(5); core.store.save(changed.copy(notes = "with rain water"))
        core.store.setDone(task.id, false)
        assertEquals("a changed one is kept", 2, db.plan().allTasks().size)
    }
    private fun LocalDateTime.moment() = atZone(ZoneId.systemDefault()).toInstant()

    @Test fun badInputIsRefused() = runBlocking {
        problem { core.store.save(Task(title = "  ")) }
        problem { core.store.save(Activity(title = "x", startAt = Instant.now(), endAt = Instant.now().minusSeconds(1))) }
        problem { core.store.save(DiaryEntry(day = today), emptyList()) }
        problem { core.store.save(Reflection(kind = "gratitude", text = " ")) }
        problem { core.store.save(Practice(title = "x", weekdays = 0)) }
        problem { core.store.save(Quiz(title = "x"), emptyList()) }
        core.store.save(Budget(category = "Food", amount = BigDecimal.TEN, currency = "TZS"))
        problem { core.store.save(Budget(category = "food ", amount = BigDecimal.ONE, currency = "TZS")) }
        core.store.save(DiaryEntry(day = today, mood = "good"), emptyList())
        assertEquals("a mood alone is enough", 1, db.diary().all().size)
    }

    @Test fun repeatingPaymentsAreBookedOnce() = runBlocking {
        val start = today.minusMonths(3).withDayOfMonth(1)
        core.store.save(RepeatingPayment(id = "rent", kind = "expense", amount = BigDecimal(100), currency = "TZS", recurrence = "monthly/1", nextDay = start))
        core.store.bookRepeatingPayments(today); core.store.bookRepeatingPayments(today)
        assertEquals((0L..3L).map { start.plusMonths(it) }, db.money().allTransactions().map { it.day }.sorted())
        assertEquals(start.plusMonths(4), db.money().allRepeating().single().nextDay)
        db.money().deleteTransaction(db.money().allTransactions().first().id)
        core.store.bookRepeatingPayments(today)
        assertEquals("a deleted one does not come back", 3, db.money().allTransactions().size)
    }

    @Test fun savingsNeverGoBelowZero() = runBlocking {
        core.store.save(Saving(id = "s", title = "Bike", target = BigDecimal(100), currency = "TZS"))
        core.store.save(Contribution(savingId = "s", amount = BigDecimal(30), day = today))
        problem { core.store.save(Contribution(savingId = "s", amount = BigDecimal(-31), day = today)) }
        core.store.save(Contribution(savingId = "s", amount = BigDecimal(-30), day = today))
    }

    @Test fun packsAreAddedOnceAndKeepProgress() = runBlocking {
        val packs = com.anodomino.lifemino.ui.Packs.all(app)
        assertEquals(9, packs.size)
        packs.forEach { assertEquals(it.title, emptyList<String>(), it.problems) }
        core.store.install(packs[0])
        val card = db.learn().allCards().first()
        core.store.rate(card, CardSchedule.Rating.GOOD)
        core.store.install(packs[0])
        assertEquals(packs[0].cards.size, db.learn().allCards().size)
        assertEquals(today.plusDays(1), db.learn().allCards().first { it.id == card.id }.dueDay)
        assertEquals(listOf("subject deleted, cards kept", 0), listOf("subject deleted, cards kept", db.learn().allSubjects().single().let { core.store.deleteSubject(it.id); db.learn().allSubjects().size }))
        assertEquals(packs[0].cards.size, db.learn().allCards().size)
    }

    @Test fun filmsWithoutAnyMarkAreForgotten() = runBlocking {
        val film = Film(id = "Q1", title = "Film", watchlist = true)
        core.store.save(film)
        core.store.addViewing(film, today)
        assertFalse("watched, so no longer on the list", db.films().film("Q1")!!.watchlist)
        core.store.deleteViewing(db.films().allViewings().single())
        assertNull(db.films().film("Q1"))
        core.store.save(Film(id = "own-id", title = "Mine"))
        assertNotNull("one added by hand stays", db.films().film("own-id"))
    }

    @Test fun reminders() = runBlocking {
        val now = Instant.now()
        db.plan().save(Task(id = "past", title = "A", reminderAt = now.minusSeconds(60), updatedAt = now.minusSeconds(600)))
        db.plan().save(Task(id = "future", title = "B", reminderAt = now.plusSeconds(3600)))
        db.plan().save(Task(id = "done", title = "C", reminderAt = now.minusSeconds(60), completedAt = now, updatedAt = now.minusSeconds(600)))
        db.plan().save(Task(id = "late", title = "D", reminderAt = now.minusSeconds(60)))
        assertEquals("one set for a moment already past is silent", setOf("task-past", "task-future"), Alarms.all(core).map { it.key }.toSet())
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        core.local.remindersSince = now.minusSeconds(300).toEpochMilli()
        Alarms.plan(core); Alarms.plan(core)
        val shown = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
        assertEquals(1, shown.size)
        assertEquals("A", shown[0].extras.getString("android.title"))
        assertEquals("hidden on a private lock screen", "A reminder", shown[0].publicVersion.extras.getString("android.text"))
        val alarm = shadowOf(app.getSystemService(android.app.AlarmManager::class.java)).scheduledAlarms.last()
        assertTrue(alarm.triggerAtMs in listOf(now.plusSeconds(3600).toEpochMilli(), today.plusDays(1).atTime(0, 5).moment().toEpochMilli()))
    }

    @Test fun eveningReminderOnlyWithoutAnEntry() = runBlocking {
        core.settings.set("evening", "1230")
        assertEquals(2, Alarms.all(core).count { it.channel == Reminder.Channel.DIARY })
        core.store.save(DiaryEntry(day = today, text = "secret words"), emptyList())
        val left = Alarms.all(core).filter { it.channel == Reminder.Channel.DIARY }
        assertEquals(listOf("diary-${today.plusDays(1)}"), left.map { it.key })
        assertTrue(left.none { "secret" in it.text })
    }

    @Test fun sampleRemindersAreAllValid() = runBlocking {
        SampleData.fill(db); db.settings().save(Setting("review", "1080"))
        val all = Alarms.all(core)
        assertEquals(all.size, all.map { it.key }.toSet().size)
        assertTrue(all.map { it.channel }.toSet().containsAll(listOf(Reminder.Channel.PLAN, Reminder.Channel.MONEY, Reminder.Channel.LEARN, Reminder.Channel.REFLECT)))
    }

    @Test fun widgetsLoad() = runBlocking {
        SampleData.fill(db)
        for (widget in listOf(com.anodomino.lifemino.widget.TodayWidget(), com.anodomino.lifemino.widget.DiaryWidget(), com.anodomino.lifemino.widget.QuoteWidget(), com.anodomino.lifemino.widget.MoneyWidget())) assertNotNull(widget.load(core))
    }

    @Test fun catalogue() = runBlocking {
        val list = core.catalogue
        assertTrue(list.size() > 100_000)
        assertEquals("Titanic", list.search("titanic").first().title)
        assertEquals(1953, list.search("titanic 1953").first().year)
        assertTrue("accents do not matter", list.search("amelie").any { it.year == 2001 })
        assertTrue(list.search("godfath").any { it.title == "The Godfather" })
        assertTrue(list.search("x").isEmpty()); list.search("\"* OR) -NEAR")
        assertEquals("Q172241", list.byTmdb(278)!!.id)
        assertTrue(list.search("darabont").any { it.id == "Q172241" })
        assertTrue(list.byPerson("Frank Darabont").all { "Frank Darabont" in it.directors + it.actors })
        assertTrue(list.genres().size > 20 && "comedy" in list.genres())
        assertTrue(list.browse("comedy", 1990).all { "comedy" in it.genres.split("|") && it.year in 1990..1999 })
        assertNull(list.film("Q999999999999"))
        assertTrue(list.browse(decade = 1990).all { it.year in 1990..1999 })
    }

    /** A small server in place of TMDB, with answers in its form. */
    @Test fun tmdb() = runBlocking {
        val asked = mutableListOf<String>()
        var fail = false
        val server = com.sun.net.httpserver.HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { call ->
            asked += call.requestURI.toString()
            val path = call.requestURI.path
            val body = when {
                "api_key=good" !in call.requestURI.query.orEmpty() -> null
                path == "/authentication" -> """{"success":true}"""
                path == "/tv/7" -> """{"id":7,"name":"New Series","original_name":"New Series","first_air_date":"2024-02-01","number_of_seasons":2,"number_of_episodes":16,"created_by":[{"name":"Eve"}],"genres":[{"name":"Crime"}],"credits":{"cast":[{"name":"Ann"}]},"poster_path":"/s.jpg"}"""
                path == "/search/multi" -> """{"results":[{"id":5,"media_type":"tv","name":"Same number","first_air_date":"2020-01-01"},{"media_type":"person","id":1,"name":"Ann","known_for":[{"id":9,"media_type":"movie","title":"With Ann","release_date":"2001-01-01"}]},{"id":5,"title":"New Film","original_title":"Neu","release_date":"2026-11-05","poster_path":"/p.jpg","overview":"Plot"},{"id":6,"title":"No date","release_date":""},{"broken":1}]}"""
                else -> """{"id":5,"title":"New Film","original_title":"Neu","release_date":"2026-11-05","runtime":101,"genres":[{"name":"Drama"}],"credits":{"cast":[{"name":"Ann"}],"crew":[{"name":"Bob","job":"Director"},{"name":"Cid","job":"Writer"}]}}"""
            }?.encodeToByteArray()
            if (fail) call.sendResponseHeaders(500, -1) else if (body == null) call.sendResponseHeaders(401, -1) else { call.sendResponseHeaders(200, body.size.toLong()); call.responseBody.write(body) }
            call.close()
        }
        server.start()
        try {
            val prefs = object { var key: String? = null }
            val tmdb = Tmdb(app, { prefs.key }, { prefs.key = it }, "http://127.0.0.1:${server.address.port}")
            assertThrows(InputProblem::class.java) { runBlocking { tmdb.useKey("bad") } }
            assertNull("a wrong key is not kept", prefs.key)
            tmdb.useKey(" good ")
            val found = tmdb.search("new film")
            assertEquals(listOf("Same number", "With Ann", "New Film", "No date"), found.map { it.title }); assertEquals(listOf(2020, 2001, 2026, null), found.map { it.year }); assertEquals("tmdb:tv:5", found[0].id); assertEquals("tmdb:5", found[2].id)
            val film = tmdb.details("movie/5").film()
            assertEquals(listOf("tmdb:5", "drama", "Bob", "Ann", "101"), listOf(film.id, film.genres, film.directors, film.actors, "${film.minutes}"))
            tmdb.details("tv/7").run { assertEquals(listOf(2, 16), listOf(seasons, episodes)); assertEquals("tmdb:tv:7", film().id); assertTrue(film().isSeries); assertEquals("tv/7", film().tmdbKey); assertEquals("Eve", film().directors) }
            assertEquals(mapOf("tv/7" to "/s.jpg", "movie/5" to null), tmdb.posters(listOf("tv/7", "movie/5", "tv/7")))
            val before = asked.size
            tmdb.search("new film"); assertEquals("kept for a day", before, asked.size)
            java.io.File(app.cacheDir, "tmdb").listFiles()!!.forEach { it.setLastModified(System.currentTimeMillis() - 100L * 24 * 3600_000) }
            fail = true
            assertEquals("an old answer is better than none", 4, tmdb.search("new film").size)
            java.io.File(app.cacheDir, "tmdb").listFiles()!!.forEach { it.setLastModified(System.currentTimeMillis() - 171L * 24 * 3600_000) }
            tmdb.forgetOldAnswers()
            assertEquals("nothing is kept longer than TMDB allows", 0, java.io.File(app.cacheDir, "tmdb").listFiles()!!.size)
            tmdb.forgetKey(); assertFalse(tmdb.active)
        } finally { server.stop(0) }
    }

    @Test fun categoriesCanBeChanged() = runBlocking {
        val store = core.store
        assertEquals(Categories.first, store.categories())
        store.save(Task(id = "a", title = "Sweep", category = "home")); store.save(Goal(id = "g", title = "Exam", category = "Study")); store.save(Task(id = "b", title = "Sing", category = "Choir"))
        assertEquals(Categories.first + "Choir", store.categories())
        problem { store.addCategory("HOME") }; problem { store.addCategory("  ") }
        store.addCategory("Garden"); store.renameCategory("Home", "House"); store.deleteCategory("Study")
        assertEquals(listOf("House", "Work", "Family", "Health", "Choir", "Garden"), store.categories())
        assertEquals("House", db.plan().task("a")!!.category); assertEquals("the goal stays", "", db.plan().goal("g")!!.category)
        store.renameCategory("Choir", "work"); assertEquals("two become one", listOf("House", "Work", "Family", "Health", "Garden"), store.categories())
    }

    @Test fun aDeletedPrayerLeavesItsTime() = runBlocking<Unit> {
        core.store.save(Reflection(id = "w", kind = "prayer", text = "Name\nWords")); core.store.save(Practice(id = "p", title = "Evening", prayerId = "w"))
        core.store.deleteReflection("w"); assertNull(db.reflect().allPractices().single().prayerId)
        problem { core.store.save(Practice(title = "x", firstDay = java.time.LocalDate.now(), lastDay = java.time.LocalDate.now().minusDays(1))) }
    }

    @Test fun everyTopicHasQuotes() {
        for (topic in QuoteTopic.entries) core.quotes.list(topic).run {
            assertTrue("${topic.id}: $size", size >= if (topic == QuoteTopic.QURAN) 300 else 600); assertEquals(topic.id, size, map { it.text.lowercase() }.toSet().size)
            assertTrue(topic.id, all { it.text.length in 15..300 && it.author.isNotBlank() && it.work.isNotBlank() }); assertEquals(size, map { it.key }.toSet().size)
        }
    }

    @Test fun quranLanguages() = runBlocking {
        core.settings.set("quoteTopics", "quran"); val day = java.time.LocalDate.of(2027, 3, 1)
        val english = core.quotes.ofTheDay(core.settings.now(), day); assertFalse(english.isArabic); assertTrue(english.author.startsWith("Quran ")); assertEquals("", english.arabic)
        core.settings.set("quranLanguage", "ar"); val arabic = core.quotes.ofTheDay(core.settings.now(), day); assertTrue(arabic.isArabic); assertEquals(english.author, arabic.author); assertTrue(arabic.marked.startsWith("\uFD3F"))
        core.settings.set("quranLanguage", "both"); core.quotes.ofTheDay(core.settings.now(), day).run { assertEquals(english.text, text); assertEquals(arabic.text, this.arabic) }
        assertTrue("every verse has both", core.quotes.list(QuoteTopic.QURAN).all { v -> v.arabic.isNotEmpty() && v.arabic.all { it == ' ' || it in '\u0600'..'\u06FF' } })
    }

    /** A small server in place of the Open Trivia Database. */
    @Test fun dailyQuestions() = runBlocking {
        java.io.File(app.filesDir, "questions").deleteRecursively(); val asked = mutableListOf<String>()
        val server = com.sun.net.httpserver.HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { call -> asked += call.requestURI.toString()
            val body = """{"response_code":0,"results":[{"question":"Who wrote &quot;A &amp; B&quot;?","correct_answer":"Ann","incorrect_answers":["Bob","Cid","Dan"]},{"question":"Something about a murder?","correct_answer":"a","incorrect_answers":["b","c","d"]}]}""".encodeToByteArray()
            call.sendResponseHeaders(200, body.size.toLong()); call.responseBody.write(body); call.close() }
        server.start(); val day = java.time.LocalDate.of(2027, 1, 1)
        try {
            val questions = Questions(app, "http://127.0.0.1:${server.address.port}"); val before = questions.list("tech"); assertTrue("a first set comes with the app: ${before.size}", before.size > 60)
            assertEquals("the unfit one is left out", 1, questions.fetch("tech", day)); assertEquals("once a day is enough", 0, questions.fetch("tech", day)); assertEquals(1, asked.size)
            assertFalse("nothing about the user is sent", asked[0].contains("user") || asked[0].contains("name")); assertEquals("Who wrote \"A & B\"?", questions.list("tech").last().prompt)
            assertEquals("the others keep their order", before, questions.list("tech").dropLast(1))
            server.stop(0); assertNull("offline", questions.fetch("tech", day.plusDays(1)))
        } finally { server.stop(0) }
        for (name in DailyLearning.sites.keys) core.questions.list(name).run { assertTrue("$name $size", size >= 30); assertTrue(name, all { it.wrong.size == 3 && it.answer !in it.wrong }) }
        val packs = com.anodomino.lifemino.ui.Packs.all(app); val ids = packs.map { it.id }.toSet()
        for (topic in QuoteTopic.entries) { assertTrue(topic.id, DailyLearning.packsFor(listOf(topic)).all { it in ids }); assertTrue(DailyLearning.questionsFor(listOf(topic)).all { it in DailyLearning.sites }) }
        for (pack in packs) { assertTrue(pack.id, pack.lessons.size >= 3 && pack.cards.size >= 20 && pack.quiz.size == 10 && pack.sources.isNotEmpty()); assertTrue(pack.id, pack.quiz.all { it.wrong.size == 3 && it.answer !in it.wrong && it.wrong.toSet().size == 3 }) }
    }
}
