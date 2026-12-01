package com.example.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class AppLanguage(
  val storageKey: String,
  val shortCode: String,
  val nativeName: String,
  val subtitleId: String,
  val subtitleEn: String,
  val badgeId: String,
  val badgeEn: String
) {
  INDONESIAN(
    storageKey = "id",
    shortCode = "ID",
    nativeName = "Bahasa Indonesia",
    subtitleId = "Bahasa Indonesia (Bawaan)",
    subtitleEn = "Indonesian (Default)",
    badgeId = "BAWAAN",
    badgeEn = "DEFAULT"
  ),
  ENGLISH(
    storageKey = "en",
    shortCode = "EN",
    nativeName = "English",
    subtitleId = "Bahasa Inggris (Internasional)",
    subtitleEn = "English (International)",
    badgeId = "INGGRIS",
    badgeEn = "ENGLISH"
  );

  fun localizedSubtitle(): String =
    if (AppLanguageState.currentLanguage == ENGLISH) subtitleEn else subtitleId

  fun localizedBadge(): String =
    if (AppLanguageState.currentLanguage == ENGLISH) badgeEn else badgeId

  companion object {
    fun fromKey(key: String?): AppLanguage =
      entries.firstOrNull { it.storageKey == key } ?: INDONESIAN
  }
}

object AppLanguageState {
  private const val PREFS_NAME = "adb_fastboot_tool_prefs"
  private const val KEY_LANGUAGE = "selected_language"

  var currentLanguage: AppLanguage by mutableStateOf(AppLanguage.INDONESIAN)
    private set

  fun init(context: Context) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val saved = prefs.getString(KEY_LANGUAGE, AppLanguage.INDONESIAN.storageKey)
    currentLanguage = AppLanguage.fromKey(saved)
  }

  fun setLanguage(context: Context, language: AppLanguage) {
    currentLanguage = language
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putString(KEY_LANGUAGE, language.storageKey)
      .apply()
  }
}

/**
 * Reactive bilingual string resolver.
 * Reading AppLanguageState.currentLanguage inside any @Composable triggers instant recomposition
 * whenever the user switches between Indonesian and English.
 */
fun tr(id: String, en: String): String =
  if (AppLanguageState.currentLanguage == AppLanguage.ENGLISH) en else id

fun AppThemeId.localizedSubtitle(): String = when (this) {
  AppThemeId.CYBER_DARK -> tr(
    id = "Tema gelap futuristik bawaan dengan aksen biru cyan & ungu neon",
    en = "Default futuristic dark theme with electric cyan & neon purple accents"
  )
  AppThemeId.CARBON_AMBER -> tr(
    id = "Tema gelap karbon industrial dengan aksen emas amber & hijau emerald",
    en = "Industrial carbon dark theme with warm amber gold & emerald accents"
  )
  AppThemeId.ARCTIC_LIGHT -> tr(
    id = "Tema cerah modern yang bersih, tajam, dan nyaman dipakai di ruang terang",
    en = "Clean modern light theme with crisp contrast for bright environments"
  )
}

fun AppThemeId.localizedBadge(): String = when (this) {
  AppThemeId.CYBER_DARK -> tr("DEFAULT • GELAP", "DEFAULT • DARK")
  AppThemeId.CARBON_AMBER -> tr("GELAP", "DARK")
  AppThemeId.ARCTIC_LIGHT -> tr("CERAH", "LIGHT")
}
