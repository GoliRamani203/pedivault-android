package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DoctorSessionStatus
import com.example.data.DoctorVerifyResult
import com.example.data.ShareRepository
import com.example.model.ActiveParentShare
import com.example.model.ChildProfile
import com.example.model.DoctorAccessError
import com.example.model.ScopedDoctorView
import com.example.model.ShareCategory
import com.example.model.ShareDuration
import com.example.model.ShareMode
import com.example.security.ShareSecurity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class DoctorEntryMode(val label: String) {
    SCAN_QR("Scan QR"),
    ENTER_OTP("Enter OTP"),
}

data class ShareUiState(
    // Shared setup controls
    val selectedChildId: String? = null,
    val selectedCategories: Set<ShareCategory> = ShareCategory.defaultSelection,
    val selectedDuration: ShareDuration = ShareDuration.MIN_30,
    val selectedMode: ShareMode = ShareMode.QR,
    // Parent active session
    val activeSession: ActiveParentShare? = null,
    val remainingSeconds: Long = 0L,
    val secondsUntilRotation: Long = 0L,
    val isSessionExpired: Boolean = false,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    // Doctor / Viewer state
    val isDoctorViewSelected: Boolean = false,
    val doctorEntryMode: DoctorEntryMode = DoctorEntryMode.SCAN_QR,
    val parentReferenceInput: String = "",
    val otpInput: String = "",
    val isVerifying: Boolean = false,
    val doctorError: DoctorAccessError? = null,
    val localFailedAttempts: Int = 0,
    val localLockoutUntilMillis: Long = 0L,
    val lockoutRemainingSeconds: Long = 0L,
    val activeDoctorView: ScopedDoctorView? = null,
    val doctorRemainingSeconds: Long = 0L,
    val doctorSessionEndReason: String? = null,
) {
    val isLockedOut: Boolean
        get() = lockoutRemainingSeconds > 0L

    val remainingAttempts: Int
        get() = (ShareSecurity.MAX_OTP_ATTEMPTS - localFailedAttempts).coerceAtLeast(0)
}

class ShareViewModel(
    private val shareRepository: ShareRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ShareUiState())
    val uiState: StateFlow<ShareUiState> = _uiState.asStateFlow()

    private var parentTimerJob: Job? = null
    private var doctorTimerJob: Job? = null
    private var doctorStatusJob: Job? = null
    private var lockoutTimerJob: Job? = null
    private var isRotating = false

    fun ensureDefaultChild(children: List<ChildProfile>) {
        if (children.isEmpty()) return
        val current = _uiState.value.selectedChildId
        if (current == null || children.none { it.id == current }) {
            _uiState.update { it.copy(selectedChildId = children.first().id) }
        }
    }

    fun selectChild(childId: String) {
        _uiState.update { it.copy(selectedChildId = childId, errorMessage = null) }
    }

    fun toggleCategory(category: ShareCategory) {
        _uiState.update { state ->
            val updated = if (category in state.selectedCategories) {
                if (state.selectedCategories.size > 1) {
                    state.selectedCategories - category
                } else {
                    state.selectedCategories
                }
            } else {
                state.selectedCategories + category
            }
            state.copy(selectedCategories = updated, errorMessage = null)
        }
    }

    fun selectDuration(duration: ShareDuration) {
        _uiState.update { it.copy(selectedDuration = duration, errorMessage = null) }
    }

    fun selectMode(mode: ShareMode) {
        _uiState.update { it.copy(selectedMode = mode, errorMessage = null, infoMessage = null) }
    }

    fun setDoctorViewVisible(visible: Boolean) {
        _uiState.update { it.copy(isDoctorViewSelected = visible, doctorError = null) }
    }

    fun selectDoctorEntryMode(mode: DoctorEntryMode) {
        _uiState.update { it.copy(doctorEntryMode = mode, doctorError = null) }
    }

    fun updateParentReferenceInput(raw: String) {
        val clean = ShareSecurity.sanitizeParentReferenceInput(raw)
        _uiState.update { it.copy(parentReferenceInput = clean, doctorError = null) }
    }

    fun updateOtpInput(raw: String) {
        val clean = ShareSecurity.sanitizeOtpInput(raw)
        _uiState.update { it.copy(otpInput = clean, doctorError = null) }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    fun startShareSession(children: List<ChildProfile>) {
        val state = _uiState.value
        val child = children.firstOrNull { it.id == state.selectedChildId } ?: children.firstOrNull()
        if (child == null) {
            _uiState.update { it.copy(errorMessage = "Add a child profile first before sharing.") }
            return
        }
        if (state.selectedCategories.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Select at least one record category to share.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, infoMessage = null) }
            val result = when (state.selectedMode) {
                ShareMode.QR -> shareRepository.createQrSession(
                    child = child,
                    categories = state.selectedCategories,
                    duration = state.selectedDuration,
                )
                ShareMode.OTP -> shareRepository.createOtpSession(
                    child = child,
                    categories = state.selectedCategories,
                    duration = state.selectedDuration,
                )
            }
            result.fold(
                onSuccess = { session ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            activeSession = session,
                            isSessionExpired = false,
                            infoMessage = if (session.mode == ShareMode.QR) {
                                "QR sharing session started."
                            } else {
                                "One-time access code generated."
                            },
                        )
                    }
                    startParentCountdown(session)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = error.message ?: "Could not start share session.",
                        )
                    }
                }
            )
        }
    }

    fun rotateQrNow() {
        val session = _uiState.value.activeSession ?: return
        if (session.mode != ShareMode.QR || session.revoked || isRotating) return
        isRotating = true
        viewModelScope.launch {
            val result = shareRepository.rotateQrToken(session)
            result.fold(
                onSuccess = { rotated ->
                    _uiState.update {
                        it.copy(
                            activeSession = rotated,
                            infoMessage = "QR code refreshed with a new token.",
                        )
                    }
                    updateParentTimers(rotated)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(errorMessage = error.message ?: "Unable to rotate QR code.")
                    }
                }
            )
            isRotating = false
        }
    }

    fun revokeActiveSession() {
        val session = _uiState.value.activeSession ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = shareRepository.revokeSession(session)
            result.fold(
                onSuccess = {
                    parentTimerJob?.cancel()
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            activeSession = session.copy(revoked = true, qrToken = null, otpCode = null),
                            remainingSeconds = 0L,
                            secondsUntilRotation = 0L,
                            infoMessage = "Access revoked immediately.",
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = error.message ?: "Could not revoke session.",
                        )
                    }
                }
            )
        }
    }

    fun dismissFinishedSession() {
        parentTimerJob?.cancel()
        _uiState.update {
            it.copy(
                activeSession = null,
                remainingSeconds = 0L,
                secondsUntilRotation = 0L,
                isSessionExpired = false,
                infoMessage = null,
                errorMessage = null,
            )
        }
    }

    private fun startParentCountdown(session: ActiveParentShare) {
        parentTimerJob?.cancel()
        updateParentTimers(session)
        parentTimerJob = viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                val current = _uiState.value.activeSession ?: break
                if (current.revoked) break
                val remaining = updateParentTimers(current)
                if (remaining <= 0L) {
                    _uiState.update {
                        it.copy(
                            isSessionExpired = true,
                            activeSession = current.copy(qrToken = null, otpCode = null),
                        )
                    }
                    break
                }
                if (current.mode == ShareMode.QR && !isRotating) {
                    val rotatedAt = current.qrRotatedAtMillis ?: System.currentTimeMillis()
                    val elapsed = System.currentTimeMillis() - rotatedAt
                    if (elapsed >= ShareSecurity.QR_ROTATION_INTERVAL_MS) {
                        rotateQrNow()
                    }
                }
            }
        }
    }

    private fun updateParentTimers(session: ActiveParentShare): Long {
        val now = System.currentTimeMillis()
        val remainingSec = ((session.expiresAtMillis - now) / 1000L).coerceAtLeast(0L)
        val rotationSec = if (session.mode == ShareMode.QR) {
            val rotatedAt = session.qrRotatedAtMillis ?: now
            val nextRotationAt = rotatedAt + ShareSecurity.QR_ROTATION_INTERVAL_MS
            ((nextRotationAt - now) / 1000L).coerceAtLeast(0L).coerceAtMost(remainingSec)
        } else {
            0L
        }
        _uiState.update {
            it.copy(
                remainingSeconds = remainingSec,
                secondsUntilRotation = rotationSec,
            )
        }
        return remainingSec
    }

    // --- Doctor Verification Flows ---

    fun verifyScannedQr(rawPayload: String) {
        if (_uiState.value.isVerifying || _uiState.value.activeDoctorView != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(isVerifying = true, doctorError = null) }
            when (val result = shareRepository.verifyQrReference(rawPayload)) {
                is DoctorVerifyResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isVerifying = false,
                            activeDoctorView = result.view,
                            doctorError = null,
                            doctorSessionEndReason = null,
                        )
                    }
                    startDoctorCountdown(result.view.expiresAtMillis)
                    observeActiveDoctorSession(result.view.sessionId)
                }
                is DoctorVerifyResult.Failure -> {
                    _uiState.update {
                        it.copy(isVerifying = false, doctorError = result.error)
                    }
                }
            }
        }
    }

    fun verifyEnteredOtp() {
        val state = _uiState.value
        if (state.isVerifying) return
        if (state.isLockedOut) {
            _uiState.update {
                it.copy(
                    doctorError = DoctorAccessError.LockedOut(
                        state.lockoutRemainingSeconds,
                        "Too many attempts. Try again in ${state.lockoutRemainingSeconds}s.",
                    )
                )
            }
            return
        }
        val parentRef = state.parentReferenceInput
        val otp = state.otpInput
        viewModelScope.launch {
            _uiState.update { it.copy(isVerifying = true, doctorError = null) }
            when (val result = shareRepository.verifyOtpWithParentReference(parentRef, otp)) {
                is DoctorVerifyResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isVerifying = false,
                            parentReferenceInput = "",
                            otpInput = "",
                            localFailedAttempts = 0,
                            localLockoutUntilMillis = 0L,
                            lockoutRemainingSeconds = 0L,
                            activeDoctorView = result.view,
                            doctorError = null,
                            doctorSessionEndReason = null,
                        )
                    }
                    startDoctorCountdown(result.view.expiresAtMillis)
                    observeActiveDoctorSession(result.view.sessionId)
                }
                is DoctorVerifyResult.Failure -> {
                    val isBadCode = result.error is DoctorAccessError.InvalidInput
                    val newAttempts = if (isBadCode) state.localFailedAttempts + 1 else state.localFailedAttempts
                    if (result.error is DoctorAccessError.LockedOut ||
                        (isBadCode && newAttempts >= ShareSecurity.MAX_OTP_ATTEMPTS)
                    ) {
                        val until = System.currentTimeMillis() + ShareSecurity.LOCAL_LOCKOUT_MS
                        _uiState.update {
                            it.copy(
                                isVerifying = false,
                                otpInput = "",
                                localFailedAttempts = ShareSecurity.MAX_OTP_ATTEMPTS,
                                localLockoutUntilMillis = until,
                                lockoutRemainingSeconds = ShareSecurity.LOCAL_LOCKOUT_MS / 1000L,
                                doctorError = DoctorAccessError.LockedOut(
                                    ShareSecurity.LOCAL_LOCKOUT_MS / 1000L,
                                    "Too many invalid attempts. Locked for 60 seconds.",
                                ),
                            )
                        }
                        startLockoutCountdown(until)
                    } else {
                        _uiState.update {
                            it.copy(
                                isVerifying = false,
                                otpInput = if (isBadCode) "" else it.otpInput,
                                localFailedAttempts = newAttempts,
                                doctorError = result.error,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun startLockoutCountdown(lockoutUntilMillis: Long) {
        lockoutTimerJob?.cancel()
        lockoutTimerJob = viewModelScope.launch {
            while (isActive) {
                val sec = ((lockoutUntilMillis - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
                _uiState.update { it.copy(lockoutRemainingSeconds = sec) }
                if (sec <= 0L) {
                    _uiState.update {
                        it.copy(
                            localFailedAttempts = 0,
                            localLockoutUntilMillis = 0L,
                            doctorError = null,
                        )
                    }
                    break
                }
                delay(1000L)
            }
        }
    }

    private fun observeActiveDoctorSession(sessionId: String) {
        doctorStatusJob?.cancel()
        doctorStatusJob = viewModelScope.launch {
            shareRepository.observeSessionStatus(sessionId).collect { status ->
                when (status) {
                    DoctorSessionStatus.Active -> Unit
                    DoctorSessionStatus.Revoked -> {
                        lockDoctorSession(
                            DoctorAccessError.Revoked(
                                "Access was revoked by the parent. Records and assistant context cleared."
                            ),
                            reason = "Access was revoked by the parent.",
                        )
                    }
                    DoctorSessionStatus.Expired -> {
                        lockDoctorSession(
                            DoctorAccessError.NotFoundOrExpired(
                                "This shared session has expired. Ask the parent for a new code."
                            ),
                            reason = "This shared session has expired.",
                        )
                    }
                    DoctorSessionStatus.Locked -> {
                        lockDoctorSession(
                            DoctorAccessError.LockedOut(
                                0L,
                                "This shared session is locked after too many failed attempts.",
                            ),
                            reason = "This shared session was locked.",
                        )
                    }
                }
            }
        }
    }

    private fun lockDoctorSession(error: DoctorAccessError, reason: String) {
        doctorTimerJob?.cancel()
        doctorStatusJob?.cancel()
        _uiState.update {
            it.copy(
                activeDoctorView = null,
                doctorRemainingSeconds = 0L,
                doctorError = error,
                doctorSessionEndReason = reason,
            )
        }
    }

    private fun startDoctorCountdown(expiresAtMillis: Long) {
        doctorTimerJob?.cancel()
        doctorTimerJob = viewModelScope.launch {
            while (isActive) {
                val sec = ((expiresAtMillis - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
                _uiState.update { it.copy(doctorRemainingSeconds = sec) }
                if (sec <= 0L) {
                    lockDoctorSession(
                        DoctorAccessError.NotFoundOrExpired(
                            "This shared session has expired. Ask the parent for a new code."
                        ),
                        reason = "This shared session has expired.",
                    )
                    break
                }
                delay(1000L)
            }
        }
    }

    fun closeDoctorView() {
        doctorTimerJob?.cancel()
        doctorStatusJob?.cancel()
        _uiState.update {
            it.copy(
                activeDoctorView = null,
                doctorRemainingSeconds = 0L,
                doctorError = null,
                doctorSessionEndReason = null,
                parentReferenceInput = "",
                otpInput = "",
            )
        }
    }

    override fun onCleared() {
        parentTimerJob?.cancel()
        doctorTimerJob?.cancel()
        doctorStatusJob?.cancel()
        lockoutTimerJob?.cancel()
        super.onCleared()
    }
}
