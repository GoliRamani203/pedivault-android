package com.example.ui.share

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.ChildProfile
import com.example.model.UserRole
import com.example.viewmodel.ShareViewModel

@Composable
fun ShareTabScreen(
    shareViewModel: ShareViewModel,
    children: List<ChildProfile>,
    userRole: UserRole,
    onAskAiFromDoctorView: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by shareViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(children) {
        shareViewModel.ensureDefaultChild(children)
    }

    val showingDoctorView = userRole == UserRole.VIEWER || uiState.isDoctorViewSelected

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (showingDoctorView) "Doctor Access" else stringResource(R.string.share_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = if (showingDoctorView) {
                            "Scan a QR code or enter Parent Reference + OTP for read-only access."
                        } else {
                            "Share selected records via independent QR Code or One-Time Code."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Parents can switch to Doctor View to scan/redeem a code directly without changing accounts.
                if (userRole == UserRole.PARENT) {
                    FilterChip(
                        selected = uiState.isDoctorViewSelected,
                        onClick = { shareViewModel.setDoctorViewVisible(!uiState.isDoctorViewSelected) },
                        label = { Text(if (uiState.isDoctorViewSelected) "Parent Mode" else "Doctor View") },
                        modifier = Modifier.testTag("toggle_doctor_view_chip"),
                    )
                }
            }

            if (showingDoctorView) {
                DoctorShareSection(
                    uiState = uiState,
                    onSelectEntryMode = shareViewModel::selectDoctorEntryMode,
                    onQrScanned = shareViewModel::verifyScannedQr,
                    onParentReferenceChange = shareViewModel::updateParentReferenceInput,
                    onOtpInputChange = shareViewModel::updateOtpInput,
                    onVerifyOtp = shareViewModel::verifyEnteredOtp,
                    onCloseView = shareViewModel::closeDoctorView,
                    onAskAi = onAskAiFromDoctorView,
                )
            } else {
                ParentShareSection(
                    children = children,
                    uiState = uiState,
                    onSelectChild = shareViewModel::selectChild,
                    onToggleCategory = shareViewModel::toggleCategory,
                    onSelectDuration = shareViewModel::selectDuration,
                    onSelectMode = shareViewModel::selectMode,
                    onStartSession = { shareViewModel.startShareSession(children) },
                    onRotateQrNow = shareViewModel::rotateQrNow,
                    onRevokeSession = shareViewModel::revokeActiveSession,
                    onStartNewSession = shareViewModel::dismissFinishedSession,
                )
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}
