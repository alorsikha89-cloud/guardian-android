package com.myphone.guardian.security

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process

/**
 * Checks whether a sensitive app (Gmail, Facebook, or banking apps) is currently active in the
 * foreground while another third-party non-system app has active SYSTEM_ALERT_WINDOW permission.
 * Does NOT read any UI content, messages, notifications, or private data from other apps.
 */
class SensitiveScreenOverlayMonitor(private val context: Context) {

    private var lastAlertTimestamp = 0L

    fun hasUsageStatsPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun checkSensitiveScreenOverlayRisk(): SensitiveOverlayFinding? {
        if (!hasUsageStatsPermission()) return null

        val foregroundPkg = getForegroundPackageName() ?: return null
        if (!isSensitivePackage(foregroundPkg)) return null

        val thirdPartyOverlayApps = findActiveThirdPartyOverlayApps()
        if (thirdPartyOverlayApps.isEmpty()) return null

        val now = System.currentTimeMillis()
        if (now - lastAlertTimestamp < ALERT_COOLDOWN_MS) return null
        lastAlertTimestamp = now

        return SensitiveOverlayFinding(
            sensitivePackage = foregroundPkg,
            suspiciousOverlayPackages = thirdPartyOverlayApps
        )
    }

    private fun getForegroundPackageName(): String? {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return null
        val end = System.currentTimeMillis()
        val begin = end - 10_000L
        val events = runCatching { usm.queryEvents(begin, end) }.getOrNull() ?: return null
        val event = UsageEvents.Event()
        var latestPkg: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            @Suppress("DEPRECATION")
            val isResumed = event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            if (isResumed) {
                latestPkg = event.packageName
            }
        }
        return latestPkg
    }

    @Suppress("DEPRECATION")
    private fun findActiveThirdPartyOverlayApps(): List<String> {
        val pm = context.packageManager
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return emptyList()
        val packages = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                )
            } else {
                pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
            }
        }.getOrDefault(emptyList())

        return packages.mapNotNull { pkgInfo ->
            val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
            val pkg = pkgInfo.packageName
            if (pkg == context.packageName) return@mapNotNull null
            if ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0) return@mapNotNull null
            if (pkgInfo.requestedPermissions?.contains(android.Manifest.permission.SYSTEM_ALERT_WINDOW) != true) {
                return@mapNotNull null
            }

            val mode = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    appOps.unsafeCheckOpNoThrow(
                        AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                        appInfo.uid,
                        pkg
                    )
                } else {
                    appOps.checkOpNoThrow(
                        AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                        appInfo.uid,
                        pkg
                    )
                }
            }.getOrDefault(AppOpsManager.MODE_DEFAULT)

            if (mode == AppOpsManager.MODE_ALLOWED) pkg else null
        }
    }

    companion object {
        private const val ALERT_COOLDOWN_MS = 60_000L

        val SENSITIVE_PACKAGES = setOf(
            "com.google.android.gm",          // Gmail
            "com.facebook.katana",            // Facebook
            "com.facebook.lite",              // Facebook Lite
            "com.bKash.customerapp",          // bKash
            "com.konasl.nagad",               // Nagad
            "com.sslwireless.rocket",         // Rocket
            "com.dbbl.nexus.pay",             // NexusPay
            "com.thecitybank.citytouch",      // Citytouch
            "com.bracbank.astha",             // Astha
            "com.ebl.skybanking",             // EBL Skybanking
            "com.paypal.android.p2pmobile"    // PayPal
        )

        fun isSensitivePackage(pkg: String): Boolean {
            if (SENSITIVE_PACKAGES.contains(pkg)) return true
            val lower = pkg.lowercase()
            return lower.contains("bank") || lower.contains("bkash") || lower.contains("nagad")
        }
    }
}

data class SensitiveOverlayFinding(
    val sensitivePackage: String,
    val suspiciousOverlayPackages: List<String>
)
