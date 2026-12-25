@file:OptIn(ExperimentalLayoutApi::class)

package com.anodomino.lifemino.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import java.time.LocalDate
import kotlinx.serialization.json.Json

@Composable
fun LearnPage() {
    val core = LocalCore.current; val nav = LocalNav.current; val learn = core.db.learn(); val today = today(); val settings = LocalSettings.current
    val subjects = remember { learn.subjects() }.seen(); val notes = remember { learn.notes() }.seen(); val cards = remember { learn.cards() }.seen(); val quizzes = remember { learn.quizzes() }.seen(); val reviews = remember { learn.reviews() }.seen(); val attempts = remember { learn.attempts() }.seen()
    var search by rememberSaveable { mutableStateOf("") }
    var naming by rememberSaveable { mutableStateOf(false) }
    Page("Learn", root = true, actions = { IconButton({ nav.go("packs") }) { Icon(Icons.Rounded.Inventory2, "Learning packs") } }) {
        if (subjects == null || notes == null || cards == null || quizzes == null || reviews == null || attempts == null) return@Page
        val streak = LearningStats.streak(reviews.map { it.day } + attempts.map { it.day } + settings.learnDays.keys.mapNotNull { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }, today)
        item { DailyLesson(today, streak) }
        if (subjects.isNotEmpty() || notes.isNotEmpty() || cards.isNotEmpty() || quizzes.isNotEmpty()) {
            val due = readyCards(cards, reviews, today, settings.newCardsPerDay).size
            item { Heading("Your own learning"); Tile(color = MaterialTheme.colorScheme.primaryContainer, onClick = if (due > 0) { { nav.go("cards") } } else null) { CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onPrimaryContainer) {
                Text(if (due > 0) many(due, "card") + " ready" else "All cards are fresh", style = MaterialTheme.typography.headlineSmall); Text(if (due > 0) "Tap to begin" else "Come back tomorrow, or read a note.", Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onPrimaryContainer) } } }
            item { Input(search, { search = it }, "Search notes and cards") }
        }
        item { Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { AssistChip({ nav.go("note-edit/new") }, { Text("Note") }, leadingIcon = { Icon(Icons.Rounded.Add, null) }); AssistChip({ nav.go("card/new") }, { Text("Flashcard") }, leadingIcon = { Icon(Icons.Rounded.Add, null) }); AssistChip({ nav.go("quiz-edit/new") }, { Text("Quiz") }, leadingIcon = { Icon(Icons.Rounded.Add, null) }); AssistChip({ naming = true }, { Text("Subject") }, leadingIcon = { Icon(Icons.Rounded.Add, null) }) } }
        if (search.isBlank()) {
            if (subjects.isNotEmpty()) { item { Heading("Subjects") }; items(subjects, { it.id }) { s -> Line(s.title, listOf(many(notes.count { it.subjectId == s.id }, "note"), many(cards.count { it.subjectId == s.id }, "card"), many(quizzes.count { it.subjectId == s.id }, "quiz", "quizzes")).filterNot { it.startsWith("0 ") }.joinToString(" · "), Icons.Rounded.Folder, { nav.go("subject/${s.id}") }) } }
            val pick = DailyPick.of(notes.map { "note/${it.id}" to "Explain “${it.title}” in your own words, then compare." } + quizzes.map { "quiz/${it.id}" to "Take the quiz “${it.title}” again." }, today) { it.first }
            if (pick != null) item { Heading("Today's little challenge"); Line(pick.second, null, Icons.Rounded.Lightbulb, { nav.go(pick.first) }) }
            if (cards.isNotEmpty()) item { Line("All flashcards", many(cards.size, "card"), Icons.Rounded.Style, { nav.go("card-list") }) }
            if (notes.isNotEmpty()) item { Heading("Latest notes") }
            items(notes.take(8), { it.id }) { NoteLine(it) }
        } else {
            val found = notes.filter { TextSearch.matches(search, it.title, it.text, it.tags) }; val foundCards = cards.filter { TextSearch.matches(search, it.front, it.back) }
            if (found.isEmpty() && foundCards.isEmpty()) item { Empty(Icons.Rounded.SearchOff, "Nothing found", "Try another word.") }
            items(found, { it.id }) { NoteLine(it) }; items(foundCards.take(50), { it.id }) { Line(it.front, it.back, Icons.Rounded.Style, { nav.go("card/${it.id}") }) }
        }
    }
    if (naming) SubjectDialog(Subject(title = "")) { naming = false }
}

@Composable private fun NoteLine(note: Note) { val nav = LocalNav.current; Tile(onClick = { nav.go("note/${note.id}") }) { Text(note.title, style = MaterialTheme.typography.titleMedium); if (note.text.isNotEmpty()) Quiet(note.text.replace('\n', ' '), lines = 2); if (note.tags.isNotEmpty()) Text(note.tags, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary) } }

@Composable
private fun SubjectDialog(subject: Subject, deleted: () -> Unit = {}, close: () -> Unit) {
    val core = LocalCore.current; val actions = LocalActions.current; var title by rememberSaveable { mutableStateOf(subject.title) }
    EditDialog(if (subject.title.isEmpty()) "New subject" else "Subject", close, { actions.run(close) { core.store.save(subject.copy(title = title)) } }, if (subject.title.isEmpty()) null else { { actions.run({ close(); deleted(); actions.say("Subject deleted. Its notes and cards were kept.") }) { core.store.deleteSubject(subject.id) } } }) { Input(title, { title = it }, "Name") }
}

/** Cards that are due, then new ones up to the daily number. */
fun readyCards(cards: List<Card>, reviews: List<Review>, today: LocalDate, newPerDay: Int): List<Card> =
    cards.filter { it.dueDay != null && it.dueDay <= today }.sortedBy { it.dueDay } + cards.filter { it.dueDay == null }.take((newPerDay - reviews.count { it.first && it.day == today }).coerceAtLeast(0))

@Composable
fun SubjectPage(id: String) {
    val core = LocalCore.current; val nav = LocalNav.current; val learn = core.db.learn()
    val subject = (remember { learn.subjects() }.seen() ?: return).firstOrNull { it.id == id }
    val notes = remember { learn.notes() }.seen()?.filter { it.subjectId == id }.orEmpty(); val cards = remember { learn.cards() }.seen()?.filter { it.subjectId == id }.orEmpty(); val quizzes = remember { learn.quizzes() }.seen()?.filter { it.subjectId == id }.orEmpty()
    var editing by rememberSaveable { mutableStateOf(false) }
    Page(subject?.title ?: "Not found", actions = { if (subject != null) IconButton({ editing = true }) { Icon(Icons.Rounded.Edit, "Edit subject") } }) {
        if (notes.isEmpty() && cards.isEmpty() && quizzes.isEmpty()) item { Empty(Icons.Rounded.Folder, "Nothing in here yet", "Choose this subject when you write a note, a card or a quiz.") }
        if (cards.isNotEmpty()) item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Button({ nav.go("cards/$id") }, Modifier.weight(1f)) { Text("Practise ${many(cards.size, "card")}") } } }
        items(quizzes, { it.id }) { Line(it.title, "Quiz", Icons.Rounded.Quiz, { nav.go("quiz/${it.id}") }) }
        if (notes.isNotEmpty()) item { Heading("Notes") }; items(notes, { it.id }) { NoteLine(it) }
        if (cards.isNotEmpty()) item { Heading("Flashcards") }; items(cards, { it.id }) { Line(it.front, it.back, onClick = { nav.go("card/${it.id}") }) }
    }
    if (editing && subject != null) SubjectDialog(subject, { nav.back() }) { editing = false }
}

@Composable
private fun SubjectInput(selected: String?, onChange: (String?) -> Unit) { val core = LocalCore.current; val subjects = remember { core.db.learn().subjects() }.seen().orEmpty(); if (subjects.isNotEmpty()) Column { Text("Subject", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); Choices(listOf<Subject?>(null) + subjects, subjects.firstOrNull { it.id == selected }, { it?.title ?: "None" }) { onChange(it?.id) } } }

@Composable
fun NotePage(id: String) {
    val core = LocalCore.current; val nav = LocalNav.current
    val note = (remember { core.db.learn().notes() }.seen() ?: return).firstOrNull { it.id == id }
    Page("Note", actions = { if (note != null) IconButton({ nav.go("note-edit/$id") }) { Icon(Icons.Rounded.Edit, "Edit") } }) {
        if (note == null) { item { Empty(Icons.Rounded.SearchOff, "This note is no longer here", "It may have been deleted.") }; return@Page }
        item { Text(note.title, style = MaterialTheme.typography.headlineMedium); if (note.tags.isNotEmpty()) Text(note.tags, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary) }
        item { androidx.compose.foundation.text.selection.SelectionContainer { Text(note.text, style = MaterialTheme.typography.bodyLarge) } }
    }
}

@Composable
fun NoteEditPage(id: String) = Loaded(id, load = { core -> if (id == "new") Note(title = "") else core.db.learn().note(id) }) { note ->
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    var title by rememberSaveable { mutableStateOf(note.title) }; var text by rememberSaveable { mutableStateOf(note.text) }; var tags by rememberSaveable { mutableStateOf(note.tags) }; var subject by rememberSaveable { mutableStateOf(note.subjectId) }
    Form(if (id == "new") "New note" else "Edit note", onSave = { actions.run(nav.back) { core.store.save(note.copy(title = title, text = text, tags = tags, subjectId = subject)) } }, onDelete = if (id == "new") null else { { actions.run({ nav.back(); nav.back(); actions.undo("Note deleted") { core.store.save(note) } }) { core.store.deleteNote(note.id) } } }, deleteText = "Delete this note?") {
        Input(title, { title = it }, "Title"); Input(text, { text = it }, "Note", lines = 10); Input(tags, { tags = it }, "Tags", hint = "biology, exam"); SubjectInput(subject) { subject = it }
    }
}

@Composable
fun CardListPage() {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current; val context = LocalContext.current
    val cards = remember { core.db.learn().cards() }.seen(); var search by rememberSaveable { mutableStateOf("") }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) { var count = 0; actions.run({ actions.say("${many(count, "card")} added") }) {
        val text = context.contentResolver.openInputStream(uri)!!.use { it.readNBytesCompat(5_000_000) }.decodeToString()
        val new = DeckText.parse(text); count = new.size; core.store.save(new.mapIndexed { i, (f, b) -> Card(front = f, back = b, position = i) }) } } }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> if (uri != null) actions.run({ actions.say("Saved") }) { core.backup.writeTo(uri, ("\uFEFF" + Csv.text(core.db.learn().allCards().map { listOf(it.front, it.back) })).encodeToByteArray()) } }
    Page("Flashcards", add = { nav.go("card/new") }, actions = { IconButton({ open.launch(arrayOf("text/*", "application/octet-stream", "application/vnd.ms-excel")) }) { Icon(Icons.Rounded.FileOpen, "Add cards from a text file") }; IconButton({ save.launch("Lifemino-cards.csv") }) { Icon(Icons.Rounded.IosShare, "Save cards as a file") } }) {
        item { Input(search, { search = it }, "Search") }
        items(cards.orEmpty().filter { TextSearch.matches(search, it.front, it.back) }, { it.id }) { c -> Line(c.front, c.back + (c.dueDay?.let { " · back ${it.inside()}" } ?: " · new"), onClick = { nav.go("card/${c.id}") }) }
    }
}
private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray { val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(1 shl 16); while (true) { val n = read(buffer); if (n < 0) return out.toByteArray(); out.write(buffer, 0, n); if (out.size() > limit) throw InputProblem("This file is too large.") } }

@Composable
fun CardEditPage(id: String) = Loaded(id, load = { core -> if (id == "new") Card(front = "", back = "") else core.db.learn().allCards().firstOrNull { it.id == id } }) { card ->
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    var front by rememberSaveable { mutableStateOf(card.front) }; var back by rememberSaveable { mutableStateOf(card.back) }; var subject by rememberSaveable { mutableStateOf(card.subjectId) }; var cardId by rememberSaveable { mutableStateOf(card.id) }
    fun save(done: () -> Unit) = actions.run(done) { core.store.save(listOf(card.copy(id = cardId, front = front, back = back, subjectId = subject))) }
    Form(if (id == "new") "New flashcard" else "Flashcard", onSave = { save(nav.back) }, onDelete = if (id == "new") null else { { actions.run({ nav.back(); actions.undo("Card deleted") { core.store.save(listOf(card)) } }) { core.store.deleteCard(card.id) } } }, deleteText = "Delete this card?") {
        Input(front, { front = it }, "Front", lines = 2, hint = "Question or word"); Input(back, { back = it }, "Back", lines = 2, hint = "Answer"); SubjectInput(subject) { subject = it }
        if (id == "new") OutlinedButton({ save { front = ""; back = ""; cardId = newId(); actions.say("Saved. Next one!") } }) { Text("Save and add another") }
    }
}

@Composable
fun ReviewPage(subjectId: String) {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current; val settings = LocalSettings.current
    var queue by remember { mutableStateOf<List<Card>?>(null) }; var shown by remember { mutableStateOf(false) }; var done by remember { mutableIntStateOf(0) }; var total by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { val cards = core.db.learn().allCards(); queue = (if (subjectId.isEmpty()) readyCards(cards, core.db.learn().allReviews(), LocalDate.now(), settings.newCardsPerDay) else cards.filter { it.subjectId == subjectId }.shuffled()).also { total = it.size } }
    val list = queue ?: return
    val card = list.firstOrNull()
    Frame("Flashcards", true) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp), Arrangement.spacedBy(14.dp)) {
            if (card == null) { Empty(Icons.Rounded.Celebration, if (done > 0) "Done for now" else "Nothing to review", if (done > 0) "You went through ${many(done, "card")}." else "New cards appear here when they are ready.", "Back") { nav.back() }; return@Column }
            Bar(if (total == 0) 0f else done.toFloat() / total); Quiet("${list.size} to go")
            Surface({ shown = true }, Modifier.fillMaxWidth().weight(1f), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    Text(card.front, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                    Box(Modifier.padding(vertical = 28.dp).width(120.dp).height(2.dp).background(MaterialTheme.colorScheme.primary))
                    if (shown) Text(card.back, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center) else Quiet("Tap to see the answer")
                }
            }
            if (!shown) Button({ shown = true }, Modifier.fillMaxWidth().height(56.dp)) { Text("Show the answer") }
            else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                CardSchedule.Rating.entries.forEach { rating ->
                    val next = card.schedule.rated(rating, settings.longestInterval)
                    val colors = if (rating == CardSchedule.Rating.GOOD) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()
                    Button({ shown = false; val again = rating == CardSchedule.Rating.AGAIN; actions.run { core.store.rate(card, rating) }
                        val moved = card.copy(streak = next.streak, intervalDays = next.interval, ease = next.ease, dueDay = LocalDate.now()); queue = list.drop(1) + if (again) listOf(moved) else emptyList(); if (!again) done++ },
                        Modifier.weight(1f).height(60.dp), colors = colors, contentPadding = PaddingValues(4.dp)) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(rating.title, maxLines = 1); Text(if (next.interval == 0) "today" else "${next.interval} d", style = MaterialTheme.typography.labelSmall) } }
                }
            }
        }
    }
}

@Composable
fun QuizPage(id: String) = Loaded(id, load = { core -> core.db.learn().allQuizzes().firstOrNull { it.id == id }?.let { it to core.db.learn().allQuestions().filter { q -> q.quizId == id }.shuffled() } }) { (quiz, questions) ->
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    var index by remember { mutableIntStateOf(0) }; var chosen by remember { mutableStateOf<String?>(null) }; var correct by remember { mutableIntStateOf(0) }
    val attempts = remember { core.db.learn().attempts() }.seen().orEmpty().filter { it.quizId == id }
    val question = questions.getOrNull(index)
    val options = remember(index) { question?.let { (it.wrongAnswers + it.answer).shuffled() }.orEmpty() }
    Page(quiz.title, actions = { if (index == 0 && chosen == null) IconButton({ nav.go("quiz-edit/$id") }) { Icon(Icons.Rounded.Edit, "Edit quiz") } }) {
        if (question == null) {
            item { Tile(color = MaterialTheme.colorScheme.primaryContainer) { Text("$correct of ${questions.size} right", style = MaterialTheme.typography.displaySmall); val best = attempts.drop(1).maxOfOrNull { it.correct.toFloat() / it.total }; Text(when { correct == questions.size -> "Perfect!"; best != null && correct.toFloat() / questions.size > best -> "Your best result so far."; else -> "Each try makes it stick a little better." }, Modifier.padding(top = 6.dp)) } }
            item { Button({ index = 0; correct = 0; chosen = null }, Modifier.fillMaxWidth()) { Text("Try again") }; OutlinedButton(nav.back, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Done") } }
            return@Page
        }
        item { Bar(index.toFloat() / questions.size); Quiet("Question ${index + 1} of ${questions.size}", Modifier.padding(top = 8.dp)) }
        item { Text(question.prompt, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.headlineSmall) }
        items(options) { option ->
            val right = option == question.answer; val isShown = chosen != null
            Surface({ if (chosen == null) { chosen = option; if (right) correct++ } }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, border = BorderStroke(if (isShown && (right || option == chosen)) 2.dp else 1.dp, if (isShown && right) MaterialTheme.colorScheme.incoming else if (option == chosen) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) { Text(option, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge); if (isShown && right) Icon(Icons.Rounded.CheckCircle, "Right answer", tint = MaterialTheme.colorScheme.incoming) else if (option == chosen) Icon(Icons.Rounded.Cancel, "Not right", tint = MaterialTheme.colorScheme.error) }
            }
        }
        if (chosen != null) item { Button({ if (index + 1 == questions.size) actions.run { core.store.save(Attempt(quizId = id, correct = correct, total = questions.size, day = LocalDate.now())) }; index++; chosen = null }, Modifier.fillMaxWidth().padding(top = 8.dp).height(52.dp)) { Text(if (index + 1 == questions.size) "See the result" else "Next") } }
    }
}

@Composable
fun QuizEditPage(id: String) = Loaded(id, load = { core -> if (id == "new") Quiz(title = "") to emptyList() else core.db.learn().allQuizzes().firstOrNull { it.id == id }?.let { it to core.db.learn().allQuestions().filter { q -> q.quizId == id } } }) { (quiz, before) ->
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    var title by rememberSaveable { mutableStateOf(quiz.title) }; var subject by rememberSaveable { mutableStateOf(quiz.subjectId) }
    // Five texts for each question: prompt, right answer and three wrong ones.
    val fields = rememberSaveable(saver = androidx.compose.runtime.saveable.listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<String>, String>({ it.toList() }, { it.toMutableStateList() })) { (if (before.isEmpty()) List(5) { "" } else before.flatMap { q -> listOf(q.prompt, q.answer) + (q.wrongAnswers + listOf("", "", "")).take(3) }).toMutableStateList() }
    Form(if (id == "new") "New quiz" else "Edit quiz", onSave = { actions.run(nav.back) { core.store.save(quiz.copy(title = title, subjectId = subject), fields.chunked(5).filter { q -> q.any { it.isNotBlank() } }.map { QuizDraft(it[0], it[1], it.drop(2)) }) } },
        onDelete = if (id == "new") null else { { actions.run({ nav.back(); nav.back() }) { core.store.deleteQuiz(quiz.id) } } }, deleteText = "Delete this quiz and its results?") {
        Input(title, { title = it }, "Title"); SubjectInput(subject) { subject = it }
        for (n in 0 until fields.size / 5) Tile {
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Question ${n + 1}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); if (fields.size > 5) IconButton({ repeat(5) { fields.removeAt(n * 5) } }) { Icon(Icons.Rounded.Close, "Remove question ${n + 1}") } }
            listOf("Question", "Right answer", "Wrong answer", "Another wrong answer", "And another").forEachIndexed { i, label -> Input(fields[n * 5 + i], { fields[n * 5 + i] = it }, label, Modifier.padding(top = 6.dp)) }
        }
        OutlinedButton({ repeat(5) { fields.add("") } }, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.Add, null); Text("Another question") }
    }
}

object Packs {
    private val json = Json { ignoreUnknownKeys = true }
    fun all(context: android.content.Context): List<LearningPack> = context.assets.list("packs").orEmpty().sorted().map { json.decodeFromString<LearningPack>(context.assets.open("packs/$it").use { s -> s.readBytes().decodeToString() }) }
}

@Composable
fun PacksPage() {
    val core = LocalCore.current; val actions = LocalActions.current; val context = LocalContext.current; val settings = LocalSettings.current
    val packs by produceState(emptyList<LearningPack>()) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Packs.all(context) } }
    val subjects = remember { core.db.learn().subjects() }.seen().orEmpty()
    Page("Learning packs") {
        item { Quiet("Add a pack to keep its notes and flashcards. The cards then come back until you know them.") }
        // A pack about a religion appears only to those who chose its words among the quotations. What fits the interests comes first.
        items(packs.filter { DailyLearning.mayShow(it.id, settings.quoteTopics) }.sortedBy { it.id !in DailyLearning.packsFor(settings.quoteTopics) }, { it.id }) { pack ->
            val added = subjects.any { it.packId == pack.id }
            Tile { Text(pack.title, style = MaterialTheme.typography.titleLarge); Text(pack.summary, Modifier.padding(top = 4.dp)); Quiet("${many(pack.lessons.size, "lesson")} · ${many(pack.cards.size, "card")} · ${many(pack.quiz.size, "question")}", Modifier.padding(top = 6.dp)); Quiet("Sources: " + pack.sources.joinToString { it.title }, Modifier.padding(top = 4.dp))
                if (added) Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary); Text("Added") } else Button({ actions.run({ actions.say("“${pack.title}” is ready under Learn") }) { core.store.install(pack) } }, Modifier.padding(top = 10.dp)) { Text("Add") } }
        }
    }
}

/** What there is to learn today, without having to add anything first. */
@Composable
private fun DailyLesson(today: java.time.LocalDate, streak: Int) {
    val core = LocalCore.current; val nav = LocalNav.current; val settings = LocalSettings.current; val context = LocalContext.current
    val lesson by produceState<Pair<LearningPack, Int>?>(null, today, settings.quoteTopics) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { todaysLesson(context, settings.quoteTopics, today) } }
    val done = settings.learnDays[today.toString()]
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface({ nav.go("daily") }, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.head, contentColor = MaterialTheme.colorScheme.onHead) {
            Row(Modifier.fillMaxWidth().padding(20.dp, 18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (done == null) "Five questions for today" else "$done of 5 right today", style = MaterialTheme.typography.headlineSmall)
                    Text(if (streak > 1) "$streak days in a row" else if (done == null) "From what interests you" else "New ones come tomorrow", Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onHeadQuiet)
                }
                Face(5, MaterialTheme.colorScheme.onHead, size = 48.dp, filled = done ?: 0)
            }
        }
        lesson?.let { (pack, n) -> Tile(onClick = { nav.go("lesson/${pack.id}-$n") }) { Text("Today's lesson", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary); Text(pack.lessons[n].title, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleLarge); Quiet(pack.lessons[n].text.replace('\n', ' '), Modifier.padding(top = 4.dp), lines = 2) } }
    }
}

private fun todaysLesson(context: android.content.Context, topics: List<QuoteTopic>, day: java.time.LocalDate): Pair<LearningPack, Int>? {
    val wanted = DailyLearning.packsFor(topics); val packs = Packs.all(context).filter { it.id in wanted }.sortedBy { wanted.indexOf(it.id) }
    // The packs take turns, and each goes on to its next lesson.
    val pack = DailyLearning.ofTheDay(packs, day) ?: return null
    return pack to Math.floorMod(Math.floorDiv(day.toEpochDay(), packs.size.toLong()), pack.lessons.size.toLong()).toInt()
}

@Composable
fun LessonPage(id: String) {
    val context = LocalContext.current; val core = LocalCore.current; val actions = LocalActions.current
    val pack by produceState<LearningPack?>(null) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Packs.all(context).firstOrNull { it.id == id.substringBeforeLast('-') } } }
    val subjects = remember { core.db.learn().subjects() }.seen().orEmpty(); val lesson = pack?.lessons?.getOrNull(id.substringAfterLast('-').toIntOrNull() ?: 0)
    Page(pack?.title ?: "Lesson") {
        val p = pack ?: return@Page; if (lesson == null) return@Page
        item { Text(lesson.title, style = MaterialTheme.typography.headlineMedium) }
        item { Text(lesson.text, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = androidx.compose.ui.unit.TextUnit(27f, androidx.compose.ui.unit.TextUnitType.Sp))) }
        item { if (subjects.any { it.packId == p.id }) Quiet("Its notes and flashcards are in Learn.") else Button({ actions.run({ actions.say("“${p.title}” is now in Learn") }) { core.store.install(p) } }) { Text("Practise this with flashcards") } }
        item { Heading("Read more") }
        items(p.sources) { s -> val uri = androidx.compose.ui.platform.LocalUriHandler.current; Line(s.title, null, Icons.Rounded.Link, { runCatching { uri.openUri(s.url) } }) }
    }
}

/** Five questions from the person's interests. */
@Composable
fun DailyPage() {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current; val settings = LocalSettings.current; val context = LocalContext.current; val today = today()
    val names = DailyLearning.questionsFor(settings.quoteTopics)
    val questions by produceState<List<Trivia>?>(null, today) {
        val packs = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Packs.all(context).filter { it.id in DailyLearning.packsFor(settings.quoteTopics) } }.map { p -> p.quiz.map { Trivia(it.prompt, it.answer, it.wrong) } }
        value = DailyLearning.questions(names.map { core.questions.list(it) } + packs, today)
        // New ones for the days to come. Those of today stay as they are.
        if (settings.learnOnline) core.questions.fetch(DailyLearning.ofTheDay(names, today)!!)
    }
    var index by rememberSaveable { mutableIntStateOf(0) }; var right by rememberSaveable { mutableIntStateOf(0) }; var chosen by rememberSaveable { mutableStateOf<String?>(null) }; var kept by rememberSaveable { mutableStateOf(false) }
    Page("Questions for today") {
        val list = questions ?: return@Page
        if (index >= list.size) {
            item { Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) { Face(5, MaterialTheme.colorScheme.primary, size = 96.dp, filled = right); Text("$right of ${list.size} right", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.headlineLarge); Quiet("New questions come tomorrow.", Modifier.padding(top = 4.dp)) } }
            item { Button(nav.back, Modifier.fillMaxWidth().height(52.dp)) { Text("Done") } }; item { Quiet("Questions from the Open Trivia Database (opentdb.com), CC BY-SA 4.0.", Modifier.padding(top = 8.dp)) }
            return@Page
        }
        val q = list[index]
        item { Quiet("Question ${index + 1} of ${list.size}") }; item { Text(q.prompt, style = MaterialTheme.typography.headlineSmall) }
        items(q.options, { "$index/$it" }) { option ->
            val good = chosen != null && option == q.answer; val bad = chosen == option && !good
            Tile(onClick = if (chosen == null) { { chosen = option; if (option == q.answer) right++ } } else null, color = if (good) MaterialTheme.colorScheme.primaryContainer else if (bad) MaterialTheme.colorScheme.error.copy(alpha = .16f) else MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(verticalAlignment = Alignment.CenterVertically) { Text(option, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface); if (good) Icon(Icons.Rounded.CheckCircle, "Right answer", tint = MaterialTheme.colorScheme.primary); if (bad) Icon(Icons.Rounded.Close, "Not right", tint = MaterialTheme.colorScheme.error) } }
        }
        if (chosen != null) {
            item { Button({ chosen = null; kept = false; index++; if (index == list.size) { val days = settings.learnDays.entries.toList().takeLast(400).filter { it.key != today.toString() }.map { "${it.key}=${it.value}" }; val result = right; actions.run { core.store.set("learnDays", (days + "$today=$result").joinToString(",")) } } }, Modifier.fillMaxWidth().height(52.dp)) { Text(if (index == list.size - 1) "See the result" else "Next") } }
            item { TextButton({ kept = true; actions.run { core.store.save(listOf(Card(front = q.prompt, back = q.answer))) } }, enabled = !kept) { Text(if (kept) "Kept as a flashcard" else "Keep as a flashcard") } }
        }
    }
}
