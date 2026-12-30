package com.myphone.guardian.data.preferences

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SecureKeyStore(context: Context) {

    private val sharedPreferences: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        EncryptedSharedPreferences.create(
            context.applicationContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private val _hasApiKey = MutableStateFlow(false)
    val hasApiKey: StateFlow<Boolean> = _hasApiKey.asStateFlow()

    init {
        _hasApiKey.value = !getGeminiApiKey().isNullOrBlank()
    }

    fun getGeminiApiKey(): String? {
        return runCatching {
            sharedPreferences.getString(KEY_GEMINI_API, null)?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    fun saveGeminiApiKey(apiKey: String) {
        val trimmed = apiKey.trim()
        runCatching {
            sharedPreferences.edit().apply {
                if (trimmed.isEmpty()) {
                    remove(KEY_GEMINI_API)
                } else {
                    putString(KEY_GEMINI_API, trimmed)
                }
            }.apply()
        }
        _hasApiKey.value = trimmed.isNotEmpty()
    }

    fun clearGeminiApiKey() {
        runCatching {
            sharedPreferences.edit().remove(KEY_GEMINI_API).apply()
        }
        _hasApiKey.value = false
    }

    companion object {
        private const val PREFS_NAME = "guardian_secure_prefs"
        private const val KEY_GEMINI_API = "gemini_api_key"
    }
}
