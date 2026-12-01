package com.example.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class BackgroundEffectType(val storageKey: String) {
  SNOW("snow"),
  MATRIX("matrix");

  fun localizedTitle(): String = when (this) {
    SNOW -> tr("Salju", "Snowfall")
    MATRIX -> "Matrix"
  }

  fun localizedSubtitle(): String = when (this) {
    SNOW -> tr("Butiran salju lembut di belakang layar", "Soft drifting snowflakes behind UI")
    MATRIX -> tr("Hujan kode digital bergaya Matrix", "Digital Matrix code rain behind UI")
  }

  companion object {
    fun fromKey(key: String?): BackgroundEffectType =
      entries.firstOrNull { it.storageKey == key } ?: SNOW
  }
}

data class AmbientEffectConfig(
  val enabled: Boolean = false,
  val type: BackgroundEffectType = BackgroundEffectType.SNOW,
  val speed: Float = 1.0f
)

object AmbientEffectState {
  private const val PREFS_NAME = "adb_fastboot_tool_prefs"
  private const val KEY_ENABLED = "ambient_effect_enabled"
  private const val KEY_TYPE = "ambient_effect_type"
  private const val KEY_SPEED = "ambient_effect_speed"

  var config: AmbientEffectConfig by mutableStateOf(AmbientEffectConfig())
    private set

  fun init(context: Context) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val enabled = prefs.getBoolean(KEY_ENABLED, false)
    val type = BackgroundEffectType.fromKey(prefs.getString(KEY_TYPE, BackgroundEffectType.SNOW.storageKey))
    val speed = prefs.getFloat(KEY_SPEED, 1.0f).coerceIn(0.3f, 2.5f)
    config = AmbientEffectConfig(enabled = enabled, type = type, speed = speed)
  }

  fun setEnabled(context: Context, enabled: Boolean) {
    config = config.copy(enabled = enabled)
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putBoolean(KEY_ENABLED, enabled)
      .apply()
  }

  fun setType(context: Context, type: BackgroundEffectType, autoEnable: Boolean = true) {
    val nextEnabled = if (autoEnable) true else config.enabled
    config = config.copy(type = type, enabled = nextEnabled)
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putString(KEY_TYPE, type.storageKey)
      .putBoolean(KEY_ENABLED, nextEnabled)
      .apply()
  }

  fun setSpeed(context: Context, speed: Float) {
    val clamped = speed.coerceIn(0.3f, 2.5f)
    config = config.copy(speed = clamped)
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putFloat(KEY_SPEED, clamped)
      .apply()
  }
}
