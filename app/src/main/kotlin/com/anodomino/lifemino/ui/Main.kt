package com.anodomino.lifemino.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.*
import androidx.navigation.compose.*
import com.anodomino.lifemino.Core
import com.anodomino.lifemino.data.Settings

private class Tab(val route: String, val title: String, val icon: ImageVector, val selected: ImageVector)

private val tabs = listOf(
    Tab("today", "Today", Icons.Outlined.WbSunny, Icons.Rounded.WbSunny), Tab("plan", "Plan", Icons.Outlined.TaskAlt, Icons.Rounded.TaskAlt),
    Tab("diary", "Diary", Icons.Outlined.AutoStories, Icons.Rounded.AutoStories), Tab("money", "Money", Icons.Outlined.AccountBalanceWallet, Icons.Rounded.AccountBalanceWallet),
    Tab("more", "More", Icons.Outlined.GridView, Icons.Rounded.GridView),
)

@Composable
fun AppContent(core: Core, asked: MutableState<String?>, start: String = "today") {
    val settings by core.settings.values.collectAsStateWithLifecycle()
    val broken by core.broken.collectAsStateWithLifecycle()
    LifeminoTheme(settings?.theme ?: "system") {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when {
                broken -> BrokenPage(core)
                settings == null -> {}
                else -> Shell(core, settings!!, asked, start)
            }
        }
    }
}

@Composable
private fun Shell(core: Core, settings: Settings.Values, asked: MutableState<String?>, start: String) {
    val controller = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val ui = rememberCoroutineScope()
    val actions = remember { Actions(core, snackbar, ui) }
    val nav = remember { Nav({ controller.navigate(it) { launchSingleTop = true } }, { if (!controller.popBackStack()) controller.navigate("today") }) }
    val entry by controller.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    CompositionLocalProvider(LocalCore provides core, LocalNav provides nav, LocalActions provides actions, LocalSettings provides settings) {
        if (!settings.onboarded) { Box { In(Section.TODAY) { Welcome() }; SnackbarHost(snackbar, Modifier.safeDrawingPadding()) }; return@CompositionLocalProvider }
        val shown = tabs.filter { it.route != "money" || settings.showMoney }
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0), snackbarHost = { SnackbarHost(snackbar, if (route in tabs.map { it.route }) Modifier else Modifier.navigationBarsPadding()) },
            bottomBar = {
                if (route == null || tabs.any { it.route == route }) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp) {
                    for (tab in shown) In(Section.of(tab.route)) { NavigationBarItem(route == tab.route, { controller.navigate(tab.route) { popUpTo("today") { saveState = true }; launchSingleTop = true; restoreState = true } },
                        { Icon(if (route == tab.route) tab.selected else tab.icon, null) }, label = { Text(tab.title) }, colors = NavigationBarItemDefaults.colors(selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedTextColor = MaterialTheme.colorScheme.primary, indicatorColor = MaterialTheme.colorScheme.primaryContainer)) }
                }
            },
        ) { padding ->
            NavHost(controller, start, Modifier.padding(padding).consumeWindowInsets(padding), enterTransition = { fadeIn(tween(180)) + slideInHorizontally(tween(220)) { it / 12 } }, exitTransition = { fadeOut(tween(120)) },
                popEnterTransition = { fadeIn(tween(180)) }, popExitTransition = { fadeOut(tween(150)) + slideOutHorizontally(tween(200)) { it / 12 } }) { pages() }
        }
        LaunchedEffect(asked.value) {
            asked.value?.let { page ->
                asked.value = null
                // An old notification may point to a page that no longer exists.
                runCatching { controller.navigate(page) { launchSingleTop = true } }
            }
        }
    }
}

private fun NavGraphBuilder.pages() {
    fun page(route: String, content: @Composable (String) -> Unit) = composable(route) { val body = @Composable { content(it.arguments?.getString("id").orEmpty()) }; if (Section.of(route) == Section.FILMS) Cinema(body) else In(Section.of(route), body) }
    page("today") { TodayPage() }
    page("plan") { PlanPage() }
    page("task/{id}") { TaskPage(it) }
    page("activity/{id}") { ActivityPage(it) }
    page("goal/{id}") { GoalPage(it) }
    page("goal-edit/{id}") { GoalEditPage(it) }
    page("diary") { DiaryPage() }
    page("write") { DiaryEditPage("new") }
    page("write/{id}") { DiaryEditPage(it) }
    page("entry/{id}") { DiaryEntryPage(it) }
    page("look-back") { LookBackPage() }
    page("money") { MoneyPage() }
    page("transactions") { TransactionsPage() }
    page("transaction/{id}") { TransactionPage(it) }
    page("repeating") { RepeatingPage() }
    page("repeating/{id}") { RepeatingEditPage(it) }
    page("budgets") { BudgetsPage() }
    page("savings") { SavingsPage() }
    page("saving/{id}") { SavingPage(it) }
    page("investments") { InvestmentsPage() }
    page("investment/{id}") { InvestmentPage(it) }
    page("growth") { GrowthPage() }
    page("loans") { LoansPage() }
    page("loan/{id}") { LoanPage(it) }
    page("loan-edit/{id}") { LoanEditPage(it) }
    page("more") { MorePage() }
    page("learn") { LearnPage() }
    page("subject/{id}") { SubjectPage(it) }
    page("note/{id}") { NotePage(it) }
    page("note-edit/{id}") { NoteEditPage(it) }
    page("cards") { ReviewPage("") }
    page("cards/{id}") { ReviewPage(it) }
    page("card-list") { CardListPage() }
    page("card/{id}") { CardEditPage(it) }
    page("quiz/{id}") { QuizPage(it) }
    page("quiz-edit/{id}") { QuizEditPage(it) }
    page("daily") { DailyPage() }
    page("lesson/{id}") { LessonPage(it) }
    page("packs") { PacksPage() }
    page("films") { FilmsPage() }
    page("film-list/{id}") { FilmListPage(it) }
    page("film-search") { FilmSearchPage() }
    page("film/{id}") { FilmPage(it) }
    page("film-own") { OwnFilmPage() }
    page("film-settings") { FilmSettingsPage() }
    page("reflect") { ReflectPage() }
    page("practice/{id}") { PracticePage(it) }
    page("reflection/{id}") { ReflectionPage(it) }
    page("pray/{id}") { PrayPage(it) }
    page("quotes") { QuotesPage() }
    page("books") { BooksPage() }
    page("read/{id}") { ReadPage(it) }
    page("marks") { MarksPage("") }
    page("marks/{id}") { MarksPage(it) }
    page("categories") { CategoriesPage() }
    page("settings") { SettingsPage() }
    page("backup") { BackupPage() }
    page("computer") { ComputerPage() }
    page("widgets") { WidgetsPage() }
    page("privacy") { PrivacyPage() }
    page("about") { AboutPage() }
}
