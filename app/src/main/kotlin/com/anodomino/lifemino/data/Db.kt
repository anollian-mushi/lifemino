package com.anodomino.lifemino.data

import android.content.Context
import androidx.room3.*
import androidx.sqlite.driver.AndroidSQLiteDriver
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/**
 * Rules for later versions: never change a published schema file, raise the version, add a
 * migration, and test the upgrade from every older version. Old backups use the same migrations.
 */
@Database(
    version = Db.VERSION,
    entities = [Task::class, Activity::class, Goal::class, Milestone::class, DiaryEntry::class, Media::class, Transaction::class,
        RepeatingPayment::class, Budget::class, Saving::class, Contribution::class, Investment::class, Loan::class, Repayment::class,
        Subject::class, Note::class, Card::class, Review::class, Quiz::class, Question::class, Attempt::class, Film::class, Viewing::class, Episode::class, Book::class, Mark::class,
        Practice::class, PracticeDay::class, Reflection::class, Setting::class],
)
@ColumnTypeConverters(Converters::class)
abstract class Db : RoomDatabase() {
    abstract fun plan(): PlanDao
    abstract fun diary(): DiaryDao
    abstract fun money(): MoneyDao
    abstract fun learn(): LearnDao
    abstract fun films(): FilmDao
    abstract fun reflect(): ReflectDao
    abstract fun books(): BookDao
    abstract fun settings(): SettingDao

    companion object {
        const val VERSION = 3
        const val FILE = "lifemino.db"
        /** Add each migration here. */
        val migrations = arrayOf<androidx.room3.migration.Migration>(
            // 1.1.0: prayer times can be silent, can have a first and a last day, and can carry a prayer.
            object : androidx.room3.migration.Migration(1, 2) {
                override suspend fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                    for (column in listOf("remind INTEGER NOT NULL DEFAULT 1", "firstDay TEXT", "lastDay TEXT", "prayerId TEXT"))
                        connection.prepare("ALTER TABLE practice ADD COLUMN $column").use { it.step() }
                }
            },
            // 1.4.0: episodes of a series, books and what was marked in them.
            object : androidx.room3.migration.Migration(2, 3) {
                override suspend fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                    for (table in listOf(
                        "CREATE TABLE IF NOT EXISTS `book` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `author` TEXT NOT NULL, `kind` TEXT NOT NULL, `pages` INTEGER NOT NULL, `place` INTEGER NOT NULL, `openedAt` INTEGER NOT NULL, `finishedAt` INTEGER, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                        "CREATE TABLE IF NOT EXISTS `episode` (`id` TEXT NOT NULL, `filmId` TEXT NOT NULL, `season` INTEGER NOT NULL, `number` INTEGER NOT NULL, `title` TEXT NOT NULL, `stars` INTEGER, `note` TEXT NOT NULL, `watchedDay` TEXT, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`filmId`) REFERENCES `film`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                        "CREATE UNIQUE INDEX IF NOT EXISTS `index_episode_filmId_season_number` ON `episode` (`filmId`, `season`, `number`)",
                        "CREATE TABLE IF NOT EXISTS `book_mark` (`id` TEXT NOT NULL, `bookId` TEXT NOT NULL, `kind` TEXT NOT NULL, `place` INTEGER NOT NULL, `start` INTEGER NOT NULL, `end` INTEGER NOT NULL, `text` TEXT NOT NULL, `color` INTEGER NOT NULL, `note` TEXT NOT NULL, `shape` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`bookId`) REFERENCES `book`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                        "CREATE INDEX IF NOT EXISTS `index_book_mark_bookId_place` ON `book_mark` (`bookId`, `place`)",
                    )) connection.prepare(table).use { it.step() }
                }
            },
        )

        fun open(context: Context, name: String = FILE): Db =
            Room.databaseBuilder<Db>(context, context.getDatabasePath(name).path).setDriver(AndroidSQLiteDriver()).addMigrations(*migrations).build()
    }
}

@Dao interface PlanDao {
    @Query("SELECT * FROM task") fun tasks(): Flow<List<Task>>
    @Query("SELECT * FROM task") suspend fun allTasks(): List<Task>
    @Query("SELECT * FROM task WHERE id = :id") suspend fun task(id: String): Task?
    @Query("SELECT * FROM task WHERE completedAt IS NULL AND dueDay <= :day") suspend fun openUntil(day: LocalDate): List<Task>
    @Query("SELECT * FROM task WHERE completedAt >= :from AND completedAt < :to") suspend fun doneBetween(from: Instant, to: Instant): List<Task>
    @Upsert suspend fun save(task: Task)
    @Query("DELETE FROM task WHERE id = :id") suspend fun deleteTask(id: String)
    @Query("SELECT * FROM activity ORDER BY startAt") fun activities(): Flow<List<Activity>>
    @Query("SELECT * FROM activity ORDER BY startAt") suspend fun allActivities(): List<Activity>
    @Query("SELECT * FROM activity WHERE id = :id") suspend fun activity(id: String): Activity?
    @Upsert suspend fun save(activity: Activity)
    @Query("DELETE FROM activity WHERE id = :id") suspend fun deleteActivity(id: String)
    @Query("SELECT * FROM goal ORDER BY completedAt IS NOT NULL, targetDay IS NULL, targetDay, createdAt") fun goals(): Flow<List<Goal>>
    @Query("SELECT * FROM goal") suspend fun allGoals(): List<Goal>
    @Query("SELECT * FROM goal WHERE id = :id") suspend fun goal(id: String): Goal?
    @Upsert suspend fun save(goal: Goal)
    @Query("DELETE FROM goal WHERE id = :id") suspend fun deleteGoal(id: String)
    @Query("SELECT * FROM milestone ORDER BY position") fun milestones(): Flow<List<Milestone>>
    @Query("SELECT * FROM milestone ORDER BY position") suspend fun allMilestones(): List<Milestone>
    @Upsert suspend fun save(milestone: Milestone)
    @Query("DELETE FROM milestone WHERE id = :id") suspend fun deleteMilestone(id: String)
}

@Dao interface DiaryDao {
    @Query("SELECT * FROM diary_entry ORDER BY day DESC, writtenAt DESC") fun entries(): Flow<List<DiaryEntry>>
    @Query("SELECT * FROM diary_entry ORDER BY day DESC, writtenAt DESC") suspend fun all(): List<DiaryEntry>
    @Query("SELECT * FROM diary_entry WHERE id = :id") suspend fun entry(id: String): DiaryEntry?
    @Query("SELECT count(*) FROM diary_entry WHERE day = :day") suspend fun countOn(day: LocalDate): Int
    @Upsert suspend fun save(entry: DiaryEntry)
    @Query("DELETE FROM diary_entry WHERE id = :id") suspend fun delete(id: String)
    @Query("SELECT * FROM media ORDER BY position") fun media(): Flow<List<Media>>
    @Query("SELECT * FROM media ORDER BY position") suspend fun allMedia(): List<Media>
    @Query("SELECT * FROM media WHERE owner = :owner AND ownerId = :id ORDER BY position") suspend fun mediaOf(owner: String, id: String): List<Media>
    @Upsert suspend fun save(media: List<Media>)
    @Query("DELETE FROM media WHERE owner = :owner AND ownerId = :id") suspend fun deleteMedia(owner: String, id: String)
}

@Dao interface MoneyDao {
    @Query("SELECT * FROM money_transaction ORDER BY day DESC, createdAt DESC") fun transactions(): Flow<List<Transaction>>
    @Query("SELECT * FROM money_transaction ORDER BY day DESC, createdAt DESC") suspend fun allTransactions(): List<Transaction>
    @Query("SELECT * FROM money_transaction WHERE id = :id") suspend fun transaction(id: String): Transaction?
    @Upsert suspend fun save(transaction: Transaction)
    @Query("DELETE FROM money_transaction WHERE id = :id") suspend fun deleteTransaction(id: String)
    @Query("SELECT * FROM repeating_payment ORDER BY nextDay") fun repeating(): Flow<List<RepeatingPayment>>
    @Query("SELECT * FROM repeating_payment") suspend fun allRepeating(): List<RepeatingPayment>
    @Upsert suspend fun save(payment: RepeatingPayment)
    @Query("DELETE FROM repeating_payment WHERE id = :id") suspend fun deleteRepeating(id: String)
    @Query("SELECT * FROM budget ORDER BY category") fun budgets(): Flow<List<Budget>>
    @Query("SELECT * FROM budget") suspend fun allBudgets(): List<Budget>
    @Upsert suspend fun save(budget: Budget)
    @Query("DELETE FROM budget WHERE id = :id") suspend fun deleteBudget(id: String)
    @Query("SELECT * FROM saving ORDER BY createdAt") fun savings(): Flow<List<Saving>>
    @Query("SELECT * FROM saving") suspend fun allSavings(): List<Saving>
    @Upsert suspend fun save(saving: Saving)
    @Query("DELETE FROM saving WHERE id = :id") suspend fun deleteSaving(id: String)
    @Query("SELECT * FROM contribution ORDER BY day DESC") fun contributions(): Flow<List<Contribution>>
    @Query("SELECT * FROM contribution") suspend fun allContributions(): List<Contribution>
    @Upsert suspend fun save(contribution: Contribution)
    @Query("DELETE FROM contribution WHERE id = :id") suspend fun deleteContribution(id: String)
    @Query("SELECT * FROM investment ORDER BY name") fun investments(): Flow<List<Investment>>
    @Query("SELECT * FROM investment") suspend fun allInvestments(): List<Investment>
    @Upsert suspend fun save(investment: Investment)
    @Query("DELETE FROM investment WHERE id = :id") suspend fun deleteInvestment(id: String)
    @Query("SELECT * FROM loan ORDER BY settledDay IS NOT NULL, dueDay IS NULL, dueDay, createdAt") fun loans(): Flow<List<Loan>>
    @Query("SELECT * FROM loan") suspend fun allLoans(): List<Loan>
    @Upsert suspend fun save(loan: Loan)
    @Query("DELETE FROM loan WHERE id = :id") suspend fun deleteLoan(id: String)
    @Query("SELECT * FROM repayment ORDER BY day DESC") fun repayments(): Flow<List<Repayment>>
    @Query("SELECT * FROM repayment") suspend fun allRepayments(): List<Repayment>
    @Upsert suspend fun save(repayment: Repayment)
    @Query("DELETE FROM repayment WHERE id = :id") suspend fun deleteRepayment(id: String)
}

@Dao interface LearnDao {
    @Query("SELECT * FROM subject ORDER BY title COLLATE NOCASE") fun subjects(): Flow<List<Subject>>
    @Query("SELECT * FROM subject") suspend fun allSubjects(): List<Subject>
    @Upsert suspend fun save(subject: Subject)
    @Query("DELETE FROM subject WHERE id = :id") suspend fun deleteSubject(id: String)
    @Query("SELECT * FROM note ORDER BY updatedAt DESC") fun notes(): Flow<List<Note>>
    @Query("SELECT * FROM note") suspend fun allNotes(): List<Note>
    @Query("SELECT * FROM note WHERE id = :id") suspend fun note(id: String): Note?
    @Upsert suspend fun save(note: Note)
    @Query("DELETE FROM note WHERE id = :id") suspend fun deleteNote(id: String)
    @Query("SELECT * FROM card ORDER BY createdAt, position") fun cards(): Flow<List<Card>>
    @Query("SELECT * FROM card ORDER BY createdAt, position") suspend fun allCards(): List<Card>
    @Upsert suspend fun saveCards(cards: List<Card>)
    @Query("DELETE FROM card WHERE id = :id") suspend fun deleteCard(id: String)
    @Query("SELECT * FROM review") fun reviews(): Flow<List<Review>>
    @Query("SELECT * FROM review") suspend fun allReviews(): List<Review>
    @Upsert suspend fun save(review: Review)
    @Query("SELECT * FROM quiz ORDER BY title COLLATE NOCASE") fun quizzes(): Flow<List<Quiz>>
    @Query("SELECT * FROM quiz") suspend fun allQuizzes(): List<Quiz>
    @Upsert suspend fun save(quiz: Quiz)
    @Query("DELETE FROM quiz WHERE id = :id") suspend fun deleteQuiz(id: String)
    @Query("SELECT * FROM question ORDER BY position") fun questions(): Flow<List<Question>>
    @Query("SELECT * FROM question ORDER BY position") suspend fun allQuestions(): List<Question>
    @Upsert suspend fun saveQuestions(questions: List<Question>)
    @Query("DELETE FROM question WHERE id = :id") suspend fun deleteQuestion(id: String)
    @Query("SELECT * FROM attempt ORDER BY takenAt DESC") fun attempts(): Flow<List<Attempt>>
    @Query("SELECT * FROM attempt") suspend fun allAttempts(): List<Attempt>
    @Upsert suspend fun save(attempt: Attempt)
}

@Dao interface FilmDao {
    @Query("SELECT * FROM film ORDER BY updatedAt DESC") fun films(): Flow<List<Film>>
    @Query("SELECT * FROM film") suspend fun allFilms(): List<Film>
    @Query("SELECT * FROM film WHERE id = :id") suspend fun film(id: String): Film?
    @Upsert suspend fun save(film: Film)
    @Query("DELETE FROM film WHERE id = :id") suspend fun deleteFilm(id: String)
    @Query("SELECT * FROM viewing ORDER BY day DESC") fun viewings(): Flow<List<Viewing>>
    @Query("SELECT * FROM viewing") suspend fun allViewings(): List<Viewing>
    @Query("SELECT f.* FROM film f JOIN viewing v ON v.filmId = f.id WHERE v.day = :day") suspend fun watchedOn(day: LocalDate): List<Film>
    @Upsert suspend fun save(viewing: Viewing)
    @Query("DELETE FROM viewing WHERE id = :id") suspend fun deleteViewing(id: String)
    @Query("SELECT * FROM episode ORDER BY season, number") fun episodes(): Flow<List<Episode>>
    @Query("SELECT * FROM episode ORDER BY season, number") suspend fun allEpisodes(): List<Episode>
    @Query("SELECT * FROM episode WHERE filmId = :id ORDER BY season, number") fun episodesOf(id: String): Flow<List<Episode>>
    @Query("SELECT * FROM episode WHERE filmId = :id AND season = :season AND number = :number") suspend fun episode(id: String, season: Int, number: Int): Episode?
    @Upsert suspend fun save(episode: Episode)
    @Query("DELETE FROM episode WHERE id = :id") suspend fun deleteEpisode(id: String)
}

@Dao interface BookDao {
    @Query("SELECT * FROM book ORDER BY openedAt DESC") fun books(): Flow<List<Book>>
    @Query("SELECT * FROM book") suspend fun allBooks(): List<Book>
    @Query("SELECT * FROM book WHERE id = :id") suspend fun book(id: String): Book?
    @Upsert suspend fun save(book: Book)
    @Query("UPDATE book SET place = :place, openedAt = :at WHERE id = :id") suspend fun moveTo(id: String, place: Int, at: Instant)
    @Query("DELETE FROM book WHERE id = :id") suspend fun deleteBook(id: String)
    @Query("SELECT * FROM book_mark ORDER BY place, start, createdAt") fun marks(): Flow<List<Mark>>
    @Query("SELECT * FROM book_mark ORDER BY place, start, createdAt") suspend fun allMarks(): List<Mark>
    @Query("SELECT * FROM book_mark WHERE bookId = :id ORDER BY place, start, createdAt") fun marksOf(id: String): Flow<List<Mark>>
    @Upsert suspend fun save(mark: Mark)
    @Query("DELETE FROM book_mark WHERE id = :id") suspend fun deleteMark(id: String)
}

@Dao interface ReflectDao {
    @Query("SELECT * FROM practice ORDER BY reminderMinute IS NULL, reminderMinute, createdAt") fun practices(): Flow<List<Practice>>
    @Query("SELECT * FROM practice") suspend fun allPractices(): List<Practice>
    @Upsert suspend fun save(practice: Practice)
    @Query("DELETE FROM practice WHERE id = :id") suspend fun deletePractice(id: String)
    @Query("SELECT * FROM practice_day") fun days(): Flow<List<PracticeDay>>
    @Query("SELECT * FROM practice_day") suspend fun allDays(): List<PracticeDay>
    @Upsert suspend fun save(day: PracticeDay)
    @Query("DELETE FROM practice_day WHERE practiceId = :id AND day = :day") suspend fun deleteDay(id: String, day: LocalDate)
    @Query("SELECT * FROM reflection ORDER BY createdAt DESC") fun reflections(): Flow<List<Reflection>>
    @Query("SELECT * FROM reflection") suspend fun allReflections(): List<Reflection>
    @Upsert suspend fun save(reflection: Reflection)
    @Query("DELETE FROM reflection WHERE id = :id") suspend fun deleteReflection(id: String)
}

@Dao interface SettingDao {
    @Query("SELECT * FROM setting") fun all(): Flow<List<Setting>>
    @Query("SELECT * FROM setting") suspend fun list(): List<Setting>
    @Upsert suspend fun save(setting: Setting)
    @Query("DELETE FROM setting WHERE name = :name") suspend fun delete(name: String)
}

/** Runs everything in [block] or nothing of it. */
suspend fun <T> Db.withWriteTransactionOf(block: suspend () -> T): T = withWriteTransaction { block() }
