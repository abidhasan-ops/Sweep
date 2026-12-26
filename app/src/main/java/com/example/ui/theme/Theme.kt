package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColorScheme = lightColorScheme(
    primary = SweepTealLight,
    onPrimary = SweepOnTealLight,
    primaryContainer = SweepTealContainerLight,
    onPrimaryContainer = SweepOnTealContainerLight,
    secondary = SweepSlateLight,
    onSecondary = SweepOnSlateLight,
    secondaryContainer = SweepSlateContainerLight,
    onSecondaryContainer = SweepOnSlateContainerLight,
    tertiary = SweepAmberLight,
    onTertiary = SweepOnAmberLight,
    tertiaryContainer = SweepAmberContainerLight,
    onTertiaryContainer = SweepOnAmberContainerLight,
    background = SweepBackgroundLight,
    onBackground = Color(0xFF161D1C),
    surface = SweepSurfaceLight,
    onSurface = Color(0xFF161D1C),
    surfaceVariant = SweepSurfaceContainerLight,
    onSurfaceVariant = Color(0xFF3F4946),
    surfaceContainerLow = SweepSurfaceContainerLowLight,
    surfaceContainer = SweepSurfaceContainerLight,
    surfaceContainerHigh = SweepSurfaceContainerHighLight,
    outline = SweepOutlineLight,
    outlineVariant = SweepOutlineVariantLight,
    error = SweepErrorLight,
    errorContainer = SweepErrorContainerLight,
)

private val DarkColorScheme = darkColorScheme(
    primary = SweepTealDark,
    onPrimary = SweepOnTealDark,
    primaryContainer = SweepTealContainerDark,
    onPrimaryContainer = SweepOnTealContainerDark,
    secondary = SweepSlateDark,
    onSecondary = SweepOnSlateDark,
    secondaryContainer = SweepSlateContainerDark,
    onSecondaryContainer = SweepOnSlateContainerDark,
    tertiary = SweepAmberDark,
    onTertiary = SweepOnAmberDark,
    tertiaryContainer = SweepAmberContainerDark,
    onTertiaryContainer = SweepOnAmberContainerDark,
    background = SweepBackgroundDark,
    onBackground = Color(0xFFDDE4E2),
    surface = SweepSurfaceDark,
    onSurface = Color(0xFFDDE4E2),
    surfaceVariant = SweepSurfaceContainerDark,
    onSurfaceVariant = Color(0xFFBEC9C5),
    surfaceContainerLow = SweepSurfaceContainerLowDark,
    surfaceContainer = SweepSurfaceContainerDark,
    surfaceContainerHigh = SweepSurfaceContainerHighDark,
    outline = SweepOutlineDark,
    outlineVariant = SweepOutlineVariantDark,
    error = SweepErrorDark,
    errorContainer = SweepErrorContainerDark,
)

@Composable
fun SweepTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = SweepShapes,
        content = content,
    )
}
