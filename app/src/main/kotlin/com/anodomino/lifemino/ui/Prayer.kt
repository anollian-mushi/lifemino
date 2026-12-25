package com.anodomino.lifemino.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import java.time.*
import java.time.format.TextStyle

private fun Practice.time() = reminderMinute?.let { LocalTime.of(it / 60, it % 60) }
fun Practice.isOn(day: LocalDate) = Practices.isOn(day, weekdays, firstDay, lastDay)
/** The next one that is not done, or null when nothing is left for today. */
fun nextPractice(due: List<Practice>, done: Set<String>, now: LocalTime): Practice? =
    due.filter { it.id !in done }.let { left -> left.firstOrNull { it.time() == null || it.time()!! >= now.minusMinutes(45) } ?: left.lastOrNull() }

/** Prayer on the Today page: what comes next, everything for today to tick, and a question to think about. */
@Composable
fun PrayerToday(practices: List<Practice>, days: List<PracticeDay>, today: LocalDate) = In(Section.PRAYER) {
    val nav = LocalNav.current; val core = LocalCore.current; val actions = LocalActions.current
    val due = practices.filter { it.isOn(today) }; val done = days.filter { it.day == today }.map { it.practiceId }.toSet()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Heading("Prayer", "Open") { nav.go("reflect") }
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.head, contentColor = MaterialTheme.colorScheme.onHead) {
            Column(Modifier.fillMaxWidth()) {
                val next = nextPractice(due, done, LocalTime.now())
                when {
                    practices.isEmpty() -> Column(Modifier.padding(18.dp)) {
                        Text("When do you pray?", style = MaterialTheme.typography.headlineSmall)
                        Text("Set your own times. Lifemino keeps them and reminds you.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onHeadQuiet)
                        Button({ nav.go("reflect") }, Modifier.padding(top = 14.dp), colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.onHead, MaterialTheme.colorScheme.head)) { Text("Set prayer times") }
                    }
                    next == null -> Column(Modifier.clickable { nav.go("reflect") }.fillMaxWidth().padding(18.dp)) {
                        Text(if (due.isEmpty()) "Nothing is planned for today" else "All of today's prayers are done", style = MaterialTheme.typography.headlineSmall)
                    }
                    else -> Row(Modifier.clickable { nav.go("pray/${next.id}") }.padding(18.dp, 16.dp, 10.dp, 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(next.title, style = MaterialTheme.typography.headlineSmall)
                            val place = Practices.position(today, next.weekdays, next.firstDay, next.lastDay)?.let { (n, all) -> "day $n of $all" }
                            Text(listOfNotNull(next.time()?.short() ?: "Any time today", place).joinToString(", "), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onHeadQuiet)
                        }
                        Face(due.size.coerceAtMost(9), MaterialTheme.colorScheme.onHead, Modifier.padding(end = 8.dp), 44.dp, filled = due.count { it.id in done })
                    }
                }
            }
        }
        if (due.isNotEmpty()) Tile(padding = 0.dp) { due.forEach { PracticeRow(it, days, today) } }
        Line(ReflectionQuestions.of(today), "Write a thought", Icons.Rounded.Edit, { nav.go("reflection/new-reflection") })
    }
}

@Composable
fun ReflectPage() {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current; val today = today(); val ask = rememberNotificationRequest()
    val practices = remember { core.db.reflect().practices() }.seen(); val days = remember { core.db.reflect().days() }.seen(); val list = remember { core.db.reflect().reflections() }.seen()
    var kind by rememberSaveable { mutableStateOf("gratitude") }
    Page("Prayer and reflection", root = true) {
        if (practices == null || days == null || list == null) return@Page
        val (now, over) = practices.partition { it.lastDay == null || it.lastDay >= today }
        if (now.isEmpty()) {
            item { Column { Text("When do you pray?", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.headlineSmall); Quiet("Choose a rhythm to begin with. You can change every name, time and day afterwards.", Modifier.padding(top = 4.dp)) } }
            items(Rhythm.entries, { it.name }) { rhythm ->
                Line(rhythm.title, rhythm.times.joinToString(", ") { (_, minute) -> LocalTime.of(minute / 60, minute % 60).short() }, Icons.Rounded.Schedule, {
                    actions.run({ actions.say("Added. Tap a prayer to change it.") }) { rhythm.times.forEach { (name, minute) -> core.store.save(Practice(title = name, reminderMinute = minute)) } }; ask() })
            }
            item { Line("Once a week", "One day and time of your choice", Icons.Rounded.DateRange, { nav.go("practice/week") }) }
            item { Line("For a number of days", "Nine days, forty days or any other number", Icons.Rounded.Event, { nav.go("practice/days") }) }
            item { Line("Something else", "Your own name, time and days", Icons.Rounded.Add, { nav.go("practice/new") }) }
        } else {
            item { Heading("Your times", "Add") { nav.go("practice/new") } }
            item { Tile(padding = 0.dp) { now.forEach { PracticeRow(it, days, today, week = true) } } }
            item { TextButton({ nav.go("practice/days") }) { Text("Pray for a number of days") } }
        }
        item { Heading("My prayers", "Write one") { nav.go("reflection/new-prayer") } }
        val own = list.filter { it.kind == "prayer" }
        if (own.isEmpty()) item { Line("Keep your own prayers here", "Write or paste the words you pray. You can open them at a prayer time.", Icons.AutoMirrored.Rounded.MenuBook, { nav.go("reflection/new-prayer") }) }
        items(own, { it.id }) { p -> Line(OwnPrayer.name(p.text), OwnPrayer.words(p.text).lineSequence().firstOrNull().orEmpty().take(90), Icons.AutoMirrored.Rounded.MenuBook, { nav.go("pray/own-${p.id}") }) }

        item { Heading("Reflection") }
        item { Tile(color = MaterialTheme.colorScheme.primaryContainer) {
            Text(ReflectionQuestions.of(today), style = MaterialTheme.typography.titleLarge)
            Button({ nav.go("reflection/new-reflection") }, Modifier.padding(top = 12.dp)) { Text("Write a thought") }
        } }
        item { Row(verticalAlignment = Alignment.CenterVertically) { Choices(kinds.keys.toList(), kind, { kinds.getValue(it) }, Modifier.weight(1f)) { kind = it }; FilledTonalIconButton({ nav.go("reflection/new-$kind") }) { Icon(Icons.Rounded.Add, "Write") } } }
        val shown = list.filter { it.kind == kind }
        if (shown.isEmpty()) item { Quiet(when (kind) { "gratitude" -> "What are you thankful for?"; "intention" -> "For whom or what do you hope or pray?"; else -> "A thought worth keeping." }, Modifier.padding(8.dp)) }
        items(shown, { it.id }) { r -> Tile(onClick = { nav.go("reflection/${r.id}") }) { Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(r.text, style = MaterialTheme.typography.bodyLarge, maxLines = 6, overflow = TextOverflow.Ellipsis); Quiet(r.createdAt.local().toLocalDate().short(today) + if (r.completedAt != null) ", fulfilled" else "") }
            if (r.kind == "intention") Tick(r.completedAt != null, "Fulfilled") { done -> actions.run { core.store.save(r.copy(completedAt = if (done) Instant.now() else null)) } } } } }
        if (over.isNotEmpty()) { item { Heading("Finished") }; item { Tile(padding = 0.dp) { over.forEach { p -> Row(Modifier.fillMaxWidth().clickable { nav.go("practice/${p.id}") }.padding(16.dp, 12.dp)) { Text(p.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge); Quiet("${many(days.count { it.practiceId == p.id }, "day")} prayed") } } } } }
    }
}
private val kinds = linkedMapOf("gratitude" to "Gratitude", "intention" to "Intentions", "reflection" to "Thoughts")

@Composable
fun PracticeRow(practice: Practice, days: List<PracticeDay>, today: LocalDate, week: Boolean = false) {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    val done = days.filter { it.practiceId == practice.id }.map { it.day }.toSet()
    Row(Modifier.fillMaxWidth().clickable { nav.go("pray/${practice.id}") }.padding(4.dp, 6.dp, 16.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (practice.isOn(today)) Tick(today in done, "Done today: ${practice.title}") { on -> actions.run { core.store.setDone(practice, today, on) } } else Spacer(Modifier.width(48.dp))
        Column(Modifier.weight(1f)) {
            Text(practice.title, style = MaterialTheme.typography.bodyLarge)
            val planned = if (practice.weekdays == Practices.EVERY_DAY) null else DayOfWeek.entries.filter { Practices.includes(it, practice.weekdays) }.joinToString(" ") { it.getDisplayName(TextStyle.SHORT, java.util.Locale.getDefault()) }
            val place = Practices.position(today, practice.weekdays, practice.firstDay, practice.lastDay)?.let { (n, all) -> "day $n of $all" } ?: practice.firstDay?.takeIf { it > today }?.let { "from ${it.inside(today)}" }
            val text = listOfNotNull(if (week) null else practice.time()?.short(), if (week) planned else null, place).joinToString(", ")
            if (text.isNotEmpty()) Quiet(text)
        }
        if (week) {
            // The last seven days, without scores and without counting what was missed.
            Row(Modifier.padding(end = 12.dp), Arrangement.spacedBy(4.dp)) { for (n in 6L downTo 0L) Box(Modifier.size(8.dp).background(if (today.minusDays(n) in done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)) }
            Text(practice.time()?.short() ?: "Any time", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** The quiet page for praying. It shows only the user's own words. */
@Composable
fun PrayPage(id: String) {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current; val today = today()
    val practices = remember { core.db.reflect().practices() }.seen(); val days = remember { core.db.reflect().days() }.seen(); val list = remember { core.db.reflect().reflections() }.seen()
    if (practices == null || days == null || list == null) { Frame("", true) {}; return }
    val practice = practices.firstOrNull { it.id == id }; val own = list.firstOrNull { it.id == (practice?.prayerId ?: id.removePrefix("own-")) && it.kind == "prayer" }
    if (practice == null && own == null) { Frame("Not found", true) { Box(Modifier.padding(it)) { Empty(Icons.Rounded.SearchOff, "This is no longer here", "It may have been deleted.") } }; return }
    val done = practice != null && days.any { it.practiceId == practice.id && it.day == today }
    Page(practice?.title ?: OwnPrayer.name(own!!.text), actions = { IconButton({ nav.go(if (practice != null) "practice/$id" else "reflection/${own!!.id}") }) { Icon(Icons.Rounded.Edit, "Edit") } },
        bottom = { if (practice != null && practice.isOn(today)) Surface(color = MaterialTheme.colorScheme.background) { Button({ actions.run({ if (!done) nav.back() }) { core.store.setDone(practice, today, !done) } },
            Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(16.dp, 8.dp, 16.dp, 12.dp).fillMaxWidth().height(54.dp)) { Text(if (done) "Done today. Tap to undo" else "Done", style = MaterialTheme.typography.titleMedium) } } }) {
        if (practice != null) item {
            val place = Practices.position(today, practice.weekdays, practice.firstDay, practice.lastDay)?.let { (n, all) -> "Day $n of $all" }
            Text(listOfNotNull(practice.time()?.short(), place).joinToString(", ").ifEmpty { "Any time today" }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        if (own != null) {
            if (practice != null) item { Text(OwnPrayer.name(own.text), style = MaterialTheme.typography.headlineSmall) }
            item { Text(OwnPrayer.words(own.text), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleLarge.copy(fontFamily = Serif, fontSize = 22.sp, lineHeight = 33.sp)) }
        } else item { Empty(Icons.Rounded.SelfImprovement, "Pray in your own way", "If you like, write the words you pray and open them here.", "Add my words") { nav.go("practice/$id") } }
        val hopes = list.filter { it.kind == "intention" && it.completedAt == null }
        if (hopes.isNotEmpty()) { item { Heading("Your intentions") }; items(hopes, { it.id }) { Tile(color = MaterialTheme.colorScheme.primaryContainer) { Text(it.text, style = MaterialTheme.typography.bodyLarge) } } }
    }
}

@Composable
fun PracticePage(id: String) = Loaded(id, load = { core -> when (id) {
    "new" -> Practice(title = ""); "week" -> Practice(title = "", weekdays = Practices.toggle(LocalDate.now().dayOfWeek, 0), reminderMinute = 9 * 60)
    "days" -> Practice(title = "", reminderMinute = 20 * 60, firstDay = LocalDate.now(), lastDay = LocalDate.now().plusDays(8))
    else -> core.db.reflect().allPractices().firstOrNull { it.id == id } } }) { p ->
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current; val ask = rememberNotificationRequest(); val isNew = id in listOf("new", "week", "days")
    val prayers = remember { core.db.reflect().reflections() }.seen().orEmpty().filter { it.kind == "prayer" }
    var title by rememberSaveable { mutableStateOf(p.title) }; var weekdays by rememberSaveable { mutableIntStateOf(p.weekdays) }; var minute by rememberSaveable { mutableStateOf(p.reminderMinute) }; var remind by rememberSaveable { mutableStateOf(p.remind) }
    var first by rememberSaveable { mutableStateOf(p.firstDay) }; var last by rememberSaveable { mutableStateOf(p.lastDay) }; var prayer by rememberSaveable { mutableStateOf(p.prayerId) }
    Form(if (isNew) "New prayer time" else "Prayer time", onSave = { if (minute != null && remind) ask(); actions.run(nav.back) { core.store.save(p.copy(title = title, weekdays = weekdays, reminderMinute = minute, remind = remind, firstDay = first, lastDay = last, prayerId = prayer)) } },
        onDelete = if (isNew) null else { { actions.run({ nav.back(); nav.back() }) { core.store.deletePractice(p.id) } } }, deleteText = "Delete this prayer time and its ticks?") {
        Input(title, { title = it }, "Name", hint = "For example: evening prayer")
        TimeInput("Time", minute?.let { LocalTime.of(it / 60, it % 60) }, none = "Any time") { minute = it?.let { t -> t.hour * 60 + t.minute } }
        if (minute != null) Toggle("Remind me", "At this time, on the chosen days", remind) { remind = it }
        Text("On these days", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        @OptIn(ExperimentalLayoutApi::class) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { DayOfWeek.entries.forEach { d -> FilterChip(Practices.includes(d, weekdays), { weekdays = Practices.toggle(d, weekdays) }, { Text(d.getDisplayName(TextStyle.SHORT, java.util.Locale.getDefault())) }) } }
        Toggle("Only for a number of days", "It ends by itself", last != null) { on -> first = if (on) first ?: LocalDate.now() else null; last = if (on) (first ?: LocalDate.now()).plusDays(8) else null }
        if (last != null) {
            DayInput("First day", first, required = true) { first = it; if (it != null && last!! < it) last = it }
            DayInput("Last day", last, required = true) { last = it }
            Choices(listOf(3, 9, 30, 40), first?.let { (java.time.temporal.ChronoUnit.DAYS.between(it, last) + 1).toInt() }, { "$it days" }) { last = (first ?: LocalDate.now()).plusDays(it - 1L) }
        }
        Text("Words to pray", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (prayers.isEmpty()) Line("Write the words you pray", "They stay on this phone", Icons.Rounded.Edit, { nav.go("reflection/new-prayer") })
        else Choices(listOf<String?>(null) + prayers.map { it.id }, prayer.takeIf { it == null || prayers.any { r -> r.id == it } }, { c -> prayers.firstOrNull { it.id == c }?.let { OwnPrayer.name(it.text) } ?: "None" }) { prayer = it }
    }
}

@Composable
fun ReflectionPage(id: String) = Loaded(id, load = { core -> if (id.startsWith("new-")) Reflection(kind = id.removePrefix("new-"), text = "") else core.db.reflect().allReflections().firstOrNull { it.id == id } }) { r ->
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current; val isNew = id.startsWith("new-")
    val delete: (() -> Unit)? = if (isNew) null else { { actions.run({ nav.back(); if (r.kind == "prayer") nav.back(); actions.undo("Deleted") { core.store.save(r) } }) { core.store.deleteReflection(r.id) } } }
    if (r.kind == "prayer") {
        var name by rememberSaveable { mutableStateOf(OwnPrayer.name(r.text)) }; var words by rememberSaveable { mutableStateOf(OwnPrayer.words(r.text)) }
        Form(if (isNew) "New prayer" else "My prayer", onSave = { actions.run(nav.back) {
            if (name.isBlank()) throw InputProblem("Please enter a name."); if (words.isBlank()) throw InputProblem("Please write the words of your prayer.")
            core.store.save(r.copy(text = OwnPrayer.join(name, words))) } }, onDelete = delete) {
            Input(name, { name = it }, "Name", hint = "For example: prayer for my family"); Input(words, { words = it }, "Words", lines = 10)
        }
    } else {
        var text by rememberSaveable { mutableStateOf(r.text) }; var kind by rememberSaveable { mutableStateOf(r.kind) }
        Form(kinds[kind] ?: "Thought", onSave = { actions.run(nav.back) { core.store.save(r.copy(text = text, kind = kind)) } }, onDelete = delete) {
            if (isNew && kind == "reflection") Text(ReflectionQuestions.of(LocalDate.now()), style = MaterialTheme.typography.titleLarge)
            Choices(kinds.keys.toList(), kind, { kinds.getValue(it) }) { kind = it }; Input(text, { text = it }, "Your words", lines = 6)
        }
    }
}
