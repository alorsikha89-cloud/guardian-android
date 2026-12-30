package com.myphone.guardian

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myphone.guardian.data.model.RiskLevel
import com.myphone.guardian.security.SensitiveScreenOverlayMonitor
import com.myphone.guardian.service.OverlayForegroundService
import com.myphone.guardian.ui.GuardianViewModel
import com.myphone.guardian.ui.components.AiExplanationBottomSheet
import com.myphone.guardian.ui.components.RationaleDialog
import com.myphone.guardian.ui.screens.AiAssistantScreen
import com.myphone.guardian.ui.screens.AppDetailScreen
import com.myphone.guardian.ui.screens.HomeScreen
import com.myphone.guardian.ui.screens.OverlayOnboardingScreen
import com.myphone.guardian.ui.screens.ProtectionScreen
import com.myphone.guardian.ui.screens.ScannerScreen
import com.myphone.guardian.ui.screens.SettingsScreen
import com.myphone.guardian.ui.theme.GuardianTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

private enum class MainTab {
    HOME,
    SCANNER,
    PROTECTION,
    AI
}

class MainActivity : AppCompatActivity() {

    private val viewModel: GuardianViewModel by viewModels()
    private val pendingDestination = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Sync saved language before rendering UI
        val initialLang = runBlocking {
            (application as GuardianApp).preferencesRepository.preferences.first().languageCode
        }
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(initialLang))

        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.setHideOverlayWindows(true)
        }

        pendingDestination.value = intent?.getStringExtra(EXTRA_DESTINATION)

        setContent {
            GuardianTheme {
                GuardianRoot(
                    viewModel = viewModel,
                    externalDestination = pendingDestination.value,
                    onConsumeExternalDestination = { pendingDestination.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingDestination.value = intent.getStringExtra(EXTRA_DESTINATION)
    }

    override fun onResume() {
        super.onResume()
        val prefs = viewModel.preferences.value
        if (prefs.overlayEnabled && Settings.canDrawOverlays(this)) {
            OverlayForegroundService.start(this)
        }
    }

    companion object {
        const val EXTRA_DESTINATION = "extra_destination"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GuardianRoot(
    viewModel: GuardianViewModel,
    externalDestination: String?,
    onConsumeExternalDestination: () -> Unit
) {
    val context = LocalContext.current
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val hasApiKey by viewModel.hasApiKey.collectAsStateWithLifecycle()
    val latestScan by viewModel.latestScan.collectAsStateWithLifecycle()
    val scannedApps by viewModel.scannedApps.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val blockedCalls by viewModel.blockedCalls.collectAsStateWithLifecycle()
    val blockedCallsCount by viewModel.blockedCallsCount.collectAsStateWithLifecycle()
    val recentAlerts by viewModel.recentAlerts.collectAsStateWithLifecycle()
    val selectedApp by viewModel.selectedApp.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()
    val manualPhishingResult by viewModel.manualPhishingResult.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(MainTab.HOME) }
    var showSettings by remember { mutableStateOf(false) }
    var showContactsRationale by remember { mutableStateOf(false) }
    var showNotificationsRationale by remember { mutableStateOf(false) }
    var showOverlaySettingsDialog by remember { mutableStateOf(false) }

    val overlayMonitor = remember(context) { SensitiveScreenOverlayMonitor(context) }

    // Launchers
    val overlaySettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.markOverlayOnboardingShown()
        if (Settings.canDrawOverlays(context) && viewModel.preferences.value.overlayEnabled) {
            OverlayForegroundService.start(context)
        }
    }

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = context.getSystemService(RoleManager::class.java)
            val held = rm?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
            viewModel.setCallScreeningEnabled(held)
        }
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rm = context.getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                    if (rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
                        viewModel.setCallScreeningEnabled(true)
                    } else {
                        roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
                    }
                } else {
                    viewModel.setCallScreeningEnabled(true)
                }
            }
        } else {
            viewModel.setCallScreeningEnabled(false)
        }
    }

    val notificationsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Best-effort notification grant */ }

    // Handle external navigation from Chocolate Bar Overlay / Quick Menu
    LaunchedEffect(externalDestination) {
        when (externalDestination) {
            "home" -> {
                showSettings = false
                viewModel.clearSelectedApp()
                currentTab = MainTab.HOME
                onConsumeExternalDestination()
            }
            "scanner" -> {
                showSettings = false
                viewModel.clearSelectedApp()
                currentTab = MainTab.SCANNER
                onConsumeExternalDestination()
            }
            "settings" -> {
                viewModel.clearSelectedApp()
                showSettings = true
                onConsumeExternalDestination()
            }
        }
    }

    // Request POST_NOTIFICATIONS politely on Android 13+ after overlay onboarding
    LaunchedEffect(preferences.overlayOnboardingShown) {
        if (preferences.overlayOnboardingShown && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                showNotificationsRationale = true
            }
        }
    }

    fun enableCallScreeningFlow() {
        val hasContacts = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasContacts) {
            showContactsRationale = true
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                if (rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
                    viewModel.setCallScreeningEnabled(true)
                } else {
                    roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
                }
            } else {
                viewModel.setCallScreeningEnabled(true)
            }
        }
    }

    fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        overlaySettingsLauncher.launch(intent)
    }

    @SuppressLint("BatteryLife")
    fun requestBatteryExemption() {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        runCatching { context.startActivity(intent) }.onFailure {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    // First-launch friendly Bengali overlay permission onboarding
    val needsOverlayOnboarding = !Settings.canDrawOverlays(context) && !preferences.overlayOnboardingShown
    if (needsOverlayOnboarding) {
        OverlayOnboardingScreen(
            onGrantPermission = { openOverlayPermissionSettings() },
            onSkip = {
                viewModel.markOverlayOnboardingShown()
                viewModel.setOverlayEnabled(false)
            }
        )
        return
    }

    // Detail Screen
    val detailApp = selectedApp
    if (detailApp != null) {
        AppDetailScreen(
            appInfo = detailApp,
            hasApiKey = hasApiKey,
            onBack = { viewModel.clearSelectedApp() },
            onExplainWithAi = { viewModel.explainAppWithAi(detailApp) },
            onOpenAppSettings = { pkg ->
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$pkg")
                }
                context.startActivity(intent)
            }
        )
        AiExplanationBottomSheet(
            state = aiState,
            onDismiss = { viewModel.dismissAiExplanation() }
        )
        return
    }

    // Settings Screen
    if (showSettings) {
        val pm = context.getSystemService(PowerManager::class.java)
        val ignoringBattery = pm?.isIgnoringBatteryOptimizations(context.packageName) == true

        SettingsScreen(
            preferences = preferences,
            savedApiKey = viewModel.getMaskedSavedApiKey(),
            hasApiKey = hasApiKey,
            isIgnoringBatteryOptimizations = ignoringBattery,
            onBack = { showSettings = false },
            onToggleOverlay = { enabled ->
                if (enabled && !Settings.canDrawOverlays(context)) {
                    showOverlaySettingsDialog = true
                } else {
                    viewModel.setOverlayEnabled(enabled)
                }
            },
            onToggleCallScreening = { enabled ->
                if (enabled) enableCallScreeningFlow() else viewModel.setCallScreeningEnabled(false)
            },
            onTogglePhishingDetection = { viewModel.setPhishingDetectionEnabled(it) },
            onToggleSensitiveOverlay = { viewModel.setSensitiveOverlayProtectionEnabled(it) },
            onLanguageChange = { viewModel.setLanguageCode(it) },
            onSaveApiKey = { viewModel.saveGeminiApiKey(it) },
            onClearApiKey = { viewModel.clearGeminiApiKey() },
            onRequestBatteryOptimizationExemption = { requestBatteryExemption() }
        )
    } else {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(text = stringResource(R.string.app_name)) },
                    actions = {
                        IconButton(onClick = { showSettings = true }) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = stringResource(R.string.settings_title)
                            )
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentTab == MainTab.HOME,
                        onClick = { currentTab = MainTab.HOME },
                        icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                        label = { Text(stringResource(R.string.tab_home)) }
                    )
                    NavigationBarItem(
                        selected = currentTab == MainTab.SCANNER,
                        onClick = { currentTab = MainTab.SCANNER },
                        icon = { Icon(Icons.Rounded.Radar, contentDescription = null) },
                        label = { Text(stringResource(R.string.tab_scanner)) }
                    )
                    NavigationBarItem(
                        selected = currentTab == MainTab.PROTECTION,
                        onClick = { currentTab = MainTab.PROTECTION },
                        icon = { Icon(Icons.Rounded.Shield, contentDescription = null) },
                        label = { Text(stringResource(R.string.tab_protection)) }
                    )
                    NavigationBarItem(
                        selected = currentTab == MainTab.AI,
                        onClick = { currentTab = MainTab.AI },
                        icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                        label = { Text(stringResource(R.string.tab_ai)) }
                    )
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.padding(innerPadding)) {
                when (currentTab) {
                    MainTab.HOME -> {
                        val riskyCount = scannedApps.count {
                            it.riskLevel == RiskLevel.CRITICAL || it.riskLevel == RiskLevel.HIGH
                        }
                        HomeScreen(
                            latestScan = latestScan,
                            scannedAppsCount = scannedApps.size,
                            riskyAppsCount = riskyCount,
                            blockedCallsCount = blockedCallsCount,
                            recentAlerts = recentAlerts,
                            isScanning = isScanning,
                            onScanNowClick = { viewModel.runAppScan(logAlert = true) },
                            onOpenScannerClick = { currentTab = MainTab.SCANNER }
                        )
                    }
                    MainTab.SCANNER -> {
                        ScannerScreen(
                            apps = scannedApps,
                            isScanning = isScanning,
                            hasApiKey = hasApiKey,
                            onRescan = { viewModel.runAppScan(logAlert = true) },
                            onAppClick = { viewModel.selectApp(it) },
                            onExplainWithAi = { viewModel.explainAppWithAi(it) }
                        )
                    }
                    MainTab.PROTECTION -> {
                        val hasRole = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            context.getSystemService(RoleManager::class.java)
                                ?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
                        } else {
                            false
                        }
                        ProtectionScreen(
                            callScreeningEnabled = preferences.callScreeningEnabled,
                            phishingDetectionEnabled = preferences.phishingDetectionEnabled,
                            sensitiveOverlayProtectionEnabled = preferences.sensitiveOverlayProtectionEnabled,
                            hasUsageStatsPermission = overlayMonitor.hasUsageStatsPermission(),
                            hasCallScreeningRole = hasRole,
                            blockedCalls = blockedCalls,
                            manualPhishingResult = manualPhishingResult,
                            onToggleCallScreening = { enabled ->
                                if (enabled) {
                                    enableCallScreeningFlow()
                                } else {
                                    viewModel.setCallScreeningEnabled(false)
                                }
                            },
                            onTogglePhishingDetection = {
                                viewModel.setPhishingDetectionEnabled(it)
                            },
                            onToggleSensitiveOverlayProtection = {
                                viewModel.setSensitiveOverlayProtectionEnabled(it)
                            },
                            onOpenUsageAccessSettings = {
                                context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                            },
                            onCheckPhishingText = { viewModel.checkTextForPhishing(it) },
                            onClearBlockedCalls = { viewModel.clearBlockedCalls() }
                        )
                    }
                    MainTab.AI -> {
                        AiAssistantScreen(
                            hasApiKey = hasApiKey,
                            scannedApps = scannedApps,
                            onAnalyzeOverallWithAi = { viewModel.explainOverallScanWithAi() },
                            onOpenSettings = { showSettings = true }
                        )
                    }
                }
            }
        }
    }

    // Dialogs & AI Sheet
    if (showContactsRationale) {
        RationaleDialog(
            title = stringResource(R.string.rationale_contacts_title),
            message = stringResource(R.string.rationale_contacts_desc),
            confirmText = stringResource(R.string.allow),
            dismissText = stringResource(R.string.cancel),
            onConfirm = {
                showContactsRationale = false
                contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
            },
            onDismiss = { showContactsRationale = false }
        )
    }

    if (showNotificationsRationale) {
        RationaleDialog(
            title = stringResource(R.string.rationale_notifications_title),
            message = stringResource(R.string.rationale_notifications_desc),
            confirmText = stringResource(R.string.allow),
            dismissText = stringResource(R.string.cancel),
            onConfirm = {
                showNotificationsRationale = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationsPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onDismiss = { showNotificationsRationale = false }
        )
    }

    if (showOverlaySettingsDialog) {
        RationaleDialog(
            title = stringResource(R.string.overlay_onboarding_title),
            message = stringResource(R.string.overlay_onboarding_desc),
            confirmText = stringResource(R.string.grant_overlay_permission),
            dismissText = stringResource(R.string.cancel),
            onConfirm = {
                showOverlaySettingsDialog = false
                viewModel.setOverlayEnabled(true)
                openOverlayPermissionSettings()
            },
            onDismiss = { showOverlaySettingsDialog = false }
        )
    }

    AiExplanationBottomSheet(
        state = aiState,
        onDismiss = { viewModel.dismissAiExplanation() }
    )
}
