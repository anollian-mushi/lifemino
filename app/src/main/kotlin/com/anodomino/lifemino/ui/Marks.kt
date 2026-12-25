package com.anodomino.lifemino.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*

/** The colours of a marker and of a pen. Their names are read aloud by TalkBack. */
val MarkColors = listOf(Color(0xFFFFDD66), Color(0xFFB4E39B), Color(0xFFFFB7CC), Color(0xFFFFBE85)); val MarkNames = listOf("Yellow", "Green", "Pink", "Orange")
val PenColors = listOf(Ink, Color(0xFFC93A28), Color(0xFF0B7673), Color(0xFF7B2D5B)); val PenNames = listOf("Black", "Red", "Teal", "Plum")
const val DRAWING_SHAPE = 1.35f

fun DrawScope.strokes(list: List<Stroke>, size: androidx.compose.ui.geometry.Size, at: Offset = Offset.Zero, dark: Boolean = false) = list.forEach { s ->
    fun place(p: Pair<Int, Int>) = Offset(at.x + p.first * size.width / Stroke.FULL, at.y + p.second * size.height / Stroke.FULL)
    val color = PenColors[s.color.coerceIn(0, 3)].let { if (dark && s.color == 0) Color(0xFFF0ECE6) else it }; val width = s.width * size.width / Stroke.FULL; val first = place(s.points.first())
    if (s.points.size == 1) drawCircle(color, width / 2, first)
    else drawPath(Path().apply { moveTo(first.x, first.y); for (i in 1 until s.points.size) { val a = place(s.points[i - 1]); val b = place(s.points[i]); quadraticTo(a.x, a.y, (a.x + b.x) / 2, (a.y + b.y) / 2) }; place(s.points.last()).let { lineTo(it.x, it.y) } }, color, style = androidx.compose.ui.graphics.drawscope.Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** A drawing on its own piece of white paper. */
@Composable
fun Drawing(list: List<Stroke>, modifier: Modifier = Modifier) = Canvas(modifier.clip(MaterialTheme.shapes.small).background(Color.White).semantics { contentDescription = "Drawing" }) { strokes(list, size) }

@Composable
fun Dots(colors: List<Color>, names: List<String>, chosen: Int?, onPick: (Int) -> Unit) = Row { colors.forEachIndexed { i, c ->
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = androidx.compose.ui.semantics.Role.RadioButton) { onPick(i) }.semantics { contentDescription = names[i]; selected = chosen == i }, Alignment.Center) {
        Box(Modifier.size(if (chosen == i) 32.dp else 26.dp).clip(CircleShape).background(c).border(if (chosen == i) 3.dp else 1.dp, if (chosen == i) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, CircleShape)) } } }

/** Colour and note of a highlight. */
@Composable
fun MarkDialog(mark: Mark, isNew: Boolean, source: String, close: () -> Unit) {
    val core = LocalCore.current; val actions = LocalActions.current; val context = LocalContext.current; val clip = LocalClipboardManager.current
    var color by rememberSaveable { mutableIntStateOf(mark.color) }; var note by rememberSaveable { mutableStateOf(mark.note) }
    EditDialog(if (mark.text.isEmpty()) "Your note" else "Highlight", close, { actions.run(close) { core.store.save(mark.copy(color = color, note = note)) } }, if (isNew) null else { { actions.run({ close(); actions.undo("Removed") { core.store.save(mark) } }) { core.store.deleteMark(mark.id) } } }) {
        if (mark.text.isNotEmpty()) Text(mark.text, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = Reading), maxLines = 7, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Dots(MarkColors, MarkNames, color) { color = it }
        Input(note, { note = it }, "Note", lines = 3)
        if (mark.text.isNotEmpty()) Row { TextButton({ clip.setText(androidx.compose.ui.text.AnnotatedString(mark.text)); actions.say("Copied") }) { Text("Copy") }; TextButton({ shareText(context, "“${mark.text}”\n$source") }) { Text("Share") } }
    }
}

/** A sheet of paper to draw on, kept beside a paragraph. */
@Composable
fun DrawDialog(mark: Mark, close: () -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
    val core = LocalCore.current; val actions = LocalActions.current
    var lines by remember { mutableStateOf(Stroke.read(mark.shape)) }; var color by rememberSaveable { mutableIntStateOf(0) }; var erase by rememberSaveable { mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth().padding(12.dp), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.background) { Column(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp)) {
        Text("Draw beside the text", style = MaterialTheme.typography.titleLarge)
        var now by remember { mutableStateOf<List<Pair<Int, Int>>>(emptyList()) }
        Canvas(Modifier.fillMaxWidth().aspectRatio(DRAWING_SHAPE).clip(MaterialTheme.shapes.medium).background(Color.White).border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium).semantics { contentDescription = "Drawing paper" }
            .pointerInput(erase, color) { awaitEachGesture {
                fun at(o: Offset) = (o.x * Stroke.FULL / size.width).toInt().coerceIn(0, Stroke.FULL) to (o.y * Stroke.FULL / size.height).toInt().coerceIn(0, Stroke.FULL)
                val down = awaitFirstDown(); down.consume(); now = listOf(at(down.position)); if (erase) lines = lines.filterNot { it.isNear(now[0].first, now[0].second, 250) }
                while (true) { val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break; if (!change.pressed) break; change.consume(); val p = at(change.position)
                    if (erase) lines = lines.filterNot { it.isNear(p.first, p.second, 250) } else now = now + p }
                if (!erase) lines = lines + Stroke(color, 70, Stroke.thin(now)); now = emptyList()
            } }) { strokes(lines, size); if (!erase && now.isNotEmpty()) strokes(listOf(Stroke(color, 70, now)), size) }
        Row(verticalAlignment = Alignment.CenterVertically) { Dots(PenColors, PenNames, if (erase) null else color) { color = it; erase = false }; Spacer(Modifier.weight(1f)); PenTools(erase, { erase = it }, lines.isNotEmpty()) { lines = lines.dropLast(1) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (mark.shape.isNotEmpty()) TextButton({ actions.run({ close(); actions.undo("Removed") { core.store.save(mark) } }) { core.store.deleteMark(mark.id) } }) { Text("Delete", color = MaterialTheme.colorScheme.error) }; Spacer(Modifier.weight(1f)); TextButton(close) { Text("Cancel") }
            Button({ actions.run(close) { core.store.save(mark.copy(shape = Stroke.write(lines))) } }) { Text("Keep it") } }
    } }
}

@Composable
fun PenTools(erase: Boolean, onErase: (Boolean) -> Unit, canUndo: Boolean, undo: () -> Unit) = Row {
    IconToggleButton(erase, onErase) { Icon(Icons.Rounded.CleaningServices, "Eraser", tint = if (erase) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
    IconButton(undo, enabled = canUndo) { Icon(Icons.AutoMirrored.Rounded.Undo, "Undo the last line") }
}
