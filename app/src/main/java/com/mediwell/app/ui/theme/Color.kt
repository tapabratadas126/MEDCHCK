package com.mediwell.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Light brand palette used to build the light Material color scheme.
internal val LightIvory = Color(0xFFF7F6F1)
internal val LightForestGreen = Color(0xFF243F36)
internal val LightForestGreenDark = Color(0xFF1A2E27)
internal val LightSurface = Color(0xFFF9FBF8)
internal val LightBorderGray = Color(0xFFE4E5DF)
internal val LightSageGreen = Color(0xFFE9EFE9)
internal val LightSageGreenDark = Color(0xFFD0DBCF)
internal val LightSlateSecondary = Color(0xFF4A6358)
internal val LightTextPrimary = Color(0xFF1A1C1A)
internal val LightTextSecondary = Color(0xFF3D4B3F)
internal val LightTextTertiary = Color(0xFF6B7A6D)

// Shared UI tokens follow the active Material color scheme so existing screens
// respond consistently to the user's light/dark preference.
val Ivory: Color @Composable get() = MaterialTheme.colorScheme.background
val ForestGreen: Color @Composable get() = MaterialTheme.colorScheme.primary
val ForestGreenDark: Color @Composable get() = MaterialTheme.colorScheme.primary
val White: Color @Composable get() = MaterialTheme.colorScheme.surface
val BorderGray: Color @Composable get() = MaterialTheme.colorScheme.outlineVariant
val SageGreen: Color @Composable get() = MaterialTheme.colorScheme.surfaceVariant
val SageGreenDark: Color @Composable get() = MaterialTheme.colorScheme.surfaceVariant

// Legacy aliases kept so existing screens compile without changes.
val TealPrimary: Color @Composable get() = ForestGreen
val TealOnPrimary: Color @Composable get() = MaterialTheme.colorScheme.onPrimary
val TealContainer: Color @Composable get() = SageGreen
val TealOnContainer: Color @Composable get() = MaterialTheme.colorScheme.onSurface
val SlateSecondary: Color @Composable get() = MaterialTheme.colorScheme.secondary
val SlateOnSecondary: Color @Composable get() = MaterialTheme.colorScheme.onSecondary
val BackgroundLight: Color @Composable get() = Ivory
val SurfaceLight: Color @Composable get() = White
val TextPrimary: Color @Composable get() = MaterialTheme.colorScheme.onSurface
val TextSecondary: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
val TextTertiary: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
val OutlineBorder: Color @Composable get() = BorderGray

// Status / severity colors retain their meaning in both themes.
val VerifiedGreen = Color(0xFF1B5E20)
val VerifiedGreenBg = Color(0xFFE8F5E9)
val ReviewAmber = Color(0xFFE65100)
val ReviewAmberBg = Color(0xFFFFF3E0)
val CriticalRed = Color(0xFFB71C1C)
val CriticalRedBg = Color(0xFFFFEBEE)
val InfoBlue = Color(0xFF0277BD)
val InfoBlueBg = Color(0xFFE1F5FE)
val WarningOrange = Color(0xFFF57C00)
val WarningOrangeBg = Color(0xFFFFF8E1)
