package com.myphone.guardian.service

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallScreeningService
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.myphone.guardian.R
import com.myphone.guardian.data.local.GuardianDatabase
import com.myphone.guardian.data.local.entity.AlertCategory
import com.myphone.guardian.data.local.entity.AlertEntity
import com.myphone.guardian.data.local.entity.AlertSeverity
import com.myphone.guardian.data.local.entity.BlockedCallEntity
import com.myphone.guardian.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@RequiresApi(Build.VERSION_CODES.Q)
class GuardianCallScreeningService : CallScreeningService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onScreenCall(callDetails: Call.Details) {
        if (callDetails.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val incomingNumber = callDetails.handle?.schemeSpecificPart?.trim().orEmpty()

        serviceScope.launch {
            val prefs = UserPreferencesRepository(applicationContext).preferences.first()
            if (!prefs.callScreeningEnabled) {
                respondToCall(callDetails, CallResponse.Builder().build())
                return@launch
            }

            val knownContact = if (incomingNumber.isNotEmpty()) {
                isNumberInContacts(incomingNumber)
            } else {
                false
            }

            if (!knownContact) {
                val displayNumber = incomingNumber.ifEmpty {
                    getString(R.string.unknown_private_number)
                }
                val reason = getString(R.string.blocked_reason_not_in_contacts)
                val now = System.currentTimeMillis()
                val db = GuardianDatabase.getInstance(applicationContext)

                db.blockedCallDao().insert(
                    BlockedCallEntity(
                        phoneNumber = displayNumber,
                        timestamp = now,
                        reason = reason
                    )
                )
                db.alertDao().insert(
                    AlertEntity(
                        title = getString(R.string.alert_call_blocked_title),
                        description = getString(R.string.alert_call_blocked_desc, displayNumber),
                        severity = AlertSeverity.INFO.name,
                        category = AlertCategory.CALL.name,
                        timestamp = now
                    )
                )

                val rejectResponse = CallResponse.Builder()
                    .setDisallowCall(true)
                    .setRejectCall(true)
                    .setSilenceCall(true)
                    .setSkipNotification(true)
                    .build()
                respondToCall(callDetails, rejectResponse)
            } else {
                respondToCall(callDetails, CallResponse.Builder().build())
            }
        }
    }

    private fun isNumberInContacts(phoneNumber: String): Boolean {
        val hasPermission = ContextCompat.checkSelfPermission(
            applicationContext,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) return true // Fail open if contacts permission isn't granted

        val lookupUri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
            Uri.encode(phoneNumber)
        )
        return runCatching {
            contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.PhoneLookup._ID),
                null,
                null,
                null
            )?.use { cursor ->
                cursor.moveToFirst()
            } ?: false
        }.getOrDefault(false)
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}
