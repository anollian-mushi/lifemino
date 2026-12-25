package com.anodomino.lifemino.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import java.time.*
import java.time.temporal.ChronoUnit

fun greeting(hour: Int, name: String): String {
    val words = when (hour) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" }
    return if (name.isBlank()) words else "$words, $name"
}

@Composable
fun TodayPage() {
    val core = LocalCore.current
    val nav = LocalNav.current
    val settings = LocalSettings.current
    val today = today()
    val zone = ZoneId.systemDefault()
    val tasks = remember { core.db.plan().tasks() }.seen()
    val activities = remember { core.db.plan().activities() }.seen()
    val entries = remember { core.db.diary().entries() }.seen()
    val media = remember { core.db.diary().media() }.seen()
    val transactions = remember { core.db.money().transactions() }.seen()
    val cards = remember { core.db.learn().cards() }.seen()
    val practices = remember { core.db.reflect().practices() }.seen()
    val practiceDays = remember { core.db.reflect().days() }.seen()
    val diaryOpen = remember { core.lock.open }.seen()
    val question by produceState("", today, tasks, activities) { value = DiaryQuestions.of(today, core.store.factsOf(today)) }

    Page(greeting(LocalTime.now().hour, settings.name), back = false, actions = { IconButton({ nav.go("settings") }) { Icon(Icons.Rounded.Settings, "Settings") } }, top = { if (tasks != null) DayDomino(today, tasks.count { !it.done && it.dueDay != null && it.dueDay <= today }, tasks.count { it.completedAt?.local()?.toLocalDate() == today }) }) {
        // Everything above the tasks must be there from the start. A part that arrives later would stay hidden above the first one shown.
        if (tasks == null || activities == null || entries == null || settings.showReflect && (practices == null || practiceDays == null)) return@Page
        val open = tasks.filter { !it.done && it.dueDay != null && it.dueDay <= today }.sortedWith(taskOrder)
        val plans = activities.filter { Planner.occurs(it.startAt, it.endAt, today, zone) }

        if (settings.showReflect && practices != null && practiceDays != null) item("prayer") { PrayerToday(practices.filter { it.lastDay == null || it.lastDay >= today }, practiceDays, today) }

        item("tasks-head") { In(Section.PLAN) { Heading("Tasks", "Add") { nav.go("task/new") } } }
        if (open.isEmpty()) item("tasks-none") { In(Section.PLAN) { Line("Your list for today is clear", "Add something, or enjoy the space.", Icons.Rounded.WbSunny, { nav.go("task/new") }) } }
        else item("tasks") { In(Section.PLAN) { Tile(padding = 0.dp) { open.take(6).forEachIndexed { i, task -> if (i > 0) HorizontalDivider(Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f)); TaskRow(task, today) } } } }
        if (open.size > 6) item("tasks-more") { TextButton({ nav.go("plan") }) { Text("${open.size - 6} more") } }

        if (plans.isNotEmpty()) {
            item("plan-head") { In(Section.PLAN) { Heading("Plan", "Open") { nav.go("plan") } } }
            item("plan") { In(Section.PLAN) { Tile(padding = 0.dp) { plans.forEach { ActivityRow(it) } } } }
        }

        item("quote") { Column(Modifier.padding(top = 8.dp)) { QuoteToday(today) } }

        item("diary-head") { In(Section.DIARY) { Heading("Diary", "Open") { nav.go("diary") } } }
        val written = entries.count { it.day == today }
        item("diary") { In(Section.DIARY) {
            Tile(color = MaterialTheme.colorScheme.tertiaryContainer) {
                Text(if (written > 0) "You kept something today" else question, style = MaterialTheme.typography.titleLarge)
                Text(if (written > 0) "Add another moment if you like." else "One line, one photo or a voice note is enough.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
                    Button({ nav.go("write") }, colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.onTertiaryContainer, MaterialTheme.colorScheme.tertiaryContainer)) { Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Write") }
                }
            }
        } }
        val memory = if (diaryOpen == true) Memories.of(today, entries.map { it.day }).firstOrNull() else null
        if (memory != null) item("memory") { In(Section.DIARY) {
            val entry = entries.first { it.day == memory.day }
            val picture = media.orEmpty().firstOrNull { it.ownerId == entry.id && it.type != Media.AUDIO }
            Tile(onClick = { nav.go("entry/${entry.id}") }) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    DateTile(entry.day)
                    Column(Modifier.weight(1f)) {
                        Text(memory.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.tertiary)
                        Text(entry.text.ifEmpty { "A moment without words" }, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    if (picture != null) Picture(picture, Modifier.size(64.dp))
                }
            }
        } }

        if (settings.showMoney && !transactions.isNullOrEmpty()) item("money") { In(Section.MONEY) {
            val report = MoneyReport(transactions.map { it.entry() }, settings.currency, today.withDayOfMonth(1)..today)
            Column {
                Heading("Money this month", "Open") { nav.go("money") }
                Tile(onClick = { nav.go("money") }) { Row { Figure("In", report.income, settings.currency, Modifier.weight(1f), MaterialTheme.colorScheme.incoming); Figure("Out", report.expenses, settings.currency, Modifier.weight(1f)) } }
            }
        } }

        val ready = cards.orEmpty().count { it.dueDay != null && it.dueDay <= today }
        if (settings.showLearn && ready > 0) item("cards") { In(Section.LEARN) { Column { Heading("Learning"); Line(many(ready, "card is", "cards are") + " ready to review", "A few minutes keep them fresh.", Icons.Rounded.Style, { nav.go("cards") }) } } }

        val last = core.local.lastBackup
        val hasMuch = tasks.size + entries.size + transactions.orEmpty().size >= 15
        if (hasMuch && (last == null || ChronoUnit.DAYS.between(last, Instant.now()) > 30)) item("backup") {
            Line(if (last == null) "Your data exists only on this phone" else "Your last backup is more than a month old", "Make a backup when you have a minute.", Icons.Rounded.Backup, { nav.go("backup") })
        }
    }
}

/** The day as one domino: the date on one half, a dot for each task on the other. */
@Composable
private fun DayDomino(today: LocalDate, open: Int, finished: Int) {
    val total = open + finished
    Surface(Modifier.padding(16.dp, 2.dp, 16.dp, 18.dp).fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = Ink, contentColor = Color.White) {
        Row(Modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(20.dp, 14.dp)) {
                Text(today.dayOfMonth.toString(), style = MaterialTheme.typography.displaySmall.copy(fontSize = 54.sp, lineHeight = 54.sp))
                Text(today.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, MMMM")), style = MaterialTheme.typography.titleSmall)
            }
            Box(Modifier.padding(vertical = 16.dp).width(2.dp).fillMaxHeight().background(Color.White.copy(alpha = .3f)))
            Column(Modifier.weight(1f).padding(14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                if (total in 1..9) Face(total, Sun, size = 62.dp, filled = finished) else if (total > 9) Text("$finished/$total", style = MaterialTheme.typography.headlineLarge, color = Sun)
                Text(if (total == 0) "No task is due today" else if (open == 0) "All tasks are done" else "$finished of $total done", style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
            }
        }
    }
}
