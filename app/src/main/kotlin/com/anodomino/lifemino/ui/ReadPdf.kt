package com.anodomino.lifemino.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import java.io.File
import kotlinx.coroutines.*

private enum class Tool { READ, AREA, PEN, ERASER }

/** One page at a time. Reading, marking and drawing never get in each other's way: a tool is chosen first. Two fingers always make it larger. */
@Composable
fun PdfReader(book: Book, file: File) {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current; val settings = LocalSettings.current; val ui = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    val pdf by produceState<PdfFile?>(null, file) { try { value = PdfFile.open(file) } catch (e: InputProblem) { problem = e.message }; awaitDispose { value?.close() } }
    val now = pdf
    if (now == null) { Page(book.title) { problem?.let { item { Empty(Icons.Rounded.BrokenImage, "This book cannot be opened", it) } } }; return }
    val marks = remember { core.db.books().marksOf(book.id) }.seen().orEmpty(); val pager = rememberPagerState(book.place.coerceIn(0, now.pages - 1)) { now.pages }; val page = pager.currentPage
    var tool by rememberSaveable { mutableStateOf(Tool.READ) }; var marker by rememberSaveable { mutableIntStateOf(0) }; var pen by rememberSaveable { mutableIntStateOf(1) }
    var contents by rememberSaveable { mutableStateOf(false) }; var look by rememberSaveable { mutableStateOf(false) }; var deleting by rememberSaveable { mutableStateOf(false) }; var naming by rememberSaveable { mutableStateOf(false) }; var menu by remember { mutableStateOf(false) }; var jump by rememberSaveable { mutableStateOf<String?>(null) }
    var picked by remember(page) { mutableStateOf<PdfFile.Picked?>(null) }; var editing by remember { mutableStateOf<Pair<Mark, Boolean>?>(null) }; var zoomed by remember(page) { mutableStateOf(false) }
    KeepPlace(book, { pager.currentPage }) { pager.currentPage == now.pages - 1 && now.pages > 1 }
    BackHandler(contents || picked != null || tool != Tool.READ) { if (contents) contents = false else if (picked != null) picked = null else tool = Tool.READ }
    fun go(to: Int) { contents = false; ui.launch { pager.scrollToPage(to.coerceIn(0, now.pages - 1)) } }
    val drawing = marks.firstOrNull { it.kind == Mark.DRAWING && it.place == page }; val bookmark = marks.firstOrNull { it.kind == Mark.BOOKMARK && it.place == page }
    fun highlight(found: PdfFile.Picked, color: Int) = Mark(bookId = book.id, kind = Mark.HIGHLIGHT, place = page, text = found.text, color = color, shape = Area.write(found.areas))

    Frame(book.title, true, actions = {
        IconButton({ actions.run { if (bookmark == null) core.store.save(Mark(bookId = book.id, kind = Mark.BOOKMARK, place = page)) else core.store.deleteMark(bookmark.id) } }) { Icon(if (bookmark == null) Icons.Rounded.BookmarkBorder else Icons.Rounded.Bookmark, if (bookmark == null) "Add a bookmark" else "Remove the bookmark") }
        IconButton({ contents = !contents }) { Icon(Icons.AutoMirrored.Rounded.List, "Contents") }
        Box { IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }; DropdownMenu(menu, { menu = false }) { DropdownMenuItem({ Text("How it looks") }, { menu = false; look = true }); DropdownMenuItem({ Text("Title and author") }, { menu = false; naming = true }); DropdownMenuItem({ Text("Delete this book") }, { menu = false; deleting = true }) } }
    }, bottom = { if (!contents) Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 6.dp)) {
        val p = picked
        if (p != null) Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) { val context = LocalContext.current; val clip = LocalClipboardManager.current
            Dots(MarkColors, MarkNames, null) { c -> marker = c; picked = null; actions.run { core.store.save(highlight(p, c)) } }; Spacer(Modifier.weight(1f))
            IconButton({ editing = highlight(p, marker) to true; picked = null }) { Icon(Icons.Rounded.EditNote, "Write a note") }
            IconButton({ clip.setText(androidx.compose.ui.text.AnnotatedString(p.text)); picked = null; actions.say("Copied") }) { Icon(Icons.Rounded.ContentCopy, "Copy") }; IconButton({ shareText(context, "“${p.text}”\n" + listOf(book.author, book.title).filter { it.isNotEmpty() }.joinToString(", ")); picked = null }) { Icon(Icons.Rounded.Share, "Share") } }
        else {
            if (tool == Tool.PEN || tool == Tool.ERASER) Row(verticalAlignment = Alignment.CenterVertically) { Dots(PenColors, PenNames, if (tool == Tool.PEN) pen else null) { pen = it; tool = Tool.PEN }; Spacer(Modifier.weight(1f)); PenTools(tool == Tool.ERASER, { tool = if (it) Tool.ERASER else Tool.PEN }, drawing != null) { actions.run { core.store.save(drawing!!.copy(shape = Stroke.write(Stroke.read(drawing.shape).dropLast(1)))) } } }
            if (tool == Tool.AREA) Row(verticalAlignment = Alignment.CenterVertically) { Dots(MarkColors, MarkNames, marker) { marker = it }; Quiet("Pull over the place to mark", Modifier.weight(1f).padding(start = 8.dp)) }
            Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                IconToggleButton(tool == Tool.READ, { tool = Tool.READ }) { Icon(Icons.AutoMirrored.Rounded.MenuBook, "Read", tint = tint(tool == Tool.READ)) }
                IconToggleButton(tool == Tool.AREA, { tool = if (it) Tool.AREA else Tool.READ }) { Icon(Icons.Rounded.BorderColor, "Marker", tint = tint(tool == Tool.AREA)) }
                IconToggleButton(tool == Tool.PEN, { tool = if (it) Tool.PEN else Tool.READ }) { Icon(Icons.Rounded.Draw, "Pen", tint = tint(tool == Tool.PEN || tool == Tool.ERASER)) }
                Spacer(Modifier.weight(1f)); TextButton({ jump = "" }) { Text("${page + 1} of ${now.pages}", style = MaterialTheme.typography.titleSmall) }
            }
        }
    } } }) { padding ->
        if (contents) Contents(padding, marks, book, emptyList(), null, if (!now.knowsWords) null else { words -> buildList { for (n in 0 until now.pages) { if (now.find(n, words.trim()).isNotEmpty()) add(Found(n, "Page ${n + 1}", "")); if (size >= 200) break } } }, ::go)
        else HorizontalPager(pager, Modifier.fillMaxSize().background(if (settings.readPaper == "dark") Color(0xFF0B0A09) else MaterialTheme.colorScheme.surfaceVariant).padding(padding), userScrollEnabled = tool == Tool.READ && !zoomed && picked == null, beyondViewportPageCount = 1) { n ->
            PdfPage(now, n, n == page, marks.filter { it.place == n }, picked.takeIf { n == page }, tool, marker, pen, settings.readPaper == "dark", { if (n == page) zoomed = it }, { picked = it }, { editing = it to false },
                { area -> tool = Tool.READ; ui.launch { // Only words that really stand in the marked place belong to it.
                    val found = now.pick(n, area.left to area.top, area.right to area.bottom)?.takeIf { p -> p.areas.all { (it.top + it.bottom) / 2 in area.top..area.bottom } }; actions.run { core.store.save(Mark(bookId = book.id, kind = Mark.HIGHLIGHT, place = n, color = marker, text = found?.text.orEmpty(), shape = Area.write(listOf(area)))) } } },
                { strokes -> actions.run { val old = core.db.books().allMarks().firstOrNull { it.bookId == book.id && it.kind == Mark.DRAWING && it.place == n }; core.store.save((old ?: Mark(bookId = book.id, kind = Mark.DRAWING, place = n)).copy(shape = Stroke.write(strokes))) } })
        }
    }
    editing?.let { (m, isNew) -> MarkDialog(m, isNew, listOf(book.author, book.title).filter { it.isNotEmpty() }.joinToString(", ")) { editing = null } }
    if (look) LookDialog(false) { look = false }
    if (naming) BookDialog(book) { naming = false }
    jump?.let { text -> EditDialog("Go to page", { jump = null }, { text.trim().toIntOrNull()?.let { go(it - 1); jump = null } ?: actions.say("Please enter a number from 1 to ${now.pages}.") }) { Input(text, { jump = it }, "Page, 1 to ${now.pages}", number = true) } }
    if (deleting) Confirm("Delete this book with its ${many(marks.size, "mark")}? The file you added it from stays where it is.", "Delete", { deleting = false }) { deleting = false; actions.run(nav.back) { core.store.deleteBook(book.id) } }
}

@Composable private fun tint(on: Boolean) = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant

@Composable
private fun PdfPage(pdf: PdfFile, number: Int, current: Boolean, marks: List<Mark>, picked: PdfFile.Picked?, tool: Tool, marker: Int, pen: Int, dark: Boolean, onZoom: (Boolean) -> Unit, onPick: (PdfFile.Picked?) -> Unit, onOpen: (Mark) -> Unit, onArea: (Area) -> Unit, onDraw: (List<Stroke>) -> Unit) {
    var box by remember { mutableStateOf(IntSize.Zero) }; var zoom by remember { mutableFloatStateOf(1f) }; var shift by remember { mutableStateOf(Offset.Zero) }; val ui = rememberCoroutineScope(); val haptic = LocalHapticFeedback.current; val actions = LocalActions.current
    LaunchedEffect(current) { if (!current) { zoom = 1f; shift = Offset.Zero } }
    val shape by produceState<Float?>(null) { value = pdf.shape(number) }; val ratio = shape
    // The page as large as it fits.
    val paper = if (ratio == null || box == IntSize.Zero) Size.Zero else if (box.width * ratio <= box.height) Size(box.width.toFloat(), box.width * ratio) else Size(box.height / ratio, box.height.toFloat())
    val fine = zoom > 1.4f
    val picture by produceState<ImageBitmap?>(null, paper, fine) { if (paper.width > 0) pdf.picture(number, (paper.width * if (fine) 2.4f else 1f).toInt().coerceAtMost(2800))?.let { value = it.asImageBitmap() } }
    val saved = marks.firstOrNull { it.kind == Mark.DRAWING }; val lines = remember(saved?.shape) { Stroke.read(saved?.shape.orEmpty()) }; val areas = remember(marks) { marks.filter { it.kind == Mark.HIGHLIGHT }.map { it to Area.read(it.shape) } }
    var drawn by remember { mutableStateOf<List<Pair<Int, Int>>>(emptyList()) }; var kept by remember(lines) { mutableStateOf(lines) }
    val latest by rememberUpdatedState(kept); val tools by rememberUpdatedState(tool); val penNow by rememberUpdatedState(pen); val size by rememberUpdatedState(paper); val all by rememberUpdatedState(areas)
    fun toPage(at: Offset): Pair<Int, Int> { val middle = Offset(box.width / 2f, box.height / 2f); val q = middle + (at - middle - shift) / zoom; return ((q.x - (box.width - size.width) / 2) * Stroke.FULL / size.width).toInt().coerceIn(0, Stroke.FULL) to ((q.y - (box.height - size.height) / 2) * Stroke.FULL / size.height).toInt().coerceIn(0, Stroke.FULL) }
    fun move(by: Float, pan: Offset) { zoom = (zoom * by).coerceIn(1f, 6f); val x = (size.width * zoom - box.width).coerceAtLeast(0f) / 2; val y = (size.height * zoom - box.height).coerceAtLeast(0f) / 2; shift = (shift + pan).let { Offset(it.x.coerceIn(-x, x), it.y.coerceIn(-y, y)) }; onZoom(zoom > 1.01f) }

    Box(Modifier.fillMaxSize().clipToBounds().onSizeChanged { box = it }.semantics { contentDescription = "Page ${number + 1}" }
        .pointerInput(Unit) { awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false); if (size.width <= 0) return@awaitEachGesture
            val drawing = tools != Tool.READ; var many = false; var moved = false; var way = Offset.Zero
            if (drawing) { down.consume(); drawn = listOf(toPage(down.position)); if (tools == Tool.ERASER) kept = kept.filterNot { it.isNear(drawn[0].first, drawn[0].second, 160) } }
            while (true) { val event = awaitPointerEvent(); val pressed = event.changes.filter { it.pressed }; if (pressed.isEmpty()) { if (drawing) event.changes.forEach { it.consume() }; break }
                if (pressed.size > 1) { if (!many) { many = true; drawn = emptyList() }; move(event.calculateZoom(), event.calculatePan()); event.changes.forEach { it.consume() } }
                else if (many) event.changes.forEach { it.consume() }
                else if (drawing) { val p = toPage(pressed[0].position); pressed[0].consume(); if (tools == Tool.ERASER) kept = kept.filterNot { it.isNear(p.first, p.second, 160) } else drawn = if (tools == Tool.AREA) listOf(drawn.first(), p) else drawn + p }
                // One finger moves a page that was made larger.
                else if (zoom > 1.01f && !pressed[0].isConsumed) { way += pressed[0].positionChange(); if (!moved && way.getDistance() > viewConfiguration.touchSlop) moved = true; if (moved) { move(1f, pressed[0].positionChange()); pressed[0].consume() } } }
            if (drawing && !many && drawn.isNotEmpty()) when (tools) {
                Tool.PEN -> { kept = kept + com.anodomino.lifemino.core.Stroke(penNow, 45, com.anodomino.lifemino.core.Stroke.thin(drawn)); onDraw(kept) }
                Tool.ERASER -> if (kept.size != lines.size || latest != lines) onDraw(kept)
                Tool.AREA -> { val a = drawn.first(); val b = drawn.last(); val area = Area(minOf(a.first, b.first), minOf(a.second, b.second), maxOf(a.first, b.first), maxOf(a.second, b.second)); if (area.right - area.left > 150 && area.bottom - area.top > 60) onArea(area) }
                Tool.READ -> {} }
            drawn = emptyList()
        } }
        .pointerInput(tool) { if (tool == Tool.READ) detectTapGestures(onDoubleTap = { if (zoom > 1.01f) { zoom = 1f; shift = Offset.Zero; onZoom(false) } else move(2.4f, (Offset(box.width / 2f, box.height / 2f) - it) * 1.4f) }) { at -> val p = toPage(at); val hit = all.lastOrNull { (_, a) -> a.any { p in it } }; if (hit != null) onOpen(hit.first) else onPick(null) } }
        .pointerInput(tool) { if (tool == Tool.READ) { var from = 0 to 0; var job: Job? = null
            detectDragGesturesAfterLongPress(onDragStart = { at -> from = toPage(at); haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); job = ui.launch { val word = pdf.pick(number, from, from); if (word != null) onPick(word) else actions.say(if (pdf.knowsWords) "There are no words to pick here. Use the marker below for a picture or a scanned page." else "This Android cannot pick words in a PDF. Use the marker below.") } }) { change, _ -> change.consume(); val to = toPage(change.position); job?.cancel(); job = ui.launch { pdf.pick(number, from, to)?.let(onPick) } } } }) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = shift.x; translationY = shift.y }) {
            if (paper.width <= 0) return@Canvas
            val at = Offset((this.size.width - paper.width) / 2, (this.size.height - paper.height) / 2)
            fun Area.on() = Rect(at.x + left * paper.width / Stroke.FULL, at.y + top * paper.height / Stroke.FULL, at.x + right * paper.width / Stroke.FULL, at.y + bottom * paper.height / Stroke.FULL)
            fun mark(a: Area, color: Color) = a.on().let { drawRect(color, it.topLeft, it.size, blendMode = if (dark) BlendMode.SrcOver else BlendMode.Multiply, alpha = if (dark) .38f else 1f) }
            drawRect(if (dark) Color(0xFF141210) else Color.White, at, paper)
            picture?.let { drawImage(it, dstOffset = IntOffset(at.x.toInt(), at.y.toInt()), dstSize = IntSize(paper.width.toInt(), paper.height.toInt()), colorFilter = if (dark) Inverted else null, filterQuality = FilterQuality.Medium) }
            areas.forEach { (m, list) -> list.forEach { mark(it, MarkColors[m.color.coerceIn(0, 3)]) } }
            picked?.areas?.forEach { mark(it, Color(0xFFD9CFC0)) }
            strokes(kept, paper, at, dark)
            if (drawn.size > 1 || tool == Tool.PEN && drawn.isNotEmpty()) if (tool == Tool.PEN) strokes(listOf(com.anodomino.lifemino.core.Stroke(pen, 45, drawn)), paper, at, dark) else if (tool == Tool.AREA) { val a = drawn.first(); val b = drawn.last(); mark(Area(minOf(a.first, b.first), minOf(a.second, b.second), maxOf(a.first, b.first), maxOf(a.second, b.second)), MarkColors[marker]) }
        }
        if (picture == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
    }
}

/** Light becomes dark, and colours keep their tone as well as they can. */
private val Inverted = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(-.88f, 0f, 0f, 0f, 244f, 0f, -.88f, 0f, 0f, 242f, 0f, 0f, -.88f, 0f, 240f, 0f, 0f, 0f, 1f, 0f)))
