package com.anodomino.lifemino

import android.graphics.*
import androidx.test.core.app.ApplicationProvider
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.QuoteBook
import com.anodomino.lifemino.widget.QuotePicture
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h890dp-420dpi", application = android.app.Application::class)
class QuotePictureTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()

    /** The rows of pixels that hold ink, from top to bottom. */
    private fun ink(picture: Bitmap): IntRange {
        val rows = (0 until picture.height).filter { y -> IntArray(picture.width).also { picture.getPixels(it, 0, picture.width, 0, y, picture.width, 1) }.any { it ushr 24 > 60 } }
        return rows.first()..rows.last()
    }

    @Test fun everyQuoteFillsTheWidgetAndIsComplete() {
        val folder = System.getProperty("screenshots").orEmpty()
        for ((name, width, height) in listOf(Triple("wide", 330, 170), Triple("small", 150, 90), Triple("flat", 330, 60))) {
            val quotes = QuoteTopic.entries.flatMap { QuoteBook(context).list(it).take(40) }.filter { it.text.length <= 130 }
            for (quote in quotes) {
                val w = (width * 2.625f).toInt(); val h = (height * 2.625f).toInt()
                val rows = ink(QuotePicture.draw(context, "“${quote.text}”", w, h))
                assertTrue("$name: cut off: ${quote.text}", rows.first > 0 && rows.last < h - 1)
                if (name == "wide") assertTrue("$name: too much empty space (${rows.count() * 100 / h}%): ${quote.text}", rows.count() > h * 0.5)
            }
        }
        if (folder.isNotEmpty()) {
            val sheet = Bitmap.createBitmap(1900, 1500, Bitmap.Config.ARGB_8888); val canvas = Canvas(sheet); canvas.drawColor(Color.WHITE)
            val paint = Paint().apply { colorFilter = PorterDuffColorFilter(0xFF211D19.toInt(), PorterDuff.Mode.SRC_IN) }
            val some = QuoteBook(context).list(QuoteTopic.WRITERS)
            listOf(some[26], some[4], some[18], some[0], some[15], some[25]).forEachIndexed { i, q -> canvas.drawBitmap(QuotePicture.draw(context, "“${q.text}”", 866, 446), 30f + i % 2 * 940, 25f + i / 2 * 490, paint) }
            File(folder, "quotes.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
