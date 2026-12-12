package com.textiee.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val TextieeColorScheme = darkColorScheme(
    primary = TextieePrimary,
    onPrimary = TextieeOnPrimary,
    primaryContainer = TextieeSurfaceVariant,
    onPrimaryContainer = TextieeOnBackground,
    secondary = TextieeOnSurfaceVariant,
    onSecondary = TextieeBackground,
    secondaryContainer = TextieeSecondaryContainer,
    onSecondaryContainer = TextieeOnSecondaryContainer,
    background = TextieeBackground,
    onBackground = TextieeOnBackground,
    surface = TextieeSurface,
    onSurface = TextieeOnSurface,
    surfaceVariant = TextieeSurfaceVariant,
    onSurfaceVariant = TextieeOnSurfaceVariant,
    outline = TextieeOutline,
    error = TextieeError,
    onError = TextieeOnError,
)

@Composable
fun TextieeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TextieeColorScheme,
        typography = Typography,
        content = content,
    )
}
