package com.myphone.guardian.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.myphone.guardian.R
import com.myphone.guardian.data.preferences.GuardianPreferences

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    preferences: GuardianPreferences,
    savedApiKey: String,
    hasApiKey: Boolean,
    isIgnoringBatteryOptimizations: Boolean,
    onBack: () -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onToggleCallScreening: (Boolean) -> Unit,
    onTogglePhishingDetection: (Boolean) -> Unit,
    onToggleSensitiveOverlay: (Boolean) -> Unit,
    onLanguageChange: (String) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onRequestBatteryOptimizationExemption: () -> Unit
) {
    var apiKeyInput by remember(savedApiKey) { mutableStateOf(savedApiKey) }
    var showApiKey by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Protection Toggles
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SettingSwitchRow(
                            title = stringResource(R.string.setting_overlay_bar),
                            subtitle = stringResource(R.string.setting_overlay_bar_desc),
                            checked = preferences.overlayEnabled,
                            onCheckedChange = onToggleOverlay
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        SettingSwitchRow(
                            title = stringResource(R.string.block_unknown_numbers),
                            subtitle = stringResource(R.string.call_screening_subtitle),
                            checked = preferences.callScreeningEnabled,
                            onCheckedChange = onToggleCallScreening
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        SettingSwitchRow(
                            title = stringResource(R.string.phishing_monitor_title),
                            subtitle = stringResource(R.string.phishing_monitor_desc),
                            checked = preferences.phishingDetectionEnabled,
                            onCheckedChange = onTogglePhishingDetection
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        SettingSwitchRow(
                            title = stringResource(R.string.sensitive_overlay_title),
                            subtitle = stringResource(R.string.sensitive_overlay_desc),
                            checked = preferences.sensitiveOverlayProtectionEnabled,
                            onCheckedChange = onToggleSensitiveOverlay
                        )
                    }
                }
            }

            // Language Toggle
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.setting_language),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilterChip(
                                selected = preferences.languageCode == "bn",
                                onClick = { onLanguageChange("bn") },
                                label = { Text(text = "বাংলা") }
                            )
                            FilterChip(
                                selected = preferences.languageCode == "en",
                                onClick = { onLanguageChange("en") },
                                label = { Text(text = "English") }
                            )
                        }
                    }
                }
            }

            // Gemini API Key (EncryptedSharedPreferences)
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.setting_gemini_key_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.setting_gemini_key_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = apiKeyInput,
                            onValueChange = { apiKeyInput = it },
                            label = { Text(stringResource(R.string.setting_gemini_key_hint)) },
                            singleLine = true,
                            visualTransformation = if (showApiKey) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = { showApiKey = !showApiKey }) {
                                    Icon(
                                        imageVector = if (showApiKey) {
                                            Icons.Rounded.VisibilityOff
                                        } else {
                                            Icons.Rounded.Visibility
                                        },
                                        contentDescription = null
                                    )
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onSaveApiKey(apiKeyInput) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(text = stringResource(R.string.save))
                            }
                            if (hasApiKey) {
                                OutlinedButton(
                                    onClick = {
                                        apiKeyInput = ""
                                        onClearApiKey()
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(text = stringResource(R.string.clear))
                                }
                            }
                        }
                    }
                }
            }

            // Battery Optimization Exemption
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.battery_opt_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (isIgnoringBatteryOptimizations) {
                                stringResource(R.string.battery_opt_exempted)
                            } else {
                                stringResource(R.string.battery_opt_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!isIgnoringBatteryOptimizations) {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = onRequestBatteryOptimizationExemption,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(text = stringResource(R.string.battery_opt_button))
                            }
                        }
                    }
                }
            }

            // About & Permissions Explanation Section
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.about_permissions_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        PermissionExplanationItem(
                            name = "SYSTEM_ALERT_WINDOW",
                            desc = stringResource(R.string.about_perm_overlay)
                        )
                        PermissionExplanationItem(
                            name = "QUERY_ALL_PACKAGES & BIND_ACCESSIBILITY_SERVICE",
                            desc = stringResource(R.string.about_perm_scanner)
                        )
                        PermissionExplanationItem(
                            name = "ROLE_CALL_SCREENING & READ_CONTACTS",
                            desc = stringResource(R.string.about_perm_calls)
                        )
                        PermissionExplanationItem(
                            name = "FOREGROUND_SERVICE & POST_NOTIFICATIONS",
                            desc = stringResource(R.string.about_perm_foreground)
                        )
                        PermissionExplanationItem(
                            name = "HIDE_OVERLAY_WINDOWS",
                            desc = stringResource(R.string.about_perm_hide_overlay)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PermissionExplanationItem(name: String, desc: String) {
    Column {
        Text(
            text = name,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = desc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
