package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.prefs.ThemeMode
import com.example.ui.navigation.SweepAppScaffold
import com.example.ui.theme.SweepTheme
import com.example.viewmodel.DashboardViewModel
import com.example.viewmodel.ExclusionsViewModel
import com.example.viewmodel.SetupViewModel
import com.example.viewmodel.ToolsViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as SweepApplication).container

        setContent {
            val dashboardViewModel: DashboardViewModel = viewModel(
                factory = DashboardViewModel.Factory(applicationContext, container),
            )
            val toolsViewModel: ToolsViewModel = viewModel(
                factory = ToolsViewModel.Factory(applicationContext, container),
            )
            val exclusionsViewModel: ExclusionsViewModel = viewModel(
                factory = ExclusionsViewModel.Factory(container),
            )
            val setupViewModel: SetupViewModel = viewModel(
                factory = SetupViewModel.Factory(applicationContext, container),
            )

            val settings by setupViewModel.settings.collectAsStateWithLifecycle()
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            SweepTheme(
                darkTheme = darkTheme,
                dynamicColor = settings.dynamicColor,
            ) {
                SweepAppScaffold(
                    dashboardViewModel = dashboardViewModel,
                    toolsViewModel = toolsViewModel,
                    exclusionsViewModel = exclusionsViewModel,
                    setupViewModel = setupViewModel,
                )
            }
        }
    }
}
