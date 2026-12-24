package com.anodomino.lifemino.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.anodomino.lifemino.R

val Navy = Color(0xFF130E43)
val Indigo = Color(0xFF2E2590)
val Orange = Color(0xFFE5941F)

// Orange on white is too weak for text, so text in this family is a deep brown-orange.
private val light = lightColorScheme(
    primary = Indigo, onPrimary = Color.White, primaryContainer = Color(0xFFE4E0FA), onPrimaryContainer = Navy, inversePrimary = Color(0xFFC3BDFF),
    secondary = Color(0xFF5A5485), onSecondary = Color.White, secondaryContainer = Color(0xFFE9E5F8), onSecondaryContainer = Navy,
    tertiary = Color(0xFF8A4F00), onTertiary = Color.White, tertiaryContainer = Color(0xFFFFE6C4), onTertiaryContainer = Color(0xFF4A2A00),
    background = Color(0xFFF7F5FC), onBackground = Navy, surface = Color(0xFFF7F5FC), onSurface = Navy, surfaceVariant = Color(0xFFE9E5F4), onSurfaceVariant = Color(0xFF544F73),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFF0EDF9), surfaceContainerHigh = Color(0xFFEAE6F6), surfaceContainerHighest = Color(0xFFE4E0F2),
    outline = Color(0xFF7A7499), outlineVariant = Color(0xFFDAD5EA), error = Color(0xFFB3261E),
)
private val dark = darkColorScheme(
    primary = Color(0xFFC3BDFF), onPrimary = Color(0xFF1D1570), primaryContainer = Color(0xFF3A3199), onPrimaryContainer = Color(0xFFE6E2FF), inversePrimary = Indigo,
    secondary = Color(0xFFC9C3E8), onSecondary = Color(0xFF2B2653), secondaryContainer = Color(0xFF322C66), onSecondaryContainer = Color(0xFFE6E2FF),
    tertiary = Color(0xFFFFBD63), onTertiary = Color(0xFF452700), tertiaryContainer = Color(0xFF5E3A06), onTertiaryContainer = Color(0xFFFFE0B8),
    background = Color(0xFF100C33), onBackground = Color(0xFFEDEAFB), surface = Color(0xFF100C33), onSurface = Color(0xFFEDEAFB), surfaceVariant = Color(0xFF2A2558), onSurfaceVariant = Color(0xFFC0BADD),
    surfaceContainerLowest = Color(0xFF0B0827), surfaceContainerLow = Color(0xFF1B1647), surfaceContainer = Color(0xFF1B1647), surfaceContainerHigh = Color(0xFF241E57), surfaceContainerHighest = Color(0xFF2E2766),
    outline = Color(0xFF8F88B5), outlineVariant = Color(0xFF39336B), error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
)

@OptIn(ExperimentalTextApi::class)
private fun face(weight: Int) = Font(R.font.bricolage, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
val Display = FontFamily(face(500), face(600), face(700))

private val type = Typography().run {
    fun TextStyle.title(size: Int, line: Int, weight: Int = 600) = copy(fontFamily = Display, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp, letterSpacing = (-0.2).sp)
    copy(displaySmall = displaySmall.title(34, 38, 700), headlineLarge = headlineLarge.title(30, 35, 700), headlineMedium = headlineMedium.title(26, 31, 700),
        headlineSmall = headlineSmall.title(22, 28), titleLarge = titleLarge.title(20, 26), titleMedium = titleMedium.title(17, 23), titleSmall = titleSmall.title(15, 20))
}

/** The deep blue of the brand. In dark mode it is lighter than the page, so that it still stands out. */
val ColorScheme.hero get() = if (background == dark.background) Color(0xFF2B2373) else Navy
val ColorScheme.onHeroQuiet get() = Color(0xFFCFCBEF)

/** Money coming in and going out, always together with a sign or word. */
val ColorScheme.incoming get() = if (background == dark.background) Color(0xFF7FD6A8) else Color(0xFF1B6B43)

@Composable
fun LifeminoTheme(theme: String = "system", content: @Composable () -> Unit) {
    val isDark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    MaterialTheme(if (isDark) dark else light, typography = type, content = content,
        shapes = Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp)))
}
