package com.anodomino.lifemino.widget

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.*
import androidx.glance.*
import androidx.glance.action.clickable
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.color.ColorProvider
import androidx.glance.layout.*
import androidx.glance.text.*
import com.anodomino.lifemino.App
import com.anodomino.lifemino.Core
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.Task
import com.anodomino.lifemino.ui.*
import com.anodomino.lifemino.work.Links
import java.time.*
import java.time.format.DateTimeFormatter

private val front = ColorProvider(Ink, Color(0xFFF0ECE6))
private val quiet = ColorProvider(Color(0xFF5B554D), Color(0xFFC6BFB5))
/** Each widget has the colour of its part of the app. */
private fun back(section: Section) = when (section) { Section.TODAY -> ColorProvider(Color.White, Color(0xFF221F1C)); Section.LEARN -> ColorProvider(Sun, Color(0xFF4A3808)); else -> ColorProvider(section.soft, section.softDark) }
private fun accent(section: Section) = ColorProvider(section.strong, section.strongDark)

@Composable
private fun Card(context: Context, route: String, section: Section = Section.of(route), centred: Boolean = false, content: @Composable ColumnScope.() -> Unit) = Column(
    GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(22.dp).background(back(section)).padding(14.dp).clickable(actionStartActivity(Links.intent(context, route))), verticalAlignment = if (centred) Alignment.CenterVertically else Alignment.Top) { content() }

@Composable private fun Title(text: String, section: Section) = Box(GlanceModifier.padding(bottom = 6.dp)) { Text(text, style = TextStyle(accent(section), 15.sp, FontWeight.Bold)) }
@Composable private fun Body(text: String, lines: Int = 4, size: TextUnit = 14.sp) = Text(text, maxLines = lines, style = TextStyle(front, size))
@Composable private fun Small(text: String, lines: Int = 1) = Text(text, maxLines = lines, style = TextStyle(quiet, 12.sp))

/** Words in the largest size that fits. [taken] is the height that the rest of the widget needs. */
@Composable private fun ColumnScope.Big(context: Context, text: String, taken: Int) {
    val density = context.resources.displayMetrics.density
    val picture = QuotePicture.draw(context, text, ((LocalSize.current.width.value - 28) * density).toInt(), ((LocalSize.current.height.value - taken) * density).toInt())
    Image(ImageProvider(picture), text, GlanceModifier.fillMaxWidth().defaultWeight(), ContentScale.Fit, ColorFilter.tint(front))
}

abstract class Widget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    /** Reads what the widget shows. When the data cannot be read, it stays friendly and empty. */
    abstract suspend fun load(core: Core): @Composable (Context) -> Unit
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val content = try { load(App.of(context).core) } catch (problem: Exception) { Log.w("Lifemino", "widget: ${problem.javaClass.simpleName}"); { c: Context -> Card(c, "today") { Title("Lifemino", Section.TODAY) } } }
        provideContent { content(context) }
    }
}

class TodayWidget : Widget() {
    override suspend fun load(core: Core): @Composable (Context) -> Unit {
        val today = LocalDate.now(); val zone = ZoneId.systemDefault()
        val tasks: List<Task> = core.db.plan().openUntil(today).sortedWith(taskOrder)
        val plans = core.db.plan().allActivities().filter { it.completedAt == null && Planner.occurs(it.startAt, it.endAt, today, zone) }
        return { context ->
            Card(context, "today") {
                Title(today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), Section.PLAN)
                val rows = ((LocalSize.current.height.value - 60) / 22).toInt().coerceIn(1, 12)
                val lines = plans.map { "${it.startAt.local().toLocalTime().short()}  ${it.title}" } + tasks.map { "○  ${it.title}" }
                if (lines.isEmpty()) Big(context, "Nothing is due today", 76)
                lines.take(if (lines.size > rows) rows - 1 else rows).forEach { Box(GlanceModifier.padding(vertical = 2.dp)) { Body(it, if (lines.size <= 2) 2 else 1, if (lines.size <= 3) 17.sp else 14.sp) } }
                if (lines.size > rows) Small("${lines.size - rows + 1} more")
            }
        }
    }
}

class DiaryWidget : Widget() {
    override suspend fun load(core: Core): @Composable (Context) -> Unit {
        val today = LocalDate.now()
        val entries = if (core.local.memoryOnWidget) core.db.diary().all() else emptyList()
        val memory = Memories.of(today, entries.map { it.day }).firstOrNull()
        val entry = memory?.let { m -> entries.first { it.day == m.day } }
        val written = core.db.diary().countOn(today) > 0
        // The day's own question could name a film or task, so the widget asks a general one.
        val question = DiaryQuestions.of(today, DayFacts())
        return { context ->
            if (entry != null) Card(context, "entry/${entry.id}") { Title(memory.label, Section.DIARY); Big(context, entry.text.ifEmpty { "A moment without words" }.let { if (it.length > 140) it.take(140).substringBeforeLast(' ') + "…" else it }, 76) }
            else Card(context, "write") { Title(if (written) "You kept something today" else "Your diary", Section.DIARY); Big(context, if (written) "Add another moment?" else question, 96); Small("Tap to write") }
        }
    }
}

class QuoteWidget : Widget() {
    override suspend fun load(core: Core): @Composable (Context) -> Unit {
        val settings = core.settings.now()
        val quote = core.quotes.ofTheDay(settings, LocalDate.now(), maximum = 130)
        return { context ->
            // The quote takes all the room there is, in the largest size that fits.
            Card(context, "quotes", Section.LEARN, centred = true) {
                Big(context, if (quote.arabic.isNotEmpty() && quote.arabic.length + quote.text.length < 170) quote.copy(text = quote.arabic).marked + "\n" + quote.text else quote.marked, 52)
                Box(GlanceModifier.padding(top = 6.dp)) { Small(quote.author) }
            }
        }
    }
}

/** Widgets cannot use a font of their own, so the words are drawn as a picture. Its words stay readable for screen readers. */
object QuotePicture {
    fun draw(context: Context, text: String, width: Int, height: Int): android.graphics.Bitmap {
        val w = width.coerceIn(120, 2000); val h = height.coerceIn(60, 2000)
        val density = context.resources.displayMetrics.density
        val paint = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; typeface = androidx.core.content.res.ResourcesCompat.getFont(context, com.anodomino.lifemino.R.font.fraunces) }
        fun layout(size: Float) = paint.run { textSize = size; android.text.StaticLayout.Builder.obtain(text, 0, text.length, this, w).setLineSpacing(0f, 1.05f).setIncludePad(false)
            .setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED).setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE).build() }
        val longest = text.split(' ').maxBy { it.length }
        fun fits(size: Float) = layout(size).height <= h && paint.measureText(longest) <= w
        var small = 11 * density; var large = 44 * density
        while (large - small > 1) { val middle = (small + large) / 2; if (fits(middle)) small = middle else large = middle }
        val layout = layout(small)
        return android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also { picture ->
            android.graphics.Canvas(picture).run { translate(0f, maxOf(0f, (h - layout.height) / 2f)); layout.draw(this) }
        }
    }
}

class MoneyWidget : Widget() {
    override suspend fun load(core: Core): @Composable (Context) -> Unit {
        val settings = core.settings.now(); val today = LocalDate.now()
        if (!settings.moneyOnWidget || !settings.showMoney) return { context -> Card(context, "settings", Section.MONEY) { Title("Money", Section.MONEY); Small("Switch on amounts in Lifemino's settings", 3) } }
        val report = MoneyReport(core.db.money().allTransactions().map { it.entry() }, settings.currency, today.withDayOfMonth(1)..today)
        return { context -> Card(context, "money") { Title(today.format(DateTimeFormatter.ofPattern("MMMM")), Section.MONEY); Small("In"); Body(Amounts.show(report.income, settings.currency), 1); Small("Out"); Body(Amounts.show(report.expenses, settings.currency), 1) } }
    }
}

class TodayReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = TodayWidget() }
class DiaryReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = DiaryWidget() }
class QuoteReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = QuoteWidget() }
class MoneyReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = MoneyWidget() }

object Widgets {
    suspend fun update(context: Context) = runCatching { for (widget in listOf(TodayWidget(), DiaryWidget(), QuoteWidget(), MoneyWidget())) widget.updateAll(context) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.let { }
}
