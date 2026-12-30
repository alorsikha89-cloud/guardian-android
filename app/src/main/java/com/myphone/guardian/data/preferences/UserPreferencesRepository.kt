package com.myphone.guardian.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.guardianDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "guardian_settings"
)

data class GuardianPreferences(
    val overlayEnabled: Boolean = true,
    val callScreeningEnabled: Boolean = false,
    val phishingDetectionEnabled: Boolean = true,
    val sensitiveOverlayProtectionEnabled: Boolean = true,
    val languageCode: String = "bn",
    val overlayOnboardingShown: Boolean = false,
    val overlayOffsetX: Int = 0
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val OVERLAY_ENABLED = booleanPreferencesKey("overlay_enabled")
        val CALL_SCREENING_ENABLED = booleanPreferencesKey("call_screening_enabled")
        val PHISHING_DETECTION_ENABLED = booleanPreferencesKey("phishing_detection_enabled")
        val SENSITIVE_OVERLAY_PROTECTION = booleanPreferencesKey("sensitive_overlay_protection")
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val OVERLAY_ONBOARDING_SHOWN = booleanPreferencesKey("overlay_onboarding_shown")
        val OVERLAY_OFFSET_X = intPreferencesKey("overlay_offset_x")
    }

    val preferences: Flow<GuardianPreferences> = context.guardianDataStore.data.map { prefs ->
        GuardianPreferences(
            overlayEnabled = prefs[Keys.OVERLAY_ENABLED] ?: true,
            callScreeningEnabled = prefs[Keys.CALL_SCREENING_ENABLED] ?: false,
            phishingDetectionEnabled = prefs[Keys.PHISHING_DETECTION_ENABLED] ?: true,
            sensitiveOverlayProtectionEnabled = prefs[Keys.SENSITIVE_OVERLAY_PROTECTION] ?: true,
            languageCode = prefs[Keys.LANGUAGE_CODE] ?: "bn",
            overlayOnboardingShown = prefs[Keys.OVERLAY_ONBOARDING_SHOWN] ?: false,
            overlayOffsetX = prefs[Keys.OVERLAY_OFFSET_X] ?: 0
        )
    }

    suspend fun setOverlayEnabled(enabled: Boolean) {
        context.guardianDataStore.edit { it[Keys.OVERLAY_ENABLED] = enabled }
    }

    suspend fun setCallScreeningEnabled(enabled: Boolean) {
        context.guardianDataStore.edit { it[Keys.CALL_SCREENING_ENABLED] = enabled }
    }

    suspend fun setPhishingDetectionEnabled(enabled: Boolean) {
        context.guardianDataStore.edit { it[Keys.PHISHING_DETECTION_ENABLED] = enabled }
    }

    suspend fun setSensitiveOverlayProtectionEnabled(enabled: Boolean) {
        context.guardianDataStore.edit { it[Keys.SENSITIVE_OVERLAY_PROTECTION] = enabled }
    }

    suspend fun setLanguageCode(code: String) {
        context.guardianDataStore.edit { it[Keys.LANGUAGE_CODE] = code }
    }

    suspend fun setOverlayOnboardingShown(shown: Boolean) {
        context.guardianDataStore.edit { it[Keys.OVERLAY_ONBOARDING_SHOWN] = shown }
    }

    suspend fun setOverlayOffsetX(offsetX: Int) {
        context.guardianDataStore.edit { it[Keys.OVERLAY_OFFSET_X] = offsetX }
    }
}
