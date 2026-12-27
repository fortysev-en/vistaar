package com.vistaar.tv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

// Vistaar is dark-only by design (ANDROID_GUIDE.md section 1-2): the scheme below maps the app's own
// tokens onto Material3's slots rather than deriving from a seed colour, so M3 components (buttons,
// sheets, nav) draw in the app's exact palette instead of a generated one.
private val VistaarColorScheme = darkColorScheme(
    background = N.bg,
    surface = N.surface1,
    surfaceVariant = N.surface2,
    primary = N.accent,
    onPrimary = N.primaryButtonText,
    secondary = N.accent,
    onBackground = N.textPrimary,
    onSurface = N.textPrimary,
    onSurfaceVariant = N.textSecondary,
    error = N.warn,
    outline = N.outline,
    outlineVariant = N.divider,
)

@Composable
fun VistaarTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = VistaarColorScheme, typography = VistaarTypography, content = content)
}
