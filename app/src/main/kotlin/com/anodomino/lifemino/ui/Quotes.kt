package com.anodomino.lifemino.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import java.time.LocalDate

/** From right to left, larger and with more room between the lines, for the signs above and below the letters. */
@Composable
private fun ArabicWords(text: String, modifier: Modifier = Modifier) = Text(text, modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineSmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
    fontSize = 28.sp, lineHeight = 52.sp, letterSpacing = 0.sp, textDirection = androidx.compose.ui.text.style.TextDirection.Rtl, textAlign = androidx.compose.ui.text.style.TextAlign.Start))

/** The words of a quotation in the book font, large when they are short. */
@Composable
fun QuoteWords(quote: Quote, modifier: Modifier = Modifier) = Column(modifier) {
    val size = when { quote.text.length < 70 -> 27; quote.text.length < 120 -> 23; else -> 20 }
    if (quote.arabic.isNotEmpty()) ArabicWords(quote.copy(text = quote.arabic).marked, Modifier.padding(bottom = 14.dp))
    if (quote.isArabic) ArabicWords(quote.marked) else Text(quote.marked, style = MaterialTheme.typography.headlineSmall.copy(fontFamily = Serif, fontSize = size.sp, lineHeight = (size * 1.32).sp))
    Text(quote.author, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
}

@Composable
fun QuoteToday(today: LocalDate) = In(Section.LEARN) {
    val core = LocalCore.current; val nav = LocalNav.current; val settings = LocalSettings.current
    val quote = remember(today, settings.quoteTopics, settings.hiddenQuotes, settings.quranLanguage) { core.quotes.ofTheDay(settings, today) }
    Surface({ nav.go("quotes") }, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.head, contentColor = MaterialTheme.colorScheme.onHead) { QuoteWords(quote, Modifier.fillMaxWidth().padding(20.dp)) }
}

/** The topics to tick. At least one stays chosen. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun QuoteTopics(chosen: List<QuoteTopic>, onChange: (List<QuoteTopic>) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    for (topic in QuoteTopic.entries) FilterChip(topic in chosen, { val next = if (topic in chosen) chosen - topic else chosen + topic; if (next.isNotEmpty()) onChange(QuoteTopic.entries.filter { it in next }) }, { Text(topic.title) },
        leadingIcon = if (topic in chosen) { { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) } } else null)
}

@Composable
fun QuotesPage() {
    val core = LocalCore.current; val actions = LocalActions.current; val settings = LocalSettings.current; val today = today(); val context = LocalContext.current; val nav = LocalNav.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    val kept = remember { core.db.reflect().reflections() }.seen().orEmpty().filter { it.kind == "quote" }
    val quote = remember(today, step, settings.quoteTopics, settings.hiddenQuotes, settings.quranLanguage) { core.quotes.ofTheDay(settings, today, step) }
    Page("Quotes") {
        item { In(Section.LEARN) { Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.head, contentColor = MaterialTheme.colorScheme.onHead) {
            Column(Modifier.fillMaxWidth().padding(20.dp, 22.dp, 20.dp, 10.dp)) {
                QuoteWords(quote); if (quote.work.isNotEmpty()) Text(quote.work, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onHeadQuiet)
                val saved = kept.firstOrNull { it.text == quote.stored() }
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ step++ }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onHead), contentPadding = PaddingValues(0.dp)) { Text("Another one", style = MaterialTheme.typography.titleMedium) }
                    Spacer(Modifier.weight(1f))
                    IconButton({ actions.run { if (saved == null) core.store.save(Reflection(kind = "quote", text = quote.stored())) else core.store.deleteReflection(saved.id) } }) { Icon(if (saved == null) Icons.Rounded.FavoriteBorder else Icons.Rounded.Favorite, if (saved == null) "Keep this quote" else "Remove from kept quotes") }
                    IconButton({ context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, listOf(quote.arabic, quote.marked, quote.source).filter { it.isNotEmpty() }.joinToString("\n")), null)) }) { Icon(Icons.Rounded.Share, "Share") }
                    IconButton({ val before = settings.hiddenQuotes; actions.run({ actions.undo("You will not see this quote again") { core.store.set("hiddenQuotes", before.joinToString(",").ifEmpty { null }) } }) { core.store.set("hiddenQuotes", (before + quote.key).joinToString(",")) } }) { Icon(Icons.Rounded.VisibilityOff, "Never show this quote") }
                }
            }
        } } }
        item { Heading("Whose words would you like?") }
        item { QuoteTopics(settings.quoteTopics) { list -> actions.run { core.store.set("quoteTopics", list.joinToString(",") { it.id }) } } }
        if (QuoteTopic.QURAN in settings.quoteTopics) item { Column { Text("Quran verses in", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); Choices(QuranLanguage.entries, settings.quranLanguage, { it.title }) { language -> actions.run { core.store.set("quranLanguage", language.id) } } } }
        item { val count = remember(settings.quoteTopics) { settings.quoteTopics.sumOf { core.quotes.list(it).size } }; Quiet("${java.text.NumberFormat.getIntegerInstance().format(count)} quotes in your choice. The topics take turns, one each day.") }
        if (kept.isNotEmpty()) item { Heading("Quotes you kept") }
        items(kept, { it.id }) { k -> Tile { Row { Column(Modifier.weight(1f)) { Text(Quote(OwnPrayer.name(k.text), "").marked, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = Serif)); Quiet(OwnPrayer.words(k.text), Modifier.padding(top = 4.dp)) }
            IconButton({ actions.run({ actions.undo("Removed") { core.store.save(k) } }) { core.store.deleteReflection(k.id) } }) { Icon(Icons.Rounded.Close, "Remove") } } } }
    }
}
private fun Quote.stored() = "$text\n$source"

/** The names to choose from for tasks, activities and goals. */
@Composable
fun CategoriesPage() {
    val core = LocalCore.current; val actions = LocalActions.current; val settings = LocalSettings.current
    val tasks = remember { core.db.plan().tasks() }.seen(); val activities = remember { core.db.plan().activities() }.seen(); val goals = remember { core.db.plan().goals() }.seen()
    var name by rememberSaveable { mutableStateOf("") }; var renaming by rememberSaveable { mutableStateOf<String?>(null) }; var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    Page("Task categories") {
        if (tasks == null || activities == null || goals == null) return@Page
        val used = tasks.map { it.category } + activities.map { it.category } + goals.map { it.category }
        item { Quiet("You can choose one of these for a task, an activity or a goal.") }
        item { Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Input(name, { name = it }, "New category", Modifier.weight(1f)); FilledIconButton({ actions.run({ name = "" }) { core.store.addCategory(name) } }, Modifier.padding(top = 6.dp).size(52.dp)) { Icon(Icons.Rounded.Add, "Add category") } } }
        items(Categories.merge(settings.categories, used), { it.lowercase() }) { c ->
            val count = used.count { it.equals(c, true) }
            Tile(padding = 0.dp) { Row(Modifier.clickable { renaming = c }.padding(16.dp, 8.dp, 6.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(c, style = MaterialTheme.typography.bodyLarge); if (count > 0) Quiet("Used $count ${if (count == 1) "time" else "times"}") }
                IconButton({ renaming = c }) { Icon(Icons.Rounded.Edit, "Rename $c") }; IconButton({ deleting = c }) { Icon(Icons.Rounded.DeleteOutline, "Delete $c") }
            } }
        }
    }
    renaming?.let { old -> var new by rememberSaveable(old) { mutableStateOf(old) }
        AlertDialog({ renaming = null }, { TextButton({ actions.run({ renaming = null }) { core.store.renameCategory(old, new) } }) { Text("Save") } }, dismissButton = { TextButton({ renaming = null }) { Text("Cancel") } }, title = { Text("Rename category") }, text = { Input(new, { new = it }, "Name") }) }
    deleting?.let { c -> Confirm("Delete the category “$c”? Its tasks, activities and goals stay, without a category.", "Delete", { deleting = null }) { deleting = null; actions.run { core.store.deleteCategory(c) } } }
}
