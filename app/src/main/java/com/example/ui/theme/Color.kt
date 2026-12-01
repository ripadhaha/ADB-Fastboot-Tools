package com.example.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

data class AppThemePalette(
  val voidBg: Color,
  val background: Color,
  val surface: Color,
  val surfaceVariant: Color,
  val surfaceElevated: Color,
  val primary: Color,
  val primaryDark: Color,
  val secondary: Color,
  val secondaryDark: Color,
  val tertiary: Color,
  val tertiaryDark: Color,
  val amber: Color,
  val amberDark: Color,
  val crimson: Color,
  val crimsonDark: Color,
  val orange: Color,
  val terminalBg: Color,
  val terminalText: Color,
  val terminalCyan: Color,
  val terminalDim: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val textTertiary: Color,
  val borderGlow: Color,
  val borderActive: Color
)

enum class AppThemeId(
  val storageKey: String,
  val title: String,
  val subtitle: String,
  val badge: String,
  val isLight: Boolean,
  val palette: AppThemePalette
) {
  CYBER_DARK(
    storageKey = "cyber_dark",
    title = "Cyber Neon",
    subtitle = "Tema gelap futuristik bawaan dengan aksen biru cyan & ungu neon",
    badge = "DEFAULT • GELAP",
    isLight = false,
    palette = AppThemePalette(
      voidBg = Color(0xFF070B12),
      background = Color(0xFF0B101B),
      surface = Color(0xFF101726),
      surfaceVariant = Color(0xFF172238),
      surfaceElevated = Color(0xFF1D2A44),
      primary = Color(0xFF00F0FF),
      primaryDark = Color(0xFF00A3B0),
      secondary = Color(0xFFA855F7),
      secondaryDark = Color(0xFF7E22CE),
      tertiary = Color(0xFF10B981),
      tertiaryDark = Color(0xFF059669),
      amber = Color(0xFFF59E0B),
      amberDark = Color(0xFFD97706),
      crimson = Color(0xFFEF4444),
      crimsonDark = Color(0xFFB91C1C),
      orange = Color(0xFFF97316),
      terminalBg = Color(0xFF05080E),
      terminalText = Color(0xFF4ADE80),
      terminalCyan = Color(0xFF38BDF8),
      terminalDim = Color(0xFF64748B),
      textPrimary = Color(0xFFF1F5F9),
      textSecondary = Color(0xFF94A3B8),
      textTertiary = Color(0xFF64748B),
      borderGlow = Color(0xFF1E3A5F),
      borderActive = Color(0xFF00F0FF)
    )
  ),
  CARBON_AMBER(
    storageKey = "carbon_amber",
    title = "Carbon Amber",
    subtitle = "Tema gelap karbon industrial dengan aksen emas amber & hijau emerald",
    badge = "GELAP",
    isLight = false,
    palette = AppThemePalette(
      voidBg = Color(0xFF0C0A09),
      background = Color(0xFF14110F),
      surface = Color(0xFF1E1916),
      surfaceVariant = Color(0xFF29221D),
      surfaceElevated = Color(0xFF352C25),
      primary = Color(0xFFF59E0B),
      primaryDark = Color(0xFFD97706),
      secondary = Color(0xFFFB7185),
      secondaryDark = Color(0xFFE11D48),
      tertiary = Color(0xFF22C55E),
      tertiaryDark = Color(0xFF15803D),
      amber = Color(0xFFFBBF24),
      amberDark = Color(0xFFB45309),
      crimson = Color(0xFFF43F5E),
      crimsonDark = Color(0xFFBE123C),
      orange = Color(0xFFFB923C),
      terminalBg = Color(0xFF0B0908),
      terminalText = Color(0xFFFBBF24),
      terminalCyan = Color(0xFF4ADE80),
      terminalDim = Color(0xFF78716C),
      textPrimary = Color(0xFFFAF5F0),
      textSecondary = Color(0xFFC4B5A5),
      textTertiary = Color(0xFF8C7E72),
      borderGlow = Color(0xFF4A3A2B),
      borderActive = Color(0xFFF59E0B)
    )
  ),
  ARCTIC_LIGHT(
    storageKey = "arctic_light",
    title = "Arctic Daylight",
    subtitle = "Tema cerah modern yang bersih, tajam, dan nyaman dipakai di ruang terang",
    badge = "CERAH",
    isLight = true,
    palette = AppThemePalette(
      voidBg = Color(0xFFE4ECF5),
      background = Color(0xFFF3F7FB),
      surface = Color(0xFFFFFFFF),
      surfaceVariant = Color(0xFFEBF1F8),
      surfaceElevated = Color(0xFFDDE7F2),
      primary = Color(0xFF0091B3),
      primaryDark = Color(0xFF006D87),
      secondary = Color(0xFF7C3AED),
      secondaryDark = Color(0xFF5B21B6),
      tertiary = Color(0xFF059669),
      tertiaryDark = Color(0xFF047857),
      amber = Color(0xFFD97706),
      amberDark = Color(0xFFB45309),
      crimson = Color(0xFFDC2626),
      crimsonDark = Color(0xFF991B1B),
      orange = Color(0xFFEA580C),
      terminalBg = Color(0xFF0F172A),
      terminalText = Color(0xFF4ADE80),
      terminalCyan = Color(0xFF38BDF8),
      terminalDim = Color(0xFF94A3B8),
      textPrimary = Color(0xFF0F172A),
      textSecondary = Color(0xFF475569),
      textTertiary = Color(0xFF64748B),
      borderGlow = Color(0xFFCBD5E1),
      borderActive = Color(0xFF0091B3)
    )
  );

  companion object {
    fun fromKey(key: String?): AppThemeId =
      entries.firstOrNull { it.storageKey == key } ?: CYBER_DARK
  }
}

object AppThemeState {
  private const val PREFS_NAME = "adb_fastboot_tool_prefs"
  private const val KEY_THEME_ID = "selected_theme_id"

  var currentTheme: AppThemeId by mutableStateOf(AppThemeId.CYBER_DARK)
    private set

  val palette: AppThemePalette
    get() = currentTheme.palette

  fun init(context: Context) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val saved = prefs.getString(KEY_THEME_ID, AppThemeId.CYBER_DARK.storageKey)
    currentTheme = AppThemeId.fromKey(saved)
  }

  fun setTheme(context: Context, theme: AppThemeId) {
    currentTheme = theme
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putString(KEY_THEME_ID, theme.storageKey)
      .apply()
  }
}

// Reactive Theme Color Tokens — automatically recompose every Composable when theme changes
// Surface tokens use cohesive frosted-glass translucency across all 3 themes (dark & light)
// so ambient background effects (Snowfall / Matrix) softly remain visible behind every menu.
val CyberVoid: Color get() = AppThemeState.palette.voidBg
val CyberBackground: Color get() = AppThemeState.palette.background
val CyberSurface: Color
  get() = AppThemeState.palette.surface.copy(
    alpha = if (AppThemeState.currentTheme.isLight) 0.72f else 0.68f
  )
val CyberSurfaceVariant: Color
  get() = AppThemeState.palette.surfaceVariant.copy(
    alpha = if (AppThemeState.currentTheme.isLight) 0.66f else 0.62f
  )
val CyberSurfaceElevated: Color
  get() = AppThemeState.palette.surfaceElevated.copy(
    alpha = if (AppThemeState.currentTheme.isLight) 0.64f else 0.58f
  )
val GlassHighlight: Color
  get() = if (AppThemeState.currentTheme.isLight) {
    Color.White.copy(alpha = 0.72f)
  } else {
    Color.White.copy(alpha = 0.16f)
  }

val NeonCyan: Color get() = AppThemeState.palette.primary
val NeonCyanDark: Color get() = AppThemeState.palette.primaryDark
val NeonPurple: Color get() = AppThemeState.palette.secondary
val NeonPurpleDark: Color get() = AppThemeState.palette.secondaryDark
val LaserGreen: Color get() = AppThemeState.palette.tertiary
val PlasmaAmber: Color get() = AppThemeState.palette.amber
val CrimsonAlert: Color get() = AppThemeState.palette.crimson

val NeonGreen: Color get() = AppThemeState.palette.tertiary
val NeonGreenDark: Color get() = AppThemeState.palette.tertiaryDark
val NeonRed: Color get() = AppThemeState.palette.crimson
val NeonRedDark: Color get() = AppThemeState.palette.crimsonDark
val NeonYellow: Color get() = AppThemeState.palette.amber
val NeonYellowDark: Color get() = AppThemeState.palette.amberDark
val NeonOrange: Color get() = AppThemeState.palette.orange

val TerminalBackground: Color get() = AppThemeState.palette.terminalBg
val TerminalText: Color get() = AppThemeState.palette.terminalText
val TerminalCyan: Color get() = AppThemeState.palette.terminalCyan
val TerminalDim: Color get() = AppThemeState.palette.terminalDim

val TextPrimary: Color get() = AppThemeState.palette.textPrimary
val TextSecondary: Color get() = AppThemeState.palette.textSecondary
val TextTertiary: Color get() = AppThemeState.palette.textTertiary
val BorderGlow: Color get() = AppThemeState.palette.borderGlow
val BorderActive: Color get() = AppThemeState.palette.borderActive
