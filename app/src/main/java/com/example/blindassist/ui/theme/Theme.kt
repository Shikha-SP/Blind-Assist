package com.example.blindassist.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val HighContrastColorScheme = darkColorScheme(
    primary = HighContrastYellow,
    secondary = HighContrastCyan,
    tertiary = HighContrastWhite,
    background = HighContrastBlack,
    surface = DarkCardSurface,
    onPrimary = HighContrastBlack,
    onSecondary = HighContrastBlack,
    onTertiary = HighContrastBlack,
    onBackground = HighContrastWhite,
    onSurface = HighContrastWhite
)

@Composable
fun BlindAssistTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = HighContrastColorScheme,
        typography = Typography,
        content = content
    )
}