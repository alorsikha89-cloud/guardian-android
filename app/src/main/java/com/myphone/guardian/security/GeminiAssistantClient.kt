package com.myphone.guardian.security

import com.myphone.guardian.data.model.InstallSourceType
import com.myphone.guardian.data.model.ScannedAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class GeminiAssistantClient {

    suspend fun explainAppRisk(
        apiKey: String,
        app: ScannedAppInfo,
        languageCode: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val prompt = if (languageCode == "bn") {
            buildString {
                appendLine("আপনি একজন বন্ধুত্বপূর্ণ মোবাইল নিরাপত্তা সহকারী। সাধারণ মানুষের বোঝার মতো সহজ বাংলায় (৩-৪ বাক্যে) নিচের অ্যাপটির ঝুঁকি ব্যাখ্যা করুন এবং কী করা উচিত তা বলুন।")
                appendLine("অ্যাপের নাম: ${app.appName}")
                appendLine("প্যাকেজ: ${app.packageName}")
                appendLine("ঝুঁকির মাত্রা: ${app.riskLevel.name}")
                appendLine("AccessibilityService চালু: ${if (app.hasAccessibilityEnabled) "হ্যাঁ" else "না"}")
                appendLine("Overlay (SYSTEM_ALERT_WINDOW) অনুমতি: ${if (app.hasOverlayEnabled) "হ্যাঁ" else "না"}")
                appendLine("ঝুঁকিপূর্ণ অনুমতিসমূহ: ${app.riskyPermissions.joinToString { it.permissionName }.ifEmpty { "কোনোটিই নয়" }}")
                appendLine("ইনস্টল উৎস: ${sourceLabel(app.installSourceLabel, "bn")}")
            }
        } else {
            buildString {
                appendLine("You are a friendly mobile security assistant. Explain the risk of this Android app in simple, clear language (3-4 sentences) and suggest practical next steps.")
                appendLine("App Name: ${app.appName}")
                appendLine("Package: ${app.packageName}")
                appendLine("Risk Level: ${app.riskLevel.name}")
                appendLine("AccessibilityService Enabled: ${app.hasAccessibilityEnabled}")
                appendLine("Overlay (SYSTEM_ALERT_WINDOW) Enabled: ${app.hasOverlayEnabled}")
                appendLine("Risky Permissions: ${app.riskyPermissions.joinToString { it.permissionName }.ifEmpty { "None" }}")
                appendLine("Install Source: ${sourceLabel(app.installSourceLabel, "en")}")
            }
        }
        callGemini(apiKey, prompt)
    }

    suspend fun explainOverallScan(
        apiKey: String,
        apps: List<ScannedAppInfo>,
        languageCode: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val accessibilityApps = apps.filter { it.hasAccessibilityEnabled }
        val overlayApps = apps.filter { it.hasOverlayEnabled }
        val criticalApps = apps.filter { it.hasAccessibilityEnabled && it.hasOverlayEnabled }
        val topRiskApp = apps.firstOrNull()?.appName ?: "—"

        val prompt = if (languageCode == "bn") {
            buildString {
                appendLine("আপনি একজন বন্ধুত্বপূর্ণ মোবাইল নিরাপত্তা সহকারী। নিচের ফোন স্ক্যান ফলাফল সহজ বাংলায় (৩-৫ বাক্যে) ব্যাখ্যা করুন।")
                appendLine("মোট স্ক্যান করা অ্যাপ: ${apps.size}")
                appendLine("AccessibilityService চালু থাকা অ্যাপ: ${accessibilityApps.size} (${accessibilityApps.take(5).joinToString { it.appName }})")
                appendLine("Overlay অনুমতি থাকা অ্যাপ: ${overlayApps.size}")
                appendLine("সবচেয়ে ঝুঁকিপূর্ণ (Critical) অ্যাপ: ${criticalApps.size} (${criticalApps.take(3).joinToString { it.appName }})")
                appendLine("সর্বাধিক ঝুঁকিপূর্ণ অ্যাপ: $topRiskApp")
            }
        } else {
            buildString {
                appendLine("You are a friendly mobile security assistant. Summarize this phone security scan in 3-5 clear sentences.")
                appendLine("Total apps scanned: ${apps.size}")
                appendLine("Apps with AccessibilityService enabled: ${accessibilityApps.size} (${accessibilityApps.take(5).joinToString { it.appName }})")
                appendLine("Apps with Overlay permission: ${overlayApps.size}")
                appendLine("Critical risk apps: ${criticalApps.size} (${criticalApps.take(3).joinToString { it.appName }})")
                appendLine("Highest risk app: $topRiskApp")
            }
        }
        callGemini(apiKey, prompt)
    }

    private fun callGemini(apiKey: String, prompt: String): Result<String> {
        return runCatching {
            val endpoint =
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
            val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            val body = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", prompt))
                        )
                    )
                )
            }

            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(body.toString())
            }

            val responseCode = connection.responseCode
            val stream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val responseText = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use {
                it.readText()
            }
            connection.disconnect()

            if (responseCode !in 200..299) {
                val errMsg = runCatching {
                    JSONObject(responseText).getJSONObject("error").getString("message")
                }.getOrDefault("HTTP $responseCode")
                error(errMsg)
            }

            val json = JSONObject(responseText)
            val candidates = json.getJSONArray("candidates")
            val content = candidates.getJSONObject(0).getJSONObject("content")
            val parts = content.getJSONArray("parts")
            parts.getJSONObject(0).getString("text").trim()
        }
    }

    private fun sourceLabel(source: InstallSourceType, languageCode: String): String {
        return when (source) {
            InstallSourceType.PLAY_STORE -> if (languageCode == "bn") "Google Play Store" else "Play Store"
            InstallSourceType.SYSTEM -> if (languageCode == "bn") "সিস্টেম অ্যাপ" else "System App"
            InstallSourceType.UNKNOWN -> if (languageCode == "bn") "অজানা উৎস (Unknown)" else "Unknown Source"
        }
    }
}
