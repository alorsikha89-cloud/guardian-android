package com.myphone.guardian.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myphone.guardian.R
import com.myphone.guardian.data.model.RiskLevel
import com.myphone.guardian.data.model.RiskyPermissionFlag
import com.myphone.guardian.ui.AiExplanationState
import com.myphone.guardian.ui.theme.RiskCriticalBg
import com.myphone.guardian.ui.theme.RiskCriticalRed
import com.myphone.guardian.ui.theme.RiskHighBg
import com.myphone.guardian.ui.theme.RiskHighOrange
import com.myphone.guardian.ui.theme.RiskLowBg
import com.myphone.guardian.ui.theme.RiskLowGreen
import com.myphone.guardian.ui.theme.RiskMediumAmber
import com.myphone.guardian.ui.theme.RiskMediumBg
import java.text.DateFormat
import java.util.Date

@Composable
fun AppIconImage(
    drawable: Drawable?,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val imageBitmap = remember(drawable) {
        drawable?.let { d ->
            val bitmap = if (d is BitmapDrawable && d.bitmap != null) {
                d.bitmap
            } else {
                val width = d.intrinsicWidth.takeIf { it > 0 } ?: 96
                val height = d.intrinsicHeight.takeIf { it > 0 } ?: 96
                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bmp ->
                    val canvas = Canvas(bmp)
                    d.setBounds(0, 0, canvas.width, canvas.height)
                    d.draw(canvas)
                }
            }
            bitmap.asImageBitmap()
        }
    }

    if (imageBitmap != null) {
        Image(
            bitmap = imageBitmap,
            contentDescription = contentDescription,
            modifier = modifier.clip(RoundedCornerShape(10.dp))
        )
    } else {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
fun RiskLevelBadge(riskLevel: RiskLevel, modifier: Modifier = Modifier) {
    val (bgColor, fgColor, label) = when (riskLevel) {
        RiskLevel.CRITICAL -> Triple(RiskCriticalBg, RiskCriticalRed, "CRITICAL")
        RiskLevel.HIGH -> Triple(RiskHighBg, RiskHighOrange, "HIGH")
        RiskLevel.MEDIUM -> Triple(RiskMediumBg, RiskMediumAmber, "MEDIUM")
        RiskLevel.LOW -> Triple(RiskLowBg, RiskLowGreen, "LOW")
    }

    Surface(
        color = bgColor,
        contentColor = fgColor,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (riskLevel == RiskLevel.CRITICAL) {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun RiskyPermissionChip(flag: RiskyPermissionFlag, modifier: Modifier = Modifier) {
    val label = when (flag) {
        RiskyPermissionFlag.ACCESSIBILITY_ENABLED -> stringResource(R.string.perm_chip_accessibility)
        RiskyPermissionFlag.SYSTEM_ALERT_WINDOW -> stringResource(R.string.perm_chip_overlay)
        RiskyPermissionFlag.READ_SMS -> stringResource(R.string.perm_chip_read_sms)
        RiskyPermissionFlag.READ_CALL_LOG -> stringResource(R.string.perm_chip_read_call_log)
        RiskyPermissionFlag.READ_CONTACTS -> stringResource(R.string.perm_chip_read_contacts)
    }

    Surface(
        color = RiskCriticalBg,
        contentColor = RiskCriticalRed,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiExplanationBottomSheet(
    state: AiExplanationState,
    onDismiss: () -> Unit
) {
    if (state is AiExplanationState.Idle) return

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                val subject = when (state) {
                    is AiExplanationState.Loading -> state.subjectName
                    is AiExplanationState.Success -> state.subjectName
                    is AiExplanationState.Error -> state.subjectName
                    AiExplanationState.Idle -> ""
                }
                Text(
                    text = stringResource(R.string.ai_sheet_title, subject),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            when (state) {
                is AiExplanationState.Loading -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(text = stringResource(R.string.ai_loading))
                    }
                }
                is AiExplanationState.Success -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.text,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                is AiExplanationState.Error -> {
                    Surface(
                        color = RiskCriticalBg,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.message,
                            color = RiskCriticalRed,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                AiExplanationState.Idle -> Unit
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
fun RationaleDialog(
    title: String,
    message: String,
    confirmText: String,
    dismissText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text(text = title, fontWeight = FontWeight.Bold) },
        text = { Text(text = message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = confirmText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = dismissText)
            }
        }
    )
}

fun formatTimestamp(millis: Long): String {
    return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        .format(Date(millis))
}
