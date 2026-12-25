package com.anodomino.lifemino.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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

private val covers = listOf(Color(0xFF9C3D22) to Color(0xFFFFD9A8), Color(0xFF7A2E4D) to Color(0xFFFFC98A), Color(0xFF1F5B5C) to Color(0xFFF1D7A0), Color(0xFF8A4F00) to Color(0xFFFFE6C4), Color(0xFF5A2247) to Color(0xFFFFB3CF), Color(0xFF2C5E35) to Color(0xFFCBEFC9), Color(0xFF4B3B2A) to Color(0xFFE8C48F))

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
        if (film.stars != null) Row(verticalAlignment = Alignment.CenterVertically) { Text("${film.stars}", style = MaterialTheme.typography.titleSmall); Icon(Icons.Rounded.Star, "stars", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary) }
    }
}

/** A film as it is shown in a row or grid of covers. */
private class Shown(val film: Film, val note: String? = null, val poster: String? = null, val picture: Media? = null)

/** Finds the posters. Until it knows, the answer is null. Without a key every film has a drawn cover, so nothing is missing. */
@Composable
private fun rememberPosters(films: List<Film>?): Map<String, String?>? {
    val core = LocalCore.current; val numbers = films?.mapNotNull { it.tmdbKey }
    return produceState<Map<String, String?>?>(null, numbers) {
        if (numbers == null) return@produceState
        if (!core.tmdb.active) { value = emptyMap(); return@produceState }
        // The first ones appear while the rest is still on its way.
        var known = emptyMap<String, String?>(); for (part in numbers.chunked(12)) { known = known + core.tmdb.posters(part); value = known }; value = known
    }.value
}

/** With a TMDB key, a film without any picture is hidden, so that posters and drawn covers never mix. */
private fun shown(films: List<Pair<Film, String?>>, posters: Map<String, String?>?, pictures: Map<String, Media>, active: Boolean): List<Shown> =
    films.map { (film, note) -> Shown(film, note, film.tmdbKey?.let { posters?.get(it) }, pictures[film.id]) }.filter { !active || it.poster != null || it.picture != null }

private fun shown(movies: List<Tmdb.Movie>, note: (Tmdb.Movie) -> String? = { listOfNotNull(it.year?.toString(), if (it.series) "series" else null).joinToString(", ") }) = movies.filter { it.poster != null }.map { Shown(Film(it.id, tmdbId = it.tmdbId, title = it.title, year = it.year), note(it), it.poster) }

/** The same film in the list that comes with the app. The list has no series. */
private suspend fun listed(core: com.anodomino.lifemino.Core, film: Film) = if (film.isSeries) null else film.tmdbId?.let { core.catalogue.byTmdb(it) }

@Composable
private fun rememberOpen(): (Film) -> Unit {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    return { film -> if (!film.id.startsWith("tmdb:")) nav.go("film/${film.id}") else { var id = film.id
        actions.run({ nav.go("film/$id") }) { id = core.db.films().allFilms().firstOrNull { it.tmdbKey == film.tmdbKey }?.id ?: listed(core, film)?.id ?: film.id } } }
}

/** A cover with the title and one more line under it. */
@Composable
private fun Poster(shown: Shown, modifier: Modifier, open: (Film) -> Unit) = Column(modifier.clip(MaterialTheme.shapes.medium).clickable { open(shown.film) }.padding(bottom = 6.dp)) {
    Cover(shown.film, Modifier.fillMaxWidth(), false, shown.picture, shown.poster)
    Text(shown.film.title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Quiet(shown.note ?: shown.film.year?.toString().orEmpty(), lines = 1)
}

@Composable
private fun Shelf(title: String, films: List<Shown>, open: (Film) -> Unit, all: (() -> Unit)? = null) = Column {
    Box(Modifier.padding(horizontal = 16.dp)) { Heading(title, if (all != null) "All" else null, all ?: {}) }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(films, { it.film.id }) { Poster(it, Modifier.width(118.dp), open) } }
}

/** One film, up to the top edge of the screen, with its name on the picture. */
@Composable
private fun Hero(shown: Shown, open: (Film) -> Unit) {
    val core = LocalCore.current; val actions = LocalActions.current; val back = MaterialTheme.colorScheme.background
    val onList = remember { core.db.films().films() }.seen().orEmpty().any { it.tmdbKey == shown.film.tmdbKey && it.watchlist }
    Box(Modifier.fillMaxWidth().height(520.dp).clickable { open(shown.film) }) {
        AsyncImage(core.tmdb.picture(shown.poster!!, 780), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Black.copy(alpha = .62f), .24f to Color.Transparent, .52f to Color.Transparent, .86f to back.copy(alpha = .94f), 1f to back)))
        Column(Modifier.align(Alignment.BottomCenter).padding(24.dp, 0.dp, 24.dp, 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(shown.film.title, style = MaterialTheme.typography.displaySmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (shown.note != null) Text(shown.note, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(10.dp)) {
                Button({ actions.run { val film = core.db.films().allFilms().firstOrNull { it.tmdbKey == shown.film.tmdbKey } ?: listed(core, shown.film) ?: core.tmdb.details(shown.film.tmdbKey!!).film(); core.store.save(film.copy(watchlist = !onList)) } }) {
                    Icon(if (onList) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (onList) "On my list" else "To watch") }
                FilledTonalButton({ open(shown.film) }) { Text("About it") }
            }
        }
    }
}

@Composable
private fun RowScope.Way(title: String, text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) = Surface(onClick, Modifier.weight(1f), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
    Column(Modifier.padding(8.dp, 14.dp), horizontalAlignment = Alignment.CenterHorizontally) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary); Text(title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1); Quiet(text, lines = 1) }
}

@Composable
fun FilmsPage() {
    val core = LocalCore.current; val nav = LocalNav.current; val open = rememberOpen(); val active = core.tmdb.active; val today = today()
    val films = remember { core.db.films().films() }.seen(); val viewings = remember { core.db.films().viewings() }.seen(); val pictures = rememberPictures()
    // Films that are only opened, rated or put on the list change the suggestions, but not while someone looks at them.
    val ideas by produceState<List<Pair<Film, String?>>?>(null, films == null, viewings?.size) { if (films != null && viewings != null) value = suggest(core, films, viewings) }
    fun load(ask: suspend () -> List<Tmdb.Movie>): suspend () -> List<Tmdb.Movie> = { if (active) runCatching { ask() }.getOrDefault(emptyList()) else emptyList() }
    val trending by produceState<List<Tmdb.Movie>?>(null) { value = load { core.tmdb.trending() }() }; val popular by produceState(emptyList<Tmdb.Movie>()) { value = load { core.tmdb.popular() }() }; val series by produceState(emptyList<Tmdb.Movie>()) { value = load { core.tmdb.series() }() }; val goodSeries by produceState(emptyList<Tmdb.Movie>()) { value = load { core.tmdb.goodSeries() }() }; val documentaries by produceState(emptyList<Tmdb.Movie>()) { value = load { core.tmdb.documentaries() }() }
    val coming by produceState(emptyList<Tmdb.Movie>()) { value = load { core.tmdb.coming() }() }
    val watchlist = films?.filter { it.watchlist }; val posters = rememberPosters(if (films == null || ideas == null) null else watchlist!! + ideas!!.map { it.first })
    if (films == null || viewings == null || ideas == null || trending == null) { Page("Cinema", root = true) {}; return }
    val personal = ideas!!.any { it.second != null }; val forYou = shown(ideas!!, posters, pictures, active); val now = shown(trending!!)
    val seen = films.filter { f -> f.stars != null || f.favourite || viewings.any { it.filmId == f.id } }
    // A film for the top: the best suggestion, or else what many people watch this week.
    val hero = if (!active) null else forYou.firstOrNull { personal && it.poster != null } ?: now.firstOrNull()?.let { Shown(it.film, "Popular this week", it.poster) }
    val scroll = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), scroll, contentPadding = WindowInsets.navigationBars.asPaddingValues().let { PaddingValues(bottom = it.calculateBottomPadding() + 24.dp) }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item("top") { if (hero != null) Hero(hero, open) else Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars).height(76.dp)) }
            item("ways") { Row(Modifier.padding(16.dp, 4.dp), Arrangement.spacedBy(10.dp)) {
                Way("To watch", many(watchlist!!.size, "title"), Icons.Rounded.Bookmark) { nav.go("film-list/watch") }; Way("Watched", many(seen.size, "title"), Icons.Rounded.Visibility) { nav.go("film-list/seen") }
                Way("Surprise me", if (watchlist.isEmpty()) "Anything" else "From my list", Icons.Rounded.Casino) { (watchlist.ifEmpty { forYou.map { it.film } }).randomOrNull()?.let { nav.go("film/${it.id}") } }
            } }
            val mine = shown(watchlist!!.map { it to null }, posters, pictures, active)
            if (mine.isNotEmpty()) item("mine") { Shelf("Your list", mine, open) { nav.go("film-list/watch") } }
            if (now.isNotEmpty()) item("now") { Shelf("Popular this week", now, open) }
            if (series.isNotEmpty()) item("series") { val twice = now.map { it.film.id }.toSet(); Shelf("Popular series", shown(series) { it.year?.toString() }.filter { it.film.id !in twice }, open) }
            val rest = forYou.filter { it.film.id != hero?.film?.id }
            if (rest.isNotEmpty()) item("ideas") { Column { Shelf(if (personal) "Because of what you like" else "Well-known films", rest, open); Quiet(if (personal) "Worked out on this phone from your own ratings." else "Rate three films and this row becomes yours.", Modifier.padding(16.dp, 4.dp)) } }
            if (coming.isNotEmpty()) item("coming") { Shelf("Coming to cinemas", shown(coming) { m -> m.released?.let { runCatching { LocalDate.parse(it).short(today) }.getOrNull() } }, open) }
            if (popular.isNotEmpty()) item("popular") { val twice = now.map { it.film.id }.toSet(); Shelf("Popular films", shown(popular).filter { it.film.id !in twice }, open) }
            if (documentaries.isNotEmpty()) item("documentaries") { Shelf("Documentaries", shown(documentaries), open) }
            if (goodSeries.isNotEmpty()) item("good-series") { Shelf("Best rated series", shown(goodSeries) { it.year?.toString() }, open) }
            item("end") { if (active) Quiet("Posters and film facts from TMDB. This product uses the TMDB API but is not endorsed or certified by TMDB.", Modifier.padding(16.dp, 8.dp))
                else if (core.tmdb.available) Box(Modifier.padding(16.dp, 8.dp)) { Line("See real posters", "Add your own free TMDB key", Icons.Rounded.Image, { nav.go("film-settings") }) } }
        }
        // Clear on the picture, and solid as soon as the page moves under it.
        val solid by remember { derivedStateOf { hero == null || scroll.firstVisibleItemIndex > 0 || scroll.firstVisibleItemScrollOffset > 700 } }
        FilmBar(solid)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilmBar(solid: Boolean) {
    val nav = LocalNav.current; val back = MaterialTheme.colorScheme.background; val front = MaterialTheme.colorScheme.onBackground
    BarIcons(false)
    TopAppBar({ Text("Cinema", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge) }, navigationIcon = { IconButton(nav.back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
        actions = { IconButton({ nav.go("film-search") }) { Icon(Icons.Rounded.Search, "Search films and series") }; IconButton({ nav.go("film-settings") }) { Icon(Icons.Rounded.Tune, "Film settings") } },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = if (solid) back else Color.Transparent, titleContentColor = front, navigationIconContentColor = front, actionIconContentColor = front))
}

@Composable
private fun rememberPictures(): Map<String, Media> { val core = LocalCore.current; return remember { core.db.diary().media() }.seen()?.filter { it.owner == Media.FILM }?.associateBy { it.ownerId }.orEmpty() }

/** The covers in three columns, or more on a wide screen. */
private fun LazyListScope.grid(films: List<Shown>, columns: Int, open: (Film) -> Unit) = items(films.chunked(columns), { it.first().film.id }) { row ->
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { row.forEach { Poster(it, Modifier.weight(1f), open) }; repeat(columns - row.size) { Spacer(Modifier.weight(1f)) } }
}
@Composable private fun columns() = (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / 128).coerceAtLeast(2)

@Composable
fun FilmListPage(which: String) {
    val core = LocalCore.current; val nav = LocalNav.current; val open = rememberOpen(); val active = core.tmdb.active; val columns = columns()
    val films = remember { core.db.films().films() }.seen(); val viewings = remember { core.db.films().viewings() }.seen(); val pictures = rememberPictures(); var all by rememberSaveable { mutableStateOf(false) }
    val last = viewings.orEmpty().groupBy { it.filmId }.mapValues { e -> e.value.maxOf { it.day } }
    val list = if (films == null || viewings == null) null else if (which == "watch") films.filter { it.watchlist } else films.filter { it.id in last || it.stars != null || it.favourite }.sortedByDescending { last[it.id] ?: LocalDate.MIN }
    val posters = rememberPosters(list)
    Page(if (which == "watch") "To watch" else "Watched", add = { nav.go("film-search") }, addText = "Find") {
        if (list == null || posters == null) return@Page
        if (list.isEmpty()) { item { if (which == "watch") Empty(Icons.Rounded.Movie, "What would you like to see?", "Search more than a hundred thousand films, even without internet.", "Find a film") { nav.go("film-search") }
            else Empty(Icons.Rounded.Movie, "Your film diary", "Mark a film as watched, give it stars and write a line about it.", "Find a film") { nav.go("film-search") } }; return@Page }
        val good = shown(list.map { f -> f to (f.stars?.let { "★".repeat(it) } ?: last[f.id]?.short()).takeIf { which != "watch" } }, posters, pictures, active)
        grid(good, columns, open)
        // Nothing of the user's own is ever lost from view: it is one tap away.
        val hidden = list.filter { f -> good.none { it.film.id == f.id } }
        if (hidden.isNotEmpty() && posters.size >= list.mapNotNull { it.tmdbKey }.distinct().size || hidden.isNotEmpty() && good.isEmpty()) {
            item { TextButton({ all = !all }) { Text(if (all) "Hide those without a poster" else "${hidden.size} without a poster") } }
            if (all) items(hidden, { it.id }) { Line(it.title, it.facts(), null, { open(it) }) }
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

private enum class Kind(val title: String) { FILMS("Films"), SERIES("Series"), DOCUMENTARIES("Documentaries") }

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
    val active = core.tmdb.active; var kind by rememberSaveable { mutableStateOf(Kind.FILMS) }
    val others by produceState<List<Tmdb.Movie>?>(null, kind) { value = null; if (kind != Kind.FILMS) value = (1..3).flatMap { page -> runCatching { if (kind == Kind.SERIES) core.tmdb.series(page) else core.tmdb.documentaries(page) }.getOrDefault(emptyList()) }.distinctBy { it.id } }
    val open = rememberOpen(); val columns = columns(); val list = found; val pictures = rememberPictures()
    val posters = rememberPosters(list?.take(60))
    Page("Find something to watch") {
        item { Input(text, { text = it }, if (core.tmdb.active) "Film, series, director or actor" else "Title, director or actor") }
        if (active && text.isBlank()) item { Choices(Kind.entries, kind, { it.title }) { kind = it } }
        if (active && text.isBlank() && kind != Kind.FILMS) {
            val more = others
            if (more == null) item { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() } }
            else if (more.isEmpty()) item { Empty(Icons.Rounded.WifiOff, "No answer from TMDB", "Please check your internet connection and open this page again.") }
            else grid(shown(more) { it.year?.toString() }, columns, open)
            return@Page
        }
        if (text.isBlank()) { item { Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { genres.take(20).forEach { FilterChip(it == genre, { genre = if (genre == it) null else it }, { Text(it) }) } } }
            item { Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { (LocalDate.now().year / 10 * 10 downTo 1920 step 10).forEach { FilterChip(it == decade, { decade = if (decade == it) null else it }, { Text("${it}s") }) } } } }
        if (list == null) return@Page
        val offline = active && posters != null && posters.isEmpty() && online.isEmpty() && list.any { it.tmdbId != null }
        if (active && !offline) {
            val more = shown(online); val twice = online.filter { !it.series }.map { it.tmdbId }.toSet()
            val all = more + shown(list.take(60).filter { it.tmdbId !in twice }.map { it to null }, posters, pictures, true)
            grid(all, columns, open)
            if (posters == null) item { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() } }
            else if (all.isEmpty()) item { Empty(Icons.Rounded.SearchOff, "Nothing found", "Try other words, or add the film yourself.", "Add it yourself") { nav.go("film-own") } }
        } else {
            items(list, { it.id }) { FilmRow(it) { nav.go("film/${it.id}") } }
            if (list.isEmpty()) item { Empty(Icons.Rounded.SearchOff, "Not in the list", "The list has more than a hundred thousand films, but not every one.", "Add it yourself") { nav.go("film-own") } }
        }
        if (text.isNotBlank()) item { TextButton({ nav.go("film-own") }) { Text("Not here? Add it yourself") } }
    }
}

@Composable
fun FilmPage(id: String) {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    val mine = (remember { core.db.films().films() }.seen() ?: return).firstOrNull { it.id == id }
    val viewings = remember { core.db.films().viewings() }.seen()?.filter { it.filmId == id } ?: return
    val picture = remember { core.db.diary().media() }.seen()?.firstOrNull { it.owner == Media.FILM && it.ownerId == id }
    val number = mine?.tmdbKey ?: if (id.startsWith("tmdb:tv:")) "tv/" + id.removePrefix("tmdb:tv:") else if (id.startsWith("tmdb:")) "movie/" + id.removePrefix("tmdb:") else null
    var problem by remember { mutableStateOf(false) }
    val listed by produceState<Film?>(null, id) { value = core.catalogue.film(id); if (value == null && !id.startsWith("tmdb:")) problem = true }
    val details by produceState<Tmdb.Details?>(null, number, listed) { val n = number ?: listed?.tmdbKey; if (n != null && core.tmdb.active) runCatching { value = core.tmdb.details(n) }.onFailure { if (listed == null) problem = true } else if (n != null && listed == null) problem = true }
    val film = mine ?: listed ?: details?.film()
    var watched by rememberSaveable { mutableStateOf(false) }; var review by rememberSaveable { mutableStateOf<String?>(null) }; var deleting by rememberSaveable { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null && film != null) actions.run { core.store.setPicture(film, core.media.add(uri, Media.FILM, film.id)) } }
    val own = film?.isOwn == true; val context = LocalContext.current
    val parts = rememberEpisodes(film, details); var episode by remember { mutableStateOf<Row1?>(null) }; var adding by rememberSaveable { mutableStateOf(false) }
    Page(if (film?.isSeries == true) "Series" else "Film", actions = { if (film != null) { IconButton({ actions.run { ShareCard.send(core, film, parts?.mine.orEmpty(), picture?.let(core.media::file), details?.movie?.poster) { context.startActivity(it) } } }) { Icon(Icons.Rounded.Share, "Share a card") }; IconButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Icon(Icons.Rounded.AddPhotoAlternate, "Use your own picture") }; if (own) IconButton({ deleting = true }) { Icon(Icons.Rounded.DeleteOutline, "Delete") } } }) {
        if (film == null) { if (problem) item { Empty(Icons.Rounded.SearchOff, "This film cannot be shown now", "It may need internet and a TMDB key.") }; return@Page }
        item { Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { Cover(film, Modifier.width(132.dp), false, picture, details?.movie?.poster); Column(Modifier.weight(1f)) {
            Text(film.title, style = MaterialTheme.typography.headlineSmall); if (film.originalTitle.isNotEmpty() && film.originalTitle != film.title) Quiet(film.originalTitle); Quiet(film.facts(), Modifier.padding(top = 6.dp)); details?.seasons?.let { n -> Quiet(listOfNotNull(many(n, "season"), details?.episodes?.let { many(it, "episode") }).joinToString(", ")) }
            if (film.directors.isNotEmpty()) { Quiet(if (film.isSeries) "Created by" else "Directed by", Modifier.padding(top = 10.dp)); Text(film.directors.names().joinToString(", ")) }
            if (picture != null) TextButton({ actions.run { core.store.setPicture(film, null) } }, contentPadding = PaddingValues(0.dp)) { Text("Remove my picture") } } } }
        item { Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(8.dp)) {
            val big = LocalDensity.current.fontScale > 1.25f
            FilledTonalButton({ actions.run { core.store.save(film.copy(watchlist = !film.watchlist)) } }, Modifier.weight(1f), contentPadding = PaddingValues(8.dp)) { if (!big) { Icon(if (film.watchlist) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }; Text(if (film.watchlist) "On my list" else "To watch", maxLines = 1) }
            Button({ watched = true }, Modifier.weight(1f), contentPadding = PaddingValues(8.dp)) { if (!big) { Icon(Icons.Rounded.Visibility, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }; Text("Watched", maxLines = 1) }
            IconToggleButton(film.favourite, { actions.run { core.store.save(film.copy(favourite = it)) } }) { Icon(if (film.favourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favourite", tint = if (film.favourite) MaterialTheme.colorScheme.primary else LocalContentColor.current) } } }
        item { Stars(film.stars) { actions.run { core.store.save(film.copy(stars = it)) } } }
        item { if (film.review.isNotEmpty()) Tile(onClick = { review = film.review }) { Quiet("What you thought"); Text(film.review, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge) } else TextButton({ review = "" }) { Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Write a line about it") } }
        details?.movie?.overview?.ifEmpty { null }?.let { item { Text(it, style = MaterialTheme.typography.bodyLarge); Quiet("From TMDB", Modifier.padding(top = 4.dp)) } }
        if (parts != null) episodes(parts, { episode = it }, { adding = true }) { list -> actions.run({ actions.say(many(list.size, "episode") + " marked as watched") }) { core.store.setWatched(film, list.map { Episode(filmId = film.id, season = it.season, number = it.number, title = it.title) }, LocalDate.now()) } }
        if (film.actors.isNotEmpty()) item { Heading("With"); Text(film.actors.names().joinToString(", ")) }
        if (viewings.isNotEmpty()) { item { Heading("Watched") }; items(viewings, { it.id }) { v -> Line(v.day.short(), icon = Icons.Rounded.Visibility) { IconButton({ actions.run({ actions.undo("Removed") { core.store.addViewing(film, v.day) } }) { core.store.deleteViewing(v) } }) { Icon(Icons.Rounded.Close, "Remove") } } } }
    }
    if (film != null) episode?.let { EpisodeDialog(film, it) { episode = null } }
    if (adding && parts != null) NewEpisodeDialog(parts, { adding = false }) { episode = it }
    if (watched && film != null) { var day by rememberSaveable { mutableStateOf(LocalDate.now()) }; EditDialog("When did you watch it?", { watched = false }, { actions.run({ watched = false }) { core.store.addViewing(film, minOf(day, LocalDate.now())) } }) { DayInput("Day", day, required = true) { day = it!! } } }
    review?.let { text -> EditDialog("What did you think?", { review = null }, { actions.run({ review = null }) { core.store.save(film!!.copy(review = text)) } }) { Input(text, { review = it }, "Your words", lines = 4) } }
    if (deleting) Confirm(if (film?.isSeries == true) "Delete this series and what you wrote about it?" else "Delete this film and what you wrote about it?", "Delete", { deleting = false }) { deleting = false; actions.run(nav.back) { core.store.deleteFilm(id) } }
}

@Composable
fun OwnFilmPage() {
    val core = LocalCore.current; val nav = LocalNav.current; val actions = LocalActions.current
    var title by rememberSaveable { mutableStateOf("") }; var year by rememberSaveable { mutableStateOf("") }; var director by rememberSaveable { mutableStateOf("") }; var genre by rememberSaveable { mutableStateOf("") }; val plain = rememberSaveable { newId() }; var series by rememberSaveable { mutableStateOf(false) }; val id = if (series) Film.OWN_SERIES + plain else plain
    Form(if (series) "Add a series" else "Add a film", onSave = { actions.run({ nav.back(); nav.go("film/$id") }) {
        val y = if (year.isBlank()) null else year.trim().toIntOrNull()?.takeIf { it in 1880..2100 } ?: throw InputProblem("Please enter the year with four digits.")
        core.store.save(Film(id, title = title, year = y, directors = Tags.parse(director).joinToString("|"), genres = Tags.parse(genre.lowercase()).joinToString("|"), watchlist = true)) } }) {
        Choices(listOf(false, true), series, { if (it) "Series" else "Film" }) { series = it }
        Input(title, { title = it }, "Title"); Input(year, { year = it }, "Year", number = true); Input(director, { director = it }, if (series) "Created by" else "Director"); Input(genre, { genre = it }, "Kind", hint = "comedy, family")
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
