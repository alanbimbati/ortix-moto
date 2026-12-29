package com.velocitrack.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Colori comuni delle app Ortix (stile-ortix/colori.json). Il verde è un accento, i fondi sono neutri.
 * I colori con un significato (piega, velocità, frenata) stanno in [DataVizColors] e non cambiano.
 */
internal val OrtixChiaro = lightColorScheme(
    primary = Color(0xFF2E7D23), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC9EDB2), onPrimaryContainer = Color(0xFF0F2E0A),
    secondary = Color(0xFF4B6344), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDDEBD5), onSecondaryContainer = Color(0xFF132010),
    tertiary = Color(0xFF4B6344), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDDEBD5), onTertiaryContainer = Color(0xFF132010),
    background = Color(0xFFF8FBF5), onBackground = Color(0xFF18181B),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF18181B),
    surfaceVariant = Color(0xFFE6ECE1), onSurfaceVariant = Color(0xFF43493F),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF4F7F1),
    surfaceContainer = Color(0xFFEFF3EB), surfaceContainerHigh = Color(0xFFE9EEE5), surfaceContainerHighest = Color(0xFFE6ECE1),
    outline = Color(0xFF72796E), outlineVariant = Color(0xFFC3C9BD),
    error = Color(0xFFBA1A1A), onError = Color(0xFFFFFFFF),
)

internal val OrtixScuro = darkColorScheme(
    primary = Color(0xFF8FD86E), onPrimary = Color(0xFF0B2A06),
    primaryContainer = Color(0xFF1C5216), onPrimaryContainer = Color(0xFFC9EDB2),
    secondary = Color(0xFFB4CCA8), onSecondary = Color(0xFF20351A),
    secondaryContainer = Color(0xFF364B2F), onSecondaryContainer = Color(0xFFDDEBD5),
    tertiary = Color(0xFFB4CCA8), onTertiary = Color(0xFF20351A),
    tertiaryContainer = Color(0xFF364B2F), onTertiaryContainer = Color(0xFFDDEBD5),
    background = Color(0xFF111113), onBackground = Color(0xFFECEFEA),
    surface = Color(0xFF18181B), onSurface = Color(0xFFECEFEA),
    surfaceVariant = Color(0xFF2A2C2B), onSurfaceVariant = Color(0xFFC3C9BD),
    surfaceContainerLowest = Color(0xFF111113), surfaceContainerLow = Color(0xFF18181B),
    surfaceContainer = Color(0xFF1D1D20), surfaceContainerHigh = Color(0xFF242526), surfaceContainerHighest = Color(0xFF2A2C2B),
    outline = Color(0xFF8C9388), outlineVariant = Color(0xFF43493F),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
)
