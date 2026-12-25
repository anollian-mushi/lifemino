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
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.MenuBook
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
        if (s.showReflect) item { In(Section.PRAYER) { Line("Prayer and reflection", "Your prayer times, your prayers and your thoughts", Icons.Rounded.SelfImprovement, { nav.go("reflect") }) } }
        if (s.showLearn) item { In(Section.LEARN) { Line("Learn", "Notes, flashcards, quizzes and packs", Icons.Rounded.School, { nav.go("learn") }) } }
        if (s.showBooks) item { In(Section.BOOKS) { Line("Books", "Free classics and your own PDFs, with highlights and notes", Icons.AutoMirrored.Rounded.MenuBook, { nav.go("books") }) } }
        if (s.showFilms) item { In(Section.FILMS) { Line("Cinema", "Films, series and documentaries, and what you thought of them", Icons.Rounded.Movie, { nav.go("films") }) } }
        item { In(Section.TODAY) { Line("Quotes", "Choose whose words you like, and see the ones you kept", Icons.Rounded.FormatQuote, { nav.go("quotes") }) } }
        item { Heading("Lifemino") }
        item { Line("Use with a computer", "Write on a big keyboard, over Bluetooth, Wi-Fi or a cable", Icons.Rounded.Computer, { nav.go("computer") }) }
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
    var name by rememberSaveable { mutableStateOf("") }; var currency by rememberSaveable { mutableStateOf(settings.currency) }; var money by rememberSaveable { mutableStateOf(true) }; var learn by rememberSaveable { mutableStateOf(true) }; var films by rememberSaveable { mutableStateOf(true) }; var books by rememberSaveable { mutableStateOf(true) }; var reflect by rememberSaveable { mutableStateOf(true) }; var quran by rememberSaveable { mutableStateOf(settings.quranLanguage.id) }; var topics by rememberSaveable { mutableStateOf(settings.quoteTopics.map { it.id }) }
    BarIcons(true)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Surface(color = MaterialTheme.colorScheme.head, contentColor = MaterialTheme.colorScheme.onHead, shape = androidx.compose.foundation.shape.RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)) {
            Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(20.dp, 20.dp, 20.dp, 24.dp), Arrangement.spacedBy(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) { DateTile(LocalDate.now(), highlighted = true, large = true); Text("Welcome to Lifemino", style = MaterialTheme.typography.displaySmall) }
                Text("Your days, your plans and your memories in one place. What you write stays on this phone, without an account.", style = MaterialTheme.typography.bodyLarge)
            }
        }
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(20.dp, 20.dp), Arrangement.spacedBy(14.dp)) {
        Input(name, { name = it }, "What should I call you?", hint = "You can leave this empty")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Text("Your currency", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge); CurrencyInput(currency, { currency = it }) }
        Text("What would you like to use?", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium)
        Quiet("Tasks, planner and diary are always there. You can change the rest at any time.")
        Toggle("Prayer and reflection", "Your own prayer times, reminders and thoughts", reflect) { reflect = it }
        Toggle("Money", "Income, expenses, budgets and savings", money) { money = it }; Toggle("Learning", "Notes, flashcards and quizzes", learn) { learn = it }; Toggle("Books", "Free classics and your own PDFs", books) { books = it }; Toggle("Cinema", "Films and series: what to watch and what you thought", films) { films = it }
        Text("Whose words would you like to read?", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium)
        Quiet("A quote for every day. Tick what you like.")
        QuoteTopics(QuoteTopic.entries.filter { it.id in topics }) { list -> topics = list.map { it.id } }
        if (QuoteTopic.QURAN.id in topics) Choices(QuranLanguage.entries, QuranLanguage.of(quran), { "Quran: ${it.title}" }) { quran = it.id }
        Button({ actions.run { fun flag(on: Boolean) = if (on) "1" else "0"
            core.store.set("name", name.trim().take(40)); core.store.set("currency", currency); core.store.set("money", flag(money)); core.store.set("learn", flag(learn)); core.store.set("books", flag(books)); core.store.set("films", flag(films)); core.store.set("prayer", flag(reflect)); core.store.set("quoteTopics", topics.joinToString(",")); core.store.set("quranLanguage", quran); core.store.set("onboarded", "1") } }, Modifier.fillMaxWidth().height(54.dp)) { Text("Begin", style = MaterialTheme.typography.titleMedium) }
        }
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
        item { Heading("Sections") }
        item { Tile { Toggle("Prayer and reflection", "Your own prayer times, for every faith or none", s.showReflect, flag("prayer")); Toggle("Money", null, s.showMoney, flag("money")); Toggle("Learning", null, s.showLearn, flag("learn")); Toggle("Books", null, s.showBooks, flag("books")); Toggle("Cinema", null, s.showFilms, flag("films")); Quiet("Hiding a section deletes nothing.") } }
        item { In(Section.PLAN) { Line("Task categories", "Add, rename or delete them", Icons.AutoMirrored.Rounded.Label, { nav.go("categories") }) } }
        item { In(Section.TODAY) { Line("Quotes", "Whose words you would like to read", Icons.Rounded.FormatQuote, { nav.go("quotes") }) } }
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
        if (s.showLearn) { item { Heading("Learning") }; item { Tile {
            Toggle("New questions from the internet", "A few each day from opentdb.com. It learns nothing about you", s.learnOnline, flag("learnOnline"))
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
        item { Tile { Text("Everything in words and numbers", style = MaterialTheme.typography.titleLarge); Text("One small file with tasks, money, notes, films, marks in books, settings and the words of your diary.", Modifier.padding(top = 4.dp)); Quiet(last?.let { "Last: ${it.text()}" } ?: "No backup from this phone yet", Modifier.padding(top = 8.dp))
            Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(10.dp)) { Button({ making = true; without = false }, enabled = busy == null) { Text("Make a backup") }; OutlinedButton({ open.launch(arrayOf("*/*")) }, enabled = busy == null) { Text("Restore") } } } }
        item { Tile { Text("Photos, videos, voice notes and PDFs", style = MaterialTheme.typography.titleLarge); Text("Copied to a folder you choose. Next time, only new ones are added.", Modifier.padding(top = 4.dp)); Quiet("${many(media.size, "file")}, ${android.text.format.Formatter.formatShortFileSize(context, media.sumOf { it.size })}" + (lastMedia?.let { " · last: ${it.text()}" } ?: ""), Modifier.padding(top = 8.dp))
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

val privacyText = listOf(
    "In short" to "Lifemino has no account, no advertising and no tracking. What you write, record and photograph stays on your phone. AnoDomino, the maker of Lifemino, never receives it.",
    "What is kept on your phone" to "Everything you enter: tasks, plans, diary entries with photos, videos, voice notes, moods and places, money records, notes, flashcards, film lists, your own PDFs with everything you mark or draw in them, prayer times, your own prayers and reflections. Removing the app deletes it, unless you made a backup.",
    "Permissions" to "Lifemino asks only when you use a function. The microphone is used while you record a voice note. The location is read once, when you add a place to an entry. Notifications show the reminders you set. Pictures come through Android's own picker, so Lifemino sees only those you choose.",
    "Internet" to "Learn fetches a few new questions a day from the Open Trivia Database (opentdb.com). Only the number of a category is sent and, as with every connection, your internet address. You can switch this off in Settings. Films work the same way only if you add your own key for The Movie Database (TMDB). Your searches and the numbers of the films and series you see are then sent to TMDB, together with your key and, as with every connection, your internet address. TMDB's own privacy policy applies. With the questions switched off and without a key, Lifemino makes no connection to the internet.",
    "Computer" to "While the page “Use with a computer” is open, a computer you connect with the code on the screen can read and change your entries in its browser. This goes directly from the phone to the computer over Bluetooth, your Wi-Fi, the phone's hotspot or a cable, and it is encrypted. Nothing passes through us or anybody else. Film posters are fetched by the phone, never by the computer. Nothing stays in the browser after its page is closed. When you leave the page on the phone, the connection ends.",
    "Backups" to "You decide whether to make a backup and where it goes. With a password it is encrypted. If you choose a cloud service as the place, that service stores the file.",
    "Widgets" to "Widgets show tasks on your home screen. Diary memories and amounts of money appear there only if you switch them on.",
    "Books" to "The free books are part of the app, so reading them needs no connection, and nobody learns what you read. A PDF you add is copied into the app and never leaves the phone, except into a backup you make. A card or a text you share goes only to the app you choose for it.",
    "Your choice" to "You can change or delete every entry in the app. Because nothing is sent to us, there is nothing we could delete for you.",
)

@Composable fun PrivacyPage() = Page("Privacy policy") { items(privacyText) { (title, text) -> Column { Heading(title); Text(text, style = MaterialTheme.typography.bodyLarge) } }; item { Quiet("Version of 25 December 2026", Modifier.padding(top = 12.dp)) } }

@Composable
fun AboutPage() { var licence by rememberSaveable { mutableStateOf(false) }; val context = LocalContext.current
    Page("About") {
        item { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { Surface(shape = MaterialTheme.shapes.extraLarge, color = Navy) { Image(painterResource(R.drawable.brand_lockup), "AnoDomino, beyond the limits", Modifier.padding(24.dp).size(150.dp, 140.dp)) }; Text("Lifemino", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.headlineLarge); Quiet("Version ${BuildConfig.VERSION_NAME} · © 2026 AnoDomino") } }
        item { Heading("Thanks to"); Text("Film facts: Wikidata, free for everyone (CC0).\n\nQuotes: collected with their sources by the people of Wikiquote (en.wikiquote.org), whose own texts are under the licence CC BY-SA 4.0. The words belong to those who said them. Daily questions: Open Trivia Database (opentdb.com) by PIXELTAIL GAMES LLC, licence CC BY-SA 4.0. Bible verses: Douay-Rheims, in the public domain. Quran in English: the translation by Marmaduke Pickthall (1930). Quran in Arabic: Tanzil Quran Text (Simple, Version 1.1), Copyright (C) 2007-2026 Tanzil Project, licence CC BY 3.0, tanzil.net. The text is unchanged.\n\nHeadings: Bricolage Grotesque by the Bricolage Grotesque Project Authors, and quotes on the widget: Fraunces by The Fraunces Project Authors, both under the SIL Open Font License 1.1. Books: Literata by The Literata Project Authors, under the same licence.\n\nThe free books are in the public domain. Their texts were prepared by the volunteers of Project Gutenberg (gutenberg.org), which has no part in this app. The paintings on their covers are in the public domain; the pictures were given away (CC0) by The Metropolitan Museum of Art, the Art Institute of Chicago and The Cleveland Museum of Art. Each is named at the end of its book.\n\nBuilt with Kotlin, Jetpack Compose, Room, Glance and Coil, under the Apache License 2.0. The connection to a computer is encrypted with TweetNaCl (public domain) and Bouncy Castle (MIT licence, Copyright (c) 2000-2026 The Legion of the Bouncy Castle Inc.).") }
        item { TextButton({ licence = !licence }) { Text(if (licence) "Hide the font licences" else "Show the font licences") } }
        if (licence) item { Quiet(remember { listOf("bricolage", "fraunces", "literata").joinToString("\n\n") { name -> context.assets.open("licences/$name-ofl.txt").use { it.readBytes().decodeToString() } } }) }
    }
}

@Composable
fun BrokenPage(core: Core) { val context = LocalContext.current; var text by remember { mutableStateOf("") }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri -> if (uri != null) text = runCatching { context.contentResolver.openOutputStream(uri)!!.use { out -> context.getDatabasePath(Db.FILE).inputStream().use { it.copyTo(out) } }; "The copy was saved." }.getOrElse { "The copy could not be saved." } }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), Arrangement.Center) { Text("Your data cannot be opened", style = MaterialTheme.typography.headlineMedium); Text("Nothing was deleted or changed. This can happen after installing an older version of Lifemino over a newer one. Install the newest version, or save a copy of the data now.", Modifier.padding(vertical = 14.dp)); Button({ save.launch("Lifemino-data.db") }) { Text("Save a copy") }; Text(text, Modifier.padding(top = 10.dp)) } }
