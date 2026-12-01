package com.example.ui.theme

import android.app.Activity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private fun buildColorScheme(theme: AppThemeId): ColorScheme {
  val p = theme.palette
  return if (theme.isLight) {
    lightColorScheme(
      primary = p.primary,
      onPrimary = Color.White,
      primaryContainer = p.surfaceVariant.copy(alpha = 0.68f),
      onPrimaryContainer = p.primaryDark,
      secondary = p.secondary,
      onSecondary = Color.White,
      secondaryContainer = p.surfaceVariant.copy(alpha = 0.68f),
      onSecondaryContainer = p.secondaryDark,
      tertiary = p.tertiary,
      onTertiary = Color.White,
      tertiaryContainer = p.surfaceVariant.copy(alpha = 0.68f),
      onTertiaryContainer = p.tertiaryDark,
      background = p.background,
      onBackground = p.textPrimary,
      surface = p.surface.copy(alpha = 0.74f),
      onSurface = p.textPrimary,
      surfaceVariant = p.surfaceVariant.copy(alpha = 0.66f),
      onSurfaceVariant = p.textSecondary,
      outline = p.borderGlow,
      outlineVariant = p.surfaceElevated.copy(alpha = 0.64f),
      error = p.crimson,
      onError = Color.White,
      errorContainer = Color(0xFFFEE2E2),
      onErrorContainer = p.crimsonDark
    )
  } else {
    darkColorScheme(
      primary = p.primary,
      onPrimary = p.voidBg,
      primaryContainer = p.surfaceVariant.copy(alpha = 0.64f),
      onPrimaryContainer = p.primary,
      secondary = p.secondary,
      onSecondary = Color.White,
      secondaryContainer = p.surfaceVariant.copy(alpha = 0.64f),
      onSecondaryContainer = p.secondary,
      tertiary = p.tertiary,
      onTertiary = p.voidBg,
      tertiaryContainer = p.surfaceVariant.copy(alpha = 0.64f),
      onTertiaryContainer = p.tertiary,
      background = p.background,
      onBackground = p.textPrimary,
      surface = p.surface.copy(alpha = 0.70f),
      onSurface = p.textPrimary,
      surfaceVariant = p.surfaceVariant.copy(alpha = 0.62f),
      onSurfaceVariant = p.textSecondary,
      outline = p.borderGlow,
      outlineVariant = p.surfaceElevated.copy(alpha = 0.58f),
      error = p.crimson,
      onError = Color.White,
      errorContainer = Color(0xFF3B1219),
      onErrorContainer = p.crimson
    )
  }
}

@Composable
fun MyApplicationTheme(
  appTheme: AppThemeId = AppThemeState.currentTheme,
  darkTheme: Boolean = !appTheme.isLight,
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val isLight = appTheme.isLight
  val colorScheme = buildColorScheme(appTheme)
  val view = LocalView.current
  if (!view.isInEditMode) {
    SideEffect {
      val window = (view.context as? Activity)?.window
      if (window != null) {
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = isLight
        controller.isAppearanceLightNavigationBars = isLight
      }
    }
  }

  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    content = content
  )
}
