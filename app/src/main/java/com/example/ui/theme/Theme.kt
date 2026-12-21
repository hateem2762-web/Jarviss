package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val JarvisBg = Color(0xFF090B0F)
val JarvisSurface = Color(0xFF101319)
val JarvisSurfaceVariant = Color(0xFF171C26)
val JarvisPrimary = Color(0xFF38BDF8)
val JarvisSecondary = Color(0xFFFBBF24)
val JarvisTertiary = Color(0xFF34D399)
val JarvisError = Color(0xFFFB7185)
val JarvisOnSurface = Color(0xFFF1F5F9)
val JarvisMuted = Color(0xFF94A3B8)

private val JarvisDarkColorScheme = darkColorScheme(
    primary = JarvisPrimary,
    onPrimary = JarvisBg,
    secondary = JarvisSecondary,
    onSecondary = JarvisBg,
    tertiary = JarvisTertiary,
    error = JarvisError,
    background = JarvisBg,
    onBackground = JarvisOnSurface,
    surface = JarvisSurface,
    onSurface = JarvisOnSurface,
    surfaceVariant = JarvisSurfaceVariant,
    onSurfaceVariant = JarvisMuted,
    outlineVariant = Color(0xFF232B3B)
)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = JarvisDarkColorScheme,
        typography = JarvisTypography,
        content = content
    )
}
