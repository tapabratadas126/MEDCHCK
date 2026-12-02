package com.mediwell.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import com.mediwell.app.ui.navigation.AppNavHost
import com.mediwell.app.ui.theme.LocalDarkMode
import com.mediwell.app.ui.theme.LocalSetDarkMode
import com.mediwell.app.ui.theme.MediwellTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val preferences = getSharedPreferences("mediwell_preferences", MODE_PRIVATE)
        setContent {
            var darkTheme by remember {
                mutableStateOf(preferences.getBoolean("dark_mode", false))
            }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
            MediwellTheme(darkTheme = darkTheme) {
                CompositionLocalProvider(
                    LocalDarkMode provides darkTheme,
                    LocalSetDarkMode provides { enabled ->
                        darkTheme = enabled
                        preferences.edit().putBoolean("dark_mode", enabled).apply()
                    }
                ) {
                    AppNavHost()
                }
            }
        }
    }
}
