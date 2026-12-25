package com.anodomino.lifemino.ui

import android.content.Intent
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import java.io.File
import java.time.Instant
import kotlinx.coroutines.*

private val covers = listOf(Color(0xFF6B4630) to Color(0xFFFFD9A8), Color(0xFF1F5B5C) to Color(0xFFF1D7A0), Color(0xFF7A2E4D) to Color(0xFFFFC98A), Color(0xFF2C5E35) to Color(0xFFCBEFC9), Color(0xFF9C3D22) to Color(0xFFFFD9A8), Color(0xFF3B332C) to Color(0xFFFFC83D), Color(0xFF8A5A00) to Color(0xFFFFE9C4))

/** The pictures of the last covers, so that a shelf does not flicker while it is moved. */
private val kept = android.util.LruCache<String, ImageBitmap>(40)

/** A free book has a painting above its title. An own PDF shows the picture its owner chose, or else its first page. */
@Composable
fun BookCover(id: String, title: String, author: String, modifier: Modifier = Modifier) {
    val core = LocalCore.current; val free = id.startsWith(Library.PREFIX); val (back, accent) = covers[Math.floorMod(title.hashCode(), covers.size)]
    val own = if (free) null else remember(id) { core.db.diary().media() }.seen()?.firstOrNull { it.owner == Media.COVER && it.ownerId == id }; val key = own?.sha256 ?: id
    val picture by produceState(kept.get(key), key) { if (value == null) value = withContext(Dispatchers.IO) { runCatching { if (free) core.context.assets.open("books/covers/${id.removePrefix(Library.PREFIX)}.webp").use { android.graphics.BitmapFactory.decodeStream(it) }?.asImageBitmap()
        else if (own != null) smallPicture(core.media.file(own)) else firstPage(core, id) }.getOrNull() }?.also { kept.put(key, it) } }
    // The words on a cover belong to the picture. The same words stand below it in the size the user likes.
    val density = LocalDensity.current; fun size(dp: Float) = with(density) { dp.dp.toSp() }
    BoxWithConstraints(modifier.aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small).background(back).clearAndSetSemantics { contentDescription = title }) { val unit = maxWidth.value / 118
        if (free) Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).background(back)) { picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
            Box(Modifier.fillMaxWidth().height(2.dp).background(accent))
            Column(Modifier.fillMaxSize().padding((8 * unit).dp, (5 * unit).dp), Arrangement.Center) {
                Text(title, style = TextStyle(fontFamily = Serif, fontSize = size(12.5f * unit), lineHeight = size(14.5f * unit)), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(author, Modifier.padding(top = (3 * unit).dp), style = TextStyle(fontFamily = Display, fontSize = size(9.5f * unit), lineHeight = size(11f * unit)), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Text(title, Modifier.padding((10 * unit).dp), style = TextStyle(fontFamily = Serif, fontSize = size(14f * unit), lineHeight = size(17f * unit)), color = Color.White, maxLines = 5, overflow = TextOverflow.Ellipsis)
            picture?.let { Image(it, null, Modifier.fillMaxSize().background(Color.White), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
        }
    }
}

private fun smallPicture(file: File): ImageBitmap = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(file)) { d, info, _ -> d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE; val part = 600f / maxOf(info.size.width, info.size.height)
    if (part < 1) d.setTargetSize((info.size.width * part).toInt().coerceAtLeast(1), (info.size.height * part).toInt().coerceAtLeast(1)) }.asImageBitmap()

private suspend fun firstPage(core: com.anodomino.lifemino.Core, id: String): ImageBitmap? = withContext(Dispatchers.IO) {
    val file = core.media.file(core.db.diary().mediaOf(Media.BOOK, id).firstOrNull() ?: return@withContext null)
    val kept = File(File(core.context.cacheDir, "covers").apply { mkdirs() }, file.name + ".jpg")
    if (!kept.exists()) PdfFile.open(file).use { pdf -> pdf.picture(0, 360)?.let { p -> kept.outputStream().use { p.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) } } }
    android.graphics.BitmapFactory.decodeFile(kept.path)?.asImageBitmap()
}

private fun Book.read() = if (finishedAt != null) "Finished" else if (pages <= 1) "" else if (isPdf) "Page ${place + 1} of $pages" else "${(100L * place / pages)}% read"

@Composable
private fun OnShelf(id: String, title: String, author: String, note: String, onClick: () -> Unit) = Column(Modifier.width(118.dp).clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(bottom = 6.dp)) {
    BookCover(id, title, author, Modifier.fillMaxWidth()); Text(title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis); Quiet(note, lines = 1)
}

@Composable
fun BooksPage() {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current; val context = LocalContext.current
    val books = remember { core.db.books().books() }.seen(); val marks = remember { core.db.books().marks() }.seen(); var words by rememberSaveable { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var editing by remember { mutableStateOf<Book?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) { busy = true; var added: Book? = null
        actions.run({ editing = added }) { try {
            val name = withContext(Dispatchers.IO) { context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.orEmpty().removeSuffix(".pdf").removeSuffix(".PDF").replace('_', ' ').trim()
            val id = newId(); val media = core.media.addPdf(uri, id)
            // It is opened once before it is kept, so a broken or locked file never ends up on the shelf.
            val pages = try { PdfFile.open(core.media.file(media)).use { it.pages } } catch (problem: Exception) { if (core.db.diary().allMedia().none { it.fileName == media.fileName }) core.media.file(media).delete(); throw problem }
            added = Book(id = id, title = name.ifEmpty { "My book" }.take(MAX_TITLE), kind = Book.PDF, pages = pages); core.store.addPdf(added!!, media)
        } finally { busy = false } } } }
    Page("Books", root = true) {
        if (books == null || marks == null) return@Page
        item { Input(words, { words = it }, "Search titles and authors") }
        val free = core.library.entries.filter { TextSearch.matches(words, it.title, it.author, it.translator) }; val own = books.filter { it.isPdf && TextSearch.matches(words, it.title, it.author) }
        val current = books.filter { it.finishedAt == null && it.place > 0 }.take(6)
        if (words.isBlank() && current.isNotEmpty()) { item { Heading("Keep reading") }; item { LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(current, { it.id }) { b -> OnShelf(b.id, b.title, b.author, b.read()) { nav.go("read/${b.id}") } } } } }
        if (words.isBlank() && marks.isNotEmpty()) item { Line("Your highlights and notes", many(marks.size, "mark") + " in " + many(marks.map { it.bookId }.distinct().size, "book"), Icons.Rounded.BorderColor, { nav.go("marks") }) }
        if (words.isBlank() || own.isNotEmpty()) {
            item { Heading("Your PDFs", if (own.isEmpty()) null else "Add") { pick.launch(arrayOf("application/pdf")) } }
            if (busy) item { Tile { Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(24.dp)); Text("Copying your book…") } } }
            else if (own.isEmpty()) item { Line("Add your own PDF", "Read it here, with highlights, notes and drawings on the page", Icons.Rounded.PictureAsPdf, { pick.launch(arrayOf("application/pdf")) }) }
            if (own.isNotEmpty()) item { LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(own, { it.id }) { b -> OnShelf(b.id, b.title, b.author, b.read().ifEmpty { many(b.pages, "page") }) { nav.go("read/${b.id}") } } } }
        }
        for ((shelf, title) in listOf("philosophy" to "Philosophy", "self" to "Self-help and life stories")) { val list = free.filter { it.shelf == shelf }
            if (list.isNotEmpty()) { item { Heading(title) }; item { LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(list, { it.id }) { e -> OnShelf(e.bookId, e.title, e.author, e.author) { nav.go("read/${e.bookId}") } } } } } }
        if (words.isNotBlank() && free.isEmpty() && own.isEmpty()) item { Empty(Icons.Rounded.SearchOff, "Not on the shelf", "The free books are classics whose rights have ended. You can add newer ones as your own PDF.") }
        if (words.isBlank()) item { Quiet("${core.library.entries.size} classics come with the app and work without internet. Newer books are protected by copyright; add those you own as a PDF.", Modifier.padding(top = 8.dp)) }
    }
    editing?.let { BookDialog(it) { editing = null } }
}

/** Title, author and cover of an own PDF. */
@Composable
fun BookDialog(book: Book, close: () -> Unit) { val core = LocalCore.current; val actions = LocalActions.current; var title by rememberSaveable { mutableStateOf(book.title) }; var author by rememberSaveable { mutableStateOf(book.author) }
    EditDialog("Your book", close, { actions.run(close) { core.store.save((core.db.books().book(book.id) ?: book).copy(title = title, author = author)) } }) { Input(title, { title = it }, "Title"); Input(author, { author = it }, "Author")
        val own = remember(book.id) { core.db.diary().media() }.seen()?.any { it.owner == Media.COVER && it.ownerId == book.id } == true
        val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) actions.run { core.store.setCover(book.id, core.media.add(uri, Media.COVER, book.id)) } }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) { BookCover(book.id, title, author, Modifier.width(72.dp))
            Column { TextButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Choose a cover") }; if (own) TextButton({ actions.run { core.store.setCover(book.id, null) } }) { Text("Use the first page") } } }
    } }

fun shareText(context: android.content.Context, text: String) = context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))

/** Everything that was marked, in one book or in all. */
@Composable
fun MarksPage(id: String) {
    val core = LocalCore.current; val nav = LocalNav.current; val context = LocalContext.current; val actions = LocalActions.current
    val books = remember { core.db.books().books() }.seen(); val all = remember { core.db.books().marks() }.seen(); var words by rememberSaveable { mutableStateOf("") }
    val marks = all?.filter { (id.isEmpty() || it.bookId == id) && TextSearch.matches(words, it.text, it.note) }
    Page("Highlights and notes", actions = { if (!marks.isNullOrEmpty()) IconButton({ shareText(context, books.orEmpty().mapNotNull { b -> marks.filter { it.bookId == b.id && (it.text + it.note).isNotEmpty() }.ifEmpty { null }?.let { list -> "${b.title}, ${b.author}".trim(',', ' ') + "\n\n" + list.joinToString("\n\n") { m -> listOf(m.text.takeIf { it.isNotEmpty() }?.let { "“$it”" }, m.note.ifEmpty { null }).filterNotNull().joinToString("\n") } } }.joinToString("\n\n\n")) }) { Icon(Icons.Rounded.Share, "Share all") } }) {
        if (books == null || marks == null) return@Page
        if (all.isEmpty()) { item { Empty(Icons.Rounded.BorderColor, "Nothing marked yet", "In a book, hold your finger on a word and pull it along. Then choose a colour, write a note or draw.") }; return@Page }
        item { Input(words, { words = it }, "Search your marks") }
        for (b in books) { val mine = marks.filter { it.bookId == b.id }; if (mine.isEmpty()) continue
            item(b.id) { Heading(b.title) }
            items(mine, { it.id }) { m -> MarkCard(m, b) { actions.run({ nav.go("read/${b.id}") }) { core.store.moveTo(b, m.place) } } } }
    }
}

@Composable
fun MarkCard(mark: Mark, book: Book, onClick: () -> Unit) = Tile(onClick = onClick, padding = 0.dp) { Row(Modifier.height(IntrinsicSize.Min)) {
    Box(Modifier.width(7.dp).fillMaxHeight().background(if (mark.kind == Mark.HIGHLIGHT) MarkColors[mark.color.coerceIn(0, 3)] else MaterialTheme.colorScheme.outlineVariant))
    Column(Modifier.weight(1f).padding(14.dp, 12.dp)) {
        if (mark.text.isNotEmpty()) Text(mark.text, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = Reading), maxLines = 8, overflow = TextOverflow.Ellipsis)
        if (mark.kind == Mark.DRAWING) if (book.isPdf) Text("Drawn on the page") else Drawing(remember(mark.shape) { Stroke.read(mark.shape) }, Modifier.fillMaxWidth().aspectRatio(DRAWING_SHAPE))
        if (mark.kind == Mark.BOOKMARK && mark.text.isEmpty()) Text("Bookmark")
        if (mark.kind == Mark.HIGHLIGHT && mark.text.isEmpty()) Text("A marked place")
        if (mark.note.isNotEmpty()) Text(mark.note, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge)
        Quiet((if (book.isPdf) "Page ${mark.place + 1}" else "${100L * mark.place / book.pages.coerceAtLeast(1)}% into the book") + ", " + mark.createdAt.local().toLocalDate().short().let { if (it in listOf("Today", "Yesterday")) it.lowercase() else it }, Modifier.padding(top = 6.dp))
    }
} }
