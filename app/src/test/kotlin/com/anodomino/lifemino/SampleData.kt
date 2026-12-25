package com.anodomino.lifemino

import com.anodomino.lifemino.data.*
import java.math.BigDecimal
import java.time.*

/** Invented data that fills every table. */
object SampleData {
    val today: LocalDate = LocalDate.now()
    private val zone = ZoneId.systemDefault()
    fun at(day: LocalDate, hour: Int, minute: Int = 0): Instant = day.atTime(hour, minute).atZone(zone).toInstant()
    private fun n(text: String) = BigDecimal(text)

    suspend fun fill(db: Db) {
        val t = today
        db.plan().run {
            save(Task(id = "t1", title = "Call Asha about the trip", priority = 2, category = "Family", dueDay = t, reminderAt = at(t, 18)))
            save(Task(id = "t2", title = "Pay the electricity bill", category = "Home", dueDay = t.minusDays(1), recurrence = "monthly/1/23"))
            save(Task(id = "t3", title = "Read two chapters", dueDay = t, completedAt = at(t, 8), createdAt = at(t.minusDays(2), 9)))
            save(Task(id = "t4", title = "Buy running shoes", dueDay = t.plusDays(3), priority = 0))
            save(Task(id = "t5", title = "Sort old photos", notes = "Start with 2019 — “the beach”"))
            save(Activity(id = "a1", title = "Morning run", category = "Health", startAt = at(t, 6, 30), endAt = at(t, 7, 15), completedAt = at(t, 7, 20)))
            save(Activity(id = "a2", title = "Team meeting", category = "Work", startAt = at(t, 10), endAt = at(t, 11, 30), reminderMinutes = 10))
            save(Activity(id = "a3", title = "Dinner with friends", startAt = at(t, 19), endAt = at(t, 21)))
            save(Goal(id = "g1", title = "Run 10 kilometres", category = "Health", targetDay = t.plusDays(60), remind = true))
            save(Goal(id = "g2", title = "Learn basic Spanish", notes = "Ten minutes a day"))
            save(Milestone("m1", "g1", "Run 3 km without a break", 0, at(t.minusDays(9), 9)))
            save(Milestone("m2", "g1", "Run 5 km", 1)); save(Milestone("m3", "g1", "Run 8 km", 2))
        }
        db.diary().run {
            save(DiaryEntry(id = "d1", day = t, writtenAt = at(t, 8, 10), text = "Ran before sunrise. The whole street was quiet.", mood = "great", placeName = "Oyster Bay", latitude = -6.7566, longitude = 39.2803))
            save(DiaryEntry(id = "d2", day = t.minusDays(1), writtenAt = at(t.minusDays(1), 21), text = "Finished the report at last!", mood = "good", question = "What gave you energy today?"))
            save(DiaryEntry(id = "d3", day = t.minusYears(1), writtenAt = at(t.minusYears(1), 20), text = "Christmas Eve at grandmother's house. Everyone sang.", mood = "great"))
            save(DiaryEntry(id = "d4", day = t.minusDays(5), writtenAt = at(t.minusDays(5), 20), text = "Tired.", mood = "low"))
        }
        db.money().run {
            save(Transaction(id = "x0", kind = "opening", amount = n("500000"), currency = "TZS", day = t.withDayOfMonth(1).minusDays(20)))
            save(Transaction(id = "x1", kind = "income", amount = n("1850000"), currency = "TZS", category = "Salary", day = t.withDayOfMonth(1)))
            save(Transaction(id = "x2", kind = "expense", amount = n("420000"), currency = "TZS", category = "Rent", day = t.withDayOfMonth(2)))
            save(Transaction(id = "x3", kind = "expense", amount = n("86500.5"), currency = "TZS", category = "Food", notes = "Market", day = t))
            save(Transaction(id = "x4", kind = "expense", amount = n("35000"), currency = "TZS", category = "Transport", day = t.minusDays(1)))
            save(Transaction(id = "x5", kind = "expense", amount = n("12.99"), currency = "USD", category = "Subscriptions", day = t.minusDays(3)))
            save(RepeatingPayment(id = "r1", kind = "expense", amount = n("420000"), currency = "TZS", category = "Rent", recurrence = "monthly/1/2", nextDay = t.plusMonths(1).withDayOfMonth(2), remind = true))
            save(Budget("b1", "Food", n("300000"), "TZS")); save(Budget("b2", "Transport", n("30000"), "TZS"))
            save(Saving(id = "s1", title = "Laptop", target = n("2400000"), currency = "TZS", targetDay = t.plusMonths(6)))
            save(Contribution("c1", "s1", n("400000"), t.minusDays(20))); save(Contribution("c2", "s1", n("250000"), t.minusDays(2)))
            save(Investment(id = "i1", name = "Index fund", category = "Funds", cost = n("600000"), value = n("648000"), returns = n("0"), currency = "TZS", purchasedDay = t.minusMonths(8), valuedDay = t.minusDays(4), paidFromBalance = false))
            save(Loan(id = "l1", person = "Juma", lent = true, amount = n("100000"), currency = "TZS", startDay = t.minusDays(30), dueDay = t.plusDays(12), reminderDays = 2))
            save(Repayment("p1", "l1", n("40000"), t.minusDays(5)))
            save(Loan(id = "l2", person = "City Bank", lent = false, amount = n("1000000"), currency = "TZS", interestKind = "yearly", percent = n("12"), startDay = t.minusDays(100)))
        }
        db.learn().run {
            save(Subject("sub1", "Spanish")); save(Subject("sub2", "Biology"))
            save(Note(id = "n1", subjectId = "sub1", title = "Greetings", text = "Hola, buenos días, ¿qué tal?", tags = "basics, speaking"))
            save(Note(id = "n2", title = "Book ideas", text = "Things Fall Apart"))
            saveCards(listOf(Card(id = "k1", subjectId = "sub1", front = "la casa", back = "the house", streak = 2, intervalDays = 6, dueDay = t),
                Card(id = "k2", subjectId = "sub1", front = "el perro", back = "the dog"), Card(id = "k3", subjectId = "sub2", front = "What does DNA stand for?", back = "Deoxyribonucleic acid")))
            save(Review("v1", "k1", 2, true, t.minusDays(7))); save(Review("v2", "k1", 2, false, t.minusDays(1)))
            save(Quiz("q1", "sub1", "First words"))
            saveQuestions(listOf(Question("qq1", "q1", "What is “the house”?", "la casa", "el perro\nla mesa\nel sol", 0), Question("qq2", "q1", "What is “good night”?", "buenas noches", "buenos días\nhola", 1)))
            save(Attempt("at1", "q1", 1, 2, t.minusDays(1)))
        }
        db.films().run {
            save(Film(id = "Q172241", tmdbId = 278, title = "The Shawshank Redemption", year = 1994, minutes = 142, genres = "drama|prison", directors = "Frank Darabont", actors = "Tim Robbins|Morgan Freeman", fame = 90, stars = 5, favourite = true, review = "Hope."))
            save(Film(id = "Q44578", tmdbId = 597, title = "Titanic", year = 1997, minutes = 194, genres = "drama|romance", directors = "James Cameron", actors = "Leonardo DiCaprio|Kate Winslet", fame = 120, watchlist = true))
            save(Viewing("w1", "Q172241", t.minusDays(2)))
            save(Film(id = "own:tv:lake", title = "Stories from the lake", year = 2024, directors = "Neema Joseph", stars = 4, review = "Slow, warm and funny."))
            save(Episode("e1", "own:tv:lake", 1, 1, "The boat", 5, "The best beginning in years.", t.minusDays(3))); save(Episode("e2", "own:tv:lake", 1, 2, "Rain", 3, "", t.minusDays(2))); save(Episode("e3", "own:tv:lake", 1, 3, "The market"))
            save(Episode("e4", "own:tv:lake", 2, 1, "A letter", null, "", t.minusDays(1)))
        }
        db.books().run {
            save(Book(id = "free:meditations", title = "Meditations", author = "Marcus Aurelius", kind = Book.FREE, pages = 800, place = 3))
            save(Mark("bm1", "free:meditations", Mark.HIGHLIGHT, 4, 0, 40, "From my grandfather Verus I learned good", 0, "Read this again on Sunday"))
            save(Mark("bm2", "free:meditations", Mark.DRAWING, 5, shape = "1;70;1000,5000 3000,2000 6000,8000 9000,1000\n0;70;2000,9000 8000,9000")); save(Mark("bm3", "free:meditations", Mark.BOOKMARK, 9, text = "A place to come back to"))
            save(Book(id = "mybook", title = "My own book", author = "Someone", kind = Book.PDF, pages = 12, place = 4)); save(Mark("bm4", "mybook", Mark.HIGHLIGHT, 4, text = "words on a page", color = 2, shape = "1000,2000,5000,2300 1000,2400,3000,2700"))
        }
        db.reflect().run {
            save(Practice(id = "pr1", title = "Morning prayer", reminderMinute = 6 * 60, prayerId = "pra1")); save(Practice(id = "pr2", title = "Evening prayer", reminderMinute = 21 * 60, remind = false)); save(Practice(id = "pr3", title = "Nine days for my family", reminderMinute = 20 * 60, firstDay = t.minusDays(2), lastDay = t.plusDays(6))); save(PracticeDay("pr1", t.minusDays(1))); save(PracticeDay("pr1", t))
            save(Reflection(id = "pra1", kind = "prayer", text = "For my family\nBless the people I love, today and always.\nKeep us patient with one another.")); save(Reflection(id = "re1", kind = "gratitude", text = "Good health")); save(Reflection(id = "re2", kind = "intention", text = "For my sister's exam"))
        }
        db.settings().run { save(Setting("name", "Neema")); save(Setting("currency", "TZS")); save(Setting("onboarded", "1")) }
    }
}
