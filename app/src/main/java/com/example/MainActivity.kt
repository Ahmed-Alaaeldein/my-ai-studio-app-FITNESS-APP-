package com.example

import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.settings.data.ThemeMode
import com.example.ui.MainScreen
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.LightBackground
import com.example.ui.theme.WorkoutFitnessTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as WorkoutFitnessApplication

        // Synchronously set initial window background using theme tokens before setContent
        val initialTheme = app.container.appSettings.themeMode.value
        val initialBgColor = if (initialTheme == ThemeMode.DARK) {
            DarkBackground.toArgb()
        } else {
            LightBackground.toArgb()
        }
        window.setBackgroundDrawable(ColorDrawable(initialBgColor))

        val isFirstRunDone = app.container.appSettings.isFirstRunDoneSync()

        setContent {
            val themeMode by app.container.appSettings.themeMode.collectAsStateWithLifecycle()

            LaunchedEffect(themeMode) {
                val dynamicBgColor = if (themeMode == ThemeMode.DARK) {
                    DarkBackground.toArgb()
                } else {
                    LightBackground.toArgb()
                }
                window.setBackgroundDrawable(ColorDrawable(dynamicBgColor))
            }

            WorkoutFitnessTheme(themeMode = themeMode) {
                MainScreen(isFirstRunDone = isFirstRunDone)
            }
        }
    }
}
