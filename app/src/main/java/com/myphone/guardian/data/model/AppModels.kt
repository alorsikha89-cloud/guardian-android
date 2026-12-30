package com.myphone.guardian.data.model

import android.graphics.drawable.Drawable

enum class RiskLevel(val sortOrder: Int) {
    CRITICAL(0),
    HIGH(1),
    MEDIUM(2),
    LOW(3)
}

enum class RiskyPermissionFlag(val permissionName: String) {
    ACCESSIBILITY_ENABLED("BIND_ACCESSIBILITY_SERVICE"),
    SYSTEM_ALERT_WINDOW("SYSTEM_ALERT_WINDOW"),
    READ_SMS("READ_SMS"),
    READ_CALL_LOG("READ_CALL_LOG"),
    READ_CONTACTS("READ_CONTACTS")
}

data class ScannedAppInfo(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val icon: Drawable?,
    val isSystemApp: Boolean,
    val hasAccessibilityEnabled: Boolean,
    val hasOverlayEnabled: Boolean,
    val hasReadSms: Boolean,
    val hasReadCallLog: Boolean,
    val hasReadContacts: Boolean,
    val riskyPermissions: List<RiskyPermissionFlag>,
    val allGrantedPermissions: List<String>,
    val installSourceLabel: InstallSourceType,
    val installerPackageName: String?,
    val riskLevel: RiskLevel
)

enum class InstallSourceType {
    PLAY_STORE,
    SYSTEM,
    UNKNOWN
}
