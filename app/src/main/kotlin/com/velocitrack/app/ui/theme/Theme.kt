package com.velocitrack.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/** I nomi restano quelli della 0.1.0: sono salvati nelle preferenze di chi aggiorna. */
enum class VtThemeMode { DARK, LIGHT, SYSTEM }

/** Colori Ortix, sempre: quelli presi dallo sfondo del telefono non si usano. */
@Composable
fun OrtixMotoTheme(themeMode: VtThemeMode = VtThemeMode.DARK, content: @Composable () -> Unit) {
    val scuro = when (themeMode) {
        VtThemeMode.DARK -> true
        VtThemeMode.LIGHT -> false
        VtThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(colorScheme = if (scuro) OrtixScuro else OrtixChiaro, typography = VtTypography, content = content)
}
