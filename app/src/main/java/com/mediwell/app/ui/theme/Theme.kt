package com.mediwell.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Shapes

private val MedchckColorScheme = lightColorScheme(
    primary            = ForestGreen,
    onPrimary          = White,
    primaryContainer   = SageGreen,
    onPrimaryContainer = ForestGreen,
    secondary          = SlateSecondary,
    onSecondary        = SlateOnSecondary,
    secondaryContainer = SageGreen,
    onSecondaryContainer = ForestGreen,
    background         = Ivory,
    surface            = Color(0xFFF9FBF8),
    surfaceVariant     = Color(0xFFE7EEE8),
    surfaceTint        = ForestGreen,
    onBackground       = TextPrimary,
    onSurface          = TextPrimary,
    onSurfaceVariant   = TextSecondary,
    outline            = BorderGray,
    error              = CriticalRed
)

@Composable
fun MediwellTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MedchckColorScheme,
        typography  = Typography,
        shapes = Shapes(
            small = RoundedCornerShape(16.dp),
            medium = RoundedCornerShape(24.dp),
            large = RoundedCornerShape(28.dp)
        ),
        content     = content
    )
}

// Alias so any code that calls MedchckTheme also compiles
@Composable
fun MedchckTheme(content: @Composable () -> Unit) = MediwellTheme(content)
