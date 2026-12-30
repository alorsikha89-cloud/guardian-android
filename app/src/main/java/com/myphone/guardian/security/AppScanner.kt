package com.myphone.guardian.security

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import com.myphone.guardian.data.model.InstallSourceType
import com.myphone.guardian.data.model.RiskLevel
import com.myphone.guardian.data.model.RiskyPermissionFlag
import com.myphone.guardian.data.model.ScannedAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AppScanner(private val context: Context) {

    suspend fun scanInstalledApps(): List<ScannedAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val accessibilityPackages = getEnabledAccessibilityPackages()
        val packages = getInstalledPackagesCompat(pm)

        packages.mapNotNull { pkgInfo ->
            val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
            val packageName = pkgInfo.packageName
            if (packageName == context.packageName) return@mapNotNull null

            val isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val appName = runCatching { pm.getApplicationLabel(appInfo).toString() }
                .getOrDefault(packageName)
            val icon = runCatching { pm.getApplicationIcon(appInfo) }.getOrNull()

            val grantedPermissions = extractGrantedPermissions(pkgInfo)
            val hasAccessibility = accessibilityPackages.contains(packageName)
            val hasOverlay = hasOverlayPermission(pkgInfo, appInfo, grantedPermissions)
            val hasReadSms = grantedPermissions.contains(Manifest.permission.READ_SMS)
            val hasReadCallLog = grantedPermissions.contains(Manifest.permission.READ_CALL_LOG)
            val hasReadContacts = grantedPermissions.contains(Manifest.permission.READ_CONTACTS)

            val riskyFlags = buildList {
                if (hasAccessibility) add(RiskyPermissionFlag.ACCESSIBILITY_ENABLED)
                if (hasOverlay) add(RiskyPermissionFlag.SYSTEM_ALERT_WINDOW)
                if (hasReadSms) add(RiskyPermissionFlag.READ_SMS)
                if (hasReadCallLog) add(RiskyPermissionFlag.READ_CALL_LOG)
                if (hasReadContacts) add(RiskyPermissionFlag.READ_CONTACTS)
            }

            val riskLevel = calculateRiskLevel(
                hasAccessibility = hasAccessibility,
                hasOverlay = hasOverlay,
                hasReadSms = hasReadSms,
                hasReadCallLog = hasReadCallLog,
                hasReadContacts = hasReadContacts
            )

            val (installSource, installerPkg) = resolveInstallSource(pm, packageName, isSystemApp)

            ScannedAppInfo(
                packageName = packageName,
                appName = appName,
                versionName = pkgInfo.versionName ?: "—",
                icon = icon,
                isSystemApp = isSystemApp,
                hasAccessibilityEnabled = hasAccessibility,
                hasOverlayEnabled = hasOverlay,
                hasReadSms = hasReadSms,
                hasReadCallLog = hasReadCallLog,
                hasReadContacts = hasReadContacts,
                riskyPermissions = riskyFlags,
                allGrantedPermissions = grantedPermissions.sorted(),
                installSourceLabel = installSource,
                installerPackageName = installerPkg,
                riskLevel = riskLevel
            )
        }.sortedWith(
            compareBy<ScannedAppInfo> { it.riskLevel.sortOrder }
                .thenBy { it.isSystemApp }
                .thenBy { it.appName.lowercase() }
        )
    }

    private fun getEnabledAccessibilityPackages(): Set<String> {
        val result = mutableSetOf<String>()
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        runCatching {
            val enabledServices = am?.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK
            ).orEmpty()
            enabledServices.forEach { info ->
                info.resolveInfo?.serviceInfo?.packageName?.let { result.add(it) }
            }
        }
        runCatching {
            val raw = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
            raw?.split(':')?.forEach { component ->
                val pkg = component.substringBefore('/').trim()
                if (pkg.isNotEmpty()) result.add(pkg)
            }
        }
        return result
    }

    @Suppress("DEPRECATION")
    private fun getInstalledPackagesCompat(pm: PackageManager): List<PackageInfo> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
            )
        } else {
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        }
    }

    private fun extractGrantedPermissions(pkgInfo: PackageInfo): List<String> {
        val requested = pkgInfo.requestedPermissions ?: return emptyList()
        val flags = pkgInfo.requestedPermissionsFlags ?: return emptyList()
        val granted = mutableListOf<String>()
        for (i in requested.indices) {
            val flag = flags.getOrElse(i) { 0 }
            if ((flag and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0) {
                granted.add(requested[i])
            }
        }
        return granted
    }

    @Suppress("DEPRECATION")
    private fun hasOverlayPermission(
        pkgInfo: PackageInfo,
        appInfo: ApplicationInfo,
        grantedPermissions: List<String>
    ): Boolean {
        val requestsOverlay = pkgInfo.requestedPermissions
            ?.contains(Manifest.permission.SYSTEM_ALERT_WINDOW) == true
        if (!requestsOverlay) return false

        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
        if (appOps != null) {
            val mode = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    appOps.unsafeCheckOpNoThrow(
                        AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                        appInfo.uid,
                        pkgInfo.packageName
                    )
                } else {
                    appOps.checkOpNoThrow(
                        AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                        appInfo.uid,
                        pkgInfo.packageName
                    )
                }
            }.getOrDefault(AppOpsManager.MODE_DEFAULT)

            if (mode == AppOpsManager.MODE_ALLOWED) return true
            if (mode == AppOpsManager.MODE_ERRORED || mode == AppOpsManager.MODE_IGNORED) {
                return false
            }
        }
        return grantedPermissions.contains(Manifest.permission.SYSTEM_ALERT_WINDOW)
    }

    @Suppress("DEPRECATION")
    private fun resolveInstallSource(
        pm: PackageManager,
        packageName: String,
        isSystemApp: Boolean
    ): Pair<InstallSourceType, String?> {
        val installer = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(packageName).installingPackageName
            } else {
                pm.getInstallerPackageName(packageName)
            }
        }.getOrNull()

        val source = when {
            installer == PLAY_STORE_PACKAGE -> InstallSourceType.PLAY_STORE
            isSystemApp && installer == null -> InstallSourceType.SYSTEM
            else -> InstallSourceType.UNKNOWN
        }
        return source to installer
    }

    companion object {
        private const val PLAY_STORE_PACKAGE = "com.android.vending"

        fun calculateRiskLevel(
            hasAccessibility: Boolean,
            hasOverlay: Boolean,
            hasReadSms: Boolean,
            hasReadCallLog: Boolean,
            hasReadContacts: Boolean
        ): RiskLevel {
            return when {
                hasAccessibility && hasOverlay -> RiskLevel.CRITICAL
                hasAccessibility -> RiskLevel.HIGH
                hasOverlay && (hasReadSms || hasReadCallLog) -> RiskLevel.HIGH
                hasOverlay || hasReadSms || hasReadCallLog || hasReadContacts -> RiskLevel.MEDIUM
                else -> RiskLevel.LOW
            }
        }
    }
}
