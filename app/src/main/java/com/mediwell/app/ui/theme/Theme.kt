package com.mediwell.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = LightForestGreen,
    onPrimary = Color(0xFFF9FBF8),
    primaryContainer = LightSageGreen,
    onPrimaryContainer = LightForestGreen,
    secondary = LightSlateSecondary,
    onSecondary = Color(0xFFF9FBF8),
    secondaryContainer = LightSageGreen,
    onSecondaryContainer = LightForestGreen,
    background = LightIvory,
    surface = LightSurface,
    surfaceVariant = Color(0xFFEEF0EA),
    surfaceTint = LightForestGreen,
    onBackground = LightTextPrimary,
    onSurface = LightTextPrimary,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorderGray,
    outlineVariant = Color(0xFFECEDE8),
    error = Color(0xFFB71C1C)
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFA8CDB5),
    onPrimary = Color(0xFF18372B),
    primaryContainer = Color(0xFF294B3C),
    onPrimaryContainer = Color(0xFFD0E9D7),
    secondary = Color(0xFFB9CCBE),
    onSecondary = Color(0xFF25382D),
    secondaryContainer = Color(0xFF3B5143),
    onSecondaryContainer = Color(0xFFD5E8D9),
    background = Color(0xFF121713),
    surface = Color(0xFF1B211D),
    surfaceVariant = Color(0xFF2B342E),
    surfaceTint = Color(0xFFA8CDB5),
    onBackground = Color(0xFFE1E8E2),
    onSurface = Color(0xFFE1E8E2),
    onSurfaceVariant = Color(0xFFB7C2B9),
    outline = Color(0xFF87958A),
    outlineVariant = Color(0xFF3D4941),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF690005),
    onError = Color(0xFF690005),
    onErrorContainer = Color(0xFFFFDAD6)
)

val LocalDarkMode = compositionLocalOf { false }
val LocalSetDarkMode = compositionLocalOf<(Boolean) -> Unit> { {} }

@Composable
fun MediwellTheme(darkTheme: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = Typography,
        shapes = Shapes(
            small = RoundedCornerShape(8.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(24.dp)
        ),
        content = content
    )
}

// Alias so any code that calls MedchckTheme also compiles.
@Composable
fun MedchckTheme(darkTheme: Boolean = false, content: @Composable () -> Unit) =
    MediwellTheme(darkTheme, content)
