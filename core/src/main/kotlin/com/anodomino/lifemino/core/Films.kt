package com.anodomino.lifemino.core

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

/** What the user likes, worked out on the phone from their own ratings. Plain arithmetic, no AI. */
class FilmTaste(seen: List<Seen>) {
    data class Film(
        val id: String, val year: Int?, val genres: List<String>, val directors: List<String>, val cast: List<String>,
        /** How widely known it is: the number of Wikipedia languages. It settles only near ties. */
        val fame: Int = 0,
    )
    data class Seen(val film: Film, val stars: Int?, val favourite: Boolean) {
        val weight: Double get() {
            val base = stars?.let { (it - 3) / 2.0 } ?: 0.2
            return if (favourite) maxOf(base, 0.5) + 0.3 else base
        }
    }
    data class Suggestion(val film: Film, val reason: String)

    private val genres: Map<String, Double>
    private val directors: Map<String, Double>
    private val actors: Map<String, Double>
    private val decades: Map<Int, Double>
    val count = seen.size
    /** With fewer films, suggestions would be guesses. */
    val isReady get() = count >= MINIMUM
    val bestGenres get() = best(genres, 3)
    val bestDirectors get() = best(directors, 4)
    val bestActors get() = best(actors, 4)

    init {
        // The extra two keep one single rating from deciding everything.
        fun <K> means(pairs: List<Pair<K, Double>>) = pairs.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() / (it.value.size + 2) }
        genres = means(seen.flatMap { s -> s.film.genres.distinct().map { it to s.weight } })
        directors = means(seen.flatMap { s -> s.film.directors.map { it to s.weight } })
        actors = means(seen.flatMap { s -> s.film.cast.take(5).mapIndexed { i, name -> name to s.weight * (1 - 0.15 * i) } })
        decades = means(seen.mapNotNull { s -> s.film.year?.let { it / 10 * 10 to s.weight } })
    }

    private fun best(values: Map<String, Double>, limit: Int) =
        values.filter { it.value > 0 }.entries.sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key }).take(limit).map { it.key }

    private fun match(film: Film): Double {
        val genre = if (film.genres.isEmpty()) 0.0 else film.genres.sumOf { genres[it] ?: 0.0 } / film.genres.size
        val director = film.directors.mapNotNull { directors[it] }.maxByOrNull { abs(it) } ?: 0.0
        val actor = film.cast.take(5).mapNotNull { actors[it] }.maxByOrNull { abs(it) } ?: 0.0
        val decade = film.year?.let { decades[it / 10 * 10] } ?: 0.0
        return genre + director + 0.6 * actor + 0.4 * decade
    }

    private fun score(film: Film) = match(film) + (ln(1.0 + film.fame) / 30).coerceAtMost(0.15)

    private fun reason(film: Film): String {
        fun top(names: List<String>, values: Map<String, Double>) = names.filter { (values[it] ?: 0.0) > 0 }.maxByOrNull { values[it]!! }
        top(film.directors, directors)?.let { return "Directed by $it, whose work you liked" }
        top(film.cast.take(5), actors)?.let { return "With $it, who you liked before" }
        top(film.genres, genres)?.let { return "Because you like $it" }
        return "Because you like films from the ${film.year!! / 10 * 10}s"
    }

    fun suggestions(candidates: Collection<Film>, excluding: Set<String>, limit: Int = 20): List<Suggestion> {
        if (!isReady) return emptyList()
        // Being famous alone is no reason to suggest a film.
        val rest = candidates.distinctBy { it.id }.filter { it.id !in excluding && match(it) > 0 }
            .map { Suggestion(it, reason(it)) to score(it) }.filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<Suggestion, Double>> { it.second }.thenBy { it.first.film.id }).toMutableList()
        // Every repeat of a reason weighs less, so one director cannot fill the list.
        val used = mutableMapOf<String, Int>()
        val result = mutableListOf<Suggestion>()
        while (result.size < limit && rest.isNotEmpty()) {
            val pick = rest.maxBy { it.second * 0.7.pow(used[it.first.reason] ?: 0) }
            rest.remove(pick)
            used.merge(pick.first.reason, 1, Int::plus)
            result += pick.first
        }
        return result
    }

    companion object { const val MINIMUM = 3 }
}
