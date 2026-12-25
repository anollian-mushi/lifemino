package com.anodomino.lifemino.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.*
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import java.io.File
import java.time.Instant
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

private sealed interface Opened { class Text(val book: Book, val text: BookText) : Opened; class Pdf(val book: Book, val file: File) : Opened; object Gone : Opened; class Away(val book: Book) : Opened }

@Composable
fun ReadPage(id: String) {
    val core = LocalCore.current
    val opened by produceState<Opened?>(null, id) { value = withContext(Dispatchers.IO) {
        val entry = core.library.entry(id)
        if (entry != null) core.library.text(entry).let { Opened.Text(core.store.openFree(entry, it.blocks.size), it) }
        else { val book = core.db.books().book(id); if (book == null || !book.isPdf) Opened.Gone else { core.store.moveTo(book, book.place); core.db.diary().mediaOf(Media.BOOK, id).firstOrNull()?.let(core.media::file)?.takeIf { it.exists() }?.let { Opened.Pdf(book, it) } ?: Opened.Away(book) } }
    } }
    when (val o = opened) {
        null -> Frame("", true) {}
        is Opened.Text -> TextReader(o.book, o.text)
        is Opened.Pdf -> PdfReader(o.book, o.file)
        is Opened.Away -> { val nav = LocalNav.current; Page(o.book.title) { item { Empty(Icons.Rounded.CloudOff, "The PDF is not on this phone", "Your highlights and notes are here. Bring the file back from your folder under Backup.", "Open Backup") { nav.go("backup") } } } }
        Opened.Gone -> Frame("Not found", true) { Box(Modifier.padding(it)) { Empty(Icons.Rounded.SearchOff, "This book is no longer here", "It may have been deleted.") } }
    }
}

/** What the page is printed on. "app" follows the look of the app. */
class Paper(val back: Color, val front: Color, val dark: Boolean)
@Composable fun paper(name: String): Paper = when (name) { "sepia" -> Paper(Color(0xFFF1E4CB), Color(0xFF43331F), false); "dark" -> Paper(Color(0xFF141210), Color(0xFFE4DED5), true); "light" -> Paper(Color(0xFFFFFFFF), Ink, false)
    else -> Paper(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.onBackground, MaterialTheme.colorScheme.background.luminance() < .3f) }

@Composable
fun LookDialog(withSize: Boolean, close: () -> Unit) { val s = LocalSettings.current; val core = LocalCore.current; val actions = LocalActions.current
    AlertDialog(close, { Button(close) { Text("Done") } }, title = { Text("How it looks") }, text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (withSize) Row(verticalAlignment = Alignment.CenterVertically) { Text("Size of the text", Modifier.weight(1f)); FilledTonalIconButton({ actions.run { core.store.set("readSize", "${s.readSize - 1}") } }, enabled = s.readSize > 14) { Icon(Icons.Rounded.Remove, "Smaller") }; Text("${s.readSize}", Modifier.widthIn(min = 40.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center); FilledTonalIconButton({ actions.run { core.store.set("readSize", "${s.readSize + 1}") } }, enabled = s.readSize < 32) { Icon(Icons.Rounded.Add, "Larger") } }
        Text("Paper"); Choices(listOf("app", "light", "sepia", "dark"), s.readPaper, { when (it) { "app" -> "Like the app"; "light" -> "White"; "sepia" -> "Sepia"; else -> "Dark" } }) { actions.run { core.store.set("readPaper", it) } }
    } }) }

private data class Selection(val block: Int, val range: IntRange)

@Composable
private fun TextReader(book: Book, text: BookText) {
    val core = LocalCore.current; val actions = LocalActions.current; val settings = LocalSettings.current; val context = LocalContext.current; val clip = LocalClipboardManager.current; val ui = rememberCoroutineScope()
    val marks = remember { core.db.books().marksOf(book.id) }.seen().orEmpty(); val byBlock = remember(marks) { marks.groupBy { it.place } }
    val list = rememberLazyListState(book.place.coerceIn(0, text.blocks.size - 1)); val place by remember { derivedStateOf { list.firstVisibleItemIndex } }
    var selection by remember { mutableStateOf<Selection?>(null) }; var editing by remember { mutableStateOf<Pair<Mark, Boolean>?>(null) }; var drawing by remember { mutableStateOf<Mark?>(null) }
    var contents by rememberSaveable { mutableStateOf(false) }; var look by rememberSaveable { mutableStateOf(false) }; val paper = paper(settings.readPaper)
    KeepPlace(book, { list.firstVisibleItemIndex }) { !list.canScrollForward && list.layoutInfo.totalItemsCount > 0 }
    BackHandler(contents || selection != null) { if (contents) contents = false else selection = null }
    fun go(to: Int) { contents = false; ui.launch { list.scrollToItem(to) } }
    fun picked(s: Selection, color: Int = 0) = marks.firstOrNull { it.kind == Mark.HIGHLIGHT && it.place == s.block && it.start == s.range.first && it.end == s.range.last + 1 } ?: Mark(bookId = book.id, kind = Mark.HIGHLIGHT, place = s.block, start = s.range.first, end = s.range.last + 1, text = text.blocks[s.block].text.substring(s.range), color = color)
    val bookmark = marks.firstOrNull { it.kind == Mark.BOOKMARK && it.place == place }

    Frame(if (contents) book.title else text.chapterOf(place)?.title ?: book.title, true, actions = {
        IconButton({ actions.run { if (bookmark == null) core.store.save(Mark(bookId = book.id, kind = Mark.BOOKMARK, place = place, text = text.blocks[place].text.take(120))) else core.store.deleteMark(bookmark.id) } }) { Icon(if (bookmark == null) Icons.Rounded.BookmarkBorder else Icons.Rounded.Bookmark, if (bookmark == null) "Add a bookmark" else "Remove the bookmark") }
        IconButton({ contents = !contents }) { Icon(Icons.AutoMirrored.Rounded.List, "Contents") }; IconButton({ look = true }) { Icon(Icons.Rounded.FormatSize, "How it looks") }
    }, bottom = { val s = selection
        if (!contents) Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            if (s == null) { val part = if (!list.canScrollForward) 1f else place.toFloat() / text.blocks.size; Bar(part, Modifier.height(4.dp)); Quiet("${(part * 100).toInt()}%", Modifier.align(Alignment.CenterHorizontally).padding(6.dp)) }
            else Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Dots(MarkColors, MarkNames, null) { c -> selection = null; actions.run { core.store.save(picked(s).copy(color = c)) } }; Spacer(Modifier.weight(1f))
                    IconButton({ clip.setText(AnnotatedString(text.blocks[s.block].text.substring(s.range))); selection = null; actions.say("Copied") }) { Icon(Icons.Rounded.ContentCopy, "Copy") }
                    IconButton({ shareText(context, "“${text.blocks[s.block].text.substring(s.range)}”\n${book.author}, ${book.title}"); selection = null }) { Icon(Icons.Rounded.Share, "Share") }
                    IconButton({ selection = null }) { Icon(Icons.Rounded.Close, "Cancel") } }
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) { val t = text.blocks[s.block].text
                    TextButton({ editing = picked(s) to true; selection = null }) { Text("Write a note") }; TextButton({ drawing = Mark(bookId = book.id, kind = Mark.DRAWING, place = s.block); selection = null }) { Text("Draw") }
                    TextButton({ selection = s.copy(range = TextPick.sentence(t, s.range)) }) { Text("Sentence") }; TextButton({ selection = s.copy(range = t.indices) }) { Text("Paragraph") } }
            }
        } }
    }) { padding ->
        if (contents) Contents(padding, marks, book, text.chapters.map { it.title to it.block }, text.chapterOf(place)?.block, { q -> text.find(q).map { Found(it, text.blocks[it].text, text.chapterOf(it)?.title.orEmpty()) } }, ::go)
        else LazyColumn(Modifier.fillMaxSize().background(paper.back).padding(padding), list, contentPadding = PaddingValues(22.dp, 16.dp, 22.dp, 60.dp)) {
            itemsIndexed(text.blocks, { i, _ -> i }) { i, block ->
                val here = byBlock[i].orEmpty()
                Column {
                    // The cover belongs to the first line, so that the numbers of the paragraphs stay as they are.
                    if (i == 0) BookCover(book.id, book.title, book.author, Modifier.align(Alignment.CenterHorizontally).padding(vertical = 14.dp).width(210.dp))
                    Paragraph(block, here, selection?.takeIf { it.block == i }?.range, paper, settings.readSize, { editing = it to false }) { range -> selection = range?.let { Selection(i, it) } }
                    here.filter { it.kind == Mark.HIGHLIGHT && it.note.isNotEmpty() }.forEach { m -> Surface({ editing = m to false }, Modifier.padding(bottom = 12.dp), shape = MaterialTheme.shapes.medium, color = MarkColors[m.color.coerceIn(0, 3)], contentColor = Ink) { Row(Modifier.fillMaxWidth().padding(12.dp, 10.dp), Arrangement.spacedBy(10.dp)) { Icon(Icons.Rounded.EditNote, "Your note"); Text(m.note, style = MaterialTheme.typography.bodyLarge) } } }
                    here.filter { it.kind == Mark.DRAWING }.forEach { m -> Drawing(remember(m.shape) { Stroke.read(m.shape) }, Modifier.padding(bottom = 14.dp).fillMaxWidth().aspectRatio(DRAWING_SHAPE).border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small).clickable(onClickLabel = "Change the drawing") { drawing = m }) }
                }
            }
            core.library.entry(book.id)?.let { e -> item("end") { Text("The end.\n\n" + (if (e.translator.isEmpty()) "" else "Translated by ${e.translator}. ") + "In the public domain. The text comes from Project Gutenberg's volunteers (book ${e.gutenberg})." + core.library.credits[e.id]?.let { "\n\nOn the cover: $it." }.orEmpty(), Modifier.padding(top = 20.dp), color = paper.front.copy(alpha = .75f), style = MaterialTheme.typography.bodyMedium) } }
        }
    }
    editing?.let { (m, isNew) -> MarkDialog(m, isNew && marks.none { it.id == m.id }, "${book.author}, ${book.title}") { editing = null } }
    drawing?.let { DrawDialog(it) { drawing = null } }
    if (look) LookDialog(true) { look = false }
}

/** Remembers where the reader is, a moment after every movement and when the page is left. */
@Composable
fun KeepPlace(book: Book, place: () -> Int, atEnd: () -> Boolean) { val core = LocalCore.current
    LaunchedEffect(book.id) { snapshotFlow { place() to atEnd() }.drop(1).collectLatest { (now, end) -> delay(500); core.store.moveTo(book, now)
        val old = core.db.books().book(book.id); if (old != null && (old.finishedAt != null) != end) core.db.books().save(old.copy(finishedAt = if (end) Instant.now() else null)) } }
    DisposableEffect(book.id) { onDispose { val now = place(); core.scope.launch { core.store.moveTo(book, now) } } } }

@Composable
private fun Paragraph(block: Block, marks: List<Mark>, chosen: IntRange?, paper: Paper, size: Int, open: (Mark) -> Unit, select: (IntRange?) -> Unit) {
    val lines = remember { arrayOfNulls<TextLayoutResult>(1) }; val haptic = LocalHapticFeedback.current; val pickColor = if (paper.dark) Color(0xFF6A5A3C) else Color(0xFFD9CFC0); val quick = remember { longArrayOf(0) }
    val shown = remember(block, marks, chosen, paper) { buildAnnotatedString { append(block.text)
        block.italics.forEach { addStyle(SpanStyle(fontStyle = FontStyle.Italic), it.first, it.last + 1) }
        // On dark paper the words turn dark on the colour of the marker, as on real paper.
        marks.filter { it.kind == Mark.HIGHLIGHT }.forEach { val end = it.end.coerceAtMost(block.text.length); if (it.start < end) addStyle(SpanStyle(background = MarkColors[it.color.coerceIn(0, 3)], color = Ink), it.start, end) }
        chosen?.let { addStyle(SpanStyle(background = pickColor, color = if (paper.dark) Color.White else Ink), it.first, (it.last + 1).coerceAtMost(block.text.length)) } } }
    val style = when (block.level) { 1 -> MaterialTheme.typography.headlineMedium.copy(fontSize = (size * 1.45f).sp, lineHeight = (size * 1.8f).sp); 2 -> MaterialTheme.typography.titleLarge.copy(fontSize = (size * 1.12f).sp, lineHeight = (size * 1.5f).sp); else -> { val s = if (Footnote.containsMatchIn(block.text)) size * .82f else size.toFloat(); TextStyle(fontFamily = Reading, fontSize = s.sp, lineHeight = (s * 1.58f).sp) } }
    Text(shown, Modifier.fillMaxWidth().padding(top = if (block.level == 1) 26.dp else if (block.level == 2) 12.dp else 0.dp, bottom = if (block.isHeading) 12.dp else 14.dp)
        .semantics { if (block.isHeading) heading(); customActions = listOf(CustomAccessibilityAction("Mark this paragraph") { select(block.text.indices); true }) }
        .pointerInput(block, marks) { detectTapGestures { at -> if (System.currentTimeMillis() - quick[0] < 300) return@detectTapGestures; val i = lines[0]?.getOffsetForPosition(at) ?: return@detectTapGestures; val hit = marks.lastOrNull { it.kind == Mark.HIGHLIGHT && i in it.start until it.end }; if (hit != null) open(hit) else select(null) } }
        .pointerInput(block) { var from = 0
            detectDragGesturesAfterLongPress(onDragStart = { at -> lines[0]?.let { from = it.getOffsetForPosition(at); TextPick.word(block.text, from)?.let { r -> haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); select(r) } } }, onDragEnd = { quick[0] = System.currentTimeMillis() }, onDragCancel = { quick[0] = System.currentTimeMillis() }) { change, _ -> change.consume()
                lines[0]?.let { TextPick.between(block.text, from, it.getOffsetForPosition(change.position))?.let(select) } } },
        style = style, color = paper.front, onTextLayout = { lines[0] = it })
}

/** "[A] ..." or "[12] ..." at the beginning. */
private val Footnote = Regex("^\\[[A-Z\\d]{1,3}]")

class Found(val place: Int, val text: String, val where: String)
private enum class Part(val title: String) { CHAPTERS("Chapters"), MARKS("Marked"), FIND("Find") }

/** Chapters, everything marked in this book, and a search. */
@Composable
fun Contents(padding: PaddingValues, marks: List<Mark>, book: Book, chapters: List<Pair<String, Int>>, current: Int?, find: (suspend (String) -> List<Found>)?, go: (Int) -> Unit) {
    var part by rememberSaveable { mutableStateOf(if (chapters.isNotEmpty()) Part.CHAPTERS else Part.MARKS) }; var words by rememberSaveable { mutableStateOf("") }
    val found by produceState<List<Found>?>(emptyList(), words) { if (words.trim().length < 2) value = emptyList() else { value = null; delay(300); value = withContext(Dispatchers.Default) { find!!(words) } } }
    Column(Modifier.fillMaxSize().padding(padding)) {
        Tabs(Part.entries.filter { it != Part.CHAPTERS || chapters.isNotEmpty() }.filter { it != Part.FIND || find != null }, part, { it.title }) { part = it }
        LazyColumn(Modifier.fillMaxSize().imePadding(), rememberLazyListState(if (part == Part.CHAPTERS) chapters.indexOfFirst { it.second == current }.coerceAtLeast(0) else 0), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { when (part) {
            Part.CHAPTERS -> items(chapters, { it.second }) { (title, at) -> Tile(onClick = { go(at) }, padding = 14.dp, color = if (at == current) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow) { Text(title, style = MaterialTheme.typography.bodyLarge) } }
            Part.MARKS -> { if (marks.isEmpty()) item { Empty(Icons.Rounded.BorderColor, "Nothing marked yet", "Hold your finger on a word and pull it along. Then choose a colour, write a note or draw.") }; items(marks, { it.id }) { MarkCard(it, book) { go(it.place) } } }
            Part.FIND -> { item { Input(words, { words = it }, "Find in this book") }; val f = found; if (f == null) item { Box(Modifier.fillMaxWidth().padding(20.dp), Alignment.Center) { CircularProgressIndicator() } } else { if (words.trim().length > 1) item { Quiet(if (f.isEmpty()) "Nothing was found." else if (f.size >= 200) "The first 200 places" else many(f.size, "place")) }
                items(f.take(200), { it.place }) { x -> Tile(onClick = { go(x.place) }, padding = 14.dp) { val at = TextSearch.fold(x.text).indexOf(TextSearch.fold(words.trim())).coerceAtLeast(0); Text((if (at > 60) "… " else "") + x.text.drop((at - 60).coerceAtLeast(0)).let { if (it.length > 200) it.take(200).substringBeforeLast(' ') + " …" else it }, style = MaterialTheme.typography.bodyLarge); if (x.where.isNotEmpty()) Quiet(x.where) } } } }
        } }
    }
}
