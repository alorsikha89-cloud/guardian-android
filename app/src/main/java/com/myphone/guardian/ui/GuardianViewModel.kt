package com.myphone.guardian.ui

import android.app.Application
import android.provider.Settings
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.myphone.guardian.GuardianApp
import com.myphone.guardian.R
import com.myphone.guardian.data.local.entity.AlertCategory
import com.myphone.guardian.data.local.entity.AlertEntity
import com.myphone.guardian.data.local.entity.AlertSeverity
import com.myphone.guardian.data.local.entity.BlockedCallEntity
import com.myphone.guardian.data.local.entity.ScanHistoryEntity
import com.myphone.guardian.data.model.RiskLevel
import com.myphone.guardian.data.model.ScannedAppInfo
import com.myphone.guardian.data.preferences.GuardianPreferences
import com.myphone.guardian.security.AppScanner
import com.myphone.guardian.security.GeminiAssistantClient
import com.myphone.guardian.security.PhishingDetectionResult
import com.myphone.guardian.security.PhishingUrlDetector
import com.myphone.guardian.service.OverlayForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface AiExplanationState {
    data object Idle : AiExplanationState
    data class Loading(val subjectName: String) : AiExplanationState
    data class Success(val subjectName: String, val text: String) : AiExplanationState
    data class Error(val subjectName: String, val message: String) : AiExplanationState
}

class GuardianViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as GuardianApp
    private val db = app.database
    private val prefsRepo = app.preferencesRepository
    private val keyStore = app.secureKeyStore
    private val appScanner = AppScanner(application)
    private val geminiClient = GeminiAssistantClient()

    val preferences: StateFlow<GuardianPreferences> = prefsRepo.preferences.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GuardianPreferences()
    )

    val hasApiKey: StateFlow<Boolean> = keyStore.hasApiKey

    val latestScan: StateFlow<ScanHistoryEntity?> = db.scanHistoryDao().observeLatest().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null
    )

    val blockedCalls: StateFlow<List<BlockedCallEntity>> = db.blockedCallDao().observeAll().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val blockedCallsCount: StateFlow<Int> = db.blockedCallDao().observeCount().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = 0
    )

    val recentAlerts: StateFlow<List<AlertEntity>> = db.alertDao().observeRecent().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    private val _scannedApps = MutableStateFlow<List<ScannedAppInfo>>(emptyList())
    val scannedApps: StateFlow<List<ScannedAppInfo>> = _scannedApps.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _selectedApp = MutableStateFlow<ScannedAppInfo?>(null)
    val selectedApp: StateFlow<ScannedAppInfo?> = _selectedApp.asStateFlow()

    private val _aiState = MutableStateFlow<AiExplanationState>(AiExplanationState.Idle)
    val aiState: StateFlow<AiExplanationState> = _aiState.asStateFlow()

    private val _manualPhishingResult = MutableStateFlow<PhishingDetectionResult?>(null)
    val manualPhishingResult: StateFlow<PhishingDetectionResult?> = _manualPhishingResult.asStateFlow()

    init {
        runAppScan(logAlert = false)
    }

    fun runAppScan(logAlert: Boolean = true) {
        if (_isScanning.value) return
        viewModelScope.launch {
            _isScanning.value = true
            val results = appScanner.scanInstalledApps()
            _scannedApps.value = results

            val criticalCount = results.count { it.riskLevel == RiskLevel.CRITICAL }
            val highCount = results.count { it.riskLevel == RiskLevel.HIGH }
            val mediumCount = results.count { it.riskLevel == RiskLevel.MEDIUM }
            val riskyCount = criticalCount + highCount

            val now = System.currentTimeMillis()
            db.scanHistoryDao().insert(
                ScanHistoryEntity(
                    timestamp = now,
                    totalAppsScanned = results.size,
                    riskyAppsCount = riskyCount,
                    criticalAppsCount = criticalCount,
                    highAppsCount = highCount,
                    mediumAppsCount = mediumCount
                )
            )

            if (logAlert) {
                val title = if (riskyCount > 0) {
                    app.getString(R.string.alert_scan_risk_title, riskyCount)
                } else {
                    app.getString(R.string.alert_scan_clean_title)
                }
                val topApp = results.firstOrNull { it.riskLevel <= RiskLevel.HIGH }?.appName
                val desc = if (riskyCount > 0 && topApp != null) {
                    app.getString(R.string.alert_scan_risk_desc, criticalCount, highCount, topApp)
                } else {
                    app.getString(R.string.alert_scan_clean_desc, results.size)
                }
                db.alertDao().insert(
                    AlertEntity(
                        title = title,
                        description = desc,
                        severity = when {
                            criticalCount > 0 -> AlertSeverity.CRITICAL.name
                            highCount > 0 -> AlertSeverity.WARNING.name
                            else -> AlertSeverity.INFO.name
                        },
                        category = AlertCategory.SCAN.name,
                        timestamp = now
                    )
                )
            }
            _isScanning.value = false
        }
    }

    fun selectApp(appInfo: ScannedAppInfo) {
        _selectedApp.value = appInfo
    }

    fun clearSelectedApp() {
        _selectedApp.value = null
    }

    fun explainAppWithAi(appInfo: ScannedAppInfo) {
        val apiKey = keyStore.getGeminiApiKey() ?: return
        viewModelScope.launch {
            _aiState.value = AiExplanationState.Loading(appInfo.appName)
            val result = geminiClient.explainAppRisk(
                apiKey = apiKey,
                app = appInfo,
                languageCode = preferences.value.languageCode
            )
            _aiState.value = result.fold(
                onSuccess = { AiExplanationState.Success(appInfo.appName, it) },
                onFailure = {
                    AiExplanationState.Error(
                        appInfo.appName,
                        it.localizedMessage ?: app.getString(R.string.ai_error_generic)
                    )
                }
            )
        }
    }

    fun explainOverallScanWithAi() {
        val apiKey = keyStore.getGeminiApiKey() ?: return
        val subject = app.getString(R.string.ai_overall_subject)
        viewModelScope.launch {
            _aiState.value = AiExplanationState.Loading(subject)
            val apps = _scannedApps.value.ifEmpty { appScanner.scanInstalledApps() }
            val result = geminiClient.explainOverallScan(
                apiKey = apiKey,
                apps = apps,
                languageCode = preferences.value.languageCode
            )
            _aiState.value = result.fold(
                onSuccess = { AiExplanationState.Success(subject, it) },
                onFailure = {
                    AiExplanationState.Error(
                        subject,
                        it.localizedMessage ?: app.getString(R.string.ai_error_generic)
                    )
                }
            )
        }
    }

    fun dismissAiExplanation() {
        _aiState.value = AiExplanationState.Idle
    }

    fun setOverlayEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setOverlayEnabled(enabled)
            if (enabled && Settings.canDrawOverlays(app)) {
                OverlayForegroundService.start(app)
            } else {
                OverlayForegroundService.stop(app)
            }
        }
    }

    fun setCallScreeningEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setCallScreeningEnabled(enabled)
        }
    }

    fun setPhishingDetectionEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setPhishingDetectionEnabled(enabled)
        }
    }

    fun setSensitiveOverlayProtectionEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setSensitiveOverlayProtectionEnabled(enabled)
        }
    }

    fun markOverlayOnboardingShown() {
        viewModelScope.launch {
            prefsRepo.setOverlayOnboardingShown(true)
        }
    }

    fun setLanguageCode(code: String) {
        viewModelScope.launch {
            prefsRepo.setLanguageCode(code)
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(code))
        }
    }

    fun getMaskedSavedApiKey(): String = keyStore.getGeminiApiKey().orEmpty()

    fun saveGeminiApiKey(key: String) {
        keyStore.saveGeminiApiKey(key)
    }

    fun clearGeminiApiKey() {
        keyStore.clearGeminiApiKey()
    }

    fun checkTextForPhishing(text: String) {
        val result = PhishingUrlDetector.analyzeText(text)
        _manualPhishingResult.value = result
        if (result.isPhishing) {
            viewModelScope.launch {
                val url = result.suspiciousUrl.orEmpty()
                val message = if (result.matchedBrand != null) {
                    app.getString(R.string.phishing_alert_brand_desc, url, result.matchedBrand)
                } else {
                    app.getString(R.string.phishing_alert_desc, url)
                }
                db.alertDao().insert(
                    AlertEntity(
                        title = app.getString(R.string.phishing_alert_title),
                        description = message,
                        severity = AlertSeverity.CRITICAL.name,
                        category = AlertCategory.PHISHING.name,
                        timestamp = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun clearBlockedCalls() {
        viewModelScope.launch {
            db.blockedCallDao().clearAll()
        }
    }
}
