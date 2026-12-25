package com.anodomino.lifemino.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.anodomino.lifemino.R

/** The blue of the logo. It belongs to the logo only. */
val Navy = Color(0xFF130E43)
val Ink = Color(0xFF211D19)
val Sun = Color(0xFFFFC83D)

/**
 * In a coloured set of dominoes every number has its own colour. Here every part of life has one, with
 * its own number of dots. [head] is the band on top, [strong] is for words and buttons, [soft] for quiet areas.
 */
enum class Section(val dots: Int, val head: Color, val onHead: Color, val strong: Color, val soft: Color, val onSoft: Color, val headDark: Color, val strongDark: Color, val softDark: Color) {
    TODAY(0, Sun, Ink, Ink, Color(0xFFFFEBB5), Color(0xFF4A3500), Color(0xFFF2B92E), Color(0xFFFFD978), Color(0xFF4A3808)),
    PLAN(2, Color(0xFFC93A28), Color.White, Color(0xFFB32F1F), Color(0xFFFFDCD5), Color(0xFF5C1308), Color(0xFF8A2A1C), Color(0xFFFFB4A6), Color(0xFF5A261D)),
    DIARY(3, Color(0xFF0B7673), Color.White, Color(0xFF0A6B68), Color(0xFFCDECE9), Color(0xFF063F3D), Color(0xFF0C5250), Color(0xFF86D6D1), Color(0xFF164341)),
    MONEY(4, Color(0xFF1F7541), Color.White, Color(0xFF1B6B3A), Color(0xFFD2EDD9), Color(0xFF0A3D1E), Color(0xFF17562F), Color(0xFF91DAA7), Color(0xFF1C442B)),
    LEARN(5, Color(0xFFF29A45), Color(0xFF2A1905), Color(0xFFA04A00), Color(0xFFFFE2C5), Color(0xFF4F2700), Color(0xFFE58D38), Color(0xFFFFB978), Color(0xFF50300F)),
    FILMS(6, Color(0xFF26211F), Color.White, Color(0xFF26211F), Color(0xFFE9E3DD), Color(0xFF26211F), Color(0xFF141210), Color(0xFFE8DFD8), Color(0xFF3F3834)),
    PRAYER(7, Color(0xFF7B2D5B), Color.White, Color(0xFF7B2D5B), Color(0xFFF8DCEA), Color(0xFF4B1235), Color(0xFF5E2145), Color(0xFFF5B1D2), Color(0xFF4B2439)),
    BOOKS(8, Color(0xFF6B4630), Color.White, Color(0xFF6B4630), Color(0xFFF3E1D2), Color(0xFF3F2616), Color(0xFF503322), Color(0xFFEBC3A3), Color(0xFF443023)),
    MORE(0, Sun, Ink, Ink, Color(0xFFFFEBB5), Color(0xFF4A3500), Color(0xFFF2B92E), Color(0xFFFFD978), Color(0xFF4A3808));

    companion object {
        fun of(route: String?): Section = when (route.orEmpty().substringBefore('/')) {
            "today", "quotes" -> TODAY
            "plan", "task", "activity", "goal", "goal-edit", "categories" -> PLAN
            "diary", "write", "entry", "look-back" -> DIARY
            "money", "transactions", "transaction", "repeating", "budgets", "savings", "saving", "investments", "investment", "growth", "loans", "loan", "loan-edit" -> MONEY
            "learn", "subject", "note", "note-edit", "cards", "card-list", "card", "quiz", "quiz-edit", "packs", "daily", "lesson" -> LEARN
            "films", "film", "film-list", "film-search", "film-own", "film-settings" -> FILMS
            "reflect", "practice", "pray", "reflection" -> PRAYER
            "books", "read", "marks", "book-edit" -> BOOKS
            else -> MORE
        }
    }
}

private val light = lightColorScheme(
    background = Color(0xFFF4F3F0), onBackground = Ink, surface = Color(0xFFF4F3F0), onSurface = Ink, surfaceVariant = Color(0xFFE6E3DD), onSurfaceVariant = Color(0xFF5B554D),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFFAF9F7), surfaceContainerHighest = Color(0xFFE6E3DD),
    outline = Color(0xFF7C756C), outlineVariant = Color(0xFFDDD9D2), error = Color(0xFFB3261E), inverseSurface = Ink, inverseOnSurface = Color.White,
)
private val dark = darkColorScheme(
    background = Color(0xFF141210), onBackground = Color(0xFFF0ECE6), surface = Color(0xFF141210), onSurface = Color(0xFFF0ECE6), surfaceVariant = Color(0xFF38342F), onSurfaceVariant = Color(0xFFC6BFB5),
    surfaceContainerLowest = Color(0xFF0E0C0B), surfaceContainerLow = Color(0xFF221F1C), surfaceContainer = Color(0xFF1C1917), surfaceContainerHigh = Color(0xFF2A2623), surfaceContainerHighest = Color(0xFF38342F),
    outline = Color(0xFF978F84), outlineVariant = Color(0xFF423D37), error = Color(0xFFFFB4AB), onError = Color(0xFF690005), inverseSurface = Color(0xFFF0ECE6), inverseOnSurface = Ink,
)
private fun ColorScheme.isDark() = background == dark.background

/** The colours of the page around, seen from one part of the app. */
private fun ColorScheme.of(s: Section): ColorScheme {
    val strong = if (isDark()) s.strongDark else s.strong; val onStrong = if (isDark()) Ink else Color.White
    val soft = if (isDark()) s.softDark else s.soft; val onSoft = if (isDark()) s.strongDark else s.onSoft
    return copy(primary = strong, onPrimary = onStrong, primaryContainer = soft, onPrimaryContainer = onSoft, inversePrimary = if (isDark()) s.strong else s.strongDark, secondary = strong, onSecondary = onStrong,
        secondaryContainer = soft, onSecondaryContainer = onSoft, tertiary = strong, onTertiary = onStrong, tertiaryContainer = soft, onTertiaryContainer = onSoft, surfaceTint = strong)
}

val LocalSection = compositionLocalOf { Section.MORE }
/** The coloured band of this part of the app and what is written on it. */
val ColorScheme.head @Composable get() = LocalSection.current.let { if (isDark()) it.headDark else it.head }
val ColorScheme.onHead @Composable get() = LocalSection.current.onHead
val ColorScheme.onHeadQuiet @Composable get() = onHead.copy(alpha = .82f)

/** Stars. */
val ColorScheme.gold get() = if (isDark()) Sun else Color(0xFFD98E00)

/** The film pages are always dark, like a cinema. */
@Composable
fun Cinema(content: @Composable () -> Unit) = CompositionLocalProvider(LocalSection provides Section.FILMS) {
    MaterialTheme(dark.of(Section.FILMS).copy(primary = Sun, onPrimary = Ink, primaryContainer = Color(0xFF3F3834), onPrimaryContainer = Color(0xFFF0ECE6), secondaryContainer = Color(0xFF3F3834), onSecondaryContainer = Color(0xFFF0ECE6), tertiary = Sun), MaterialTheme.shapes, MaterialTheme.typography) {
        androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background, content = content)
    }
}

/** Shows its content in the colours of one part of the app. */
@Composable
fun In(section: Section, content: @Composable () -> Unit) = CompositionLocalProvider(LocalSection provides section) {
    MaterialTheme(MaterialTheme.colorScheme.of(section), MaterialTheme.shapes, MaterialTheme.typography, content)
}

@OptIn(ExperimentalTextApi::class)
private fun face(weight: Int) = Font(R.font.bricolage, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
/** The book font, for quotations and prayers. */
val Serif = FontFamily(Font(R.font.fraunces))
/** For reading whole books: made for screens, and light enough for many pages. */
val Reading = FontFamily(Font(R.font.literata), Font(R.font.literata_italic, style = FontStyle.Italic))
val Display = FontFamily(face(500), face(600), face(700))

private val type = Typography().run {
    fun TextStyle.title(size: Int, line: Int, weight: Int = 600) = copy(fontFamily = Display, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp, letterSpacing = (-0.2).sp)
    copy(displaySmall = displaySmall.title(34, 38, 700), headlineLarge = headlineLarge.title(30, 35, 700), headlineMedium = headlineMedium.title(26, 31, 700),
        headlineSmall = headlineSmall.title(22, 28), titleLarge = titleLarge.title(20, 26), titleMedium = titleMedium.title(17, 23), titleSmall = titleSmall.title(15, 20))
}

/** Money coming in and going out, always together with a sign or word. */
val ColorScheme.incoming get() = if (isDark()) Color(0xFF91DAA7) else Color(0xFF1B6B43)

@Composable
fun LifeminoTheme(theme: String = "system", content: @Composable () -> Unit) {
    val isDark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    MaterialTheme((if (isDark) dark else light).of(Section.MORE), typography = type, content = content,
        shapes = Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp)))
}
