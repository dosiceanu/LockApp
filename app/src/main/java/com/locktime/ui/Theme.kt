package com.locktime.ui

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

private val Amber = Color(0xFFFFC857)
private val Navy = Color(0xFF1E2A4A)

private val DarkColors = darkColorScheme(
    primary = Amber, onPrimary = Color(0xFF2B1D00),
    secondary = Color(0xFF9FB4FF), background = Color(0xFF111318), surface = Color(0xFF111318),
    surfaceVariant = Color(0xFF1D2028), primaryContainer = Navy, onPrimaryContainer = Color(0xFFE2E6FF),
)
private val LightColors = lightColorScheme(
    primary = Color(0xFF7A5900), secondary = Navy,
    primaryContainer = Color(0xFFFFDF9E), onPrimaryContainer = Color(0xFF261A00),
)

@Composable
fun LockTimeTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colors, content = content)
}
