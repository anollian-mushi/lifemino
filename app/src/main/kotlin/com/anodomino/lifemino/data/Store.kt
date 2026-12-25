package com.anodomino.lifemino.data

import com.anodomino.lifemino.Core
import com.anodomino.lifemino.core.*
import java.time.*
import java.util.UUID

/** Every change goes through here: it is checked, saved in one step, and then reminders and widgets follow. */
class Store(private val core: Core) {
    private val db get() = core.db
    private fun today() = LocalDate.now()

    private suspend fun <T> write(block: suspend () -> T): T = db.withWriteTransactionOf { block() }.also { core.changed() }

    // ---------- plan ----------

    suspend fun save(task: Task) = write {
        val rule = Recurrence.parse(task.recurrence)
        db.plan().save(task.copy(
            title = validTitle(task.title), notes = task.notes.trim(), category = task.category.trim(), updatedAt = Instant.now(),
            recurrence = if (task.dueDay != null) rule?.let { if (it.anchorDay == null || db.plan().task(task.id)?.dueDay != task.dueDay) it.anchoredAt(task.dueDay) else it }?.stored else null,
        ))
    }

    /** Finishing a repeating task creates the next one. Taking the tick away removes it again, unless it was changed. */
    suspend fun setDone(taskId: String, done: Boolean) = write {
        val task = db.plan().task(taskId) ?: return@write
        if (task.done == done) return@write
        val now = Instant.now()
        if (done) {
            val rule = Recurrence.parse(task.recurrence)
            val next = if (rule != null && task.dueDay != null) {
                val day = rule.next(task.dueDay, today())
                val zone = ZoneId.systemDefault()
                val shift = java.time.temporal.ChronoUnit.DAYS.between(task.dueDay, day)
                Task(title = task.title, notes = task.notes, priority = task.priority, category = task.category, dueDay = day, recurrence = task.recurrence,
                    reminderAt = task.reminderAt?.atZone(zone)?.plusDays(shift)?.toInstant(), createdAt = now, updatedAt = now)
            } else null
            next?.let { db.plan().save(it) }
            db.plan().save(task.copy(completedAt = now, nextTaskId = next?.id, updatedAt = now))
        } else {
            task.nextTaskId?.let { db.plan().task(it) }?.takeIf { it.updatedAt == it.createdAt && !it.done }?.let { db.plan().deleteTask(it.id) }
            db.plan().save(task.copy(completedAt = null, nextTaskId = null, updatedAt = now))
        }
    }

    suspend fun save(activity: Activity) = write {
        if (activity.endAt < activity.startAt) throw InputProblem("The end is before the start.")
        db.plan().save(activity.copy(title = validTitle(activity.title), notes = activity.notes.trim(), category = activity.category.trim(), updatedAt = Instant.now()))
    }
    suspend fun setDone(activity: Activity, done: Boolean) = write { db.plan().save(activity.copy(completedAt = if (done) Instant.now() else null)) }
    suspend fun save(goal: Goal) = write {
        db.plan().save(goal.copy(title = validTitle(goal.title), notes = goal.notes.trim(), category = goal.category.trim(), remind = goal.remind && goal.targetDay != null, updatedAt = Instant.now()))
    }
    suspend fun save(milestone: Milestone) = write { db.plan().save(milestone.copy(title = validTitle(milestone.title))) }
    suspend fun deleteTask(id: String) = write { db.plan().deleteTask(id) }
    suspend fun deleteActivity(id: String) = write { db.plan().deleteActivity(id) }
    suspend fun deleteGoal(id: String) = write { db.plan().deleteGoal(id) }
    suspend fun deleteMilestone(id: String) = write { db.plan().deleteMilestone(id) }

    // ---------- categories of tasks, activities and goals ----------

    /** The chosen names, followed by those that are in use but not in the list. */
    suspend fun categories(): List<String> {
        val used = db.plan().allTasks().map { it.category } + db.plan().allActivities().map { it.category } + db.plan().allGoals().map { it.category }
        return Categories.merge(core.settings.now().categories, used)
    }
    suspend fun addCategory(name: String) = write { saveCategories(Categories.add(categories(), name)) }
    /** Tasks, activities and goals follow the new name. A name that exists already joins the two. */
    suspend fun renameCategory(old: String, new: String) = write {
        val list = Categories.rename(categories(), old, new); val name = list.first { it.equals(new.trim(), true) }
        move(old, name); saveCategories(list)
    }
    /** Nothing but the name is deleted: its tasks, activities and goals stay, without a category. */
    suspend fun deleteCategory(name: String) = write { val list = categories(); move(name, ""); saveCategories(list.filterNot { it.equals(name, true) }) }
    private suspend fun saveCategories(list: List<String>) = core.settings.set("categories", list.joinToString("\n"))
    private suspend fun move(old: String, new: String) = db.plan().run {
        allTasks().filter { it.category.equals(old, true) }.forEach { save(it.copy(category = new)) }
        allActivities().filter { it.category.equals(old, true) }.forEach { save(it.copy(category = new)) }
        allGoals().filter { it.category.equals(old, true) }.forEach { save(it.copy(category = new)) }
    }

    // ---------- diary ----------

    suspend fun save(entry: DiaryEntry, media: List<Media>) = write {
        if (entry.text.isBlank() && media.isEmpty() && entry.mood == null) throw InputProblem("Add one line, a photo, a voice note or a mood. Any of them is enough.")
        db.diary().save(entry.copy(text = entry.text.trim(), placeName = entry.placeName?.trim()?.ifEmpty { null }, updatedAt = Instant.now()))
        db.diary().deleteMedia(Media.DIARY, entry.id)
        db.diary().save(media.mapIndexed { i, m -> m.copy(owner = Media.DIARY, ownerId = entry.id, position = i) })
    }
    suspend fun deleteEntry(id: String) = write { db.diary().deleteMedia(Media.DIARY, id); db.diary().delete(id) }

    suspend fun factsOf(day: LocalDate): DayFacts {
        val zone = ZoneId.systemDefault()
        val from = day.atStartOfDay(zone).toInstant()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant()
        fun Instant?.isThen() = this != null && this >= from && this < to
        return DayFacts(
            tasksDone = db.plan().doneBetween(from, to).map { it.title },
            activities = db.plan().allActivities().filter { Planner.occurs(it.startAt, it.endAt, day, zone) && it.endAt <= Instant.now() }.map { it.title },
            films = db.films().watchedOn(day).map { it.title }.distinct(),
            milestones = db.plan().allMilestones().filter { it.completedAt.isThen() }.map { it.title },
            goalsReached = db.plan().allGoals().filter { it.completedAt.isThen() }.map { it.title },
            learned = db.learn().allReviews().any { it.day == day } || db.learn().allAttempts().any { it.day == day },
        )
    }

    // ---------- money ----------

    suspend fun save(transaction: Transaction) = write { db.money().save(transaction.copy(category = transaction.category.trim(), notes = transaction.notes.trim(), updatedAt = Instant.now())) }
    suspend fun save(payment: RepeatingPayment) {
        write { db.money().save(payment.copy(category = payment.category.trim(), notes = payment.notes.trim(), recurrence = requireNotNull(Recurrence.parse(payment.recurrence)).let { if (it.anchorDay == null) it.anchoredAt(payment.nextDay) else it }.stored)) }
        bookRepeatingPayments(today())
    }

    /** Writes down every payment that has come due. The ids are fixed, so none is ever booked twice. */
    suspend fun bookRepeatingPayments(until: LocalDate) = write {
        for (payment in db.money().allRepeating()) {
            val rule = Recurrence.parse(payment.recurrence) ?: continue
            var day = payment.nextDay
            var count = 0
            while (day <= until && count++ < 1000) {
                db.money().save(Transaction(id = UUID.nameUUIDFromBytes("${payment.id}/$day".encodeToByteArray()).toString(), kind = payment.kind, amount = payment.amount,
                    currency = payment.currency, category = payment.category, notes = payment.notes, day = day, repeatingId = payment.id))
                day = rule.following(day)
            }
            if (day != payment.nextDay) db.money().save(payment.copy(nextDay = day))
        }
    }

    suspend fun save(budget: Budget) = write {
        if (budget.category.isBlank()) throw InputProblem("Please choose a category.")
        val same = db.money().allBudgets().firstOrNull { it.category.equals(budget.category.trim(), true) && it.currency == budget.currency && it.id != budget.id }
        if (same != null) throw InputProblem("There is already a budget for ${same.category} in ${same.currency}.")
        db.money().save(budget.copy(category = budget.category.trim()))
    }
    suspend fun save(saving: Saving) = write { db.money().save(saving.copy(title = validTitle(saving.title))) }
    suspend fun save(contribution: Contribution) = write {
        val saved = db.money().allContributions().filter { it.savingId == contribution.savingId && it.id != contribution.id }.map { it.amount }.total()
        if ((saved + contribution.amount).signum() < 0) throw InputProblem("You cannot take out more than was saved.")
        db.money().save(contribution)
    }
    suspend fun save(investment: Investment) = write { db.money().save(investment.copy(name = validTitle(investment.name, "a name"))) }
    suspend fun save(loan: Loan) = write {
        if (loan.dueDay != null && loan.dueDay < loan.startDay) throw InputProblem("The due day is before the start.")
        db.money().save(loan.copy(person = validTitle(loan.person, "a name"), notes = loan.notes.trim()))
    }
    suspend fun save(repayment: Repayment) = write { db.money().save(repayment) }
    suspend fun deleteTransaction(id: String) = write { db.money().deleteTransaction(id) }
    suspend fun deleteRepeating(id: String) = write { db.money().deleteRepeating(id) }
    suspend fun deleteBudget(id: String) = write { db.money().deleteBudget(id) }
    suspend fun deleteSaving(id: String) = write { db.money().deleteSaving(id) }
    suspend fun deleteContribution(id: String) = write { db.money().deleteContribution(id) }
    suspend fun deleteInvestment(id: String) = write { db.money().deleteInvestment(id) }
    suspend fun deleteLoan(id: String) = write { db.money().deleteLoan(id) }
    suspend fun deleteRepayment(id: String) = write { db.money().deleteRepayment(id) }

    // ---------- learning ----------

    suspend fun save(subject: Subject) = write {
        val title = validTitle(subject.title, "a name")
        if (db.learn().allSubjects().any { it.id != subject.id && it.title.equals(title, true) }) throw InputProblem("There is already a subject with this name.")
        db.learn().save(subject.copy(title = title))
    }
    suspend fun save(note: Note) = write { db.learn().save(note.copy(title = validTitle(note.title), text = note.text.trim(), tags = Tags.parse(note.tags).joinToString(", "), updatedAt = Instant.now())) }
    suspend fun save(cards: List<Card>) = write {
        if (cards.any { it.front.isBlank() || it.back.isBlank() }) throw InputProblem("A card needs a front and a back.")
        db.learn().saveCards(cards.map { it.copy(front = it.front.trim(), back = it.back.trim()) })
    }
    suspend fun rate(card: Card, rating: CardSchedule.Rating) = write {
        val next = card.schedule.rated(rating, core.settings.now().longestInterval)
        db.learn().saveCards(listOf(card.copy(streak = next.streak, intervalDays = next.interval, ease = next.ease, dueDay = next.due(today()))))
        db.learn().save(Review(cardId = card.id, rating = rating.ordinal, first = card.dueDay == null, day = today()))
    }
    suspend fun save(quiz: Quiz, questions: List<QuizDraft>) = write {
        val title = validTitle(quiz.title)
        if (questions.isEmpty()) throw InputProblem("A quiz needs at least one question.")
        val clean = questions.map { it.checked() }
        db.learn().save(quiz.copy(title = title))
        db.learn().allQuestions().filter { it.quizId == quiz.id }.forEach { db.learn().deleteQuestion(it.id) }
        db.learn().saveQuestions(clean.mapIndexed { i, q -> Question(quizId = quiz.id, prompt = q.prompt, answer = q.answer, wrong = q.wrong.joinToString("\n") { it.replace('\n', ' ') }, position = i) })
    }
    suspend fun save(attempt: Attempt) = write { db.learn().save(attempt) }
    suspend fun deleteSubject(id: String) = write { db.learn().deleteSubject(id) }
    suspend fun deleteNote(id: String) = write { db.learn().deleteNote(id) }
    suspend fun deleteCard(id: String) = write { db.learn().deleteCard(id) }
    suspend fun deleteQuiz(id: String) = write { db.learn().deleteQuiz(id) }

    /** Adding a pack twice never makes copies and never resets what was learned. */
    suspend fun install(pack: LearningPack) = write {
        fun id(part: String) = UUID.nameUUIDFromBytes("pack/${pack.id}/$part".encodeToByteArray()).toString()
        val subject = id("subject")
        if (db.learn().allSubjects().none { it.id == subject }) db.learn().save(Subject(subject, pack.title, pack.id))
        val notes = db.learn().allNotes().map { it.id }.toSet()
        pack.lessons.forEachIndexed { i, lesson -> if (id("lesson/$i") !in notes) db.learn().save(Note(id("lesson/$i"), subject, lesson.title, lesson.text, updatedAt = Instant.now().minusMillis(i.toLong()))) }
        val cards = db.learn().allCards().map { it.id }.toSet()
        db.learn().saveCards(pack.cards.mapIndexed { i, card -> Card(id("card/$i"), subject, card.front, card.back, position = i) }.filter { it.id !in cards })
        if (db.learn().allQuizzes().none { it.id == id("quiz") }) {
            db.learn().save(Quiz(id("quiz"), subject, pack.title))
            db.learn().saveQuestions(pack.quiz.mapIndexed { i, q -> Question(id("question/$i"), id("quiz"), q.prompt, q.answer, q.wrong.joinToString("\n"), i) })
        }
    }

    // ---------- films ----------

    /** Films without a mark, rating, review or viewing are not kept. */
    suspend fun save(film: Film) = write {
        val clean = film.copy(title = validTitle(film.title), review = film.review.trim(), updatedAt = Instant.now())
        db.films().save(clean)
        tidy(clean.id)
    }
    suspend fun addViewing(film: Film, day: LocalDate) = write {
        db.films().save(film.copy(watchlist = false, updatedAt = Instant.now()))
        db.films().save(Viewing(filmId = film.id, day = day))
    }
    suspend fun deleteViewing(viewing: Viewing) = write { db.films().deleteViewing(viewing.id); tidy(viewing.filmId) }
    suspend fun setPicture(film: Film, picture: Media?) = write {
        db.films().save(film)
        db.diary().deleteMedia(Media.FILM, film.id)
        if (picture != null) db.diary().save(listOf(picture))
        tidy(film.id)
    }
    /** Saves what was thought of one episode. The series is kept as well, and an episode without anything is not. */
    suspend fun save(film: Film, episode: Episode) = write {
        if (episode.stars != null && episode.stars !in 1..5) throw InputProblem("Please choose one to five stars.")
        if (episode.season !in 0..999 || episode.number !in 0..9999) throw InputProblem("Please enter the numbers of the season and the episode.")
        if (db.films().film(film.id) == null) db.films().save(film)
        val old = db.films().episode(film.id, episode.season, episode.number)
        val clean = episode.copy(id = old?.id ?: episode.id, filmId = film.id, title = episode.title.trim(), note = episode.note.trim(), updatedAt = Instant.now())
        if (clean.isEmpty && !(film.isOwn && clean.title.isNotEmpty())) { if (old != null) db.films().deleteEpisode(old.id) } else db.films().save(clean)
        tidy(film.id)
    }
    /** Marks episodes as watched today. Those that were watched before keep their day. */
    suspend fun setWatched(film: Film, episodes: List<Episode>, day: LocalDate) = write {
        if (db.films().film(film.id) == null) db.films().save(film)
        for (e in episodes) { val old = db.films().episode(film.id, e.season, e.number); if (old?.watchedDay == null) db.films().save((old ?: e.copy(filmId = film.id)).copy(watchedDay = day, updatedAt = Instant.now())) }
    }
    suspend fun deleteEpisode(episode: Episode) = write { db.films().deleteEpisode(episode.id); tidy(episode.filmId) }
    suspend fun deleteFilm(id: String) = write { db.diary().deleteMedia(Media.FILM, id); db.films().deleteFilm(id) }
    private suspend fun tidy(id: String) {
        val film = db.films().film(id) ?: return
        val used = film.isOwn || db.films().allEpisodes().any { it.filmId == id } || film.watchlist || film.stars != null || film.review.isNotEmpty() || film.favourite ||
            db.films().allViewings().any { it.filmId == id } || db.diary().mediaOf(Media.FILM, id).isNotEmpty()
        if (!used) db.films().deleteFilm(id)
    }

    // ---------- books ----------

    /** Opens a book that comes with the app. The first time, it is written down so that marks can belong to it. */
    suspend fun openFree(entry: Library.Entry, pages: Int): Book = write { (db.books().book(entry.bookId) ?: Book(id = entry.bookId, title = entry.title, author = entry.author, kind = Book.FREE, pages = pages)).copy(pages = pages, openedAt = Instant.now()).also { db.books().save(it) } }
    suspend fun addPdf(book: Book, media: Media) = write { db.books().save(book.copy(title = validTitle(book.title), author = book.author.trim())); db.diary().save(listOf(media)) }
    suspend fun save(book: Book) = write { db.books().save(book.copy(title = validTitle(book.title), author = book.author.trim())) }
    /** Happens all the time while reading, so nothing else is woken up by it. */
    suspend fun moveTo(book: Book, place: Int) = db.books().moveTo(book.id, place.coerceAtLeast(0), Instant.now())
    suspend fun deleteBook(id: String) = write { db.diary().deleteMedia(Media.BOOK, id); db.diary().deleteMedia(Media.COVER, id); db.books().deleteBook(id) }
    suspend fun setCover(bookId: String, picture: Media?) = write { db.diary().deleteMedia(Media.COVER, bookId); if (picture != null) db.diary().save(listOf(picture)) }
    suspend fun save(mark: Mark) = write { if (mark.kind == Mark.DRAWING && mark.shape.isEmpty()) db.books().deleteMark(mark.id) else db.books().save(mark.copy(note = mark.note.trim(), updatedAt = Instant.now())) }
    suspend fun deleteMark(id: String) = write { db.books().deleteMark(id) }

    // ---------- reflection ----------

    suspend fun save(practice: Practice) = write {
        if (practice.weekdays and Practices.EVERY_DAY == 0) throw InputProblem("Please choose at least one day.")
        if (practice.firstDay != null && practice.lastDay != null && practice.lastDay < practice.firstDay) throw InputProblem("The last day is before the first day.")
        db.reflect().save(practice.copy(title = validTitle(practice.title, "a name")))
    }
    suspend fun setDone(practice: Practice, day: LocalDate, done: Boolean) = write { if (done) db.reflect().save(PracticeDay(practice.id, day)) else db.reflect().deleteDay(practice.id, day) }
    suspend fun save(reflection: Reflection) = write {
        if (reflection.text.isBlank()) throw InputProblem("Please write something first.")
        db.reflect().save(reflection.copy(text = reflection.text.trim(), updatedAt = Instant.now()))
    }
    suspend fun deletePractice(id: String) = write { db.reflect().deletePractice(id) }
    /** A deleted prayer is also taken out of the times that used it. */
    suspend fun deleteReflection(id: String) = write {
        db.reflect().allPractices().filter { it.prayerId == id }.forEach { db.reflect().save(it.copy(prayerId = null)) }
        db.reflect().deleteReflection(id)
    }

    suspend fun set(name: String, value: String?) {
        core.settings.set(name, value)
        // A reminder switched on in the evening for this morning starts tomorrow.
        core.local.remindersSince = System.currentTimeMillis()
        core.changed()
    }
}
