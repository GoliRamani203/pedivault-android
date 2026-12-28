package com.example.ui.share

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ActiveParentShare
import com.example.model.ChildProfile
import com.example.model.ShareCategory
import com.example.model.ShareDuration
import com.example.model.ShareMode
import com.example.security.QrCodeGenerator
import com.example.security.ShareSecurity
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.OnCoralContainer
import com.example.ui.theme.OnVerifiedGreenContainer
import com.example.ui.theme.VerifiedGreenContainer
import com.example.ui.theme.WarningAmberContainer
import com.example.ui.theme.OnWarningAmberContainer
import com.example.viewmodel.ShareUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ParentShareSection(
    children: List<ChildProfile>,
    uiState: ShareUiState,
    onSelectChild: (String) -> Unit,
    onToggleCategory: (ShareCategory) -> Unit,
    onSelectDuration: (ShareDuration) -> Unit,
    onSelectMode: (ShareMode) -> Unit,
    onStartSession: () -> Unit,
    onRotateQrNow: () -> Unit,
    onRevokeSession: () -> Unit,
    onStartNewSession: () -> Unit,
) {
    val active = uiState.activeSession

    if (active != null) {
        ActiveParentShareCard(
            session = active,
            remainingSeconds = uiState.remainingSeconds,
            secondsUntilRotation = uiState.secondsUntilRotation,
            isExpired = uiState.isSessionExpired,
            isBusy = uiState.isBusy,
            infoMessage = uiState.infoMessage,
            errorMessage = uiState.errorMessage,
            onRotateQrNow = onRotateQrNow,
            onRevoke = onRevokeSession,
            onStartNew = onStartNewSession,
        )
        return
    }

    if (children.isEmpty()) {
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.QrCode2,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp),
                )
                Text(
                    text = "Add a child profile to share",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Create at least one child profile in the Children tab before generating a temporary QR code or one-time access code.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }

    // Independent Mode Selector: QR Code vs One-Time Code (separate standalone flows)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Choose sharing mode",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("share_mode_selector"),
        ) {
            ShareMode.entries.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = uiState.selectedMode == mode,
                    onClick = { onSelectMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = ShareMode.entries.size),
                    icon = {
                        SegmentedButtonDefaults.Icon(active = uiState.selectedMode == mode) {
                            Icon(
                                imageVector = if (mode == ShareMode.QR) Icons.Outlined.QrCode2 else Icons.Outlined.Key,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    },
                    modifier = Modifier.testTag(if (mode == ShareMode.QR) "share_mode_qr" else "share_mode_otp"),
                ) {
                    Text(mode.label)
                }
            }
        }
        Text(
            text = uiState.selectedMode.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    // Shared Setup Controls Card
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. Select Child Profile
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "1. Select child profile",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    children.forEach { child ->
                        FilterChip(
                            selected = uiState.selectedChildId == child.id,
                            onClick = { onSelectChild(child.id) },
                            label = { Text(child.fullName) },
                            leadingIcon = if (uiState.selectedChildId == child.id) {
                                { Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            modifier = Modifier.testTag("share_child_chip"),
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 2. Choose Medical Records / Categories
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "2. Choose records to share (${uiState.selectedCategories.size} selected)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Unselected fields are never included in the shared session.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ShareCategory.entries.forEach { category ->
                        FilterChip(
                            selected = category in uiState.selectedCategories,
                            onClick = { onToggleCategory(category) },
                            label = { Text(category.displayLabel) },
                            modifier = Modifier.testTag("share_category_${category.name.lowercase()}"),
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 3. Access Duration
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "3. Access duration",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("share_duration_selector"),
                ) {
                    ShareDuration.entries.forEachIndexed { index, duration ->
                        SegmentedButton(
                            selected = uiState.selectedDuration == duration,
                            onClick = { onSelectDuration(duration) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = ShareDuration.entries.size,
                            ),
                            modifier = Modifier.testTag("share_duration_${duration.minutes}m"),
                        ) {
                            Text(duration.label)
                        }
                    }
                }
            }

            if (uiState.errorMessage != null) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = uiState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            Button(
                onClick = onStartSession,
                enabled = !uiState.isBusy,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("generate_share_button"),
            ) {
                if (uiState.isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Creating secure session...")
                } else {
                    Icon(
                        imageVector = if (uiState.selectedMode == ShareMode.QR) {
                            Icons.Outlined.QrCode2
                        } else {
                            Icons.Outlined.Key
                        },
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (uiState.selectedMode == ShareMode.QR) {
                            "Generate QR Code (${uiState.selectedDuration.label})"
                        } else {
                            "Generate One-Time Code (${uiState.selectedDuration.label})"
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveParentShareCard(
    session: ActiveParentShare,
    remainingSeconds: Long,
    secondsUntilRotation: Long,
    isExpired: Boolean,
    isBusy: Boolean,
    infoMessage: String?,
    errorMessage: String?,
    onRotateQrNow: () -> Unit,
    onRevoke: () -> Unit,
    onStartNew: () -> Unit,
) {
    val context = LocalContext.current
    val isEnded = session.revoked || isExpired

    val qrBitmap = remember(session.sessionId, session.qrToken) {
        if (session.mode == ShareMode.QR && !session.qrToken.isNullOrBlank() && !isEnded) {
            val payload = ShareSecurity.buildQrPayload(session.sessionId, session.qrToken)
            QrCodeGenerator.generateQrBitmap(payload = payload, sizePx = 680)
        } else {
            null
        }
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(
            1.5.dp,
            if (isEnded) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("active_share_session_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Status Pill + Live Countdown Timer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = when {
                        session.revoked -> CoralContainer
                        isExpired -> WarningAmberContainer
                        else -> VerifiedGreenContainer
                    },
                ) {
                    Text(
                        text = when {
                            session.revoked -> "Revoked"
                            isExpired -> "Expired"
                            else -> if (session.mode == ShareMode.QR) "QR Active" else "OTP Active"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            session.revoked -> OnCoralContainer
                            isExpired -> OnWarningAmberContainer
                            else -> OnVerifiedGreenContainer
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }

                if (!isEnded) {
                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                                .testTag("live_countdown_timer"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Timer,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = ShareSecurity.formatCountdown(remainingSeconds),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            Text(
                text = "Sharing ${session.childDisplayName}",
                style = MaterialTheme.typography.titleMedium,
            )

            // Scoped Categories Tags
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                session.selectedCategories.forEach { cat ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = cat.displayLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            if (isEnded) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (session.revoked) Icons.Outlined.Block else Icons.Outlined.Timer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(32.dp),
                        )
                        Text(
                            text = if (session.revoked) {
                                "Access revoked. This code can no longer be used."
                            } else {
                                "This sharing session has expired."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else if (session.mode == ShareMode.QR) {
                // Mode 1: Scannable QR Code (opaque session reference only)
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = Color.White,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.padding(4.dp),
                ) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Scannable sharing QR code",
                            modifier = Modifier
                                .size(230.dp)
                                .padding(12.dp)
                                .testTag("active_qr_bitmap"),
                        )
                    } else {
                        Box(
                            modifier = Modifier.size(230.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }

                // Auto-rotation indicator
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Autorenew,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (session.duration == ShareDuration.HOUR_1) {
                                    "Auto-rotates in ${ShareSecurity.formatCountdown(secondsUntilRotation)}"
                                } else {
                                    "Auto-rotates every 30 min"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(
                            onClick = onRotateQrNow,
                            enabled = !isBusy,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("rotate_qr_now_button"),
                        ) {
                            Text("Refresh", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Contains only a temporary session reference — never raw medical records.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                // Mode 2: Parent Reference ID + 6-digit OTP
                val formattedOtp = session.otpCode?.let { ShareSecurity.formatOtpDisplay(it) } ?: "------"
                val refId = session.shareRefId.orEmpty()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            shape = MaterialTheme.shapes.medium,
                        )
                        .padding(vertical = 22.dp, horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "One-Time Access Code",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = formattedOtp,
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontFamily = MaterialTheme.typography.labelSmall.fontFamily,
                                letterSpacing = 4.sp,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("active_otp_code"),
                        )
                        if (refId.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(100.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "Ref: $refId",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.testTag("active_share_ref_id"),
                                    )
                                }
                            }
                        }
                        Text(
                            text = "Share Ref ID (or your registered email/phone) + 6-digit OTP",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "Max 5 verification attempts • Valid ${session.duration.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (refId.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Share Reference ID", refId))
                                Toast.makeText(context, "Reference ID copied", Toast.LENGTH_SHORT).show()
                            },
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("copy_share_ref_button"),
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Ref ID")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            session.otpCode?.let { code ->
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Access Code", code))
                                Toast.makeText(context, "One-time code copied", Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("copy_otp_button"),
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy OTP")
                    }
                }
            }

            if (infoMessage != null) {
                Text(
                    text = infoMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                )
            }
            if (errorMessage != null) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }

            // Revoke Access or Start New Session Button
            if (!isEnded) {
                Button(
                    onClick = onRevoke,
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("revoke_access_button"),
                ) {
                    Icon(Icons.Outlined.Block, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Revoke Access")
                }
            } else {
                Button(
                    onClick = onStartNew,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("new_share_session_button"),
                ) {
                    Text("Create New Share Session")
                }
            }
        }
    }
}
