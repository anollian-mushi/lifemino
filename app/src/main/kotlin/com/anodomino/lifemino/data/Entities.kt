package com.anodomino.lifemino.data

import androidx.room3.*
import com.anodomino.lifemino.core.*
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

/** Days are stored as text, moments as UTC milliseconds and amounts as exact decimal text. */
object Converters {
    @ColumnTypeConverter fun day(text: String?): LocalDate? = text?.let(LocalDate::parse)
    @ColumnTypeConverter fun day(day: LocalDate?): String? = day?.toString()
    @ColumnTypeConverter fun moment(millis: Long?): Instant? = millis?.let(Instant::ofEpochMilli)
    @ColumnTypeConverter fun moment(moment: Instant?): Long? = moment?.toEpochMilli()
    @ColumnTypeConverter fun amount(text: String?): BigDecimal? = text?.let { requireNotNull(Amounts.parse(it)) { "bad amount" } }
    @ColumnTypeConverter fun amount(amount: BigDecimal?): String? = amount?.let(Amounts::text)
}

@Entity(tableName = "task")
data class Task(
    @PrimaryKey val id: String = newId(), val title: String, val notes: String = "", val priority: Int = 1, val category: String = "",
    val dueDay: LocalDate? = null, val reminderAt: Instant? = null, val recurrence: String? = null,
    val completedAt: Instant? = null, val nextTaskId: String? = null,
    val createdAt: Instant = Instant.now(), val updatedAt: Instant = Instant.now(),
) { val done get() = completedAt != null }

@Entity(tableName = "activity")
data class Activity(
    @PrimaryKey val id: String = newId(), val title: String, val notes: String = "", val category: String = "",
    val startAt: Instant, val endAt: Instant, val reminderMinutes: Int? = null, val completedAt: Instant? = null,
    val createdAt: Instant = Instant.now(), val updatedAt: Instant = Instant.now(),
)

@Entity(tableName = "goal")
data class Goal(
    @PrimaryKey val id: String = newId(), val title: String, val notes: String = "", val category: String = "",
    val targetDay: LocalDate? = null, val remind: Boolean = false, val completedAt: Instant? = null,
    val createdAt: Instant = Instant.now(), val updatedAt: Instant = Instant.now(),
)

@Entity(tableName = "milestone", indices = [Index("goalId")],
    foreignKeys = [ForeignKey(Goal::class, ["id"], ["goalId"], onDelete = ForeignKey.CASCADE)])
data class Milestone(@PrimaryKey val id: String = newId(), val goalId: String, val title: String, val position: Int, val completedAt: Instant? = null)

@Entity(tableName = "diary_entry", indices = [Index("day")])
data class DiaryEntry(
    @PrimaryKey val id: String = newId(), val day: LocalDate, val writtenAt: Instant = Instant.now(), val text: String = "",
    val mood: String? = null, val question: String? = null,
    val placeName: String? = null, val latitude: Double? = null, val longitude: Double? = null,
    val createdAt: Instant = Instant.now(), val updatedAt: Instant = Instant.now(),
)

/** A photo, video or recording. The file itself is named after its content, see [MediaFiles]. */
@Entity(tableName = "media", indices = [Index("owner", "ownerId"), Index("sha256")])
data class Media(
    @PrimaryKey val id: String = newId(), val owner: String, val ownerId: String, val type: String, val sha256: String, val extension: String,
    val size: Long, val position: Int = 0, val durationMs: Long? = null, val description: String = "", val createdAt: Instant = Instant.now(),
) {
    val fileName get() = "$sha256.$extension"
    companion object { const val DIARY = "diary"; const val FILM = "film"; const val BOOK = "book"; /** A picture the user chose for the cover of an own PDF. */ const val COVER = "cover"; const val PHOTO = "photo"; const val VIDEO = "video"; const val AUDIO = "audio"; const val PDF = "pdf" }
}

@Entity(tableName = "money_transaction", indices = [Index("day")])
data class Transaction(
    @PrimaryKey val id: String = newId(), val kind: String, val amount: BigDecimal, val currency: String, val category: String = "",
    val notes: String = "", val day: LocalDate, val repeatingId: String? = null, val createdAt: Instant = Instant.now(), val updatedAt: Instant = Instant.now(),
) { fun entry() = MoneyEntry(MoneyKind.of(kind), amount, currency, category, day) }

@Entity(tableName = "repeating_payment")
data class RepeatingPayment(
    @PrimaryKey val id: String = newId(), val kind: String, val amount: BigDecimal, val currency: String, val category: String = "",
    val notes: String = "", val recurrence: String, val nextDay: LocalDate, val remind: Boolean = false, val createdAt: Instant = Instant.now(),
)

@Entity(tableName = "budget", indices = [Index("category", "currency", unique = true)])
data class Budget(@PrimaryKey val id: String = newId(), val category: String, val amount: BigDecimal, val currency: String)

@Entity(tableName = "saving")
data class Saving(
    @PrimaryKey val id: String = newId(), val title: String, val target: BigDecimal, val currency: String,
    val targetDay: LocalDate? = null, val createdAt: Instant = Instant.now(),
)

@Entity(tableName = "contribution", indices = [Index("savingId")],
    foreignKeys = [ForeignKey(Saving::class, ["id"], ["savingId"], onDelete = ForeignKey.CASCADE)])
data class Contribution(@PrimaryKey val id: String = newId(), val savingId: String, val amount: BigDecimal, val day: LocalDate)

@Entity(tableName = "investment")
data class Investment(
    @PrimaryKey val id: String = newId(), val name: String, val category: String = "", val cost: BigDecimal, val value: BigDecimal,
    val returns: BigDecimal, val currency: String, val purchasedDay: LocalDate, val valuedDay: LocalDate,
    val paidFromBalance: Boolean = false, val notes: String = "", val createdAt: Instant = Instant.now(),
)

@Entity(tableName = "loan")
data class Loan(
    @PrimaryKey val id: String = newId(), val person: String, val lent: Boolean, val amount: BigDecimal, val currency: String,
    val interestKind: String = "none", val percent: BigDecimal = BigDecimal.ZERO, val startDay: LocalDate, val dueDay: LocalDate? = null,
    val reminderDays: Int? = null, val settledDay: LocalDate? = null, val affectsBalance: Boolean = true, val notes: String = "",
    val createdAt: Instant = Instant.now(),
) {
    fun status(repayments: List<Repayment>, on: LocalDate) = LoanStatus(lent, amount, currency, InterestKind.of(interestKind), percent,
        startDay, settledDay, repayments.filter { it.loanId == id }.map { it.amount }, affectsBalance, on)
}

@Entity(tableName = "repayment", indices = [Index("loanId")],
    foreignKeys = [ForeignKey(Loan::class, ["id"], ["loanId"], onDelete = ForeignKey.CASCADE)])
data class Repayment(@PrimaryKey val id: String = newId(), val loanId: String, val amount: BigDecimal, val day: LocalDate)

/** A topic that groups notes, flashcards and quizzes. Deleting it keeps them. */
@Entity(tableName = "subject")
data class Subject(@PrimaryKey val id: String = newId(), val title: String, val packId: String? = null, val createdAt: Instant = Instant.now())

@Entity(tableName = "note", indices = [Index("subjectId")],
    foreignKeys = [ForeignKey(Subject::class, ["id"], ["subjectId"], onDelete = ForeignKey.SET_NULL)])
data class Note(
    @PrimaryKey val id: String = newId(), val subjectId: String? = null, val title: String, val text: String = "", val tags: String = "",
    val createdAt: Instant = Instant.now(), val updatedAt: Instant = Instant.now(),
)

@Entity(tableName = "card", indices = [Index("subjectId")],
    foreignKeys = [ForeignKey(Subject::class, ["id"], ["subjectId"], onDelete = ForeignKey.SET_NULL)])
data class Card(
    @PrimaryKey val id: String = newId(), val subjectId: String? = null, val front: String, val back: String,
    val streak: Int = 0, val intervalDays: Int = 0, val ease: Int = 2500,
    /** Null until the card was seen for the first time. */
    val dueDay: LocalDate? = null, val createdAt: Instant = Instant.now(), val position: Int = 0,
) { val schedule get() = CardSchedule(streak, intervalDays, ease) }

@Entity(tableName = "review", indices = [Index("cardId")],
    foreignKeys = [ForeignKey(Card::class, ["id"], ["cardId"], onDelete = ForeignKey.CASCADE)])
data class Review(@PrimaryKey val id: String = newId(), val cardId: String, val rating: Int, val first: Boolean, val day: LocalDate, val reviewedAt: Instant = Instant.now())

@Entity(tableName = "quiz", indices = [Index("subjectId")],
    foreignKeys = [ForeignKey(Subject::class, ["id"], ["subjectId"], onDelete = ForeignKey.SET_NULL)])
data class Quiz(@PrimaryKey val id: String = newId(), val subjectId: String? = null, val title: String, val createdAt: Instant = Instant.now())

@Entity(tableName = "question", indices = [Index("quizId")],
    foreignKeys = [ForeignKey(Quiz::class, ["id"], ["quizId"], onDelete = ForeignKey.CASCADE)])
data class Question(
    @PrimaryKey val id: String = newId(), val quizId: String, val prompt: String, val answer: String,
    /** One wrong answer on each line. */
    val wrong: String, val position: Int = 0,
) { val wrongAnswers get() = wrong.split('\n').filter { it.isNotEmpty() } }

@Entity(tableName = "attempt", indices = [Index("quizId")],
    foreignKeys = [ForeignKey(Quiz::class, ["id"], ["quizId"], onDelete = ForeignKey.CASCADE)])
data class Attempt(@PrimaryKey val id: String = newId(), val quizId: String, val correct: Int, val total: Int, val day: LocalDate, val takenAt: Instant = Instant.now())

/** A film the user did something with. Facts are copied from the film list, so they stay after an update. */
@Entity(tableName = "film")
data class Film(
    /** The Wikidata number, `tmdb:` (for a series `tmdb:tv:`) with TMDB's number, or a random id for one added by hand (for a series after `own:tv:`). */
    @PrimaryKey val id: String, val tmdbId: Int? = null, val title: String, val originalTitle: String = "", val year: Int? = null, val minutes: Int? = null,
    val genres: String = "", val directors: String = "", val actors: String = "", val fame: Int = 0,
    val watchlist: Boolean = false, val stars: Int? = null, val review: String = "", val favourite: Boolean = false,
    val createdAt: Instant = Instant.now(), val updatedAt: Instant = Instant.now(),
) {
    fun taste() = FilmTaste.Film(id, year, genres.names(), directors.names(), actors.names(), fame)
    val isSeries get() = id.startsWith("tmdb:tv:") || id.startsWith(OWN_SERIES)
    val isOwn get() = !id.startsWith("Q") && !id.startsWith("tmdb:")
    /** How TMDB is asked for it. Films and series are numbered apart from each other. */
    val tmdbKey get() = tmdbId?.let { if (isSeries) "tv/$it" else "movie/$it" }

    companion object { const val OWN_SERIES = "own:tv:"; fun String.names() = split('|').filter { it.isNotEmpty() } }
}

@Entity(tableName = "viewing", indices = [Index("filmId")],
    foreignKeys = [ForeignKey(Film::class, ["id"], ["filmId"], onDelete = ForeignKey.CASCADE)])
data class Viewing(@PrimaryKey val id: String = newId(), val filmId: String, val day: LocalDate)

/** One episode of a series that the user watched, rated or wrote about. */
@Entity(tableName = "episode", indices = [Index("filmId", "season", "number", unique = true)],
    foreignKeys = [ForeignKey(Film::class, ["id"], ["filmId"], onDelete = ForeignKey.CASCADE)])
data class Episode(
    @PrimaryKey val id: String = newId(), val filmId: String, val season: Int, val number: Int, val title: String = "",
    val stars: Int? = null, val note: String = "", val watchedDay: LocalDate? = null, val updatedAt: Instant = Instant.now(),
) { val isEmpty get() = stars == null && note.isEmpty() && watchedDay == null }

/** A book that was opened. Those that come with the app have the id `free:` and their name; the others are the user's own PDFs. */
@Entity(tableName = "book")
data class Book(
    @PrimaryKey val id: String = newId(), val title: String, val author: String = "", val kind: String,
    /** The number of paragraphs or pages, and the one that was on top when the book was closed. */
    val pages: Int, val place: Int = 0, val openedAt: Instant = Instant.now(), val finishedAt: Instant? = null, val createdAt: Instant = Instant.now(),
) { val isPdf get() = kind == PDF; companion object { const val PDF = "pdf"; const val FREE = "free" } }

/** A highlight, a drawing or a bookmark in a book. */
@Entity(tableName = "book_mark", indices = [Index("bookId", "place")],
    foreignKeys = [ForeignKey(Book::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)])
data class Mark(
    @PrimaryKey val id: String = newId(), val bookId: String, val kind: String, val place: Int,
    /** Where a highlight begins and ends in its paragraph. */
    val start: Int = 0, val end: Int = 0, val text: String = "", val color: Int = 0, val note: String = "",
    /** The lines of a drawing ([Stroke]), or the places of a highlight on a page of a PDF ([Area]). */
    val shape: String = "", val createdAt: Instant = Instant.now(), val updatedAt: Instant = Instant.now(),
) { companion object { const val HIGHLIGHT = "highlight"; const val DRAWING = "drawing"; const val BOOKMARK = "bookmark"; val KINDS = setOf(HIGHLIGHT, DRAWING, BOOKMARK) } }

@Entity(tableName = "practice")
data class Practice(
    @PrimaryKey val id: String = newId(), val title: String, val weekdays: Int = Practices.EVERY_DAY,
    /** The time of day, in minutes after midnight. It rings only when [remind] is on. */
    val reminderMinute: Int? = null, @ColumnInfo(defaultValue = "1") val remind: Boolean = true,
    /** Only for something with an end, such as nine days of prayer. */
    val firstDay: LocalDate? = null, val lastDay: LocalDate? = null,
    /** One of the user's own prayers, which is a [Reflection] of the kind "prayer". */
    val prayerId: String? = null,
    val createdAt: Instant = Instant.now(),
)

@Entity(tableName = "practice_day", primaryKeys = ["practiceId", "day"],
    foreignKeys = [ForeignKey(Practice::class, ["id"], ["practiceId"], onDelete = ForeignKey.CASCADE)])
data class PracticeDay(val practiceId: String, val day: LocalDate)

@Entity(tableName = "reflection")
data class Reflection(
    @PrimaryKey val id: String = newId(), val kind: String, val text: String, val completedAt: Instant? = null,
    val createdAt: Instant = Instant.now(), val updatedAt: Instant = Instant.now(),
)

/** Settings that belong to the person and travel with a backup. Secrets are never kept here. */
@Entity(tableName = "setting")
data class Setting(@PrimaryKey val name: String, val value: String)
