package com.aile.kedimama.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = CatOrangeDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDCC4),
    onPrimaryContainer = Color(0xFF331200),
    secondary = CatBrown,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF3E2D9),
    onSecondaryContainer = Color(0xFF23120B),
    tertiary = StatusFed,
    onTertiary = Color.White,
    background = CatCream,
    onBackground = Color(0xFF201A17),
    surface = Color.White,
    onSurface = Color(0xFF201A17),
    surfaceVariant = Color(0xFFF2E7E0),
    onSurfaceVariant = Color(0xFF52443C),
    error = Color(0xFFB3261E),
    onError = Color.White,
)

private val DarkColors = darkColorScheme(
    primary = CatOrange,
    onPrimary = Color(0xFF3A1A00),
    primaryContainer = Color(0xFF5C2A00),
    onPrimaryContainer = Color(0xFFFFDCC4),
    secondary = Color(0xFFD7C2B8),
    onSecondary = Color(0xFF3A2A22),
    tertiary = Color(0xFF9CD79F),
    onTertiary = Color(0xFF00390C),
    background = CatSurfaceDark,
    onBackground = Color(0xFFEDE0DA),
    surface = Color(0xFF262019),
    onSurface = Color(0xFFEDE0DA),
    surfaceVariant = Color(0xFF52443C),
    onSurfaceVariant = Color(0xFFD7C2B8),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
)

@Composable
fun KediMamaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = KediMamaTypography,
        content = content,
    )
}
