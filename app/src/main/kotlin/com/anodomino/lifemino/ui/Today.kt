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
import androidx.compose.ui.unit.dp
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

    Page(greeting(LocalTime.now().hour, settings.name), back = false, actions = { IconButton({ nav.go("settings") }) { Icon(Icons.Rounded.Settings, "Settings") } }) {
        if (tasks == null || activities == null || entries == null) return@Page
        val open = tasks.filter { !it.done && it.dueDay != null && it.dueDay <= today }.sortedWith(taskOrder)
        val finished = tasks.count { it.completedAt?.local()?.toLocalDate() == today }
        val plans = activities.filter { Planner.occurs(it.startAt, it.endAt, today, zone) }

        item("head") {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.hero, contentColor = Color.White) {
                Row(Modifier.fillMaxWidth().padding(18.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
                    DateTile(today, highlighted = true, large = true)
                    Column(Modifier.weight(1f)) {
                        Text(today.format(java.time.format.DateTimeFormatter.ofPattern("EEEE")), style = MaterialTheme.typography.headlineSmall)
                        val total = open.size + finished
                        Text(if (total == 0) "Nothing is due today" else if (open.isEmpty()) "Everything is done" else "$finished of $total done", style = MaterialTheme.typography.bodyLarge, color = Color(0xFFCFCBEF))
                        if (total in 1..12) Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(5.dp)) {
                            repeat(total) { Box(Modifier.size(10.dp).background(if (it < finished) Orange else Color(0xFF4A42A0), androidx.compose.foundation.shape.CircleShape)) }
                        } else if (total > 12) Bar(finished.toFloat() / total, Modifier.padding(top = 10.dp))
                    }
                }
            }
        }

        item("tasks-head") { Heading("Tasks", "Add") { nav.go("task/new") } }
        if (open.isEmpty()) item("tasks-none") { Line("Your list for today is clear", "Add something, or enjoy the space.", Icons.Rounded.WbSunny, { nav.go("task/new") }) }
        else item("tasks") { Tile(padding = 0.dp) { open.take(6).forEachIndexed { i, task -> if (i > 0) HorizontalDivider(Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f)); TaskRow(task, today) } } }
        if (open.size > 6) item("tasks-more") { TextButton({ nav.go("plan") }) { Text("${open.size - 6} more") } }

        if (plans.isNotEmpty()) {
            item("plan-head") { Heading("Plan", "Open") { nav.go("plan") } }
            item("plan") { Tile(padding = 0.dp) { plans.forEach { ActivityRow(it) } } }
        }

        item("diary-head") { Heading("Diary", "Open") { nav.go("diary") } }
        val written = entries.count { it.day == today }
        item("diary") {
            Tile(color = MaterialTheme.colorScheme.tertiaryContainer) {
                Text(if (written > 0) "You kept something today" else question, style = MaterialTheme.typography.titleLarge)
                Text(if (written > 0) "Add another moment if you like." else "One line, one photo or a voice note is enough.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
                    Button({ nav.go("write") }, colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.onTertiaryContainer, MaterialTheme.colorScheme.tertiaryContainer)) { Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Write") }
                }
            }
        }
        val memory = if (diaryOpen == true) Memories.of(today, entries.map { it.day }).firstOrNull() else null
        if (memory != null) item("memory") {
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
        }

        if (settings.showReflect && practices != null && practiceDays != null) {
            val due = practices.filter { Practices.includes(today.dayOfWeek, it.weekdays) }
            if (due.isNotEmpty()) {
                item("practice-head") { Heading("Practices", "Open") { nav.go("reflect") } }
                item("practices") { Tile(padding = 0.dp) { due.forEach { PracticeRow(it, practiceDays, today) } } }
            }
        }

        if (settings.showMoney && !transactions.isNullOrEmpty()) item("money") {
            val report = MoneyReport(transactions.map { it.entry() }, settings.currency, today.withDayOfMonth(1)..today)
            Column {
                Heading("Money this month", "Open") { nav.go("money") }
                Tile(onClick = { nav.go("money") }) { Row { Figure("In", report.income, settings.currency, Modifier.weight(1f), MaterialTheme.colorScheme.incoming); Figure("Out", report.expenses, settings.currency, Modifier.weight(1f)) } }
            }
        }

        val ready = cards.orEmpty().count { it.dueDay != null && it.dueDay <= today }
        if (settings.showLearn && ready > 0) item("cards") { Column { Heading("Learning"); Line(many(ready, "card is", "cards are") + " ready to review", "A few minutes keep them fresh.", Icons.Rounded.Style, { nav.go("cards") }) } }

        item("quote") {
            val quote = Quote.ofTheDay(if (settings.showReflect && settings.scripture) Quote.scripture else Quote.everyday, today)
            Column(Modifier.fillMaxWidth().padding(12.dp, 20.dp, 12.dp, 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("“${quote.text}”", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onBackground)
                Quiet(quote.source, Modifier.padding(top = 6.dp))
            }
        }
        val last = core.local.lastBackup
        val hasMuch = tasks.size + entries.size + transactions.orEmpty().size >= 15
        if (hasMuch && (last == null || ChronoUnit.DAYS.between(last, Instant.now()) > 30)) item("backup") {
            Line(if (last == null) "Your data exists only on this phone" else "Your last backup is more than a month old", "Make a backup when you have a minute.", Icons.Rounded.Backup, { nav.go("backup") })
        }
    }
}
