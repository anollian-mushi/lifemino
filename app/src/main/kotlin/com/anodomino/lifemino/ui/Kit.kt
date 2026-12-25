@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.anodomino.lifemino.ui

import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anodomino.lifemino.Core
import com.anodomino.lifemino.core.InputProblem
import com.anodomino.lifemino.data.BackupProblem
import com.anodomino.lifemino.data.Settings
import java.time.*
import java.time.format.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow

val LocalCore = staticCompositionLocalOf<Core> { error("no core") }
val LocalNav = staticCompositionLocalOf<Nav> { error("no navigation") }
val LocalSettings = compositionLocalOf { Settings.Values(emptyMap()) }
val LocalActions = staticCompositionLocalOf<Actions> { error("no actions") }

class Nav(val go: (String) -> Unit, val back: () -> Unit)

/** Runs changes outside the screen, so closing it never loses one, and shows what went wrong. */
class Actions(private val core: Core, private val snackbar: SnackbarHostState, private val ui: CoroutineScope) {
    fun run(done: () -> Unit = {}, work: suspend () -> Unit) {
        core.scope.launch(Dispatchers.Main.immediate) {
            val problem = try { work(); null } catch (stop: CancellationException) { throw stop } catch (e: Exception) { e }
            if (problem == null) done() else say(explain(problem))
        }
    }
    fun say(text: String) { ui.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(text, duration = SnackbarDuration.Long) } }
    fun undo(text: String, undo: suspend () -> Unit) { ui.launch { snackbar.currentSnackbarData?.dismiss(); if (snackbar.showSnackbar(text, "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) run { undo() } } }

    companion object {
        fun explain(problem: Exception): String = when (problem) {
            is InputProblem, is BackupProblem -> problem.message!!
            is java.net.UnknownHostException, is java.net.ConnectException, is java.net.SocketTimeoutException -> "There is no internet connection right now."
            else -> { Log.w("Lifemino", "failed: ${problem.javaClass.name}"); "That did not work, and nothing was changed. Please try again. (${problem.javaClass.simpleName})" }
        }
    }
}

/** Null until the first answer, so an empty page never flashes before the data arrives. */
@Composable fun <T> Flow<T>.seen(): T? = collectAsStateWithLifecycle(null).value

/** The current day. It changes at midnight, even while the app stays open. */
@Composable fun today(): LocalDate = produceState(LocalDate.now()) {
    while (true) { value = LocalDate.now(); delay(Duration.between(LocalDateTime.now(), LocalDate.now().plusDays(1).atStartOfDay()).toMillis().coerceIn(1000, 60_000)) }
}.value

@Composable fun <T> Loaded(vararg keys: Any?, load: suspend (Core) -> T?, content: @Composable (T) -> Unit) {
    val core = LocalCore.current
    var state by remember(*keys) { mutableStateOf<Result<T?>?>(null) }
    LaunchedEffect(*keys) { state = Result.success(load(core)) }
    val result = state ?: return
    result.getOrNull()?.let { content(it) } ?: Frame("Not found", true) { Box(Modifier.padding(it)) { Empty(Icons.Rounded.SearchOff, "This is no longer here", "It may have been deleted.") } }
}

// ---------- texts for days, times and lengths ----------

fun LocalDate.short(today: LocalDate = LocalDate.now()): String = when (this) {
    today -> "Today"; today.plusDays(1) -> "Tomorrow"; today.minusDays(1) -> "Yesterday"
    else -> format(DateTimeFormatter.ofPattern(if (year == today.year) "EEE, d MMM" else "d MMM yyyy"))
}
/** The same inside a sentence: "since today". */
fun LocalDate.inside(today: LocalDate = LocalDate.now()): String = short(today).let { if (this in today.minusDays(1)..today.plusDays(1)) it.lowercase() else it }
fun LocalDate.long(): String = format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy"))
fun LocalTime.short(): String = format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
fun Instant.local(): LocalDateTime = atZone(ZoneId.systemDefault()).toLocalDateTime()
fun LocalDateTime.moment(): Instant = atZone(ZoneId.systemDefault()).toInstant()
fun Instant.text(): String = local().let { "${it.toLocalDate().short()}, ${it.toLocalTime().short()}" }
fun Duration.text(): String = listOfNotNull(toHours().takeIf { it > 0 }?.let { "$it h" }, (toMinutes() % 60).takeIf { it > 0 }?.let { "$it min" }).joinToString(" ").ifEmpty { "0 min" }
fun many(count: Int, one: String, more: String = one + "s") = "$count ${if (count == 1) one else more}"

// ---------- pages ----------

@Composable
fun Page(
    title: String, back: Boolean = true, actions: @Composable RowScope.() -> Unit = {}, add: (() -> Unit)? = null, addText: String = "Add",
    bottom: (@Composable () -> Unit)? = null, scroll: LazyListState = rememberLazyListState(), under: (@Composable () -> Unit)? = null, root: Boolean = false, top: (@Composable () -> Unit)? = null, content: LazyListScope.() -> Unit,
) = Frame(title, back, actions, add, addText, bottom, under, root, top) { padding ->
    LazyColumn(Modifier.fillMaxSize().imePadding(), scroll, contentPadding = PaddingValues(16.dp + padding.calculateStartPadding(LocalLayoutDirection.current), padding.calculateTopPadding() + 12.dp, 16.dp + padding.calculateEndPadding(LocalLayoutDirection.current), padding.calculateBottomPadding() + if (add != null) 96.dp else 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}


@Composable
fun Frame(title: String, back: Boolean, actions: @Composable RowScope.() -> Unit = {}, add: (() -> Unit)? = null, addText: String = "Add",
          bottom: (@Composable () -> Unit)? = null, under: (@Composable () -> Unit)? = null, root: Boolean = false, top: (@Composable () -> Unit)? = null, content: @Composable (PaddingValues) -> Unit) {
    val nav = LocalNav.current
    // The first page of a part shows its dots, like the half of a domino.
    val wide = !back || root
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background, contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).let { if (back) it else it.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top) },
        topBar = {
            Column(Modifier.background(MaterialTheme.colorScheme.background)) {
                val head = MaterialTheme.colorScheme.head; val onHead = MaterialTheme.colorScheme.onHead; val dots = LocalSection.current.dots
                BarIcons(onHead == Ink || onHead.luminance() < .3f)
                Surface(color = head, contentColor = onHead, shape = RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)) {
                    Column(Modifier.fillMaxWidth()) {
                        TopAppBar({ Text(title, Modifier.semantics { heading() }, style = if (back) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            navigationIcon = { if (back) IconButton(nav.back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                            actions = { actions(); if (dots > 0 && wide) Face(dots, onHead, Modifier.padding(start = 6.dp, end = 14.dp), 30.dp) },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, titleContentColor = onHead, navigationIconContentColor = onHead, actionIconContentColor = onHead))
                        if (top != null) Box(Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal))) { top() }
                    }
                }
                under?.invoke()
            }
        },
        bottomBar = { bottom?.invoke() },
        floatingActionButton = { if (add != null) ExtendedFloatingActionButton({ Text(addText) }, { Icon(Icons.Rounded.Add, addText) }, add, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) },
        content = content,
    )
}

/** A form with one clear button at the bottom. */
@Composable
fun Form(title: String, save: String = "Save", onSave: () -> Unit, onDelete: (() -> Unit)? = null, deleteText: String = "Delete this?", content: @Composable ColumnScope.() -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    Frame(title, true, actions = { if (onDelete != null) IconButton({ asking = true }) { Icon(Icons.Rounded.DeleteOutline, "Delete") } },
        bottom = { Surface(Modifier.imePadding(), color = MaterialTheme.colorScheme.background) { Button(onSave, Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(16.dp, 8.dp, 16.dp, 12.dp).fillMaxWidth().height(52.dp)) { Text(save, style = MaterialTheme.typography.titleMedium) } } }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp, 14.dp, 16.dp, 24.dp), Arrangement.spacedBy(14.dp), content = content)
    }
    if (asking) Confirm(deleteText, "Delete", { asking = false }) { asking = false; onDelete!!() }
}

@Composable
fun Confirm(text: String, yes: String, dismiss: () -> Unit, confirm: () -> Unit) = AlertDialog(dismiss, { TextButton(confirm) { Text(yes, color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(dismiss) { Text("Cancel") } }, text = { Text(text, style = MaterialTheme.typography.bodyLarge) })

@Composable
fun Heading(text: String, action: String? = null, onAction: () -> Unit = {}) = Row(Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    if (action != null) TextButton(onAction) { Text(action) }
}

@Composable
fun Tile(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, color: Color = MaterialTheme.colorScheme.surfaceContainerLow, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val body: @Composable () -> Unit = { Column(Modifier.fillMaxWidth().padding(padding), content = content) }
    if (onClick == null) Surface(modifier.fillMaxWidth(), MaterialTheme.shapes.large, color, contentColorFor(color).takeOrElse { MaterialTheme.colorScheme.onSurface }) { body() }
    else Surface(onClick, modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = color, contentColor = contentColorFor(color).takeOrElse { MaterialTheme.colorScheme.onSurface }) { body() }
}

@Composable
fun Line(title: String, text: String? = null, icon: ImageVector? = null, onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) = Tile(onClick = onClick, padding = 0.dp) {
    Row(Modifier.padding(14.dp, 12.dp).heightIn(min = 40.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        if (icon != null) Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) { Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (!text.isNullOrEmpty()) Quiet(text)
        }
        trailing?.invoke()
    }
}

@Composable fun Quiet(text: String, modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable
fun Empty(icon: ImageVector, title: String, text: String, button: String? = null, onClick: () -> Unit = {}) = Column(Modifier.fillMaxWidth().padding(24.dp, 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.size(64.dp, 92.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer)) {
        Icon(icon, null, Modifier.align(Alignment.TopCenter).padding(top = 11.dp).size(26.dp), tint = MaterialTheme.colorScheme.primary)
        Box(Modifier.align(Alignment.Center).padding(horizontal = 10.dp).fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = .25f)))
        Pips(1, 1, Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp), 10.dp)
    }
    Text(title, Modifier.padding(top = 18.dp), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    Text(text, Modifier.padding(top = 6.dp).widthIn(max = 320.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    if (button != null) Button(onClick, Modifier.padding(top = 18.dp)) { Text(button) }
}

// ---------- the domino ----------

/** One half of a domino with up to nine dots, laid out as on a real one. [filled] of them are full. */
@Composable
fun Face(dots: Int, color: Color, modifier: Modifier = Modifier, size: Dp = 30.dp, filled: Int = dots, empty: Color = color.copy(alpha = .28f)) = Canvas(modifier.size(size)) {
    val places = when (dots) {
        1 -> listOf(4); 2 -> listOf(2, 6); 3 -> listOf(2, 4, 6); 4 -> listOf(0, 2, 6, 8); 5 -> listOf(0, 2, 4, 6, 8)
        6 -> listOf(0, 3, 6, 2, 5, 8); 7 -> listOf(0, 3, 6, 4, 2, 5, 8); 8 -> listOf(0, 1, 2, 3, 5, 6, 7, 8); else -> (0 until dots.coerceIn(0, 9)).toList()
    }.sorted()
    val step = this.size.width / 3
    places.forEachIndexed { i, p -> drawCircle(if (i < filled) color else empty, step * .33f, androidx.compose.ui.geometry.Offset(step * (p % 3 + .5f), step * (p / 3 + .5f))) }
}

/** Dark or light signs in the status bar, so that they can be read on the coloured band. */
@Composable
fun BarIcons(dark: Boolean) {
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity ?: return
    val view = androidx.compose.ui.platform.LocalView.current
    SideEffect { androidx.core.view.WindowCompat.getInsetsController(activity.window, view).isAppearanceLightStatusBars = dark }
}

/** A date as a domino: the day above the line, the month below. */
@Composable
fun DateTile(day: LocalDate, modifier: Modifier = Modifier, highlighted: Boolean = false, large: Boolean = false) {
    val back = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    val front = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer
    val width = if (large) 68.dp else 46.dp
    Column(modifier.clearAndSetSemantics { contentDescription = day.long() }.width(width).clip(RoundedCornerShape(if (large) 16.dp else 12.dp)).background(back), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(day.dayOfMonth.toString(), Modifier.padding(top = if (large) 8.dp else 4.dp, bottom = 2.dp), color = front, style = if (large) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleLarge)
        Box(Modifier.padding(horizontal = 8.dp).fillMaxWidth().height(1.5.dp).background(front.copy(alpha = .35f)))
        Text(day.format(DateTimeFormatter.ofPattern("MMM")), Modifier.padding(top = 3.dp, bottom = if (large) 9.dp else 5.dp), color = front, style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium)
    }
}

/** Progress shown as the dots of a domino. */
@Composable
fun Pips(done: Int, total: Int, modifier: Modifier = Modifier, size: Dp = 9.dp) = Row(modifier.clearAndSetSemantics { contentDescription = "$done of $total" }, Arrangement.spacedBy(5.dp)) {
    val empty = MaterialTheme.colorScheme.outlineVariant; val full = MaterialTheme.colorScheme.primary
    repeat(total) { i -> Box(Modifier.size(size).clip(CircleShape).background(if (i < done) full else empty)) }
}

@Composable
fun Bar(part: Float, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val shown by animateFloatAsState(part.coerceIn(0f, 1f), label = "bar")
    Box(modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).semantics { progressBarRangeInfo = ProgressBarRangeInfo(part.coerceIn(0f, 1f), 0f..1f) }) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(shown).clip(CircleShape).background(color))
    }
}

// ---------- input ----------

@Composable
fun Input(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, lines: Int = 1, number: Boolean = false, hint: String? = null, secret: Boolean = false, help: String? = null) =
    OutlinedTextField(value, onChange, modifier.fillMaxWidth(), label = { Text(label) }, placeholder = hint?.let { { Text(it) } }, singleLine = lines == 1, minLines = lines, shape = MaterialTheme.shapes.medium,
        supportingText = help?.let { { Text(it) } }, visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(capitalization = if (number || secret) KeyboardCapitalization.None else KeyboardCapitalization.Sentences, keyboardType = if (secret) KeyboardType.Password else if (number) KeyboardType.Decimal else KeyboardType.Text))

@Composable
fun <T> Choices(options: List<T>, selected: T?, text: (T) -> String, modifier: Modifier = Modifier, onSelect: (T) -> Unit) = FlowRow(modifier, Arrangement.spacedBy(8.dp)) {
    for (option in options) FilterChip(option == selected, { onSelect(option) }, { Text(text(option)) }, leadingIcon = if (option == selected) { { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) } } else null)
}

/** Free text with what was used before as suggestions. */
@Composable
fun CategoryInput(value: String, onChange: (String) -> Unit, used: List<String>, label: String = "Category") = Column {
    Input(value, onChange, label)
    val rest = used.filter { it.isNotBlank() && !it.equals(value, true) && (value.isBlank() || it.contains(value, true)) }.distinctBy { it.lowercase() }.take(20)
    if (rest.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 2.dp), Arrangement.spacedBy(8.dp)) { rest.forEach { SuggestionChip({ onChange(it) }, { Text(it) }) } }
}

@Composable
private fun Field(label: String, value: String, icon: ImageVector, onClick: () -> Unit, clear: (() -> Unit)?) = Surface(onClick, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = 14.dp, end = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) { Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(value, style = MaterialTheme.typography.bodyLarge) }
        if (clear != null) IconButton(clear) { Icon(Icons.Rounded.Close, "Remove ${label.lowercase()}") }
    }
}

@Composable
fun DayInput(label: String, day: LocalDate?, required: Boolean = false, none: String = "Not set", onChange: (LocalDate?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Field(label, day?.short() ?: none, Icons.Rounded.CalendarToday, { open = true }, if (day != null && !required) { { onChange(null) } } else null)
    if (open) {
        val state = rememberDatePickerState((day ?: LocalDate.now()).toEpochDay() * 86_400_000L)
        DatePickerDialog({ open = false }, { TextButton({ state.selectedDateMillis?.let { onChange(LocalDate.ofEpochDay(it / 86_400_000L)) }; open = false }) { Text("OK") } }, dismissButton = { TextButton({ open = false }) { Text("Cancel") } }) { DatePicker(state) }
    }
}

@Composable
fun TimeInput(label: String, time: LocalTime?, required: Boolean = false, none: String = "Not set", onChange: (LocalTime?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Field(label, time?.short() ?: none, Icons.Rounded.Schedule, { open = true }, if (time != null && !required) { { onChange(null) } } else null)
    if (open) {
        val start = time ?: LocalTime.of(LocalTime.now().hour, 0)
        val state = rememberTimePickerState(start.hour, start.minute)
        var typing by rememberSaveable { mutableStateOf(false) }
        AlertDialog({ open = false }, { TextButton({ onChange(LocalTime.of(state.hour, state.minute)); open = false }) { Text("OK") } },
            dismissButton = { Row { TextButton({ typing = !typing }) { Text(if (typing) "Clock" else "Type") }; TextButton({ open = false }) { Text("Cancel") } } },
            title = { Text(label) }, text = { Column(Modifier.verticalScroll(rememberScrollState()).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { if (typing) androidx.compose.material3.TimeInput(state) else TimePicker(state) } })
    }
}

@Composable
fun Toggle(title: String, text: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp, horizontal = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.bodyLarge); if (text != null) Quiet(text) }
    Switch(checked, null)
}

@Composable
fun <T> Tabs(options: List<T>, selected: T, text: (T) -> String, onSelect: (T) -> Unit) = SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(16.dp, 4.dp, 16.dp, 8.dp)) {
    options.forEachIndexed { i, option -> SegmentedButton(option == selected, { onSelect(option) }, SegmentedButtonDefaults.itemShape(i, options.size), icon = {}) { Text(text(option), maxLines = 1) } }
}

/** A round tick. It answers at once; the slow work follows. */
@Composable
fun Tick(done: Boolean, label: String, onChange: (Boolean) -> Unit) {
    var shown by remember(done) { mutableStateOf(done) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    IconToggleButton(shown, { shown = it; haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm); onChange(it) }, Modifier.semantics { contentDescription = label }) {
        if (shown) Icon(Icons.Rounded.CheckCircle, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary) else Icon(Icons.Rounded.RadioButtonUnchecked, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.outline)
    }
}
