package com.anodomino.lifemino.data

import android.content.Context
import com.anodomino.lifemino.BuildConfig
import com.anodomino.lifemino.core.Crypto
import com.anodomino.lifemino.core.InputProblem
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Duration
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

/**
 * The optional link to The Movie Database, for users who have their own key. Nothing of the user's is
 * sent except the search or the film asked for. Answers are kept apart from the user's data and for at
 * most 170 days, because TMDB allows six months. The whole part can be left out of a version.
 */
class Tmdb(context: Context, private val readKey: () -> String?, private val writeKey: (String?) -> Unit, private val server: String = "https://api.themoviedb.org/3") {
    constructor(context: Context, local: LocalSettings) : this(context, { local.tmdbKey }, { local.tmdbKey = it })

    class Movie(val tmdbId: Int, val title: String, val originalTitle: String, val year: Int?, val poster: String?, val overview: String, val released: String?)
    class Details(val movie: Movie, val minutes: Int?, val genres: List<String>, val directors: List<String>, val actors: List<String>) {
        fun film() = Film(id = "tmdb:${movie.tmdbId}", tmdbId = movie.tmdbId, title = movie.title, originalTitle = movie.originalTitle.takeIf { it != movie.title }.orEmpty(), year = movie.year,
            minutes = minutes, genres = genres.joinToString("|"), directors = directors.joinToString("|"), actors = actors.joinToString("|"))
    }

    private val answers = File(context.cacheDir, "tmdb").apply { mkdirs() }
    val available get() = BuildConfig.TMDB
    val active get() = available && readKey() != null

    /** Checks the key with TMDB before it is kept. */
    suspend fun useKey(text: String) {
        val key = text.trim()
        if (key.isEmpty() || key.any { it.isWhitespace() }) throw InputProblem("Please paste the key from your TMDB account.")
        request("/authentication", emptyMap(), key)
        writeKey(key)
    }

    /** The user's own watchlist, ratings and reviews stay. */
    fun forgetKey() { writeKey(null); answers.listFiles().orEmpty().forEach { it.delete() } }

    fun forgetOldAnswers() {
        val limit = System.currentTimeMillis() - Duration.ofDays(170).toMillis()
        answers.listFiles().orEmpty().filter { it.lastModified() < limit }.forEach { it.delete() }
    }

    suspend fun search(text: String) = list("/search/movie", mapOf("query" to text.trim(), "include_adult" to "false"), Duration.ofDays(1))
    suspend fun trending() = list("/trending/movie/week", emptyMap(), Duration.ofHours(12))
    suspend fun coming(today: LocalDate = LocalDate.now()) = list("/movie/upcoming", emptyMap(), Duration.ofDays(1)).filter { (it.released ?: "") >= today.toString() }.sortedBy { it.released }

    suspend fun details(id: Int): Details {
        val json = get("/movie/$id", mapOf("append_to_response" to "credits"), Duration.ofDays(30))
        val credits = json["credits"] as? JsonObject
        fun people(name: String) = (credits?.get(name) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        return Details(movie(json) ?: throw IOException("unexpected answer"), json.int("runtime")?.takeIf { it > 0 },
            (json["genres"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.text("name")?.lowercase() },
            people("crew").filter { it.text("job") == "Director" }.mapNotNull { it.text("name") }, people("cast").take(6).mapNotNull { it.text("name") })
    }

    fun picture(path: String, width: Int = 342) = "https://image.tmdb.org/t/p/w$width$path"

    private suspend fun list(path: String, query: Map<String, String>, fresh: Duration) = (get(path, query, fresh)["results"] as? JsonArray).orEmpty().mapNotNull { movie(it as? JsonObject ?: return@mapNotNull null) }

    private fun movie(json: JsonObject): Movie? {
        val released = json.text("release_date")?.ifEmpty { null }
        return Movie(json.int("id") ?: return null, json.text("title") ?: return null, json.text("original_title").orEmpty(), released?.take(4)?.toIntOrNull(), json.text("poster_path"), json.text("overview").orEmpty(), released)
    }

    private fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.int(name: String) = (this[name] as? JsonPrimitive)?.intOrNull

    private suspend fun get(path: String, query: Map<String, String>, fresh: Duration): JsonObject {
        val key = readKey() ?: throw InputProblem("No TMDB key has been added.")
        val full = query + ("language" to java.util.Locale.getDefault().toLanguageTag())
        val kept = File(answers, Crypto.sha256((path + full).byteInputStream()) + ".json")
        if (kept.lastModified() > System.currentTimeMillis() - fresh.toMillis()) runCatching { return Json.parseToJsonElement(kept.readText()).jsonObject }
        return try {
            request(path, full, key).also { withContext(Dispatchers.IO) { kept.writeText(it.toString()) } }
        } catch (problem: IOException) {
            // Without internet, an older answer is better than none.
            runCatching { Json.parseToJsonElement(kept.readText()).jsonObject }.getOrNull() ?: throw problem
        }
    }

    private suspend fun request(path: String, query: Map<String, String>, key: String): JsonObject = withContext(Dispatchers.IO) {
        val isToken = key.length > 40
        val all = if (isToken) query else query + ("api_key" to key)
        val url = URL(server + path + if (all.isEmpty()) "" else all.entries.joinToString("&", "?") { "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}" })
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000; connection.readTimeout = 20_000
            connection.setRequestProperty("Accept", "application/json")
            if (isToken) connection.setRequestProperty("Authorization", "Bearer $key")
            when (connection.responseCode) {
                200 -> connection.inputStream.use { Json.parseToJsonElement(it.readBytes().decodeToString()).jsonObject }
                401, 403 -> throw InputProblem("TMDB does not accept this key. Please check it in your TMDB account.")
                404 -> throw InputProblem("TMDB does not know this film.")
                429 -> throw InputProblem("TMDB is busy. Please try again in a minute.")
                else -> throw IOException("TMDB answered ${connection.responseCode}")
            }
        } catch (problem: kotlinx.serialization.SerializationException) { throw IOException("unexpected answer") } finally { connection.disconnect() }
    }
}
