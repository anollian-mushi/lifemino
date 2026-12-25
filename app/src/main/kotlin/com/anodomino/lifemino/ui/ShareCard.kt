package com.anodomino.lifemino.ui

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.text.*
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import coil3.imageLoader
import coil3.toBitmap
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.anodomino.lifemino.Core
import com.anodomino.lifemino.R
import com.anodomino.lifemino.data.*
import com.anodomino.lifemino.data.Film.Companion.names
import java.io.File
import kotlinx.coroutines.*

/** A picture with the film, the stars and the user's words, to send to friends. Only what is on the picture leaves the app, and only when it is sent. */
object ShareCard {
    private const val W = 1080; private const val H = 1350

    suspend fun send(core: Core, film: Film, episodes: List<Episode>, own: File?, poster: String?, open: (Intent) -> Unit) {
        val context = core.context
        val picture = when { own != null && own.exists() -> withContext(Dispatchers.IO) { ImageDecoder.decodeBitmap(ImageDecoder.createSource(own)) { d, info, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val part = 900f / info.size.height; if (part < 1) d.setTargetSize((info.size.width * part).toInt().coerceAtLeast(1), 900) } }
            poster != null -> runCatching { context.imageLoader.execute(ImageRequest.Builder(context).data(core.tmdb.picture(poster, 780)).allowHardware(false).build()).image?.toBitmap() }.getOrNull()
            else -> null }
        val file = withContext(Dispatchers.Default) { val card = draw(context, film, episodes, picture, own == null && picture != null)
            File(context.cacheDir, "shared").apply { mkdirs(); listFiles().orEmpty().forEach { it.delete() } }.resolve("Lifemino-${film.title.filter { it.isLetterOrDigit() || it == ' ' }.trim().take(40).replace(' ', '-').ifEmpty { "film" }}.png").also { f -> f.outputStream().use { card.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri("", uri) }, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    fun draw(context: Context, film: Film, episodes: List<Episode>, picture: Bitmap?, fromTmdb: Boolean): Bitmap {
        val card = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); val c = Canvas(card); val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val display = ResourcesCompat.getFont(context, R.font.bricolage) ?: Typeface.DEFAULT; val serif = ResourcesCompat.getFont(context, R.font.fraunces) ?: Typeface.SERIF
        fun words(text: String, face: Typeface, size: Float, color: Int, width: Int, lines: Int, bold: Boolean = false, middle: Boolean = false) = StaticLayout.Builder.obtain(text, 0, text.length, TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = size; this.color = color; if (bold) fontVariationSettings = "'wght' 700" }, width)
            .setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).setLineSpacing(0f, 1.08f).setAlignment(if (middle) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL).build()
        fun StaticLayout.at(x: Float, y: Float): Float { c.save(); c.translate(x, y); draw(c); c.restore(); return y + height }
        c.drawColor(0xFF1C1917.toInt())
        // The upper half of a domino holds the film, the lower half what the user thought of it.
        val split = 700f; paint.color = 0xFFFFC83D.toInt(); c.drawRect(0f, 0f, W.toFloat(), split, paint)
        val left: Float; if (picture != null) { val h = 580f; val w = (h * picture.width / picture.height).coerceIn(300f, 460f); val frame = RectF(60f, 60f, 60f + w, 60f + h); c.save(); c.clipPath(Path().apply { addRoundRect(frame, 28f, 28f, Path.Direction.CW) })
            val scale = maxOf(w / picture.width, h / picture.height); c.drawBitmap(picture, null, RectF(frame.centerX() - picture.width * scale / 2, frame.centerY() - picture.height * scale / 2, frame.centerX() + picture.width * scale / 2, frame.centerY() + picture.height * scale / 2), paint); c.restore(); left = frame.right + 48 } else left = 70f
        val room = (W - 60 - left).toInt(); var y = words(film.title, display, if (picture == null) 96f else 62f, 0xFF211D19.toInt(), room, if (picture == null) 4 else 6, bold = true).at(left, 64f)
        val facts = listOfNotNull(film.year?.toString(), if (film.isSeries) "Series" else film.minutes?.let { "$it min" }).joinToString(", "); if (facts.isNotEmpty()) y = words(facts, display, 36f, 0xFF4A3500.toInt(), room, 1).at(left, y + 18)
        if (film.directors.isNotEmpty()) words(film.directors.names().take(2).joinToString(", "), display, 36f, 0xFF4A3500.toInt(), room, 2).at(left, y + 6)
        paint.color = 0xFF6E665D.toInt(); c.drawRect(60f, split + 1, W - 60f, split + 5, paint)

        val rated = episodes.mapNotNull { it.stars }; val stars = film.stars ?: if (rated.isEmpty()) null else Math.round(rated.average()).toInt()
        y = split + 60
        if (stars != null) { for (n in 0 until 5) star(c, W / 2f + (n - 2) * 130f, y + 56, 56f, paint.apply { color = if (n < stars) 0xFFFFC83D.toInt() else 0xFF423D37.toInt() }); y += 150 }
        val seen = episodes.count { it.watchedDay != null }
        val sum = listOfNotNull(if (seen > 0) many(seen, "episode") + " watched" else null, if (rated.isEmpty()) null else "%.1f stars on average".format(rated.average())).joinToString(", ")
        if (sum.isNotEmpty()) y = words(sum, display, 38f, 0xFFC6BFB5.toInt(), W - 160, 1, middle = true).at(80f, y) + 20
        if (film.review.isNotEmpty()) words("“${film.review}”", serif, if (film.review.length > 140) 44f else 56f, Color.WHITE, W - 160, ((H - 130 - y) / (if (film.review.length > 140) 62 else 78)).toInt().coerceIn(1, 7), middle = true).at(80f, y + 14)
        else if (stars == null && sum.isEmpty()) words(if (film.watchlist) "On my list" else "Have you seen it?", serif, 72f, Color.WHITE, W - 160, 2, middle = true).at(80f, y + 60)
        words("Lifemino", display, 38f, 0xFFFFC83D.toInt(), 400, 1, bold = true).at(60f, H - 92f)
        if (fromTmdb) words("Poster: TMDB", display, 28f, 0xFF978F84.toInt(), 300, 1).at(W - 60f - 180, H - 84f)
        return card
    }

    private fun star(c: Canvas, x: Float, y: Float, r: Float, paint: Paint) = c.drawPath(Path().apply { for (i in 0 until 10) { val a = Math.PI * (i / 5.0 - .5); val d = if (i % 2 == 0) r else r * .45f; val px = x + (d * Math.cos(a)).toFloat(); val py = y + (d * Math.sin(a)).toFloat(); if (i == 0) moveTo(px, py) else lineTo(px, py) }; close() }, paint)
}
