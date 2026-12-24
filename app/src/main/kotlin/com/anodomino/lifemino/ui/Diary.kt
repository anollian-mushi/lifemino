@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.anodomino.lifemino.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.*
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import com.anodomino.lifemino.MainActivity
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import java.io.File
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*

val Mood.icon: ImageVector get() = when (this) {
    Mood.GREAT -> Icons.Rounded.SentimentVerySatisfied; Mood.GOOD -> Icons.Rounded.SentimentSatisfied; Mood.OKAY -> Icons.Rounded.SentimentNeutral
    Mood.LOW -> Icons.Rounded.SentimentDissatisfied; Mood.HARD -> Icons.Rounded.Thunderstorm
}

private const val waysToUnlock = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

fun canLock(context: android.content.Context) = BiometricManager.from(context).canAuthenticate(waysToUnlock) == BiometricManager.BIOMETRIC_SUCCESS

fun askToUnlock(activity: FragmentActivity, title: String, failed: (String) -> Unit = {}, done: () -> Unit) {
    val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = done()
        override fun onAuthenticationError(code: Int, text: CharSequence) { if (code != BiometricPrompt.ERROR_USER_CANCELED && code != BiometricPrompt.ERROR_CANCELED && code != BiometricPrompt.ERROR_NEGATIVE_BUTTON) failed(text.toString()) }
    })
    prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(title).setAllowedAuthenticators(waysToUnlock).build())
}

/** Shows the diary only when it is open, and keeps it out of screenshots when it has a lock. */
@Composable
fun DiaryGate(content: @Composable () -> Unit) {
    val core = LocalCore.current
    val activity = LocalContext.current as? FragmentActivity
    val open = remember { core.lock.open }.seen() ?: return
    val locked = core.lock.enabled.seen() ?: return
    DisposableEffect(locked) {
        if (locked) (activity as? MainActivity)?.protect(true)
        onDispose { (activity as? MainActivity)?.protect(false) }
    }
    if (open) return content()
    val actions = LocalActions.current
    val ask = { if (activity != null) askToUnlock(activity, "Open your diary", actions::say) { core.lock.unlock() } }
    LaunchedEffect(Unit) { ask() }
    Frame("Diary", back = false) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { Empty(Icons.Rounded.Lock, "Your diary is locked", "Use your fingerprint, your face or the phone's PIN.", "Unlock") { ask() } }
    }
}

@Composable
fun DiaryPage() = DiaryGate {
    val core = LocalCore.current; val nav = LocalNav.current
    val today = today()
    val entries = remember { core.db.diary().entries() }.seen()
    val media = remember { core.db.diary().media() }.seen()?.filter { it.owner == Media.DIARY }?.groupBy { it.ownerId }
    var search by rememberSaveable { mutableStateOf<String?>(null) }
    var mood by rememberSaveable { mutableStateOf<Mood?>(null) }
    val question by produceState("", today) { value = DiaryQuestions.of(today, core.store.factsOf(today)) }
    var showing by remember { mutableStateOf<Pair<List<Media>, Media>?>(null) }
    Page("Diary", back = false, add = { nav.go("write") }, addText = "Write", actions = {
        IconButton({ nav.go("look-back") }) { Icon(Icons.Rounded.Replay, "Look back at the week") }
        IconButton({ search = if (search == null) "" else null; mood = null }) { Icon(if (search == null) Icons.Rounded.Search else Icons.Rounded.SearchOff, if (search == null) "Search" else "Close search") }
    }) {
        if (entries == null || media == null) return@Page
        if (search != null) item("search") {
            Column { Input(search!!, { search = it }, "Search your diary"); Choices(Mood.entries, mood, { it.title }) { mood = if (mood == it) null else it } }
        }
        if (entries.isEmpty()) { item { Empty(Icons.Rounded.AutoStories, "Keep a little of today", "One line is enough. So is one photo, or a voice note while you walk.", "Keep something") { nav.go("write") } }; return@Page }
        if (search == null && entries.none { it.day == today }) item("question") {
            Tile(onClick = { nav.go("write") }, color = MaterialTheme.colorScheme.tertiaryContainer) { Text(question, style = MaterialTheme.typography.titleLarge); Text("Tap to answer, if you like.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium) }
        }
        val memories = if (search == null) Memories.of(today, entries.map { it.day }) else emptyList()
        if (memories.isNotEmpty()) item("memories") {
            Column {
                Heading("Memories")
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                    memories.forEach { memory -> entries.filter { it.day == memory.day }.forEach { entry ->
                        Tile(Modifier.width(280.dp), onClick = { nav.go("entry/${entry.id}") }, color = MaterialTheme.colorScheme.primaryContainer) {
                            Text(memory.label, style = MaterialTheme.typography.titleSmall)
                            Text(entry.text.ifEmpty { "A moment without words" }, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 3, minLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    } }
                }
            }
        }
        val shown = entries.filter { (mood == null || it.mood == mood!!.key) && TextSearch.matches(search.orEmpty(), it.text, it.placeName, it.question) }
        if (shown.isEmpty()) item { Empty(Icons.Rounded.SearchOff, "Nothing found", "Try another word or mood.") }
        shown.groupBy { YearMonth.from(it.day) }.forEach { (month, list) ->
            item(month.toString()) { Heading(month.format(DateTimeFormatter.ofPattern("MMMM yyyy"))) }
            items(list, { it.id }) { entry -> EntryTile(entry, media[entry.id].orEmpty(), today, { showing = it }) }
        }
    }
    showing?.let { (all, first) -> FullScreen(all, first) { showing = null } }
}

@Composable
private fun EntryTile(entry: DiaryEntry, media: List<Media>, today: LocalDate, show: (Pair<List<Media>, Media>) -> Unit) {
    val nav = LocalNav.current
    Tile(onClick = { nav.go("entry/${entry.id}") }) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            DateTile(entry.day, highlighted = entry.day == today)
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                if (entry.question != null) Quiet(entry.question)
                if (entry.text.isNotEmpty()) Text(entry.text, style = MaterialTheme.typography.bodyLarge, maxLines = 6, overflow = TextOverflow.Ellipsis)
                val visual = media.filter { it.type != Media.AUDIO }
                if (visual.isNotEmpty()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                    visual.take(3).forEachIndexed { i, m ->
                        Box(Modifier.weight(1f).height(if (visual.size == 1) 170.dp else 96.dp).clickable { show(visual to m) }) {
                            Picture(m, Modifier.fillMaxSize())
                            if (i == 2 && visual.size > 3) Surface(Modifier.align(Alignment.BottomEnd).padding(6.dp), shape = CircleShape, color = Navy, contentColor = androidx.compose.ui.graphics.Color.White) { Text("+${visual.size - 3}", Modifier.padding(8.dp, 2.dp), style = MaterialTheme.typography.labelLarge) }
                        }
                    }
                }
                media.filter { it.type == Media.AUDIO }.forEach { VoicePlayer(it) }
                EntryFacts(entry)
            }
        }
    }
}

@Composable
private fun EntryFacts(entry: DiaryEntry) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    val mood = Mood.of(entry.mood)
    if (mood != null) { Icon(mood.icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary); Quiet(mood.title) }
    val rest = listOfNotNull(entry.writtenAt.local().takeIf { it.toLocalDate() == entry.day }?.toLocalTime()?.short(), entry.placeName).joinToString(" · ")
    if (rest.isNotEmpty()) Quiet((if (mood != null) "· " else "") + rest, lines = 1)
}

@Composable
fun DiaryEntryPage(id: String) = DiaryGate {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current; val context = LocalContext.current
    val entry = (remember { core.db.diary().entries() }.seen() ?: return@DiaryGate).firstOrNull { it.id == id }
    val media = remember { core.db.diary().media() }.seen()?.filter { it.owner == Media.DIARY && it.ownerId == id }.orEmpty()
    var showing by remember { mutableStateOf<Media?>(null) }
    Page(entry?.day?.short() ?: "Diary", actions = { if (entry != null) IconButton({ nav.go("write/$id") }) { Icon(Icons.Rounded.Edit, "Edit") } }) {
        if (entry == null) { item { Empty(Icons.Rounded.SearchOff, "This entry is no longer here", "It may have been deleted.") }; return@Page }
        item { Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) { DateTile(entry.day, large = true); Column { Text(entry.day.format(DateTimeFormatter.ofPattern(if (entry.day.year == LocalDate.now().year) "EEEE" else "EEEE, yyyy")), style = MaterialTheme.typography.titleMedium); EntryFacts(entry) } } }
        if (entry.question != null) item { Text(entry.question, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.tertiary) }
        if (entry.text.isNotEmpty()) item { Text(entry.text, style = MaterialTheme.typography.bodyLarge.copy(fontSize = androidx.compose.ui.unit.TextUnit(18f, androidx.compose.ui.unit.TextUnitType.Sp), lineHeight = androidx.compose.ui.unit.TextUnit(28f, androidx.compose.ui.unit.TextUnitType.Sp))) }
        items(media.filter { it.type == Media.AUDIO }, { it.id }) { VoicePlayer(it) }
        items(media.filter { it.type != Media.AUDIO }, { it.id }) { m -> Picture(m, Modifier.fillMaxWidth().height(260.dp).clickable { showing = m }) }
        if (entry.latitude != null && entry.longitude != null) item {
            Line(entry.placeName ?: "Place", "Open in a map app", Icons.Rounded.Place, {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${entry.latitude},${entry.longitude}?q=${entry.latitude},${entry.longitude}"))) }.onFailure { actions.say("There is no map app on this phone.") }
            })
        }
    }
    showing?.let { FullScreen(media.filter { m -> m.type != Media.AUDIO }, it) { showing = null } }
}

/** Keeps the attached files through a turn of the phone or a visit to the camera. */
private val mediaSaver = listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<Media>, String>(
    { list -> list.map { m -> listOf(m.id, m.type, m.sha256, m.extension, m.size, m.durationMs ?: "", m.createdAt.toEpochMilli()).joinToString("|") } },
    { saved -> saved.map { it.split("|") }.map { Media(it[0], Media.DIARY, "", it[1], it[2], it[3], it[4].toLong(), 0, it[5].toLongOrNull(), "", Instant.ofEpochMilli(it[6].toLong())) }.toMutableStateList() })

@Composable
fun DiaryEditPage(id: String) = DiaryGate {
    Loaded(id, load = { core ->
        if (id == "new") DiaryEntry(day = LocalDate.now()) to emptyList() else core.db.diary().entry(id)?.let { it to core.db.diary().mediaOf(Media.DIARY, id) }
    }) { (entry, before) -> DiaryEditor(entry, before, id == "new") }
}

@Composable
private fun DiaryEditor(entry: DiaryEntry, before: List<Media>, isNew: Boolean) {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current; val context = LocalContext.current
    val entryId = rememberSaveable { entry.id }
    var text by rememberSaveable { mutableStateOf(entry.text) }
    var mood by rememberSaveable { mutableStateOf(entry.mood) }
    var day by rememberSaveable { mutableStateOf(entry.day) }
    var question by rememberSaveable { mutableStateOf(entry.question) }
    var place by rememberSaveable { mutableStateOf(entry.placeName) }
    var latitude by rememberSaveable { mutableStateOf(entry.latitude) }
    var longitude by rememberSaveable { mutableStateOf(entry.longitude) }
    val media = rememberSaveable(saver = mediaSaver) { before.toMutableStateList() }
    var busy by remember { mutableIntStateOf(0) }
    var locating by remember { mutableStateOf(false) }
    var camera by rememberSaveable { mutableStateOf<String?>(null) }
    var recorder by remember { mutableStateOf<VoiceRecorder?>(null) }
    var recorded by remember { mutableLongStateOf(0) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val suggestion by produceState<String?>(null, day) { value = if (isNew) DiaryQuestions.of(day, core.store.factsOf(day)) else null }
    val known by produceState(emptyList<DiaryEntry>()) { value = core.db.diary().all().filter { it.placeName != null } }

    fun attach(work: suspend () -> Media) { busy++; actions.run { try { media += work() } finally { busy-- } } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris -> core.lock.expectingReturn = false; uris.forEach { uri -> attach { core.media.add(uri, Media.DIARY, entryId) } } }
    fun fromCamera(ok: Boolean, type: String) { core.lock.expectingReturn = false; camera?.let(::File)?.let { file -> if (ok && file.length() > 0) attach { core.media.add(file, type, Media.DIARY, entryId) } else file.delete() }; camera = null }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { fromCamera(it, Media.PHOTO) }
    val film = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { fromCamera(it, Media.VIDEO) }
    fun openCamera(extension: String, launch: (Uri) -> Unit) {
        val file = core.media.newFile(extension); camera = file.path; core.lock.expectingReturn = true
        runCatching { launch(FileProvider.getUriForFile(context, context.packageName + ".files", file)) }.onFailure { core.lock.expectingReturn = false; camera = null; actions.say("There is no camera app on this phone.") }
    }
    val record = rememberPermission(Manifest.permission.RECORD_AUDIO, "Without the microphone, Lifemino cannot record a voice note. You can allow it in Android's settings.") {
        val file = core.media.newFile("m4a")
        runCatching { VoiceRecorder(context, file).also { it.start(); recorder = it; recorded = 0 } }.onFailure { actions.say("The microphone is in use by another app.") }
    }
    fun finishRecording() { val file = recorder?.stop(); recorder = null; if (file != null) attach { core.media.add(file, Media.AUDIO, Media.DIARY, entryId) } }
    LaunchedEffect(recorder) { val start = System.currentTimeMillis(); while (recorder != null) { recorded = System.currentTimeMillis() - start; if (recorded > 30 * 60_000) finishRecording(); delay(200) } }
    DisposableEffect(Unit) { onDispose { recorder?.stop() } }
    fun locate() { locating = true; actions.run { try {
        val here = Place.current(context)
        latitude = here.latitude; longitude = here.longitude
        // A place named before is recognised without asking anyone.
        val near = known.filter { it.latitude != null && it.longitude != null }.minByOrNull { Place.metres(here.latitude, here.longitude, it.latitude!!, it.longitude!!) }
        if (place.isNullOrBlank()) place = near?.takeIf { Place.metres(here.latitude, here.longitude, it.latitude!!, it.longitude!!) < 250 }?.placeName ?: ""
    } finally { locating = false } } }
    val askPlace = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (it.values.any { ok -> ok }) locate() else { place = place ?: ""; actions.say("You can type the name of the place instead.") } }
    val changed = text != entry.text || mood != entry.mood || media.map { it.sha256 } != before.map { it.sha256 } || (place ?: "") != (entry.placeName ?: "")
    androidx.activity.compose.BackHandler(changed) { leaving = true }

    Form(if (isNew) "Today, a little" else "Edit entry", save = if (busy > 0) "One moment…" else "Keep it", onSave = {
        if (recorder != null) finishRecording()
        else if (busy == 0) actions.run(nav.back) { core.store.save(entry.copy(id = entryId, day = day, text = text, mood = mood, question = question.takeIf { text.isNotBlank() }, placeName = place, latitude = latitude, longitude = longitude), media.toList()) }
    }, onDelete = if (isNew) null else { { actions.run({ nav.back(); nav.back() }) { core.store.deleteEntry(entry.id) } } }, deleteText = "Delete this entry with its photos and recordings?") {
        val shownQuestion = question ?: suggestion
        if (shownQuestion != null) Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.tertiaryContainer) {
            Row(Modifier.fillMaxWidth().padding(16.dp, 12.dp, 8.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(shownQuestion, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (question == null) TextButton({ question = suggestion }) { Text("Answer", color = MaterialTheme.colorScheme.onTertiaryContainer) }
                else IconButton({ question = null }) { Icon(Icons.Rounded.Close, "Without the question") }
            }
        }
        Input(text, { text = it }, "One line is enough", lines = 4)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Mood.entries.forEach { m ->
                val chosen = mood == m.key
                Column(Modifier.weight(1f).clip(MaterialTheme.shapes.medium).background(if (chosen) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { mood = if (chosen) null else m.key }.semantics(mergeDescendants = true) { selected = chosen; role = Role.RadioButton }.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val color = if (chosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    Icon(m.icon, null, Modifier.size(30.dp), tint = color); Text(m.title, style = MaterialTheme.typography.labelMedium, color = color)
                }
            }
        }
        if (recorder != null) Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.errorContainer) {
            Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp, 8.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Icon(Icons.Rounded.Mic, null); Text("Recording ${recorded.clock()}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Button({ finishRecording() }) { Text("Stop") }
            }
        } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Attach(Icons.Rounded.PhotoLibrary, "Pictures") { core.lock.expectingReturn = true; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
            Attach(Icons.Rounded.PhotoCamera, "Photo") { openCamera("jpg", photo::launch) }
            Attach(Icons.Rounded.Videocam, "Video") { openCamera("mp4", film::launch) }
            Attach(Icons.Rounded.Mic, "Voice") { record() }
        }
        val visual = media.filter { it.type != Media.AUDIO }
        if (visual.isNotEmpty() || busy > 0) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            visual.forEach { m -> Box { Picture(m, Modifier.size(104.dp)); FilledTonalIconButton({ media.remove(m) }, Modifier.align(Alignment.TopEnd).size(32.dp).padding(2.dp)) { Icon(Icons.Rounded.Close, "Remove picture", Modifier.size(18.dp)) } } }
            if (busy > 0) Box(Modifier.size(104.dp), Alignment.Center) { CircularProgressIndicator() }
        }
        media.filter { it.type == Media.AUDIO }.forEach { m -> VoicePlayer(m) { media.remove(m) } }
        if (place != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Input(place!!, { place = it }, "Place", Modifier.weight(1f), hint = "For example: at the lake")
                IconButton({ place = null; latitude = null; longitude = null }) { Icon(Icons.Rounded.Close, "Remove place") }
            }
            if (latitude != null) Quiet("The position is saved with this entry, on this phone only.")
        } else OutlinedButton({ askPlace.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) }, enabled = !locating) { Icon(Icons.Rounded.Place, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (locating) "Finding the place…" else "Add the place") }
        DayInput("Day", day, required = true) { day = minOf(it!!, LocalDate.now()) }
    }
    if (leaving) Confirm("Leave without keeping this?", "Leave", { leaving = false }) { leaving = false; nav.back() }
}

@Composable
private fun RowScope.Attach(icon: ImageVector, text: String, onClick: () -> Unit) = Surface(onClick, Modifier.weight(1f), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
    Column(Modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) { Icon(icon, null); Text(text, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1) }
}

@Composable
fun LookBackPage() = DiaryGate {
    val core = LocalCore.current; val nav = LocalNav.current
    var end by rememberSaveable { mutableStateOf(LocalDate.now()) }
    val today = today()
    val days = (6L downTo 0L).map { end.minusDays(it) }
    val entries = remember { core.db.diary().entries() }.seen()?.filter { it.day in days } ?: return@DiaryGate
    val media = remember { core.db.diary().media() }.seen()?.filter { m -> m.type != Media.AUDIO && entries.any { it.id == m.ownerId } } ?: return@DiaryGate
    val facts by produceState(emptyList<DayFacts>(), end) { value = days.map { core.store.factsOf(it) } }
    var showing by remember { mutableStateOf<Media?>(null) }
    Page("Your week", actions = {
        IconButton({ end = end.minusWeeks(1) }) { Icon(Icons.Rounded.ChevronLeft, "Week before") }
        IconButton({ end = minOf(end.plusWeeks(1), today) }, enabled = end < today) { Icon(Icons.Rounded.ChevronRight, "Week after") }
    }) {
        item { Quiet("${days.first().format(DateTimeFormatter.ofPattern("d MMMM"))} – ${days.last().format(DateTimeFormatter.ofPattern("d MMMM"))}") }
        val tasks = facts.sumOf { it.tasksDone.size }
        val lines = listOfNotNull(
            Triple(Icons.Rounded.TaskAlt, many(tasks, "task") + " finished", facts.flatMap { it.tasksDone }.take(3).joinToString(", ")).takeIf { tasks > 0 },
            facts.flatMap { it.goalsReached }.takeIf { it.isNotEmpty() }?.let { Triple(Icons.Rounded.EmojiEvents, many(it.size, "goal") + " reached", it.joinToString(", ")) },
            facts.flatMap { it.milestones }.takeIf { it.isNotEmpty() }?.let { Triple(Icons.Rounded.Flag, many(it.size, "step") + " taken", it.joinToString(", ")) },
            facts.flatMap { it.films }.takeIf { it.isNotEmpty() }?.let { Triple(Icons.Rounded.Movie, many(it.size, "film") + " watched", it.joinToString(", ")) },
            facts.count { it.learned }.takeIf { it > 0 }?.let { Triple(Icons.Rounded.School, "Learned on " + many(it, "day"), "") },
        )
        if (lines.isEmpty() && entries.isEmpty()) item { Empty(Icons.Rounded.Replay, "A quiet week", "Nothing was written down, and that is fine.") }
        if (media.isNotEmpty()) item { Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { media.forEach { Picture(it, Modifier.size(150.dp, 190.dp).clickable { showing = it }) } } }
        items(lines) { (icon, title, text) -> Line(title, text, icon) }
        if (entries.isNotEmpty()) item { Heading("In your words") }
        items(entries.sortedBy { it.day }, { it.id }) { entry ->
            Tile(onClick = { nav.go("entry/${entry.id}") }) { Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { DateTile(entry.day); Column(Modifier.weight(1f)) { Text(entry.text.ifEmpty { "A moment without words" }, style = MaterialTheme.typography.bodyLarge, maxLines = 4, overflow = TextOverflow.Ellipsis); EntryFacts(entry) } } }
        }
    }
    showing?.let { FullScreen(media, it) { showing = null } }
}
