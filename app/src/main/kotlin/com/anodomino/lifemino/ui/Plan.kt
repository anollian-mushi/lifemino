@file:OptIn(ExperimentalMaterial3Api::class)

package com.anodomino.lifemino.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import java.time.*
import java.time.format.*
import java.time.temporal.WeekFields
import java.util.Locale

/** Earliest day first, undated last, then the more important, then the older. */
val taskOrder = compareBy<Task> { it.dueDay ?: LocalDate.MAX }.thenByDescending { it.priority }.thenBy { it.createdAt }

@Composable
fun TaskRow(task: Task, today: LocalDate) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val actions = LocalActions.current
    Row(Modifier.fillMaxWidth().clickable { nav.go("task/${task.id}") }.padding(4.dp, 4.dp, 16.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Tick(task.done, "Done: ${task.title}") { done -> actions.run { core.store.setDone(task.id, done) } }
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(task.title, style = MaterialTheme.typography.bodyLarge, textDecoration = if (task.done) TextDecoration.LineThrough else null, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (task.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            val late = !task.done && task.dueDay != null && task.dueDay < today
            val parts = listOfNotNull(task.dueDay?.takeIf { it != today }?.short(today), task.reminderAt?.local()?.toLocalTime()?.short(), Recurrence.parse(task.recurrence)?.title, task.category.ifEmpty { null })
            if (parts.isNotEmpty()) Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = if (late) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (task.priority == 2 && !task.done) Icon(Icons.Rounded.PriorityHigh, "High priority", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.tertiary)
    }
}

@Composable
fun ActivityRow(activity: Activity) {
    val core = LocalCore.current
    val nav = LocalNav.current
    val actions = LocalActions.current
    Row(Modifier.fillMaxWidth().clickable { nav.go("activity/${activity.id}") }.padding(16.dp, 6.dp, 4.dp, 6.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        val start = activity.startAt.local(); val end = activity.endAt.local()
        Column(Modifier.widthIn(min = 68.dp)) { Text(start.toLocalTime().short(), style = MaterialTheme.typography.titleSmall); Quiet(end.toLocalTime().short()) }
        Box(Modifier.width(4.dp).fillMaxHeight().clip(CircleShapeSmall).background(if (activity.completedAt != null) Orange else MaterialTheme.colorScheme.primary))
        Column(Modifier.weight(1f)) {
            Text(activity.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Quiet(listOfNotNull(Duration.between(activity.startAt, activity.endAt).text(), activity.category.ifEmpty { null }).joinToString(" · "))
        }
        Tick(activity.completedAt != null, "Done: ${activity.title}") { done -> actions.run { core.store.setDone(activity, done) } }
    }
}
private val CircleShapeSmall = androidx.compose.foundation.shape.RoundedCornerShape(2.dp)

private enum class PlanTab(val title: String) { TASKS("Tasks"), DAY("Day"), GOALS("Goals") }
private enum class TaskView(val title: String) { OPEN("To do"), TODAY("Today"), COMING("Coming"), UNDATED("No date"), DONE("Done") }

@Composable
fun PlanPage() {
    val core = LocalCore.current
    val nav = LocalNav.current
    var tab by rememberSaveable { mutableStateOf(PlanTab.TASKS) }
    var view by rememberSaveable { mutableStateOf(TaskView.OPEN) }
    var search by rememberSaveable { mutableStateOf<String?>(null) }
    var day by rememberSaveable { mutableStateOf(LocalDate.now()) }
    val today = today()
    val tasks = remember { core.db.plan().tasks() }.seen()
    val activities = remember { core.db.plan().activities() }.seen()
    val goals = remember { core.db.plan().goals() }.seen()
    val milestones = remember { core.db.plan().milestones() }.seen()

    Page("Plan", back = false, addText = when (tab) { PlanTab.TASKS -> "Task"; PlanTab.DAY -> "Activity"; PlanTab.GOALS -> "Goal" },
        add = { nav.go(when (tab) { PlanTab.TASKS -> "task/new"; PlanTab.DAY -> "activity/$day"; PlanTab.GOALS -> "goal-edit/new" }) },
        actions = { if (tab == PlanTab.TASKS) IconButton({ search = if (search == null) "" else null }) { Icon(if (search == null) Icons.Rounded.Search else Icons.Rounded.SearchOff, if (search == null) "Search" else "Close search") } },
        under = { Tabs(PlanTab.entries, tab, { it.title }) { tab = it } }) {
        when (tab) {
            PlanTab.TASKS -> {
                if (search != null) item { Input(search!!, { search = it }, "Search tasks") }
                item { Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { TaskView.entries.forEach { FilterChip(it == view, { view = it }, { Text(it.title) }) } } }
                val list = tasks ?: return@Page
                val shown = list.filter { t ->
                    TextSearch.matches(search.orEmpty(), t.title, t.notes, t.category) && when (view) {
                        TaskView.OPEN -> !t.done; TaskView.TODAY -> !t.done && t.dueDay != null && t.dueDay <= today; TaskView.COMING -> !t.done && t.dueDay != null && t.dueDay > today
                        TaskView.UNDATED -> !t.done && t.dueDay == null; TaskView.DONE -> t.done
                    }
                }
                if (shown.isEmpty()) item {
                    if (list.isEmpty()) Empty(Icons.Rounded.TaskAlt, "A fresh start", "Write down the first thing on your mind. You can add a day, a reminder or a repetition.", "Add a task") { nav.go("task/new") }
                    else Empty(Icons.Rounded.TaskAlt, "Nothing here", if (search.isNullOrBlank()) "There are no tasks in this list." else "No task contains these words.")
                } else if (view == TaskView.DONE) shown.sortedByDescending { it.completedAt }.take(300).let { done -> item { Tile(padding = 0.dp) { done.forEach { TaskRow(it, today) } } } }
                else shown.sortedWith(taskOrder).groupBy { t -> when { t.dueDay == null -> "No date"; t.dueDay < today -> "Earlier"; t.dueDay == today -> "Today"; t.dueDay <= today.plusDays(7) -> "Next seven days"; else -> "Later" } }.forEach { (name, group) ->
                    item(name) { Heading(name) }
                    item("$name-list") { Tile(padding = 0.dp) { group.forEach { TaskRow(it, today) } } }
                }
            }
            PlanTab.DAY -> {
                item { WeekStrip(day, today, activities.orEmpty().map { it.startAt.local().toLocalDate() }.toSet() + tasks.orEmpty().filter { !it.done }.mapNotNull { it.dueDay }) { day = it } }
                val plans = activities?.filter { Planner.occurs(it.startAt, it.endAt, day, ZoneId.systemDefault()) } ?: return@Page
                val due = tasks.orEmpty().filter { it.dueDay == day }.sortedWith(taskOrder)
                val planned = Planner.plannedTime(plans.map { it.startAt to it.endAt }, day, ZoneId.systemDefault())
                item { Heading(day.short(today).let { if (day in today.minusDays(1)..today.plusDays(1)) it + ", " + day.format(DateTimeFormatter.ofPattern("d MMMM")) else day.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")) }); if (!planned.isZero) Quiet("${planned.text()} planned") }
                if (plans.isEmpty() && due.isEmpty()) item { Empty(Icons.Rounded.EventAvailable, "An open day", "Plan a block of time, or leave it free on purpose.", "Plan something") { nav.go("activity/$day") } }
                if (plans.isNotEmpty()) item { Tile(padding = 0.dp) { plans.forEach { ActivityRow(it) } } }
                if (due.isNotEmpty()) { item { Heading("Due this day") }; item { Tile(padding = 0.dp) { due.forEach { TaskRow(it, today) } } } }
            }
            PlanTab.GOALS -> {
                val list = goals ?: return@Page
                if (list.isEmpty()) item { Empty(Icons.Rounded.Flag, "Where would you like to go?", "Set a goal and break it into small steps.", "Set a goal") { nav.go("goal-edit/new") } }
                items(list, { it.id }) { goal ->
                    val steps = milestones.orEmpty().filter { it.goalId == goal.id }
                    val done = steps.count { it.completedAt != null }
                    Tile(onClick = { nav.go("goal/${goal.id}") }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(goal.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            if (goal.completedAt != null) Icon(Icons.Rounded.EmojiEvents, "Reached", tint = Orange)
                        }
                        val parts = listOfNotNull(if (goal.completedAt != null) "Reached ${goal.completedAt.local().toLocalDate().inside(today)}" else goal.targetDay?.let { "By ${it.inside(today)}" }, goal.category.ifEmpty { null }, if (steps.isNotEmpty()) "$done of ${many(steps.size, "step")}" else null)
                        if (parts.isNotEmpty()) Quiet(parts.joinToString(" · "))
                        if (steps.size in 1..14) Pips(done, steps.size, Modifier.padding(top = 10.dp)) else if (steps.isNotEmpty()) Bar(done.toFloat() / steps.size, Modifier.padding(top = 10.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekStrip(day: LocalDate, today: LocalDate, marked: Set<LocalDate>, onSelect: (LocalDate) -> Unit) = Tile(padding = 8.dp) {
    val first = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    val week = Planner.week(day, first)
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ onSelect(day.minusWeeks(1)) }) { Icon(Icons.Rounded.ChevronLeft, "Week before") }
        Text(week.first().format(DateTimeFormatter.ofPattern("d MMM")) + " – " + week.last().format(DateTimeFormatter.ofPattern("d MMM")), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        if (day != today) TextButton({ onSelect(today) }) { Text("Today") }
        IconButton({ onSelect(day.plusWeeks(1)) }) { Icon(Icons.Rounded.ChevronRight, "Week after") }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        for (d in week) {
            val chosen = d == day
            Column(Modifier.weight(1f).clip(MaterialTheme.shapes.small).background(if (chosen) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent)
                .clickable { onSelect(d) }.semantics(mergeDescendants = true) { contentDescription = d.long(); selected = chosen }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val color = if (chosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                Text(d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelMedium, color = color.copy(alpha = .8f))
                Text(d.dayOfMonth.toString(), style = MaterialTheme.typography.titleMedium, color = color, fontWeight = if (d == today) FontWeight.Bold else null)
                Box(Modifier.padding(top = 3.dp).size(6.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (d in marked) Orange else androidx.compose.ui.graphics.Color.Transparent))
            }
        }
    }
}

@Composable
fun rememberCategories(): List<String> {
    val core = LocalCore.current
    return produceState(emptyList<String>()) {
        val plan = core.db.plan()
        val used = plan.allTasks().map { it.category } + plan.allActivities().map { it.category } + plan.allGoals().map { it.category }
        value = (used.filter { it.isNotBlank() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key } + listOf("Home", "Work", "Family", "Health", "Study")).distinct()
    }.value
}

@Composable
fun RecurrenceInput(rule: Recurrence?, always: Boolean = false, onChange: (Recurrence?) -> Unit) = Column {
    Text("Repeat", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Choices((if (always) emptyList() else listOf(null)) + Recurrence.Frequency.entries, rule?.frequency, { it?.let { f -> f.unit.replaceFirstChar { c -> c.uppercase() } } ?: "Never" }) { onChange(it?.let { f -> Recurrence(f, rule?.interval ?: 1) }) }
    if (rule != null) Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ onChange(rule.copy(interval = rule.interval - 1)) }, enabled = rule.interval > 1) { Icon(Icons.Rounded.Remove, "Less often") }
        Text(rule.copy(anchorDay = null).title, style = MaterialTheme.typography.bodyLarge)
        IconButton({ onChange(rule.copy(interval = rule.interval + 1)) }, enabled = rule.interval < 30) { Icon(Icons.Rounded.Add, "More rarely") }
    }
}

@Composable
fun TaskPage(id: String) = Loaded(id, load = { core -> if (id == "new") Task(title = "", dueDay = LocalDate.now()) else core.db.plan().task(id) }) { task ->
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    var title by rememberSaveable { mutableStateOf(task.title) }
    var notes by rememberSaveable { mutableStateOf(task.notes) }
    var category by rememberSaveable { mutableStateOf(task.category) }
    var priority by rememberSaveable { mutableIntStateOf(task.priority) }
    var due by rememberSaveable { mutableStateOf(task.dueDay) }
    var remindDay by rememberSaveable { mutableStateOf(task.reminderAt?.local()?.toLocalDate()) }
    var remindTime by rememberSaveable { mutableStateOf(task.reminderAt?.local()?.toLocalTime()) }
    var rule by rememberSaveable { mutableStateOf(task.recurrence) }
    val askNotifications = rememberNotificationRequest()
    Form(if (id == "new") "New task" else "Task", onSave = {
        actions.run(nav.back) {
            val reminder = remindTime?.let { (remindDay ?: due ?: LocalDate.now()).atTime(it).moment() }
            if (reminder != null && reminder != task.reminderAt && reminder < Instant.now()) throw InputProblem("The reminder is set for a time that has passed.")
            core.store.save(task.copy(title = title, notes = notes, category = category, priority = priority, dueDay = due, reminderAt = reminder, recurrence = rule))
        }
    }, onDelete = if (id == "new") null else { { actions.run({ nav.back(); actions.undo("Task deleted") { core.store.save(task) } }) { core.store.deleteTask(task.id) } } }, deleteText = "Delete this task?") {
        Input(title, { title = it }, "What needs to be done?", lines = 1)
        DayInput("Due", due, none = "Any day") { due = it }
        TimeInput("Reminder", remindTime, none = "No reminder") { remindTime = it; if (it != null) askNotifications() }
        if (remindTime != null) DayInput("Remind me on", remindDay ?: due ?: LocalDate.now(), required = true) { remindDay = it }
        if (due != null) RecurrenceInput(Recurrence.parse(rule)) { rule = it?.stored }
        Column { Text("Priority", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); Choices(Priority.entries, Priority.of(priority), { it.title }) { priority = it.code } }
        CategoryInput(category, { category = it }, rememberCategories())
        Input(notes, { notes = it }, "Notes", lines = 3)
    }
}

@Composable
fun ActivityPage(id: String) = Loaded(id, load = { core ->
    val day = runCatching { LocalDate.parse(id) }.getOrNull()
    if (day != null) { val start = day.atTime((LocalTime.now().hour + 1).coerceAtMost(22), 0); Activity(title = "", startAt = start.moment(), endAt = start.plusHours(1).moment()) } else core.db.plan().activity(id)
}) { activity ->
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    val isNew = activity.title.isEmpty()
    var title by rememberSaveable { mutableStateOf(activity.title) }
    var notes by rememberSaveable { mutableStateOf(activity.notes) }
    var category by rememberSaveable { mutableStateOf(activity.category) }
    var day by rememberSaveable { mutableStateOf(activity.startAt.local().toLocalDate()) }
    var from by rememberSaveable { mutableStateOf(activity.startAt.local().toLocalTime()) }
    var to by rememberSaveable { mutableStateOf(activity.endAt.local().toLocalTime()) }
    var reminder by rememberSaveable { mutableStateOf(activity.reminderMinutes) }
    val askNotifications = rememberNotificationRequest()
    Form(if (isNew) "New activity" else "Activity", onSave = {
        actions.run(nav.back) {
            // An end before the start means after midnight.
            val end = if (to < from) day.plusDays(1).atTime(to) else day.atTime(to)
            core.store.save(activity.copy(title = title, notes = notes, category = category, startAt = day.atTime(from).moment(), endAt = end.moment(), reminderMinutes = reminder))
        }
    }, onDelete = if (isNew) null else { { actions.run({ nav.back(); actions.undo("Activity deleted") { core.store.save(activity) } }) { core.store.deleteActivity(activity.id) } } }, deleteText = "Delete this activity?") {
        Input(title, { title = it }, "What are you planning?")
        DayInput("Day", day, required = true) { day = it!! }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) { TimeInput("From", from, required = true) { t -> val length = Duration.between(from, to); from = t!!; to = t.plus(length) } }
            Box(Modifier.weight(1f)) { TimeInput("To", to, required = true) { to = it!! } }
        }
        if (to < from) Quiet("Ends the next day")
        Column { Text("Reminder", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Choices(listOf(null, 0, 5, 10, 30, 60), reminder, { when (it) { null -> "None"; 0 -> "At the start"; 60 -> "1 hour before"; else -> "$it min before" } }) { reminder = it; if (it != null) askNotifications() } }
        CategoryInput(category, { category = it }, rememberCategories())
        Input(notes, { notes = it }, "Notes", lines = 3)
    }
}

@Composable
fun GoalPage(id: String) {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    val goals = remember { core.db.plan().goals() }.seen() ?: return
    val steps = remember { core.db.plan().milestones() }.seen()?.filter { it.goalId == id } ?: return
    val goal = goals.firstOrNull { it.id == id }
    var step by rememberSaveable { mutableStateOf("") }
    Page("Goal", actions = { if (goal != null) IconButton({ nav.go("goal-edit/$id") }) { Icon(Icons.Rounded.Edit, "Edit") } }) {
        if (goal == null) { item { Empty(Icons.Rounded.SearchOff, "This goal is no longer here", "It may have been deleted.") }; return@Page }
        item {
            Text(goal.title, style = MaterialTheme.typography.headlineMedium)
            val parts = listOfNotNull(goal.targetDay?.let { "By ${it.inside()}" }, goal.category.ifEmpty { null })
            if (parts.isNotEmpty()) Quiet(parts.joinToString(" · "), Modifier.padding(top = 4.dp))
            if (goal.notes.isNotEmpty()) Text(goal.notes, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyLarge)
            if (steps.isNotEmpty()) Bar(Planner.progress(steps.count { it.completedAt != null }, steps.size, goal.completedAt != null), Modifier.padding(top = 16.dp))
        }
        item { Heading("Steps") }
        if (steps.isNotEmpty()) item {
            Tile(padding = 0.dp) {
                steps.forEach { s ->
                    Row(Modifier.fillMaxWidth().padding(4.dp, 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Tick(s.completedAt != null, "Done: ${s.title}") { done -> actions.run { core.store.save(s.copy(completedAt = if (done) Instant.now() else null)) } }
                        Text(s.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        IconButton({ actions.run({ actions.undo("Step deleted") { core.store.save(s) } }) { core.store.deleteMilestone(s.id) } }) { Icon(Icons.Rounded.Close, "Delete step ${s.title}", tint = MaterialTheme.colorScheme.outline) }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Input(step, { step = it }, "Next step", Modifier.weight(1f))
                FilledIconButton({ actions.run({ step = "" }) { core.store.save(Milestone(goalId = id, title = step, position = (steps.maxOfOrNull { it.position } ?: -1) + 1)) } }, Modifier.size(52.dp)) { Icon(Icons.Rounded.Add, "Add step") }
            }
        }
        item {
            if (goal.completedAt == null) Button({ actions.run({ actions.say("Well done! You reached your goal.") }) { core.store.save(goal.copy(completedAt = Instant.now())) } }, Modifier.fillMaxWidth().padding(top = 12.dp)) { Icon(Icons.Rounded.EmojiEvents, null); Spacer(Modifier.width(8.dp)); Text("I reached this goal") }
            else OutlinedButton({ actions.run { core.store.save(goal.copy(completedAt = null)) } }, Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Open it again") }
        }
    }
}

@Composable
fun GoalEditPage(id: String) = Loaded(id, load = { core -> if (id == "new") Goal(title = "") else core.db.plan().goal(id) }) { goal ->
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    var title by rememberSaveable { mutableStateOf(goal.title) }
    var notes by rememberSaveable { mutableStateOf(goal.notes) }
    var category by rememberSaveable { mutableStateOf(goal.category) }
    var target by rememberSaveable { mutableStateOf(goal.targetDay) }
    var remind by rememberSaveable { mutableStateOf(goal.remind) }
    Form(if (id == "new") "New goal" else "Edit goal", onSave = { actions.run({ nav.back(); if (id == "new") nav.go("goal/${goal.id}") }) { core.store.save(goal.copy(title = title, notes = notes, category = category, targetDay = target, remind = remind)) } },
        onDelete = if (id == "new") null else { { actions.run({ nav.back(); nav.back() }) { core.store.deleteGoal(goal.id) } } }, deleteText = "Delete this goal and its steps?") {
        Input(title, { title = it }, "What would you like to reach?")
        DayInput("By", target, none = "No date") { target = it }
        if (target != null) Toggle("Remind me on that day", null, remind) { remind = it }
        CategoryInput(category, { category = it }, rememberCategories())
        Input(notes, { notes = it }, "Why it matters to you", lines = 3)
    }
}
