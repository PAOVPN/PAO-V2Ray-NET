package com.example.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val PaoDarkColorScheme = darkColorScheme(
    primary = NeonGreen,
    onPrimary = BgDeepCarbon,
    primaryContainer = SurfaceElevated,
    onPrimaryContainer = NeonGreen,
    secondary = CyanAccent,
    onSecondary = BgDeepCarbon,
    secondaryContainer = SurfaceElevated,
    onSecondaryContainer = CyanAccent,
    tertiary = AmberPulse,
    onTertiary = BgDeepCarbon,
    error = CrimsonRed,
    onError = TextPrimary,
    background = BgObsidian,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = BorderSubtle,
    outlineVariant = SurfaceHighest
)

@Composable
fun PaoV2RayTheme(
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = PaoDarkColorScheme,
        typography = PaoTypography,
        content = content
    )
}
