package com.anodomino.lifemino.data

import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.models.selection.PageSelection
import android.graphics.pdf.models.selection.SelectionBoundary
import android.os.Build
import android.os.ParcelFileDescriptor
import com.anodomino.lifemino.core.*
import java.io.Closeable
import java.io.File
import java.io.IOException
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A PDF on this phone, shown with Android's own reader. Android can open one page at a time, so everything waits for its turn. */
class PdfFile private constructor(private val file: ParcelFileDescriptor, private val pdf: PdfRenderer) : Closeable {
    class Picked(val text: String, val areas: List<Area>)

    private val turn = Mutex(); private var closed = false
    val pages = pdf.pageCount
    /** Android can find words in a PDF from version 15 on. */
    val knowsWords get() = Build.VERSION.SDK_INT >= 35

    private suspend fun <T> page(number: Int, work: (PdfRenderer.Page) -> T): T? = withContext(Dispatchers.IO) { turn.withLock { if (closed || number !in 0 until pages) null else pdf.openPage(number).use(work) } }

    /** Height divided by width. */
    suspend fun shape(number: Int): Float = page(number) { it.height.toFloat() / it.width.coerceAtLeast(1) } ?: 1.414f

    suspend fun picture(number: Int, width: Int): Bitmap? = page(number) { page ->
        val height = (width.toLong() * page.height / page.width.coerceAtLeast(1)).toInt().coerceIn(1, 6000)
        Bitmap.createBitmap(width.coerceAtLeast(1), height, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE); page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
    }

    /** The words between two places on a page. Null when there are none, as in a scanned book. */
    suspend fun pick(number: Int, from: Pair<Int, Int>, to: Pair<Int, Int>): Picked? = if (Build.VERSION.SDK_INT < 35) null else page(number) { page ->
        fun at(p: Pair<Int, Int>) = Point(p.first * page.width / Stroke.FULL, p.second * page.height / Stroke.FULL)
        fun select(a: Point, b: Point) = runCatching { page.selectContent(SelectionBoundary(a), SelectionBoundary(b)) }.getOrNull()?.takeIf { s -> s.selectedTextContents.any { it.text.isNotBlank() } }
        fun PageSelection.boxes() = selectedTextContents.flatMap { it.bounds }
        // Android selects single letters, but nobody means half a word: from the beginning of the first to the end of the last.
        val (one, two) = listOf(at(from), at(to)).let { (a, b) -> if (kotlin.math.abs(a.y - b.y) < page.height / 90) listOf(a, b).sortedBy { it.x } else listOf(a, b).sortedBy { it.y } }
        val first = word(page, one, ::select); val last = word(page, two, ::select)
        val found = (if (first != null && last != null) select(Point(first.left.toInt() + 1, first.centerY().toInt()), Point(kotlin.math.ceil(last.right).toInt() - 1, last.centerY().toInt())) else select(one, two)) ?: return@page null
        val text = found.selectedTextContents.joinToString(" ") { it.text }.replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty()) null else Picked(text, found.boxes().map { it.area(page) })
    }

    /** The place of the whole word at this point: it grows to both sides until there is a gap. */
    @androidx.annotation.RequiresApi(35)
    private fun word(page: PdfRenderer.Page, at: Point, select: (Point, Point) -> PageSelection?): RectF? {
        fun line(s: PageSelection) = s.selectedTextContents.flatMap { it.bounds }.minByOrNull { kotlin.math.abs(it.centerY() - at.y) }
        fun text(s: PageSelection?) = s?.selectedTextContents.orEmpty().joinToString("") { it.text }
        var box = select(at, at)?.let(::line) ?: select(Point(at.x - 2, at.y), Point(at.x + 2, at.y))?.let(::line) ?: return null
        val y = box.centerY().toInt()
        for (side in listOf(-1, 1)) for (step in 1..page.width) {
            val x = (if (side < 0) box.left - 1 else box.right + 1).toInt(); if (x !in 1 until page.width) break
            val more = select(Point(if (side < 0) x else box.left.toInt() + 1, y), Point(if (side < 0) box.right.toInt() - 1 else x, y)) ?: break
            val wider = line(more) ?: break
            val letters = text(more).trim('\r', '\n')
            if (letters.isEmpty() || (if (side < 0) letters.first() else letters.last()).isWhitespace() || letters.trim().any { it.isWhitespace() } || (if (side < 0) wider.left >= box.left - .1f else wider.right <= box.right + .1f)) break
            box = RectF(minOf(box.left, wider.left), box.top, maxOf(box.right, wider.right), box.bottom)
        }
        return box
    }

    /** The pages on which these words stand, with their places. */
    suspend fun find(number: Int, words: String): List<Area> = if (Build.VERSION.SDK_INT < 35) emptyList() else page(number) { page -> runCatching { page.searchText(words).flatMap { it.bounds }.map { it.area(page) } }.getOrDefault(emptyList()) }.orEmpty()

    private fun RectF.area(page: PdfRenderer.Page) = Area((left * Stroke.FULL / page.width).toInt(), (top * Stroke.FULL / page.height).toInt(), (right * Stroke.FULL / page.width).toInt(), (bottom * Stroke.FULL / page.height).toInt())

    /** Waits until nobody reads a page any more. */
    override fun close() { CoroutineScope(Dispatchers.IO).launch { turn.withLock { if (!closed) { closed = true; runCatching { pdf.close() }; runCatching { file.close() } } } } }

    companion object {
        suspend fun open(file: File): PdfFile = withContext(Dispatchers.IO) {
            val source = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            try { PdfFile(source, PdfRenderer(source)).also { if (it.pages < 1) throw IOException() } } catch (_: SecurityException) { source.close(); throw InputProblem("This PDF is locked with a password. Lifemino cannot open it.") }
            catch (_: IOException) { source.close(); throw InputProblem("This file is not a PDF that Android can open.") }
        }
    }
}
