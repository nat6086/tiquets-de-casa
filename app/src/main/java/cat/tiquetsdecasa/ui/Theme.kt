package cat.tiquetsdecasa.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import cat.tiquetsdecasa.data.ThemeMode

private val Light = lightColorScheme(
    primary = Color(0xFF00695C), onPrimary = Color.White, primaryContainer = Color(0xFFCDE9E3), onPrimaryContainer = Color(0xFF00201B), secondary = Color(0xFF4A635D), secondaryContainer = Color(0xFFDCEBE6), onSecondaryContainer = Color(0xFF10201C),
    background = Color(0xFFF6F8F7), onBackground = Color(0xFF17201E), surface = Color(0xFFF6F8F7), onSurface = Color(0xFF17201E), surfaceVariant = Color(0xFFE6ECEA), onSurfaceVariant = Color(0xFF475451),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFF0F4F2), surfaceContainerHighest = Color(0xFFE6ECEA), outline = Color(0xFF6F7D79), outlineVariant = Color(0xFFD5DDDA),
    error = Color(0xFFB3261E),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF7FD6C5), onPrimary = Color(0xFF00382F), primaryContainer = Color(0xFF005046), onPrimaryContainer = Color(0xFFCDE9E3), secondary = Color(0xFFB1CCC5), secondaryContainer = Color(0xFF2B3B37), onSecondaryContainer = Color(0xFFDCEBE6),
    background = Color(0xFF101514), onBackground = Color(0xFFE0E5E3), surface = Color(0xFF101514), onSurface = Color(0xFFE0E5E3), surfaceVariant = Color(0xFF2C3533), onSurfaceVariant = Color(0xFFBEC9C6),
    surfaceContainerLowest = Color(0xFF0C100F), surfaceContainerLow = Color(0xFF1A201F), surfaceContainer = Color(0xFF1A201F), surfaceContainerHigh = Color(0xFF242B29), surfaceContainerHighest = Color(0xFF2E3634), outline = Color(0xFF89938F), outlineVariant = Color(0xFF3B4542),
    error = Color(0xFFF2B8B5),
)

/** Colors de significat: favorable, advertiment i desviació negativa. */
data class Signal(val good: Color, val warn: Color, val bad: Color, val heat: List<Color>)
val LocalSignal = staticCompositionLocalOf { Signal(Color.Green, Color.Yellow, Color.Red, emptyList()) }

@Composable fun TiquetsTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    val signal = if (dark) Signal(Color(0xFF81C995), Color(0xFFFFB74D), Color(0xFFF28B82), listOf(Color(0xFF2C3533), Color(0xFF2E6B3E), Color(0xFF8A7415), Color(0xFFA85A12), Color(0xFFA8322A)))
    else Signal(Color(0xFF1E7B34), Color(0xFFB45309), Color(0xFFB3261E), listOf(Color(0xFFE6ECEA), Color(0xFFA5D6A7), Color(0xFFFFE082), Color(0xFFFFB74D), Color(0xFFEF9A9A)))
    CompositionLocalProvider(LocalSignal provides signal) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp)), content = content)
    }
}
