package com.anodomino.lifemino.core

import kotlin.math.hypot

/** One paragraph or heading of a book. Marks point to its number and to places in [text], so a published book file is never changed. */
class Block(val level: Int, val text: String, val italics: List<IntRange>) { val isHeading get() = level > 0 }

/** A book as text: "# " starts a chapter, "## " a smaller heading, every other line is a paragraph. */
class BookText(val blocks: List<Block>) {
    class Chapter(val block: Int, val title: String)
    val chapters = blocks.mapIndexedNotNull { i, b -> if (b.level == 1) Chapter(i, b.text) else null }
    private val before = IntArray(blocks.size + 1).also { for (i in blocks.indices) it[i + 1] = it[i] + blocks[i].text.length }
    /** How much was read when this paragraph is on top, from 0 to 1. */
    fun progress(block: Int) = if (before.last() == 0) 0f else before[block.coerceIn(0, blocks.size)].toFloat() / before.last()
    fun chapterOf(block: Int) = chapters.lastOrNull { it.block <= block }

    /** The paragraphs that hold these words. Accents and capitals make no difference. */
    fun find(words: String): List<Int> { val q = TextSearch.fold(words.trim()); return if (q.length < 2) emptyList() else blocks.indices.filter { q in TextSearch.fold(blocks[it].text) } }

    companion object {
        fun parse(file: String) = BookText(file.split('\n').filter { it.isNotEmpty() }.map { line ->
            val level = if (line.startsWith("# ")) 1 else if (line.startsWith("## ")) 2 else 0
            val text = StringBuilder(); val italics = mutableListOf<IntRange>(); var start = -1
            for (c in if (level == 0) line else line.drop(level + 1)) when (c) {
                '\u0002' -> start = text.length
                '\u0003' -> { if (start in 0 until text.length) italics += start until text.length; start = -1 }
                '\u000b' -> text.append('\n')
                else -> text.append(c)
            }
            Block(level, text.toString(), italics)
        })
    }
}

/** What a finger on a text means. */
object TextPick {
    private fun isWord(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '’'
    fun word(text: String, at: Int): IntRange? {
        if (text.isEmpty()) return null
        var i = at.coerceIn(0, text.length - 1); if (!isWord(text[i]) && i > 0 && isWord(text[i - 1])) i--
        if (!isWord(text[i])) return null
        var a = i; var b = i; while (a > 0 && isWord(text[a - 1])) a--; while (b < text.length - 1 && isWord(text[b + 1])) b++
        return a..b
    }
    /** Whole words from where the finger began to where it is now. */
    fun between(text: String, from: Int, to: Int): IntRange? { val a = word(text, minOf(from, to)); val b = word(text, maxOf(from, to)); return if (a == null) b else if (b == null) a else a.first..b.last }
    /** The range made larger to full sentences. */
    fun sentence(text: String, range: IntRange): IntRange {
        fun ends(i: Int) = text[i] in ".!?" && (i + 1 >= text.length || text[i + 1].isWhitespace() || text[i + 1] in "\"”’)")
        var a = range.first; while (a > 0 && !(ends(a - 1) || text[a - 1] in "\"”" && a > 1 && text[a - 2] in ".!?")) a--; while (a < range.last && text[a].isWhitespace()) a++
        var b = range.last; while (b < text.length - 1 && !ends(b)) b++; if (b < text.length - 1 && text[b + 1] in "\"”’)") b++
        return a..b
    }
}

/** One line drawn with a finger. Places are parts of the width and height, so they fit every screen: 0 to 10,000. */
data class Stroke(val color: Int, val width: Int, val points: List<Pair<Int, Int>>) {
    /** Whether an eraser at this place touches it. */
    fun isNear(x: Int, y: Int, reach: Int) = points.indices.any { i -> val (ax, ay) = points[i]; val (bx, by) = points.getOrElse(i + 1) { points[i] }
        val dx = (bx - ax).toDouble(); val dy = (by - ay).toDouble(); val part = if (dx == 0.0 && dy == 0.0) 0.0 else (((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy)).coerceIn(0.0, 1.0)
        hypot(ax + part * dx - x, ay + part * dy - y) <= reach + width / 2.0 }

    companion object {
        const val FULL = 10_000
        /** As text for the database: "colour;width;x,y x,y" with a line for each. */
        fun write(list: List<Stroke>) = list.joinToString("\n") { s -> "${s.color};${s.width};" + s.points.joinToString(" ") { "${it.first},${it.second}" } }
        fun read(text: String): List<Stroke> = text.split('\n').filter { it.isNotEmpty() }.map { line -> val (color, width, points) = line.split(';')
            Stroke(color.toInt(), width.toInt(), points.split(' ').map { p -> p.split(',').let { it[0].toInt() to it[1].toInt() } }.also { require(it.isNotEmpty() && it.all { (x, y) -> x in -FULL..2 * FULL && y in -FULL..2 * FULL }) }) }
        /** Leaves out points that change nothing one could see. */
        fun thin(points: List<Pair<Int, Int>>, least: Int = 12) = points.filterIndexed { i, _ -> i == 0 || i == points.lastIndex }.let { ends -> if (points.size < 3) points else buildList { add(ends.first()); for (p in points.drop(1).dropLast(1)) if (hypot((p.first - last().first).toDouble(), (p.second - last().second).toDouble()) >= least) add(p); add(ends.last()) } }
    }
}

/** A rectangle on a page, in the same measure. */
data class Area(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    operator fun contains(p: Pair<Int, Int>) = p.first in left..right && p.second in top..bottom
    companion object {
        fun write(list: List<Area>) = list.joinToString(" ") { "${it.left},${it.top},${it.right},${it.bottom}" }
        fun read(text: String): List<Area> = text.split(' ').filter { it.isNotEmpty() }.map { t -> val (a, b, c, d) = t.split(',').map(String::toInt); Area(a, b, c, d) }
    }
}
