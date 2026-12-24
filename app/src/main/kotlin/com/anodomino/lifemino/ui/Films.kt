package com.anodomino.lifemino.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.anodomino.lifemino.R
import com.anodomino.lifemino.core.*
import com.anodomino.lifemino.data.*
import com.anodomino.lifemino.data.Film.Companion.names
import java.time.LocalDate
import kotlinx.coroutines.delay

private val covers = listOf(Color(0xFF2E2590) to Color(0xFFE5941F), Color(0xFF7A2E4D) to Color(0xFFFFC98A), Color(0xFF1F5B5C) to Color(0xFFF1D7A0), Color(0xFF8A4F00) to Color(0xFFFFE6C4), Color(0xFF3C2A6E) to Color(0xFFFF9E80), Color(0xFF233A6B) to Color(0xFFB9D4FF), Color(0xFF4B3B2A) to Color(0xFFE8C48F))

/** A cover of our own: a domino with the title and the year. Posters belong to the film companies. */
@Composable
fun Cover(film: Film, modifier: Modifier = Modifier, small: Boolean = false, picture: Media? = null, poster: String? = null) {
    val (back, accent) = covers[Math.floorMod(film.id.hashCode(), covers.size)]
    Box(modifier.aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small).background(back).clearAndSetSemantics { contentDescription = film.title }) {
        val pips = Math.floorMod(film.id.hashCode() / 7, 3) + 1
        if (small) Column(Modifier.fillMaxSize().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.weight(1f), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { repeat(pips) { Box(Modifier.size(9.dp).background(Color.White, androidx.compose.foundation.shape.CircleShape)) } }
            Box(Modifier.fillMaxWidth().height(2.dp).background(accent))
            Box(Modifier.weight(1f), Alignment.Center) { Text(film.year?.toString() ?: "–", style = MaterialTheme.typography.titleSmall, color = accent, maxLines = 1, softWrap = false) }
        } else Column(Modifier.fillMaxSize().padding(9.dp)) {
            Text(film.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 5, overflow = TextOverflow.Ellipsis)
            Box(Modifier.fillMaxWidth().height(2.dp).background(accent))
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { Text(film.year?.toString().orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = accent); repeat(pips) { Box(Modifier.padding(start = 3.dp).size(6.dp).background(accent, androidx.compose.foundation.shape.CircleShape)) } }
        }
        if (picture != null) Picture(picture, Modifier.fillMaxSize()) else if (poster != null) AsyncImage(LocalCore.current.tmdb.picture(poster), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

private fun Film.facts() = listOfNotNull(year?.toString(), minutes?.let { "$it min" }, genres.names().take(3).joinToString(", ").ifEmpty { null }).joinToString(" · ")

@Composable
private fun FilmRow(film: Film, note: String? = null, picture: Media? = null, poster: String? = null, onClick: () -> Unit) = Tile(onClick = onClick, padding = 10.dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(film, Modifier.width(62.dp), true, picture, poster)
        Column(Modifier.weight(1f)) {
            Text(film.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val facts = film.facts(); if (facts.isNotEmpty()) Quiet(facts, lines = 2)
            if (film.directors.isNotEmpty()) Quiet(film.directors.names().joinToString(", "), lines = 1)
            if (note != null) Text(note, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
        }
        if (film.stars != null) Row(verticalAlignment = Alignment.CenterVertically) { Text("${film.stars}", style = MaterialTheme.typography.titleSmall); Icon(Icons.Rounded.Star, "stars", Modifier.size(18.dp), tint = Orange) }
    }
}

/** Opens a film from the list or from TMDB. TMDB's own film is matched with the list by its number. */
private suspend fun openTmdb(core: com.anodomino.lifemino.Core, movie: Tmdb.Movie): String = core.db.films().allFilms().firstOrNull { it.tmdbId == movie.tmdbId }?.id ?: core.catalogue.byTmdb(movie.tmdbId)?.id ?: "tmdb:${movie.tmdbId}"

private enum class FilmTab(val title: String) { WATCHLIST("To watch"), SEEN("Watched"), IDEAS("Ideas") }

@Composable
fun FilmsPage() {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    var tab by rememberSaveable { mutableStateOf(FilmTab.WATCHLIST) }
    val films = remember { core.db.films().films() }.seen(); val viewings = remember { core.db.films().viewings() }.seen(); val pictures = remember { core.db.diary().media() }.seen()?.filter { it.owner == Media.FILM }?.associateBy { it.ownerId }.orEmpty()
    val ideas by produceState<List<Pair<Film, String?>>?>(null, films, viewings) { if (films != null && viewings != null) value = suggest(core, films, viewings) }
    val trending by produceState(emptyList<Tmdb.Movie>()) { if (core.tmdb.active) value = runCatching { core.tmdb.trending() }.getOrDefault(emptyList()) }
    val coming by produceState(emptyList<Tmdb.Movie>()) { if (core.tmdb.active) value = runCatching { core.tmdb.coming() }.getOrDefault(emptyList()) }
    Page("Films", actions = { IconButton({ nav.go("film-search") }) { Icon(Icons.Rounded.Search, "Search films") }; IconButton({ nav.go("film-settings") }) { Icon(Icons.Rounded.Tune, "Film settings") } }, add = { nav.go("film-search") }, addText = "Find a film", under = { Tabs(FilmTab.entries, tab, { it.title }) { tab = it } }) {
        if (films == null || viewings == null) return@Page
        when (tab) {
            FilmTab.WATCHLIST -> {
                val list = films.filter { it.watchlist }
                if (list.isEmpty()) item { Empty(Icons.Rounded.Movie, "What would you like to see?", "Search more than a hundred thousand films, even without internet.", "Find a film") { nav.go("film-search") } }
                else { if (list.size > 1) item { FilledTonalButton({ nav.go("film/${list.random().id}") }) { Icon(Icons.Rounded.Casino, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Pick one for me") } }; items(list, { it.id }) { FilmRow(it, picture = pictures[it.id]) { nav.go("film/${it.id}") } } }
            }
            FilmTab.SEEN -> {
                val last = viewings.groupBy { it.filmId }.mapValues { e -> e.value.maxOf { it.day } }
                val list = films.filter { it.id in last || it.stars != null || it.favourite }.sortedByDescending { last[it.id] ?: LocalDate.MIN }
                if (list.isEmpty()) item { Empty(Icons.Rounded.Movie, "Your film diary", "Mark a film as watched, give it stars and write a line about it.", "Find a film") { nav.go("film-search") } }
                items(list, { it.id }) { film -> FilmRow(film, last[film.id]?.let { "Watched ${it.inside()}" }, pictures[film.id]) { nav.go("film/${film.id}") } }
            }
            FilmTab.IDEAS -> {
                if (trending.isNotEmpty()) item { TmdbRow("Popular this week", trending) }; if (coming.isNotEmpty()) item { TmdbRow("Coming to cinemas", coming) }
                val list = ideas ?: return@Page
                val personal = list.any { it.second != null }
                item { Heading(if (personal) "Because of what you like" else "Well-known films"); Quiet(if (personal) "Worked out on this phone from your own ratings." else "Rate three films and this list becomes yours.") }
                items(list, { it.first.id }) { (film, why) -> FilmRow(film, why) { nav.go("film/${film.id}") } }
            }
        }
    }
}

private suspend fun suggest(core: com.anodomino.lifemino.Core, films: List<Film>, viewings: List<Viewing>): List<Pair<Film, String?>> {
    val seen = films.filter { f -> f.stars != null || f.favourite || viewings.any { it.filmId == f.id } }
    val taste = FilmTaste(seen.map { FilmTaste.Seen(it.taste(), it.stars, it.favourite) })
    val known = films.map { it.id }.toSet()
    if (taste.isReady) {
        val found = (taste.bestGenres.flatMap { core.catalogue.browse(it, limit = 120) } + (taste.bestDirectors + taste.bestActors).flatMap { core.catalogue.byPerson(it, 40) }).distinctBy { it.id }.associateBy { it.id }
        val result = taste.suggestions(found.values.map { it.taste() }, known).map { found.getValue(it.film.id) to it.reason }
        if (result.isNotEmpty()) return result
    }
    return core.catalogue.browse(limit = 40).filter { it.id !in known }.map { it to null }
}

@Composable
private fun TmdbRow(title: String, movies: List<Tmdb.Movie>) {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    Column { Heading(title); LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(movies, { it.tmdbId }) { m -> Cover(Film("tmdb:${m.tmdbId}", title = m.title, year = m.year), Modifier.width(112.dp).clickable { var id = ""; actions.run({ nav.go("film/$id") }) { id = openTmdb(core, m) } }, poster = m.poster) } }; Quiet("From TMDB", Modifier.padding(top = 4.dp)) }
}

@Composable
fun FilmSearchPage() {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    var text by rememberSaveable { mutableStateOf("") }; var genre by rememberSaveable { mutableStateOf<String?>(null) }; var decade by rememberSaveable { mutableStateOf<Int?>(null) }
    val genres by produceState(emptyList<String>()) { value = core.catalogue.genres() }
    var found by remember { mutableStateOf<List<Film>?>(null) }; var online by remember { mutableStateOf<List<Tmdb.Movie>>(emptyList()) }
    LaunchedEffect(text, genre, decade) {
        if (text.isNotBlank()) delay(200)
        found = if (text.isBlank()) core.catalogue.browse(genre, decade) else core.catalogue.search(text)
        online = emptyList()
        if (core.tmdb.active && text.trim().length > 2) { delay(500); online = runCatching { core.tmdb.search(text) }.getOrDefault(emptyList()) }
    }
    Page("Find a film") {
        item { Input(text, { text = it }, "Title, director or actor") }
        if (text.isBlank()) { item { Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { genres.take(20).forEach { FilterChip(it == genre, { genre = if (genre == it) null else it }, { Text(it) }) } } }
            item { Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { (LocalDate.now().year / 10 * 10 downTo 1920 step 10).forEach { FilterChip(it == decade, { decade = if (decade == it) null else it }, { Text("${it}s") }) } } } }
        val list = found ?: return@Page
        items(list, { it.id }) { FilmRow(it) { nav.go("film/${it.id}") } }
        val more = online.filter { m -> list.none { it.tmdbId == m.tmdbId } }
        if (more.isNotEmpty()) { item { Heading("More from TMDB") }; items(more, { "tmdb-${it.tmdbId}" }) { m -> FilmRow(Film("tmdb:${m.tmdbId}", title = m.title, year = m.year), poster = m.poster) { var id = ""; actions.run({ nav.go("film/$id") }) { id = openTmdb(core, m) } } } }
        if (list.isEmpty() && more.isEmpty()) item { Empty(Icons.Rounded.SearchOff, "Not in the list", "The list has more than a hundred thousand films, but not every one.", "Add it yourself") { nav.go("film-own") } }
        else if (text.isNotBlank()) item { TextButton({ nav.go("film-own") }) { Text("Not here? Add it yourself") } }
    }
}

@Composable
fun FilmPage(id: String) {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    val mine = (remember { core.db.films().films() }.seen() ?: return).firstOrNull { it.id == id }
    val viewings = remember { core.db.films().viewings() }.seen()?.filter { it.filmId == id } ?: return
    val picture = remember { core.db.diary().media() }.seen()?.firstOrNull { it.owner == Media.FILM && it.ownerId == id }
    val number = mine?.tmdbId ?: id.removePrefix("tmdb:").toIntOrNull()?.takeIf { id.startsWith("tmdb:") }
    var problem by remember { mutableStateOf(false) }
    val listed by produceState<Film?>(null, id) { value = core.catalogue.film(id); if (value == null && !id.startsWith("tmdb:")) problem = true }
    val details by produceState<Tmdb.Details?>(null, number, listed) { val n = number ?: listed?.tmdbId; if (n != null && core.tmdb.active) runCatching { value = core.tmdb.details(n) }.onFailure { if (listed == null) problem = true } else if (n != null && listed == null) problem = true }
    val film = mine ?: listed ?: details?.film()
    var watched by rememberSaveable { mutableStateOf(false) }; var review by rememberSaveable { mutableStateOf<String?>(null) }; var deleting by rememberSaveable { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null && film != null) actions.run { core.store.setPicture(film, core.media.add(uri, Media.FILM, film.id)) } }
    val own = film != null && !film.id.startsWith("Q") && !film.id.startsWith("tmdb:")
    Page("Film", actions = { if (film != null) { IconButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Icon(Icons.Rounded.AddPhotoAlternate, "Use your own picture") }; if (own) IconButton({ deleting = true }) { Icon(Icons.Rounded.DeleteOutline, "Delete") } } }) {
        if (film == null) { if (problem) item { Empty(Icons.Rounded.SearchOff, "This film cannot be shown now", "It may need internet and a TMDB key.") }; return@Page }
        item { Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { Cover(film, Modifier.width(132.dp), false, picture, details?.movie?.poster); Column(Modifier.weight(1f)) {
            Text(film.title, style = MaterialTheme.typography.headlineSmall); if (film.originalTitle.isNotEmpty() && film.originalTitle != film.title) Quiet(film.originalTitle); Quiet(film.facts(), Modifier.padding(top = 6.dp))
            if (film.directors.isNotEmpty()) { Quiet("Directed by", Modifier.padding(top = 10.dp)); Text(film.directors.names().joinToString(", ")) }
            if (picture != null) TextButton({ actions.run { core.store.setPicture(film, null) } }, contentPadding = PaddingValues(0.dp)) { Text("Remove my picture") } } } }
        item { Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(8.dp)) {
            val big = LocalDensity.current.fontScale > 1.25f
            FilledTonalButton({ actions.run { core.store.save(film.copy(watchlist = !film.watchlist)) } }, Modifier.weight(1f), contentPadding = PaddingValues(8.dp)) { if (!big) { Icon(if (film.watchlist) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }; Text(if (film.watchlist) "On my list" else "To watch", maxLines = 1) }
            Button({ watched = true }, Modifier.weight(1f), contentPadding = PaddingValues(8.dp)) { if (!big) { Icon(Icons.Rounded.Visibility, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }; Text("Watched", maxLines = 1) }
            IconToggleButton(film.favourite, { actions.run { core.store.save(film.copy(favourite = it)) } }) { Icon(if (film.favourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favourite", tint = if (film.favourite) Orange else LocalContentColor.current) } } }
        item { Row(Modifier.fillMaxWidth(), Arrangement.Center) { for (n in 1..5) IconButton({ actions.run { core.store.save(film.copy(stars = if (film.stars == n) null else n)) } }, Modifier.size(56.dp)) { Icon(if ((film.stars ?: 0) >= n) Icons.Rounded.Star else Icons.Rounded.StarBorder, many(n, "star"), Modifier.size(38.dp), tint = if ((film.stars ?: 0) >= n) Orange else MaterialTheme.colorScheme.outline) } } }
        item { if (film.review.isNotEmpty()) Tile(onClick = { review = film.review }) { Quiet("What you thought"); Text(film.review, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge) } else TextButton({ review = "" }) { Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Write a line about it") } }
        details?.movie?.overview?.ifEmpty { null }?.let { item { Text(it, style = MaterialTheme.typography.bodyLarge); Quiet("From TMDB", Modifier.padding(top = 4.dp)) } }
        if (film.actors.isNotEmpty()) item { Heading("With"); Text(film.actors.names().joinToString(", ")) }
        if (viewings.isNotEmpty()) { item { Heading("Watched") }; items(viewings, { it.id }) { v -> Line(v.day.short(), icon = Icons.Rounded.Visibility) { IconButton({ actions.run({ actions.undo("Removed") { core.store.addViewing(film, v.day) } }) { core.store.deleteViewing(v) } }) { Icon(Icons.Rounded.Close, "Remove") } } } }
    }
    if (watched && film != null) { var day by rememberSaveable { mutableStateOf(LocalDate.now()) }; EditDialog("When did you watch it?", { watched = false }, { actions.run({ watched = false }) { core.store.addViewing(film, minOf(day, LocalDate.now())) } }) { DayInput("Day", day, required = true) { day = it!! } } }
    review?.let { text -> EditDialog("What did you think?", { review = null }, { actions.run({ review = null }) { core.store.save(film!!.copy(review = text)) } }) { Input(text, { review = it }, "Your words", lines = 4) } }
    if (deleting) Confirm("Delete this film and what you wrote about it?", "Delete", { deleting = false }) { deleting = false; actions.run(nav.back) { core.store.deleteFilm(id) } }
}

@Composable
fun OwnFilmPage() {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    var title by rememberSaveable { mutableStateOf("") }; var year by rememberSaveable { mutableStateOf("") }; var director by rememberSaveable { mutableStateOf("") }; var genre by rememberSaveable { mutableStateOf("") }; val id = rememberSaveable { newId() }
    Form("Add a film", onSave = { actions.run({ nav.back(); nav.go("film/$id") }) {
        val y = if (year.isBlank()) null else year.trim().toIntOrNull()?.takeIf { it in 1880..2100 } ?: throw InputProblem("Please enter the year with four digits.")
        core.store.save(Film(id, title = title, year = y, directors = Tags.parse(director).joinToString("|"), genres = Tags.parse(genre.lowercase()).joinToString("|"), watchlist = true)) } }) {
        Input(title, { title = it }, "Title"); Input(year, { year = it }, "Year", number = true); Input(director, { director = it }, "Director"); Input(genre, { genre = it }, "Kind", hint = "comedy, family")
    }
}

@Composable
fun FilmSettingsPage() {
    val core = LocalCore.current; val actions = LocalActions.current; val uri = LocalUriHandler.current
    var key by rememberSaveable { mutableStateOf("") }; var active by remember { mutableStateOf(core.tmdb.active) }; var checking by remember { mutableStateOf(false) }
    val size by produceState(0) { value = core.catalogue.size() }
    Page("Film settings") {
        item { Tile { Text("The film list", style = MaterialTheme.typography.titleMedium); Text((if (size > 0) java.text.NumberFormat.getIntegerInstance().format(size) + " films" else "The films") + " come with the app and work without internet. The facts are from Wikidata, a free public database, and can have gaps.", Modifier.padding(top = 6.dp)) } }
        if (core.tmdb.available) {
            item { Heading("Your own TMDB key (optional)"); Text("The Movie Database adds posters, plots and new films. For that you need a free account and key of your own. Your searches then go to TMDB. Your ratings and reviews never do.") }
            if (active) item { Line("Your key is in use", "Kept locked on this phone, and in no backup", Icons.Rounded.VerifiedUser); OutlinedButton({ core.tmdb.forgetKey(); active = false; actions.say("The key was removed. Your films are still here.") }, Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("Remove the key") } }
            else item { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { Input(key, { key = it }, "TMDB key", secret = true); Button({ checking = true; actions.run({ active = true; key = "" }) { try { core.tmdb.useKey(key) } finally { checking = false } } }, Modifier.fillMaxWidth(), enabled = !checking) { Text(if (checking) "Checking…" else "Check and use") }; TextButton({ runCatching { uri.openUri("https://www.themoviedb.org/settings/api") } }) { Text("Get a key at themoviedb.org") } } }
            item { Column(Modifier.padding(top = 16.dp)) { Image(painterResource(R.drawable.tmdb_logo), "TMDB", Modifier.width(120.dp)); Quiet("This product uses the TMDB API but is not endorsed or certified by TMDB.", Modifier.padding(top = 8.dp)) } }
        }
    }
}
