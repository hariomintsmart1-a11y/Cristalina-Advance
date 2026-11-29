package com.example.ui.theme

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

private val DarkColorScheme = darkColorScheme(
    primary = NocOrange,
    onPrimary = Color.White,
    primaryContainer = NocNavyLight,
    onPrimaryContainer = Color.White,
    secondary = NocBlue,
    onSecondary = Color.White,
    background = NocSurfaceDark,
    onBackground = Color.White,
    surface = NocCardDark,
    onSurface = Color.White,
    surfaceVariant = NocNavyLight,
    onSurfaceVariant = Color(0xFFCBD5E1),
    outline = NocBorderDark,
    error = NocRed
)

private val LightColorScheme = lightColorScheme(
    primary = NocOrange,
    onPrimary = Color.White,
    primaryContainer = NocOrangeContainer,
    onPrimaryContainer = NocNavy,
    secondary = NocNavy,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8ECF8),
    onSecondaryContainer = NocNavy,
    background = NocSurfaceLight,
    onBackground = NocNavy,
    surface = NocCardLight,
    onSurface = NocNavy,
    surfaceVariant = Color(0xFFF1F4F9),
    onSurfaceVariant = NocMuted,
    outline = NocBorderLight,
    error = NocRed
)

@Composable
fun CristalinaNocTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
