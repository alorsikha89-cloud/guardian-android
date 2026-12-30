package com.myphone.guardian.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.myphone.guardian.MainActivity
import com.myphone.guardian.R
import com.myphone.guardian.data.local.GuardianDatabase
import com.myphone.guardian.data.local.entity.AlertCategory
import com.myphone.guardian.data.local.entity.AlertEntity
import com.myphone.guardian.data.local.entity.AlertSeverity
import com.myphone.guardian.data.preferences.GuardianPreferences
import com.myphone.guardian.data.preferences.UserPreferencesRepository
import com.myphone.guardian.security.PhishingUrlDetector
import com.myphone.guardian.security.SensitiveScreenOverlayMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class OverlayForegroundService : LifecycleService(), SavedStateRegistryOwner, ViewModelStoreOwner {

    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val serviceViewModelStore = ViewModelStore()

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override val viewModelStore: ViewModelStore
        get() = serviceViewModelStore

    private lateinit var windowManager: WindowManager
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var database: GuardianDatabase
    private lateinit var overlayMonitor: SensitiveScreenOverlayMonitor

    private var barView: ComposeView? = null
    private var barParams: WindowManager.LayoutParams? = null
    private var quickMenuView: ComposeView? = null

    private var clipboardManager: ClipboardManager? = null
    private var lastClipHash: Int = 0

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    ensureOverlayAttached()
                }
            }
        }
    }

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        lifecycleScope.launch(Dispatchers.Default) {
            val prefs = prefsRepo.preferences.first()
            if (!prefs.phishingDetectionEnabled) return@launch

            val clipText = runCatching {
                clipboardManager?.primaryClip
                    ?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.coerceToText(applicationContext)
                    ?.toString()
            }.getOrNull() ?: return@launch

            val hash = clipText.hashCode()
            if (hash == lastClipHash) return@launch
            lastClipHash = hash

            val result = PhishingUrlDetector.analyzeText(clipText)
            if (result.isPhishing) {
                val url = result.suspiciousUrl.orEmpty()
                val title = getString(R.string.phishing_alert_title)
                val message = if (result.matchedBrand != null) {
                    getString(R.string.phishing_alert_brand_desc, url, result.matchedBrand)
                } else {
                    getString(R.string.phishing_alert_desc, url)
                }

                database.alertDao().insert(
                    AlertEntity(
                        title = title,
                        description = message,
                        severity = AlertSeverity.CRITICAL.name,
                        category = AlertCategory.PHISHING.name,
                        timestamp = System.currentTimeMillis()
                    )
                )
                NotificationHelper.showSecurityAlertNotification(
                    context = applicationContext,
                    notificationId = 2001 + (hash and 0xFF),
                    title = title,
                    message = message
                )
            }
        }
    }

    override fun onCreate() {
        savedStateRegistryController.performRestore(null)
        super.onCreate()

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefsRepo = UserPreferencesRepository(applicationContext)
        database = GuardianDatabase.getInstance(applicationContext)
        overlayMonitor = SensitiveScreenOverlayMonitor(applicationContext)

        startForegroundSafely()
        registerScreenReceiver()
        registerClipboardMonitor()
        startSensitiveOverlayWatchdog()

        lifecycleScope.launch {
            val prefs = prefsRepo.preferences.first()
            if (prefs.overlayEnabled && Settings.canDrawOverlays(applicationContext)) {
                attachChocolateBar(prefs.overlayOffsetX)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        startForegroundSafely()

        when (intent?.action) {
            ACTION_STOP -> {
                removeQuickMenu()
                removeChocolateBar()
                stopSelf()
                return Service.START_NOT_STICKY
            }
            else -> ensureOverlayAttached()
        }
        return Service.START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val params = barParams ?: return
        val view = barView ?: return
        params.x = clampOffsetX(params.x)
        runCatching {
            windowManager.updateViewLayout(view, params)
        }
    }

    override fun onDestroy() {
        removeQuickMenu()
        removeChocolateBar()
        runCatching { unregisterReceiver(screenReceiver) }
        runCatching { clipboardManager?.removePrimaryClipChangedListener(clipListener) }
        serviceViewModelStore.clear()
        super.onDestroy()
    }

    override fun onBind(intent: Intent): IBinder? {
        return super.onBind(intent)
    }

    private fun startForegroundSafely() {
        val notification = NotificationHelper.buildOverlayServiceNotification(applicationContext)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NotificationHelper.OVERLAY_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NotificationHelper.OVERLAY_NOTIFICATION_ID, notification)
        }
    }

    private fun registerScreenReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            applicationContext,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun registerClipboardMonitor() {
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboardManager?.addPrimaryClipChangedListener(clipListener)
    }

    private fun startSensitiveOverlayWatchdog() {
        lifecycleScope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(4_000L)
                val prefs = prefsRepo.preferences.first()
                if (!prefs.sensitiveOverlayProtectionEnabled) continue

                val finding = overlayMonitor.checkSensitiveScreenOverlayRisk()
                if (finding != null) {
                    val title = getString(R.string.suspicious_overlay_alert_title)
                    val message = getString(
                        R.string.suspicious_overlay_alert_desc,
                        finding.suspiciousOverlayPackages.joinToString(", ")
                    )
                    database.alertDao().insert(
                        AlertEntity(
                            title = title,
                            description = message,
                            severity = AlertSeverity.CRITICAL.name,
                            category = AlertCategory.OVERLAY.name,
                            timestamp = System.currentTimeMillis()
                        )
                    )
                    NotificationHelper.showSecurityAlertNotification(
                        context = applicationContext,
                        notificationId = 3001,
                        title = title,
                        message = message
                    )
                }
            }
        }
    }

    private fun ensureOverlayAttached() {
        lifecycleScope.launch {
            val prefs = prefsRepo.preferences.first()
            if (prefs.overlayEnabled && Settings.canDrawOverlays(applicationContext)) {
                if (barView == null) {
                    attachChocolateBar(prefs.overlayOffsetX)
                }
            } else {
                removeQuickMenu()
                removeChocolateBar()
            }
        }
    }

    private fun attachChocolateBar(initialOffsetX: Int) {
        if (barView != null || !Settings.canDrawOverlays(applicationContext)) return

        val barWidthPx = dpToPx(BAR_WIDTH_DP)
        val barHeightPx = dpToPx(BAR_HEIGHT_DP)
        val topMarginPx = dpToPx(8)

        val params = WindowManager.LayoutParams(
            barWidthPx,
            barHeightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = clampOffsetX(initialOffsetX)
            y = topMarginPx
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@OverlayForegroundService)
            setViewTreeViewModelStoreOwner(this@OverlayForegroundService)
            setViewTreeSavedStateRegistryOwner(this@OverlayForegroundService)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                MaterialTheme {
                    ChocolateBarOverlay(
                        onTap = { openMainApp("home") },
                        onLongPress = { toggleQuickMenu() },
                        onMenuClick = { toggleQuickMenu() },
                        onHorizontalDrag = { deltaX ->
                            val currentParams = barParams ?: return@ChocolateBarOverlay
                            currentParams.x = clampOffsetX(currentParams.x + deltaX.roundToInt())
                            runCatching {
                                windowManager.updateViewLayout(this, currentParams)
                            }
                        },
                        onDragEnd = {
                            val currentX = barParams?.x ?: 0
                            lifecycleScope.launch {
                                prefsRepo.setOverlayOffsetX(currentX)
                            }
                        }
                    )
                }
            }
        }

        runCatching {
            windowManager.addView(composeView, params)
            barView = composeView
            barParams = params
        }
    }

    private fun removeChocolateBar() {
        val view = barView ?: return
        runCatching { windowManager.removeView(view) }
        barView = null
        barParams = null
    }

    private fun toggleQuickMenu() {
        if (quickMenuView != null) {
            removeQuickMenu()
        } else {
            showQuickMenu()
        }
    }

    private fun showQuickMenu() {
        if (quickMenuView != null || !Settings.canDrawOverlays(applicationContext)) return

        val params = WindowManager.LayoutParams(
            dpToPx(260),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = barParams?.x ?: 0
            y = dpToPx(64)
        }

        val menuCompose = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@OverlayForegroundService)
            setViewTreeViewModelStoreOwner(this@OverlayForegroundService)
            setViewTreeSavedStateRegistryOwner(this@OverlayForegroundService)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                val prefs by prefsRepo.preferences.collectAsState(initial = GuardianPreferences())
                MaterialTheme {
                    OverlayQuickMenu(
                        callScreeningEnabled = prefs.callScreeningEnabled,
                        onToggleCallScreening = { enabled ->
                            lifecycleScope.launch {
                                prefsRepo.setCallScreeningEnabled(enabled)
                            }
                        },
                        onOpenScanner = {
                            removeQuickMenu()
                            openMainApp("scanner")
                        },
                        onOpenSettings = {
                            removeQuickMenu()
                            openMainApp("settings")
                        },
                        onDismiss = { removeQuickMenu() }
                    )
                }
            }
        }

        runCatching {
            windowManager.addView(menuCompose, params)
            quickMenuView = menuCompose
        }
    }

    private fun removeQuickMenu() {
        val view = quickMenuView ?: return
        runCatching { windowManager.removeView(view) }
        quickMenuView = null
    }

    private fun openMainApp(destination: String) {
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_DESTINATION, destination)
        }
        startActivity(intent)
    }

    private fun clampOffsetX(rawX: Int): Int {
        val displayWidth = resources.displayMetrics.widthPixels
        val barWidthPx = dpToPx(BAR_WIDTH_DP)
        val maxOffset = ((displayWidth - barWidthPx) / 2).coerceAtLeast(0)
        return rawX.coerceIn(-maxOffset, maxOffset)
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).roundToInt()
    }

    companion object {
        private const val BAR_WIDTH_DP = 240
        private const val BAR_HEIGHT_DP = 48
        const val ACTION_START = "com.myphone.guardian.action.START_OVERLAY"
        const val ACTION_STOP = "com.myphone.guardian.action.STOP_OVERLAY"

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, OverlayForegroundService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, OverlayForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}

@Composable
private fun ChocolateBarOverlay(
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onMenuClick: () -> Unit,
    onHorizontalDrag: (Float) -> Unit,
    onDragEnd: () -> Unit
) {
    val barShape = RoundedCornerShape(16.dp)
    val chocolateBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF5D4037),
            Color(0xFF795548),
            Color(0xFF8D6E63)
        )
    )
    val glossyHighlightBrush = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.34f),
            Color.White.copy(alpha = 0.08f),
            Color.Transparent
        )
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .shadow(elevation = 8.dp, shape = barShape, clip = false)
            .clip(barShape)
            .background(chocolateBrush)
            .border(
                width = 0.8.dp,
                color = Color(0xFFD7CCC8).copy(alpha = 0.45f),
                shape = barShape
            )
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onLongPress = { onLongPress() }
                )
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        onHorizontalDrag(dragAmount)
                    }
                )
            }
    ) {
        // Soft glossy highlight strip along top to mimic real chocolate sheen
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .padding(horizontal = 10.dp, vertical = 3.dp)
                .clip(RoundedCornerShape(50))
                .background(glossyHighlightBrush)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFFF8E1).copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = stringResource(R.string.app_name),
                        tint = Color(0xFFFFE0B2),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    color = Color(0xFFFFF8E1),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.3.sp
                )
            }

            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onMenuClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = stringResource(R.string.overlay_quick_menu_title),
                    tint = Color(0xFFFFE0B2),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun OverlayQuickMenu(
    callScreeningEnabled: Boolean,
    onToggleCallScreening: (Boolean) -> Unit,
    onOpenScanner: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF3E2723),
        contentColor = Color(0xFFFFF8E1),
        tonalElevation = 8.dp,
        shadowElevation = 12.dp,
        modifier = Modifier.border(
            width = 1.dp,
            color = Color(0xFF8D6E63),
            shape = RoundedCornerShape(16.dp)
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.overlay_quick_menu_title),
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = Color(0xFFFFE0B2)
                )
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.close),
                    tint = Color(0xFFD7CCC8),
                    modifier = Modifier
                        .size(20.dp)
                        .clickable(onClick = onDismiss)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = Color(0xFF6D4C41))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CallEnd,
                        contentDescription = null,
                        tint = Color(0xFFA5D6A7),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.block_unknown_numbers),
                        fontSize = 13.sp,
                        color = Color(0xFFFFF8E1)
                    )
                }
                Switch(
                    checked = callScreeningEnabled,
                    onCheckedChange = onToggleCallScreening
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenScanner)
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Radar,
                    contentDescription = null,
                    tint = Color(0xFFFFCC80),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.overlay_menu_open_scanner),
                    fontSize = 13.sp,
                    color = Color(0xFFFFF8E1)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenSettings)
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = null,
                    tint = Color(0xFFBCAAA4),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.settings_title),
                    fontSize = 13.sp,
                    color = Color(0xFFFFF8E1)
                )
            }
        }
    }
}
