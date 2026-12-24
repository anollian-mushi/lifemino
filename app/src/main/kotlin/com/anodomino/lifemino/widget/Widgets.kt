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

private val back = ColorProvider(Color.White, Color(0xFF1B1647))
private val front = ColorProvider(Navy, Color(0xFFEDEAFB))
private val quiet = ColorProvider(Color(0xFF544F73), Color(0xFFC0BADD))
private val accent = ColorProvider(Orange, Orange)

@Composable
private fun Card(context: Context, route: String, centred: Boolean = false, content: @Composable () -> Unit) = Column(
    GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(22.dp).background(back).padding(14.dp).clickable(actionStartActivity(Links.intent(context, route))), verticalAlignment = if (centred) Alignment.CenterVertically else Alignment.Top) { content() }

@Composable private fun Title(text: String) = Column { Text(text, style = TextStyle(front, 15.sp, FontWeight.Bold)); Box(GlanceModifier.padding(vertical = 6.dp)) { Box(GlanceModifier.width(28.dp).height(3.dp).cornerRadius(2.dp).background(accent)) {} } }
@Composable private fun Body(text: String, lines: Int = 4, size: TextUnit = 14.sp) = Text(text, maxLines = lines, style = TextStyle(front, size))
@Composable private fun Small(text: String, lines: Int = 1) = Text(text, maxLines = lines, style = TextStyle(quiet, 12.sp))

abstract class Widget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    /** Reads what the widget shows. When the data cannot be read, it stays friendly and empty. */
    abstract suspend fun load(core: Core): @Composable (Context) -> Unit
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val content = try { load(App.of(context).core) } catch (problem: Exception) { Log.w("Lifemino", "widget: ${problem.javaClass.simpleName}"); { c: Context -> Card(c, "today") { Title("Lifemino") } } }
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
                Title(today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")))
                val rows = ((LocalSize.current.height.value - 60) / 22).toInt().coerceIn(1, 12)
                val lines = plans.map { "${it.startAt.local().toLocalTime().short()}  ${it.title}" } + tasks.map { "○  ${it.title}" }
                if (lines.isEmpty()) Small("Nothing is due today", 2)
                lines.take(if (lines.size > rows) rows - 1 else rows).forEach { Box(GlanceModifier.padding(vertical = 2.dp)) { Body(it, 1) } }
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
            if (entry != null) Card(context, "entry/${entry.id}") { Title(memory.label); Body(entry.text.ifEmpty { "A moment without words" }, 5) }
            else Card(context, "write") { Title(if (written) "You kept something today" else "Your diary"); Body(if (written) "Add another moment?" else question, 4, 16.sp); Small("Tap to write") }
        }
    }
}

class QuoteWidget : Widget() {
    override suspend fun load(core: Core): @Composable (Context) -> Unit {
        val settings = core.settings.now()
        val quote = Quote.ofTheDay(if (settings.showReflect && settings.scripture) Quote.scripture else Quote.everyday, LocalDate.now(), 120)
        return { context -> Card(context, "today", centred = true) { Body("“${quote.text}”", 5, 15.sp); Box(GlanceModifier.padding(top = 6.dp)) { Small(quote.source, 2) } } }
    }
}

class MoneyWidget : Widget() {
    override suspend fun load(core: Core): @Composable (Context) -> Unit {
        val settings = core.settings.now(); val today = LocalDate.now()
        if (!settings.moneyOnWidget || !settings.showMoney) return { context -> Card(context, "settings") { Title("Money"); Small("Switch on amounts in Lifemino's settings", 3) } }
        val report = MoneyReport(core.db.money().allTransactions().map { it.entry() }, settings.currency, today.withDayOfMonth(1)..today)
        return { context -> Card(context, "money") { Title(today.format(DateTimeFormatter.ofPattern("MMMM"))); Small("In"); Body(Amounts.show(report.income, settings.currency), 1); Small("Out"); Body(Amounts.show(report.expenses, settings.currency), 1) } }
    }
}

class TodayReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = TodayWidget() }
class DiaryReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = DiaryWidget() }
class QuoteReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = QuoteWidget() }
class MoneyReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = MoneyWidget() }

object Widgets {
    suspend fun update(context: Context) = runCatching { for (widget in listOf(TodayWidget(), DiaryWidget(), QuoteWidget(), MoneyWidget())) widget.updateAll(context) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.let { }
}
