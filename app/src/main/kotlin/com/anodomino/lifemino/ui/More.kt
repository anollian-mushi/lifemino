package com.anodomino.lifemino.ui

import android.appwidget.AppWidgetManager
import android.content.*
import android.net.Uri
import android.provider.Settings as Android
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.anodomino.lifemino.*
import com.anodomino.lifemino.R
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import com.anodomino.lifemino.widget.*
import com.anodomino.lifemino.work.*
import java.time.*
import java.time.format.TextStyle

@Composable
fun MorePage() {
    val nav = LocalNav.current; val s = LocalSettings.current
    Page("More", back = false) {
        if (s.showLearn) item { Line("Learn", "Notes, flashcards, quizzes and packs", Icons.Rounded.School, { nav.go("learn") }) }
        if (s.showFilms) item { Line("Films", "What to watch, and what you thought of it", Icons.Rounded.Movie, { nav.go("films") }) }
        if (s.showReflect) item { Line("Reflect", "Practices, prayer and gratitude", Icons.Rounded.SelfImprovement, { nav.go("reflect") }) }
        item { Heading("Lifemino") }
        item { Line("Backup", "Keep a copy of everything", Icons.Rounded.Backup, { nav.go("backup") }) }
        item { Line("Widgets", "Lifemino on your home screen", Icons.Rounded.Widgets, { nav.go("widgets") }) }
        item { Line("Settings", null, Icons.Rounded.Settings, { nav.go("settings") }) }
        item { Line("Privacy", "Everything stays on this phone", Icons.Rounded.Shield, { nav.go("privacy") }) }
        item { Line("About", "Version ${BuildConfig.VERSION_NAME}", Icons.Rounded.Info, { nav.go("about") }) }
    }
}

@Composable
fun Welcome() {
    val core = LocalCore.current; val actions = LocalActions.current; val settings = LocalSettings.current
    var name by rememberSaveable { mutableStateOf("") }; var currency by rememberSaveable { mutableStateOf(settings.currency) }; var money by rememberSaveable { mutableStateOf(true) }; var learn by rememberSaveable { mutableStateOf(true) }; var films by rememberSaveable { mutableStateOf(true) }; var reflect by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp, 24.dp), Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) { DateTile(LocalDate.now(), highlighted = true, large = true); Text("Welcome to Lifemino", style = MaterialTheme.typography.displaySmall) }
        Text("Your days, your plans and your memories in one place. Everything stays on this phone, without an account.", style = MaterialTheme.typography.bodyLarge)
        Input(name, { name = it }, "What should I call you?", hint = "You can leave this empty")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Text("Your currency", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge); CurrencyInput(currency, { currency = it }) }
        Text("What would you like to use?", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium)
        Quiet("Tasks, planner and diary are always there. You can change the rest at any time.")
        Toggle("Money", "Income, expenses, budgets and savings", money) { money = it }; Toggle("Learning", "Notes, flashcards and quizzes", learn) { learn = it }; Toggle("Films", "What to watch and what you thought", films) { films = it }; Toggle("Reflection and prayer", "Practices, gratitude and intentions", reflect) { reflect = it }
        Button({ actions.run { fun flag(on: Boolean) = if (on) "1" else "0"
            core.store.set("name", name.trim().take(40)); core.store.set("currency", currency); core.store.set("money", flag(money)); core.store.set("learn", flag(learn)); core.store.set("films", flag(films)); core.store.set("reflect", flag(reflect)); core.store.set("onboarded", "1") } }, Modifier.fillMaxWidth().height(54.dp)) { Text("Begin", style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
fun SettingsPage() {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current; val s = LocalSettings.current; val context = LocalContext.current
    fun set(name: String, value: String?) = actions.run { core.store.set(name, value) }
    fun flag(name: String): (Boolean) -> Unit = { set(name, if (it) "1" else "0") }
    fun minute(m: Int?) = m?.let { LocalTime.of(it / 60, it % 60) }
    val locked = core.lock.enabled.seen() ?: false
    val ask = rememberNotificationRequest()
    var name by rememberSaveable { mutableStateOf(s.name) }; var memory by remember { mutableStateOf(core.local.memoryOnWidget) }
    Page("Settings") {
        item { Input(name, { name = it; set("name", it.trim().take(40)) }, "Your name") }
        item { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Currency", style = MaterialTheme.typography.bodyLarge); Quiet("Used for new entries") }; CurrencyInput(s.currency, { set("currency", it) }) } }
        item { Text("Appearance", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); Choices(listOf("system", "light", "dark"), s.theme, { when (it) { "system" -> "Like the phone"; "light" -> "Light"; else -> "Dark" } }) { set("theme", it) } }
        item { Heading("Diary") }
        item { Tile {
            Toggle("Lock the diary", "Fingerprint, face or the phone's PIN", locked) { on ->
                val activity = context as? FragmentActivity
                if (activity == null || !canLock(context)) actions.say("First set a screen lock in Android's settings, such as a PIN or fingerprint.")
                else askToUnlock(activity, if (on) "Lock the diary" else "Remove the lock", actions::say) { core.lock.setEnabled(on); core.changed() }
            }
            Toggle("Evening reminder", "Only on days without an entry. It never shows your words.", s.eveningMinute != null) { set("evening", if (it) "1230" else null); if (it) ask() }
            if (s.eveningMinute != null) TimeInput("At", minute(s.eveningMinute), required = true) { set("evening", (it!!.hour * 60 + it.minute).toString()) }
            Toggle("Memories on the widget", "Anyone who sees your home screen could read them", memory) { memory = it; core.local.memoryOnWidget = it; core.changed() }
        } }
        item { Heading("Sections") }
        item { Tile { Toggle("Money", null, s.showMoney, flag("money")); Toggle("Learning", null, s.showLearn, flag("learn")); Toggle("Films", null, s.showFilms, flag("films")); Toggle("Reflection and prayer", "Optional, and open to every faith or none", s.showReflect, flag("reflect")); if (s.showReflect) Toggle("Bible verses as quotes", "Instead of writers and thinkers", s.scripture, flag("scripture")); Quiet("Hiding a section deletes nothing.") } }
        if (s.showLearn) { item { Heading("Learning") }; item { Tile {
            Toggle("Remind me of my cards", "Only when some are ready", s.reviewMinute != null) { set("review", if (it) "1080" else null); if (it) ask() }
            if (s.reviewMinute != null) TimeInput("At", minute(s.reviewMinute), required = true) { set("review", (it!!.hour * 60 + it.minute).toString()) }
            Text("New cards a day", Modifier.padding(top = 8.dp)); Choices(listOf(5, 10, 20, 50), s.newCardsPerDay, { "$it" }) { set("newCards", "$it") }
            Text("A card returns at the latest after", Modifier.padding(top = 8.dp)); Choices(listOf(30, 90, 180, 365), s.longestInterval, { "$it days" }) { set("longestInterval", "$it") } } } }
        if (s.showMoney) { item { Heading("Money") }; item { Tile { Toggle("Amounts on the money widget", "Anyone who sees your home screen could read them", s.moneyOnWidget, flag("moneyWidget")) } } }
        item { Heading("Reminders") }
        if (!Notifications.allowed(context)) item { Line("Notifications are off", "Reminders stay silent until you allow them", Icons.Rounded.NotificationsOff, { runCatching { context.startActivity(Intent(Android.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Android.EXTRA_APP_PACKAGE, context.packageName)) } }) }
        if (!Alarms.canBeExact(context)) item { Line("Allow exact times", "Without this, Android may show a reminder up to an hour late", Icons.Rounded.Alarm, { openExactSettings(context) }) }
        if (Notifications.allowed(context) && Alarms.canBeExact(context)) item { Line("Reminders are ready", "Notifications and exact times are allowed", Icons.Rounded.NotificationsActive) }
        item { Line("Backup", null, Icons.Rounded.Backup, { nav.go("backup") }) }
    }
}

@Composable
fun BackupPage() {
    val core = LocalCore.current; val actions = LocalActions.current; val context = LocalContext.current
    var last by remember { mutableStateOf(core.local.lastBackup) }; var lastMedia by remember { mutableStateOf(core.local.lastMediaBackup) }; var folder by remember { mutableStateOf(core.local.mediaFolder) }
    var busy by remember { mutableStateOf<String?>(null) }; var making by rememberSaveable { mutableStateOf(false) }; var password by rememberSaveable { mutableStateOf("") }; var again by rememberSaveable { mutableStateOf("") }; var without by rememberSaveable { mutableStateOf(false) }
    var ready by remember { mutableStateOf<Backup.Summary?>(null) }; var locked by remember { mutableStateOf<ByteArray?>(null) }; var wrong by remember { mutableStateOf(false) }
    var mediaTask by rememberSaveable { mutableStateOf<String?>(null) }
    val media = remember { core.db.diary().media() }.seen().orEmpty().distinctBy { it.sha256 }
    val missing = remember(media, busy) { media.count { !core.media.file(it).exists() } }
    fun work(text: String, done: () -> Unit = {}, block: suspend () -> Unit) { busy = text; actions.run(done) { try { block() } finally { busy = null } } }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri -> if (uri != null) { val key = password.takeIf { !without }; work("Making the backup…", { last = Instant.now(); core.local.lastBackup = last; password = ""; again = ""; actions.say("Your backup was saved and checked.") }) { core.backup.writeTo(uri, core.backup.create(key)) } } }
    fun check(data: ByteArray, key: String?) { busy = "Checking the backup…"; actions.run { try { ready = core.backup.prepare(data, key); locked = null; password = "" } catch (need: PasswordNeeded) { locked = data; wrong = need.wrong } finally { busy = null } } }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) actions.run { check(core.backup.read(uri), null) } }
    fun runMedia(task: String, key: String?) { val tree = Uri.parse(folder ?: return); mediaTask = null
        busy = if (task == "save") "Copying…" else if (task == "restore") "Bringing back…" else "Tidying up…"
        actions.run { try {
            val progress = { n: Int, all: Int -> busy = "${if (task == "save") "Copying" else "Bringing back"} $n of $all" }
            when (task) {
                "save" -> core.mediaBackup.save(tree, key, progress = progress).let { r -> lastMedia = Instant.now(); core.local.lastMediaBackup = lastMedia; actions.say("${many(r.copied, "new file")} copied, ${r.alreadyThere} already there." + if (r.missing > 0) " ${r.missing} are not on this phone." else "") }
                "restore" -> core.mediaBackup.restore(tree, key, progress).let { r -> actions.say("${many(r.copied, "file")} brought back." + if (r.missing > 0) " ${r.missing} were not found in this folder." else "") }
                else -> actions.say("${many(core.mediaBackup.cleanUp(tree, key), "file")} removed from the backup.")
            }
            password = ""; again = ""
        } catch (need: PasswordNeeded) { mediaTask = task; wrong = need.wrong } finally { busy = null } } }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) { runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }; folder = uri.toString(); core.local.mediaFolder = folder } }
    Page("Backup") {
        if (busy != null) item { Tile(color = MaterialTheme.colorScheme.tertiaryContainer) { Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(24.dp), color = MaterialTheme.colorScheme.onTertiaryContainer); Text(busy!!) } } }
        item { Quiet("Lifemino keeps your data only on this phone. If the phone is lost, only a backup can bring it back.") }
        item { Tile { Text("Everything in words and numbers", style = MaterialTheme.typography.titleLarge); Text("One small file with tasks, money, notes, films, settings and the words of your diary.", Modifier.padding(top = 4.dp)); Quiet(last?.let { "Last: ${it.text()}" } ?: "No backup from this phone yet", Modifier.padding(top = 8.dp))
            Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(10.dp)) { Button({ making = true; without = false }, enabled = busy == null) { Text("Make a backup") }; OutlinedButton({ open.launch(arrayOf("*/*")) }, enabled = busy == null) { Text("Restore") } } } }
        item { Tile { Text("Photos, videos and voice notes", style = MaterialTheme.typography.titleLarge); Text("Copied to a folder you choose. Next time, only new ones are added.", Modifier.padding(top = 4.dp)); Quiet("${many(media.size, "file")}, ${android.text.format.Formatter.formatShortFileSize(context, media.sumOf { it.size })}" + (lastMedia?.let { " · last: ${it.text()}" } ?: ""), Modifier.padding(top = 8.dp))
            if (missing > 0) Text("$missing of them are not on this phone. You can bring them back from the folder.", Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.tertiary)
            if (folder == null) Button({ choose.launch(null) }, Modifier.padding(top = 12.dp)) { Text("Choose a folder") } else {
                Quiet("Folder: " + (Uri.decode(folder!!).substringAfterLast(':').ifEmpty { "the main folder" }), Modifier.padding(top = 6.dp))
                Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(10.dp)) { Button({ without = false; wrong = false; actions.run { if (core.mediaBackup.isLocked(Uri.parse(folder)) == false) runMedia("save", null) else mediaTask = "save" } }, enabled = busy == null) { Text("Copy new files") }; OutlinedButton({ runMedia("restore", null) }, enabled = busy == null) { Text("Bring back") } }
                Row { TextButton({ choose.launch(null) }) { Text("Another folder") }; TextButton({ runMedia("clean", null) }, enabled = busy == null) { Text("Tidy up") } }
                Quiet("Tidy up removes files from the folder that you deleted in Lifemino.") } } }
        item { Quiet("Tip: keep a copy away from this phone, for example on a computer or in your cloud storage.") }
    }
    @Composable fun NewPassword() { if (!without) { Input(password, { password = it }, "Password", secret = true, help = "It cannot be recovered. Without it, the backup stays closed for ever."); Input(again, { again = it }, "Password again", secret = true) } else Text("Without a password, anyone who gets this can read it, including your diary."); TextButton({ without = !without }) { Text(if (without) "Use a password" else "Continue without a password") } }
    fun passwordProblem() = if (without) null else if (password.length < 6) "Please use at least 6 characters." else if (password != again) "The two passwords are different." else null
    if (making) EditDialogWith("Protect your backup", "Continue", { making = false }, { passwordProblem()?.let(actions::say) ?: run { making = false; create.launch(Backup.fileName()) } }) { NewPassword() }
    locked?.let { data -> EditDialogWith("This backup has a password", "Open", { locked = null; password = "" }, { check(data, password) }) { Input(password, { password = it }, "Password", secret = true, help = if (wrong) "That was not the right password." else null) } }
    mediaTask?.let { task ->
        val isNew = task == "save" && !wrong && produceState<Boolean?>(null) { value = runCatching { core.mediaBackup.isLocked(Uri.parse(folder)) }.getOrNull() }.value == null
        EditDialogWith(if (isNew) "Protect your pictures" else "Password of this folder", "Continue", { mediaTask = null; password = "" }, { val p = if (isNew) passwordProblem() else null; if (p != null) actions.say(p) else runMedia(task, password.takeIf { !without }) }) { if (isNew) NewPassword() else Input(password, { password = it }, "Password", secret = true, help = if (wrong) "That was not the right password." else null) } }
    ready?.let { summary -> AlertDialog({ ready = null }, { Button({ ready = null; work("Restoring…", { actions.say("Everything is back." + if (missing > 0) " Now bring back your photos and recordings." else "") }) { core.backup.restore(summary); core.local.remindersSince = System.currentTimeMillis(); core.changed() } }) { Text("Replace") } }, dismissButton = { TextButton({ ready = null }) { Text("Cancel") } }, title = { Text("Restore this backup?") },
        text = { Text("It was made ${summary.createdAt.text()} and holds " + summary.counts.entries.joinToString(", ") { "${it.value} ${it.key}" }.ifEmpty { "no entries" } + ".\n\nIt replaces everything that is in Lifemino now. A safety copy of the present data is made first.") }) }
}

@Composable
private fun EditDialogWith(title: String, yes: String, close: () -> Unit, confirm: () -> Unit, content: @Composable ColumnScope.() -> Unit) = AlertDialog(close, { Button(confirm) { Text(yes) } }, dismissButton = { TextButton(close) { Text("Cancel") } }, title = { Text(title) }, text = { Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), content = content) })

@Composable
fun WidgetsPage() {
    val context = LocalContext.current; val actions = LocalActions.current
    Page("Widgets") {
        item { Quiet("Tap one to put it on your home screen.") }
        items(listOf(Triple(TodayReceiver::class.java, "Today", "Tasks and plans for today"), Triple(DiaryReceiver::class.java, "Diary", "Today's question, or a memory if you allow it"), Triple(QuoteReceiver::class.java, "Quote of the day", "One good sentence"), Triple(MoneyReceiver::class.java, "Money this month", "Income and expenses, if you allow it in Settings"))) { (type, title, text) ->
            Line(title, text, Icons.Rounded.Widgets, { val manager = AppWidgetManager.getInstance(context); if (!manager.isRequestPinAppWidgetSupported || !manager.requestPinAppWidget(ComponentName(context, type), null, null)) actions.say("Hold your finger on the home screen and choose Widgets.") }) }
    }
}

@Composable
fun ReflectPage() {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current; val s = LocalSettings.current; val today = today()
    val practices = remember { core.db.reflect().practices() }.seen(); val days = remember { core.db.reflect().days() }.seen(); val list = remember { core.db.reflect().reflections() }.seen(); var kind by rememberSaveable { mutableStateOf("gratitude") }
    Page("Reflect", add = { nav.go("reflection/new-$kind") }, addText = "Write") {
        if (practices == null || days == null || list == null) return@Page
        item { val q = Quote.ofTheDay(if (s.scripture) Quote.scripture else Quote.everyday, today); Tile(color = MaterialTheme.colorScheme.hero) { CompositionLocalProvider(LocalContentColor provides androidx.compose.ui.graphics.Color.White) { Text("“${q.text}”", style = MaterialTheme.typography.titleLarge); Text(q.source, Modifier.padding(top = 8.dp), color = androidx.compose.ui.graphics.Color(0xFFCFCBEF)) } } }
        item { Heading("Practices", "Add") { nav.go("practice/new") } }
        if (practices.isEmpty()) item { Line("Something you want to do regularly", "A prayer, ten quiet minutes, a walk", Icons.Rounded.SelfImprovement, { nav.go("practice/new") }) } else item { Tile(padding = 0.dp) { practices.forEach { PracticeRow(it, days, today, week = true) } } }
        item { Heading("Your words"); Choices(kinds.keys.toList(), kind, { kinds.getValue(it) }) { kind = it } }
        val shown = list.filter { it.kind == kind }
        if (shown.isEmpty()) item { Quiet(when (kind) { "gratitude" -> "What are you thankful for?"; "intention" -> "For whom or what do you hope or pray?"; else -> "A thought worth keeping." }, Modifier.padding(8.dp)) }
        items(shown, { it.id }) { r -> Tile(onClick = { nav.go("reflection/${r.id}") }) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(r.text, style = MaterialTheme.typography.bodyLarge, maxLines = 6, overflow = TextOverflow.Ellipsis); Quiet(r.createdAt.local().toLocalDate().short(today) + if (r.completedAt != null) " · fulfilled" else "") }; if (r.kind == "intention") Tick(r.completedAt != null, "Fulfilled") { done -> actions.run { core.store.save(r.copy(completedAt = if (done) Instant.now() else null)) } } } } }
    }
}
private val kinds = linkedMapOf("gratitude" to "Gratitude", "intention" to "Intentions", "reflection" to "Thoughts")

@Composable
fun PracticeRow(practice: Practice, days: List<PracticeDay>, today: LocalDate, week: Boolean = false) {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    val done = days.filter { it.practiceId == practice.id }.map { it.day }.toSet()
    Row(Modifier.fillMaxWidth().clickable { nav.go("practice/${practice.id}") }.padding(4.dp, 4.dp, 16.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Tick(today in done, "Done today: ${practice.title}") { on -> actions.run { core.store.setDone(practice, today, on) } }
        Column(Modifier.weight(1f)) { Text(practice.title, style = MaterialTheme.typography.bodyLarge); practice.reminderMinute?.let { Quiet(LocalTime.of(it / 60, it % 60).short()) } }
        // The last seven days, without scores and without counting what was missed.
        if (week) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { for (n in 6L downTo 0L) Box(Modifier.size(9.dp).background(if (today.minusDays(n) in done) Orange else MaterialTheme.colorScheme.outlineVariant, androidx.compose.foundation.shape.CircleShape)) }
    }
}

@Composable
fun PracticePage(id: String) = Loaded(id, load = { core -> if (id == "new") Practice(title = "") else core.db.reflect().allPractices().firstOrNull { it.id == id } }) { p ->
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current; val ask = rememberNotificationRequest()
    var title by rememberSaveable { mutableStateOf(p.title) }; var weekdays by rememberSaveable { mutableIntStateOf(p.weekdays) }; var minute by rememberSaveable { mutableStateOf(p.reminderMinute) }
    Form(if (id == "new") "New practice" else "Practice", onSave = { actions.run(nav.back) { core.store.save(p.copy(title = title, weekdays = weekdays, reminderMinute = minute)) } }, onDelete = if (id == "new") null else { { actions.run(nav.back) { core.store.deletePractice(p.id) } } }, deleteText = "Delete this practice?") {
        Input(title, { title = it }, "What would you like to do?", hint = "For example: evening prayer")
        Text("On these days", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        @OptIn(ExperimentalLayoutApi::class) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { DayOfWeek.entries.forEach { d -> FilterChip(Practices.includes(d, weekdays), { weekdays = Practices.toggle(d, weekdays) }, { Text(d.getDisplayName(TextStyle.SHORT, java.util.Locale.getDefault())) }) } }
        TimeInput("Reminder", minute?.let { LocalTime.of(it / 60, it % 60) }, none = "No reminder") { minute = it?.let { t -> t.hour * 60 + t.minute }; if (it != null) ask() }
    }
}

@Composable
fun ReflectionPage(id: String) = Loaded(id, load = { core -> if (id.startsWith("new-")) Reflection(kind = id.removePrefix("new-"), text = "") else core.db.reflect().allReflections().firstOrNull { it.id == id } }) { r ->
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current; val isNew = id.startsWith("new-"); var text by rememberSaveable { mutableStateOf(r.text) }; var kind by rememberSaveable { mutableStateOf(r.kind) }
    Form(kinds[kind] ?: "Thought", onSave = { actions.run(nav.back) { core.store.save(r.copy(text = text, kind = kind)) } }, onDelete = if (isNew) null else { { actions.run({ nav.back(); actions.undo("Deleted") { core.store.save(r) } }) { core.store.deleteReflection(r.id) } } }) { Choices(kinds.keys.toList(), kind, { kinds.getValue(it) }) { kind = it }; Input(text, { text = it }, "Your words", lines = 6) }
}

val privacyText = listOf(
    "In short" to "Lifemino has no account, no advertising and no tracking. What you write, record and photograph stays on your phone. AnoDomino, the maker of Lifemino, never receives it.",
    "What is kept on your phone" to "Everything you enter: tasks, plans, diary entries with photos, videos, voice notes, moods and places, money records, notes, flashcards, film lists and reflections. Removing the app deletes it, unless you made a backup.",
    "Permissions" to "Lifemino asks only when you use a function. The microphone is used while you record a voice note. The location is read once, when you add a place to an entry. Notifications show the reminders you set. Pictures come through Android's own picker, so Lifemino sees only those you choose.",
    "Internet" to "The app connects to the internet only if you add your own key for The Movie Database (TMDB). Your film searches and the numbers of films you open are then sent to TMDB, together with your key and, as with every connection, your internet address. TMDB's own privacy policy applies. Without a key, Lifemino makes no connection.",
    "Backups" to "You decide whether to make a backup and where it goes. With a password it is encrypted. If you choose a cloud service as the place, that service stores the file.",
    "Widgets" to "Widgets show tasks on your home screen. Diary memories and amounts of money appear there only if you switch them on.",
    "Your choice" to "You can change or delete every entry in the app. Because nothing is sent to us, there is nothing we could delete for you.",
)

@Composable fun PrivacyPage() = Page("Privacy policy") { items(privacyText) { (title, text) -> Column { Heading(title); Text(text, style = MaterialTheme.typography.bodyLarge) } }; item { Quiet("Version of 24 December 2026", Modifier.padding(top = 12.dp)) } }

@Composable
fun AboutPage() { var licence by rememberSaveable { mutableStateOf(false) }; val context = LocalContext.current
    Page("About") {
        item { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { Surface(shape = MaterialTheme.shapes.extraLarge, color = Navy) { Image(painterResource(R.drawable.brand_lockup), "AnoDomino, beyond the limits", Modifier.padding(24.dp).size(150.dp, 140.dp)) }; Text("Lifemino", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.headlineLarge); Quiet("Version ${BuildConfig.VERSION_NAME} · © 2026 AnoDomino") } }
        item { Heading("Thanks to"); Text("Film facts: Wikidata, free for everyone (CC0).\n\nQuotes: public-domain texts, compared word for word with Project Gutenberg. Bible verses: Douay-Rheims.\n\nHeadings: Bricolage Grotesque by the Bricolage Grotesque Project Authors, and quotes on the widget: Fraunces by The Fraunces Project Authors, both under the SIL Open Font License 1.1.\n\nBuilt with Kotlin, Jetpack Compose, Room, Glance and Coil, under the Apache License 2.0.") }
        item { TextButton({ licence = !licence }) { Text(if (licence) "Hide the font licences" else "Show the font licences") } }
        if (licence) item { Quiet(remember { listOf("bricolage", "fraunces").joinToString("\n\n") { name -> context.assets.open("licences/$name-ofl.txt").use { it.readBytes().decodeToString() } } }) }
    }
}

@Composable
fun BrokenPage(core: Core) { val context = LocalContext.current; var text by remember { mutableStateOf("") }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri -> if (uri != null) text = runCatching { context.contentResolver.openOutputStream(uri)!!.use { out -> context.getDatabasePath(Db.FILE).inputStream().use { it.copyTo(out) } }; "The copy was saved." }.getOrElse { "The copy could not be saved." } }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), Arrangement.Center) { Text("Your data cannot be opened", style = MaterialTheme.typography.headlineMedium); Text("Nothing was deleted or changed. This can happen after installing an older version of Lifemino over a newer one. Install the newest version, or save a copy of the data now.", Modifier.padding(vertical = 14.dp)); Button({ save.launch("Lifemino-data.db") }) { Text("Save a copy") }; Text(text, Modifier.padding(top = 10.dp)) } }
