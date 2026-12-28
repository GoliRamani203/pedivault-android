package com.example.ui.share

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Bloodtype
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContactPhone
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.DoctorAccessError
import com.example.model.ScopedDoctorView
import com.example.model.ShareCategory
import com.example.model.ShareMode
import com.example.security.ShareSecurity
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.CoralTertiary
import com.example.ui.theme.OnCoralContainer
import com.example.ui.theme.OnVerifiedGreenContainer
import com.example.ui.theme.VerifiedGreenContainer
import com.example.viewmodel.DoctorEntryMode
import com.example.viewmodel.ShareUiState

@Composable
fun DoctorShareSection(
    uiState: ShareUiState,
    onSelectEntryMode: (DoctorEntryMode) -> Unit,
    onQrScanned: (String) -> Unit,
    onParentReferenceChange: (String) -> Unit,
    onOtpInputChange: (String) -> Unit,
    onVerifyOtp: () -> Unit,
    onCloseView: () -> Unit,
    onAskAi: () -> Unit,
) {
    val doctorView = uiState.activeDoctorView
    if (doctorView != null) {
        ScopedReadOnlyRecordCard(
            view = doctorView,
            remainingSeconds = uiState.doctorRemainingSeconds,
            onClose = onCloseView,
            onAskAi = onAskAi,
        )
        return
    }

    // Two independent entry paths: Scan QR OR Enter OTP
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Clinician / Viewer access",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("doctor_entry_mode_selector"),
        ) {
            DoctorEntryMode.entries.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = uiState.doctorEntryMode == mode,
                    onClick = { onSelectEntryMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = DoctorEntryMode.entries.size),
                    icon = {
                        SegmentedButtonDefaults.Icon(active = uiState.doctorEntryMode == mode) {
                            Icon(
                                imageVector = if (mode == DoctorEntryMode.SCAN_QR) {
                                    Icons.Outlined.QrCodeScanner
                                } else {
                                    Icons.Outlined.Key
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    },
                    modifier = Modifier.testTag(
                        if (mode == DoctorEntryMode.SCAN_QR) "doctor_mode_scan_qr" else "doctor_mode_enter_otp"
                    ),
                ) {
                    Text(mode.label)
                }
            }
        }
    }

    uiState.doctorError?.let { error ->
        DoctorErrorBanner(error = error)
    }

    when (uiState.doctorEntryMode) {
        DoctorEntryMode.SCAN_QR -> {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Align the parent's PediVault QR code inside the frame",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    QrCameraScannerView(
                        isScanningPaused = uiState.isVerifying,
                        onQrScanned = onQrScanned,
                        onSwitchToOtp = { onSelectEntryMode(DoctorEntryMode.ENTER_OTP) },
                    )
                    if (uiState.isVerifying) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Verifying session...", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        DoctorEntryMode.ENTER_OTP -> {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Unlock with Parent Reference + OTP",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = if (uiState.isLockedOut) CoralContainer else MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = if (uiState.isLockedOut) {
                                    "Locked ${uiState.lockoutRemainingSeconds}s"
                                } else {
                                    "${uiState.remainingAttempts} left"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.isLockedOut) OnCoralContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Text(
                        text = "Enter the parent's registered phone number, email, or short share reference ID along with their 6-digit OTP.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    OutlinedTextField(
                        value = uiState.parentReferenceInput,
                        onValueChange = onParentReferenceChange,
                        enabled = !uiState.isLockedOut && !uiState.isVerifying,
                        singleLine = true,
                        label = { Text(stringResource(R.string.doctor_parent_ref_label)) },
                        placeholder = { Text(stringResource(R.string.doctor_parent_ref_hint)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Badge,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("doctor_parent_reference_input"),
                    )

                    OutlinedTextField(
                        value = uiState.otpInput,
                        onValueChange = onOtpInputChange,
                        enabled = !uiState.isLockedOut && !uiState.isVerifying,
                        singleLine = true,
                        label = { Text(stringResource(R.string.doctor_otp_label)) },
                        placeholder = { Text("000000") },
                        textStyle = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = MaterialTheme.typography.labelSmall.fontFamily,
                            letterSpacing = 6.sp,
                            textAlign = TextAlign.Center,
                        ),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("doctor_otp_input"),
                    )

                    Button(
                        onClick = onVerifyOtp,
                        enabled = !uiState.isVerifying &&
                            !uiState.isLockedOut &&
                            uiState.parentReferenceInput.isNotBlank() &&
                            uiState.otpInput.length == 6,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("doctor_verify_otp_button"),
                    ) {
                        if (uiState.isVerifying) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Verifying...")
                        } else {
                            Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.doctor_verify_unlock))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DoctorErrorBanner(error: DoctorAccessError) {
    val message = when (error) {
        is DoctorAccessError.InvalidInput -> error.message
        is DoctorAccessError.NotFoundOrExpired -> error.message
        is DoctorAccessError.Revoked -> error.message
        is DoctorAccessError.RotatedToken -> error.message
        is DoctorAccessError.LockedOut -> error.message
        is DoctorAccessError.NetworkError -> error.message
    }
    val icon = when (error) {
        is DoctorAccessError.Revoked -> Icons.Outlined.Block
        is DoctorAccessError.NotFoundOrExpired, is DoctorAccessError.RotatedToken -> Icons.Outlined.Timer
        else -> Icons.Outlined.WarningAmber
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("doctor_error_banner"),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScopedReadOnlyRecordCard(
    view: ScopedDoctorView,
    remainingSeconds: Long,
    onClose: () -> Unit,
    onAskAi: () -> Unit,
) {
    val patientLabel = view.fields["patientLabel"] ?: "Shared Patient"

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("doctor_scoped_view_card"),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = VerifiedGreenContainer,
                ) {
                    Text(
                        text = "Read-Only • ${if (view.accessMode == ShareMode.QR) "QR" else "OTP"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = OnVerifiedGreenContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }

                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                            .testTag("doctor_remaining_timer"),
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = patientLabel,
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        text = "Only parent-selected records (${view.selectedRecordIds.size}) are visible.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = onAskAi,
                    shape = RoundedCornerShape(100.dp),
                    modifier = Modifier.testTag("doctor_ask_ai_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.ai_ask_ai),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                view.categories.forEach { cat ->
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

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Render strictly ONLY fields permitted in view.categories
            if (ShareCategory.PROFILE in view.categories && view.fields.containsKey("dateOfBirth")) {
                ScopedFieldRow(
                    icon = Icons.Outlined.Person,
                    label = "Date of Birth",
                    value = view.fields["dateOfBirth"].orEmpty(),
                )
            }
            if (ShareCategory.BLOOD_GROUP in view.categories && view.fields.containsKey("bloodGroup")) {
                ScopedFieldRow(
                    icon = Icons.Outlined.Bloodtype,
                    label = "Blood Group",
                    value = view.fields["bloodGroup"].orEmpty(),
                )
            }
            if (ShareCategory.ALLERGIES in view.categories && view.fields.containsKey("allergies")) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = CoralContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = CoralTertiary,
                            modifier = Modifier.size(18.dp),
                        )
                        Column {
                            Text(
                                text = "Allergies",
                                style = MaterialTheme.typography.labelMedium,
                                color = OnCoralContainer,
                            )
                            Text(
                                text = view.fields["allergies"].orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = OnCoralContainer,
                            )
                        }
                    }
                }
            }
            if (ShareCategory.EMERGENCY_CONTACT in view.categories && view.fields.containsKey("emergencyContactName")) {
                ScopedFieldRow(
                    icon = Icons.Outlined.ContactPhone,
                    label = "Emergency Contact",
                    value = "${view.fields["emergencyContactName"].orEmpty()} • ${view.fields["emergencyContactPhone"].orEmpty()}",
                )
            }
            if (ShareCategory.NOTES in view.categories && view.fields.containsKey("notes")) {
                ScopedFieldRow(
                    icon = Icons.Outlined.Description,
                    label = "Pediatric Notes",
                    value = view.fields["notes"].orEmpty(),
                )
            }
            if (ShareCategory.IMMUNIZATIONS in view.categories && view.fields.containsKey("immunizationsStatus")) {
                ScopedFieldRow(
                    icon = Icons.Outlined.Description,
                    label = "Immunizations",
                    value = view.fields["immunizationsStatus"].orEmpty(),
                )
            }
            if (ShareCategory.PRESCRIPTIONS in view.categories && view.fields.containsKey("prescriptionsStatus")) {
                ScopedFieldRow(
                    icon = Icons.Outlined.Description,
                    label = "Prescriptions",
                    value = view.fields["prescriptionsStatus"].orEmpty(),
                )
            }
            if (ShareCategory.LAB_REPORTS in view.categories && view.fields.containsKey("labReportsStatus")) {
                ScopedFieldRow(
                    icon = Icons.Outlined.Description,
                    label = "Lab Reports",
                    value = view.fields["labReportsStatus"].orEmpty(),
                )
            }

            OutlinedButton(
                onClick = onClose,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("close_doctor_view_button"),
            ) {
                Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Close Read-Only View")
            }
        }
    }
}

@Composable
private fun ScopedFieldRow(
    icon: ImageVector,
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
