package com.anodomino.lifemino.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.anodomino.lifemino.core.InputProblem
import com.anodomino.lifemino.data.*
import java.time.LocalDate

/** Five stars to tap. Tapping the chosen one takes it away. */
@Composable
fun Stars(stars: Int?, size: Dp = 38.dp, onChange: (Int?) -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.Center) { for (n in 1..5) IconButton({ onChange(if (stars == n) null else n) }, Modifier.size(size + 14.dp)) {
    Icon(if ((stars ?: 0) >= n) Icons.Rounded.Star else Icons.Rounded.StarBorder, many(n, "star"), Modifier.size(size), tint = if ((stars ?: 0) >= n) MaterialTheme.colorScheme.gold else MaterialTheme.colorScheme.onSurfaceVariant) } }

/** One line of the list: what is known from TMDB, together with what the user wrote. */
class Row1(val season: Int, val number: Int, val title: String, val day: LocalDate?, val overview: String, val mine: Episode?)

/** What the series page needs to know about its episodes. */
class EpisodeState(val film: Film, val mine: List<Episode>, val seasons: List<Int>, val season: Int, val rows: List<Row1>, val waiting: Boolean, val total: Int?, val pick: (Int) -> Unit)

@Composable
fun rememberEpisodes(film: Film?, details: Tmdb.Details?): EpisodeState? {
    if (film == null || !film.isSeries) return null
    val core = LocalCore.current; val mine = remember(film.id) { core.db.films().episodesOf(film.id) }.seen() ?: return null
    val seasons = (details?.seasonNumbers.orEmpty() + mine.map { it.season }).distinct().sortedBy { if (it == 0) Int.MAX_VALUE else it }
    // Begins with the season that was watched last.
    var chosen by rememberSaveable(film.id) { mutableStateOf<Int?>(null) }; val season = chosen?.takeIf { it in seasons } ?: mine.filter { it.season > 0 }.maxByOrNull { it.season }?.season ?: seasons.firstOrNull() ?: 1
    val parts by produceState<List<Tmdb.Part>?>(null, film.tmdbKey, season) { value = null; val key = film.tmdbKey; value = if (key == null || !core.tmdb.active) emptyList() else runCatching { core.tmdb.season(key, season) }.getOrDefault(emptyList()) }
    val here = mine.filter { it.season == season }; val known = parts.orEmpty()
    val rows = (known.map { p -> Row1(season, p.number, p.title, p.day, p.overview, here.firstOrNull { it.number == p.number }) } + here.filter { m -> known.none { it.number == m.number } }.map { Row1(season, it.number, it.title, null, "", it) }).sortedBy { it.number }
    return EpisodeState(film, mine, seasons, season, rows, parts == null, details?.episodes) { chosen = it }
}

fun LazyListScope.episodes(state: EpisodeState, open: (Row1) -> Unit, add: () -> Unit, watchAll: (List<Row1>) -> Unit) {
    val today = LocalDate.now(); val seen = state.mine.count { it.watchedDay != null }; val rated = state.mine.mapNotNull { it.stars }
    item("episodes") { Column { Heading("Episodes", "Add", add)
        if (seen > 0 || rated.isNotEmpty()) Quiet(listOfNotNull(if (state.total != null) "$seen of ${state.total} watched" else "$seen watched", if (rated.isEmpty()) null else "%.1f stars on average".format(rated.average())).joinToString(", "))
        if (state.total != null && state.total > 0 && seen > 0) Bar(seen.toFloat() / state.total, Modifier.padding(top = 6.dp))
        if (state.seasons.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), Arrangement.spacedBy(8.dp)) { state.seasons.forEach { s -> FilterChip(s == state.season, { state.pick(s) }, { Text(if (s == 0) "Specials" else "Season $s") }) } } } }
    if (state.waiting) item("episodes-wait") { Box(Modifier.fillMaxWidth().padding(20.dp), Alignment.Center) { CircularProgressIndicator() } }
    else if (state.rows.isEmpty()) item("episodes-none") { Line("Rate every episode", if (LocalCore.current.tmdb.active) "The list could not be loaded. You can add an episode yourself" else "With a TMDB key the list comes by itself. Or add an episode yourself", Icons.Rounded.PlaylistAdd, add) }
    items(state.rows, { "e${it.season}-${it.number}" }) { row -> Tile(onClick = { open(row) }, padding = 0.dp) { Row(Modifier.padding(14.dp, 11.dp).heightIn(min = 40.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Text("${row.number}", Modifier.widthIn(min = 26.dp), style = MaterialTheme.typography.titleLarge, color = if (row.mine?.watchedDay != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) { Text(row.title.ifEmpty { "Episode ${row.number}" }, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Quiet(row.mine?.note?.ifEmpty { null } ?: row.mine?.watchedDay?.let { "Watched ${it.inside()}" } ?: row.day?.let { if (it > today) "Comes ${it.inside()}" else it.short() }.orEmpty(), lines = 2) }
        if (row.mine?.stars != null) Row(verticalAlignment = Alignment.CenterVertically) { Text("${row.mine.stars}", style = MaterialTheme.typography.titleMedium); Icon(Icons.Rounded.Star, "stars", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.gold) } else if (row.mine?.watchedDay != null) Icon(Icons.Rounded.Check, "Watched", tint = MaterialTheme.colorScheme.primary)
    } } }
    val open = state.rows.filter { it.mine?.watchedDay == null && (it.day == null || it.day <= today) }
    if (open.isNotEmpty() && state.rows.size > 1) item("episodes-all") { TextButton({ watchAll(open) }) { Text(if (state.season == 0) "I watched all specials" else "I watched all of season ${state.season}") } }
}

/** Stars, a few words and the day of one episode. */
@Composable
fun EpisodeDialog(film: Film, row: Row1, close: () -> Unit) {
    val core = LocalCore.current; val actions = LocalActions.current; val mine = row.mine; val today = LocalDate.now()
    var stars by rememberSaveable { mutableStateOf(mine?.stars) }; var note by rememberSaveable { mutableStateOf(mine?.note.orEmpty()) }; var day by rememberSaveable { mutableStateOf(mine?.watchedDay ?: if (mine == null && (row.day == null || row.day <= today)) today else null) }
    EditDialog("Season ${row.season}, episode ${row.number}", close, { actions.run(close) { if (day != null && day!! > today) throw InputProblem("This day is still ahead.")
        core.store.save(film, (mine ?: Episode(filmId = film.id, season = row.season, number = row.number)).copy(title = row.title, stars = stars, note = note, watchedDay = day)) } },
        if (mine == null) null else { { actions.run({ close(); actions.undo("Removed") { core.store.save(film, mine) } }) { core.store.deleteEpisode(mine) } } }) {
        if (row.title.isNotEmpty()) Text(row.title, style = MaterialTheme.typography.titleLarge)
        Stars(stars, 32.dp) { stars = it }
        Input(note, { note = it }, "What did you think?", lines = 3); DayInput("Watched", day, none = "Not yet") { day = it }
        if (row.overview.isNotEmpty()) { Quiet(row.overview); Quiet("From TMDB") }
    }
}

/** For series that TMDB does not list, and for people without a key. */
@Composable
fun NewEpisodeDialog(state: EpisodeState, close: () -> Unit, next: (Row1) -> Unit) { val actions = LocalActions.current; val core = LocalCore.current
    var season by rememberSaveable { mutableStateOf("${state.season}") }; var number by rememberSaveable { mutableStateOf("${(state.rows.maxOfOrNull { it.number } ?: 0) + 1}") }; var title by rememberSaveable { mutableStateOf("") }
    EditDialog("Add an episode", close, { val s = season.trim().toIntOrNull(); val n = number.trim().toIntOrNull()
        if (s == null || n == null || s !in 0..999 || n !in 1..9999) actions.say("Please enter the numbers of the season and the episode.") else actions.run { val old = core.db.films().episode(state.film.id, s, n); state.pick(s); close(); next(Row1(s, n, title.trim().ifEmpty { old?.title.orEmpty() }, null, "", old)) } }) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Input(season, { season = it }, "Season", Modifier.weight(1f), number = true); Input(number, { number = it }, "Episode", Modifier.weight(1f), number = true) }; Input(title, { title = it }, "Title", hint = "You can leave this empty") } }
