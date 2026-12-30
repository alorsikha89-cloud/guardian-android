package com.myphone.guardian

import android.app.Application
import com.myphone.guardian.data.local.GuardianDatabase
import com.myphone.guardian.data.preferences.SecureKeyStore
import com.myphone.guardian.data.preferences.UserPreferencesRepository
import com.myphone.guardian.service.NotificationHelper

class GuardianApp : Application() {
    val database by lazy { GuardianDatabase.getInstance(this) }
    val preferencesRepository by lazy { UserPreferencesRepository(this) }
    val secureKeyStore by lazy { SecureKeyStore(this) }

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannels(this)
    }
}
