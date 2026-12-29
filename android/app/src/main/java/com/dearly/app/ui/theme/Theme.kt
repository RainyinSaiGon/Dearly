package com.dearly.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColorScheme = lightColorScheme(
    primary = PrimaryTeal,
    secondary = SecondaryAmber,
    tertiary = AccentCoral,
    background = LightBackground,
    surface = LightSurface,
    onPrimary = LightSurface,
    onSecondary = LightSurface,
    onBackground = TextPrimaryDark,
    onSurface = TextPrimaryDark
)

// Always light, also when the phone uses dark mode: the screens draw fixed light backgrounds.
@Composable
fun DearlyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        typography = DearlyTypography,
        content = content
    )
}
