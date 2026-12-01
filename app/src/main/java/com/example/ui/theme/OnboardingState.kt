package com.example.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Persists first-launch onboarding state:
 * - [hasAcceptedTerms]: Must be true before the user is granted access to the main app menu.
 * - [hasCompletedTour]: Shown once right after accepting terms on first launch, never again on subsequent launches.
 */
object OnboardingState {
  private const val PREFS_NAME = "adb_fastboot_tool_prefs"
  private const val KEY_TERMS_ACCEPTED = "onboarding_terms_accepted_v1"
  private const val KEY_TOUR_COMPLETED = "onboarding_tour_completed_v1"

  var hasAcceptedTerms: Boolean by mutableStateOf(false)
    private set

  var hasCompletedTour: Boolean by mutableStateOf(false)
    private set

  fun init(context: Context) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    hasAcceptedTerms = prefs.getBoolean(KEY_TERMS_ACCEPTED, false)
    hasCompletedTour = prefs.getBoolean(KEY_TOUR_COMPLETED, false)
  }

  fun acceptTerms(context: Context) {
    hasAcceptedTerms = true
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putBoolean(KEY_TERMS_ACCEPTED, true)
      .apply()
  }

  fun markTourCompleted(context: Context) {
    hasCompletedTour = true
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putBoolean(KEY_TOUR_COMPLETED, true)
      .apply()
  }
}
