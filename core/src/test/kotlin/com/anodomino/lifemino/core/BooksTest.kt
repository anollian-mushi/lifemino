package com.anodomino.lifemino.core

import org.junit.Assert.*
import org.junit.Test

class BooksTest {
    private val book = BookText.parse("# One\nA \u0002quiet\u0003 word.\n## Small\nLine\u000bsecond line\n# Two\nLast café.\n")

    @Test fun readsTheFile() {
        assertEquals(listOf("One", "Two"), book.chapters.map { it.title }); assertEquals(6, book.blocks.size)
        assertEquals("A quiet word.", book.blocks[1].text); assertEquals(listOf(2..6), book.blocks[1].italics); assertEquals("Line\nsecond line", book.blocks[3].text)
        assertEquals("One", book.chapterOf(3)!!.title); assertEquals("Two", book.chapterOf(5)!!.title)
        assertEquals(0f, book.progress(0)); assertEquals(1f, book.progress(6)); assertTrue(book.progress(3) in .2f..0.6f)
        assertEquals(listOf(5), book.find("CAFE")); assertTrue(book.find("x").isEmpty())
    }

    @Test fun picksWordsAndSentences() {
        val text = "First one. Don’t worry, it is easy! “Really?” Yes."
        fun String.cut(r: IntRange?) = r?.let { substring(it) }
        assertEquals("Don’t", text.cut(TextPick.word(text, 13))); assertEquals("one", text.cut(TextPick.word(text, 9))); assertNull(TextPick.word("  ", 0)); assertNull(TextPick.word("", 0))
        assertEquals("worry, it is", text.cut(TextPick.between(text, 31 - 3, 18))); assertEquals("Don’t worry, it is easy!", text.cut(TextPick.sentence(text, 17..21)))
        assertEquals("First one.", text.cut(TextPick.sentence(text, 0..2))); assertEquals("Yes.", text.cut(TextPick.sentence(text, text.length - 3..text.length - 2)))
    }

    @Test fun drawingsSurviveBeingStored() {
        val lines = listOf(Stroke(1, 40, listOf(0 to 0, 5000 to 5000, 10000 to 0)), Stroke(2, 80, listOf(7 to 9)))
        assertEquals(lines, Stroke.read(Stroke.write(lines))); assertTrue(Stroke.read("").isEmpty())
        assertTrue(lines[0].isNear(2500, 2600, 100)); assertFalse(lines[0].isNear(5000, 1000, 100)); assertTrue(lines[1].isNear(20, 20, 50))
        assertThrows(Exception::class.java) { Stroke.read("1;2;99999999,3") }
        assertEquals(listOf(0 to 0, 100 to 0, 105 to 0), Stroke.thin(listOf(0 to 0, 3 to 0, 6 to 0, 100 to 0, 105 to 0)))
        val areas = listOf(Area(1, 2, 300, 400), Area(5, 6, 7, 8)); assertEquals(areas, Area.read(Area.write(areas))); assertTrue(200 to 200 in areas[0]); assertFalse(301 to 200 in areas[0])
    }
}
