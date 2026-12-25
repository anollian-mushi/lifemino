package com.anodomino.lifemino.data

import android.content.Context
import androidx.core.text.HtmlCompat
import com.anodomino.lifemino.core.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

/**
 * Questions for every day, from the Open Trivia Database (opentdb.com, CC BY-SA 4.0). A first set comes
 * with the app. When the phone is online, a few new ones are added once a day. The site gets the number
 * of a category and nothing about the user.
 */
class Questions(private val context: Context, private val server: String = "https://opentdb.com") {
    private val folder = File(context.filesDir, "questions").apply { mkdirs() }
    private fun file(name: String) = File(folder, "$name.json")

    suspend fun list(name: String): List<Trivia> = withContext(Dispatchers.IO) {
        val first = runCatching { context.assets.open("questions/$name.json").use { read(it.readBytes().decodeToString()) } }.getOrDefault(emptyList())
        (first + runCatching { read(file(name).readText()) }.getOrDefault(emptyList())).distinctBy { it.prompt }
    }

    /** Adds new questions to one collection. Returns how many, or null when the site could not be reached. */
    suspend fun fetch(name: String, day: LocalDate = LocalDate.now()): Int? = withContext(Dispatchers.IO) {
        val mark = File(folder, "asked"); if (runCatching { mark.readText() }.getOrNull() == day.toString()) return@withContext 0
        val category = DailyLearning.ofTheDay(DailyLearning.sites.getValue(name), day)!!
        val text = runCatching { get("$server/api.php?amount=20&type=multiple&category=$category") }.getOrNull() ?: return@withContext null
        val old = list(name).map { it.prompt }.toSet()
        val new = runCatching { Json.parseToJsonElement(text).jsonObject["results"]!!.jsonArray.map { it.jsonObject }.map { q ->
            Trivia(plain(q["question"]!!), plain(q["correct_answer"]!!), q["incorrect_answers"]!!.jsonArray.map(::plain)) } }.getOrDefault(emptyList())
            .filter { it.prompt !in old && it.wrong.size == 3 && it.prompt.length < 220 && !UNFIT.containsMatchIn("${it.prompt} ${it.answer} ${it.wrong}") }
        val kept = (runCatching { read(file(name).readText()) }.getOrDefault(emptyList()) + new).takeLast(600)
        file(name).writeText(buildJsonArray { kept.forEach { q -> add(buildJsonArray { add(q.prompt); add(q.answer); q.wrong.forEach { add(it) } }) } }.toString())
        mark.writeText(day.toString()); new.size
    }

    private fun read(text: String) = Json.parseToJsonElement(text).jsonArray.map { q -> q.jsonArray.map { it.jsonPrimitive.content } }.map { Trivia(it[0], it[1], it.drop(2)) }
    private fun plain(e: JsonElement) = HtmlCompat.fromHtml(e.jsonPrimitive.content, HtmlCompat.FROM_HTML_MODE_LEGACY).toString().trim()

    private fun get(address: String): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        try { connection.connectTimeout = 10_000; connection.readTimeout = 15_000; check(connection.responseCode == 200); return connection.inputStream.use { it.readBytes().decodeToString() } } finally { connection.disconnect() }
    }

    private companion object {
        val UNFIT = Regex("\\b(sex\\w*|porn\\w*|nazi\\w*|hitler|holocaust|rape\\w*|suicid\\w*|genital\\w*|penis|vagina|cocaine|heroin|marijuana|cannabis|drug|murder\\w*|serial killer|erotic|nude|naked|fuck\\w*|shit|bitch|hentai|orgasm|genocide|playboy|stripper|prostitut\\w*|terroris\\w*|massacre|execut\\w*|beheaded|torture\\w*)\\b", RegexOption.IGNORE_CASE)
    }
}
