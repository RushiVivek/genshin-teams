package app.genshinteams.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.genshinteams.R

private val light = lightColorScheme(
    primary = Color(0xFF24507A), onPrimary = Color.White, secondary = Color(0xFF24507A),
    primaryContainer = Color(0xFFCFDEEC), onPrimaryContainer = Color(0xFF14324F),
    secondaryContainer = Color(0xFFCFDEEC), onSecondaryContainer = Color(0xFF14324F),
    background = Color(0xFFE8EDF2), onBackground = Color(0xFF1B2A3A),
    surface = Color(0xFFE8EDF2), onSurface = Color(0xFF1B2A3A),
    surfaceVariant = Color(0xFFDAE2EA), onSurfaceVariant = Color(0xFF4A5968),
    surfaceContainerLow = Color(0xFFF7F9FB), surfaceContainer = Color(0xFFF7F9FB),
    surfaceContainerHigh = Color(0xFFF7F9FB), surfaceContainerHighest = Color(0xFFDAE2EA),
    outline = Color(0xFF6B7A89), outlineVariant = Color(0xFFC5D0DA),
    error = Color(0xFFA3301B), onError = Color.White,
)

private val dark = darkColorScheme(
    primary = Color(0xFFA9CBEB), onPrimary = Color(0xFF10304C), secondary = Color(0xFFA9CBEB),
    primaryContainer = Color(0xFF2F4B67), onPrimaryContainer = Color(0xFFDCEAF7),
    secondaryContainer = Color(0xFF2F4B67), onSecondaryContainer = Color(0xFFDCEAF7),
    background = Color(0xFF1A2230), onBackground = Color(0xFFE4EAF1),
    surface = Color(0xFF1A2230), onSurface = Color(0xFFE4EAF1),
    surfaceVariant = Color(0xFF303B4C), onSurfaceVariant = Color(0xFFAFBBC8),
    surfaceContainerLow = Color(0xFF242E3E), surfaceContainer = Color(0xFF242E3E),
    surfaceContainerHigh = Color(0xFF242E3E), surfaceContainerHighest = Color(0xFF303B4C),
    outline = Color(0xFF8493A3), outlineVariant = Color(0xFF3B485A),
    error = Color(0xFFFFB4A3), onError = Color(0xFF5C1406),
)

/** Dark enough for white text in both themes. */
fun elementColor(element: String): Color = when (element) {
    "pyro" -> Color(0xFFB93A20)
    "hydro" -> Color(0xFF1F66B5)
    "anemo" -> Color(0xFF187A63)
    "electro" -> Color(0xFF7443B3)
    "dendro" -> Color(0xFF4F7616)
    "cryo" -> Color(0xFF2E7393)
    "geo" -> Color(0xFF8A6208)
    else -> Color(0xFF4A5968)
}

@OptIn(ExperimentalTextApi::class)
private fun sofia(weight: Int) =
    Font(R.font.sofia_sans, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

private val family = FontFamily(sofia(400), sofia(600), sofia(800))

private fun style(size: Int, line: Int, weight: Int) =
    TextStyle(fontFamily = family, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight))

private val type = Typography(
    displaySmall = style(40, 40, 800),
    headlineSmall = style(26, 30, 800),
    titleLarge = style(24, 28, 800), titleMedium = style(19, 24, 600), titleSmall = style(16, 20, 600),
    bodyLarge = style(17, 24, 400), bodyMedium = style(16, 22, 400), bodySmall = style(15, 20, 400),
    labelLarge = style(16, 20, 600), labelMedium = style(14, 18, 600), labelSmall = style(13, 16, 600),
)

@Composable
fun TeamsTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) =
    MaterialTheme(if (darkTheme) dark else light, typography = type, content = content)
