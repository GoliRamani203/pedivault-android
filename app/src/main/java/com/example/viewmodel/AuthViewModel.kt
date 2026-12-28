package com.example.viewmodel

import com.example.data.UserRepository
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.security.SecurityLogger
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.tasks.await
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

enum class AuthMode {
    SIGN_IN,
    SIGN_UP,
    FORGOT_PASSWORD,
}

data class AuthUiState(
    val mode: AuthMode = AuthMode.SIGN_IN,
    val selectedRole: UserRole = UserRole.PARENT,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val hasPassedVerificationGate: Boolean = false,
    val isEmailVerified: Boolean = false,
    val maskedEmail: String = "",
    val verificationNotice: String? = null,
    val profileSyncError: String? = null,
    val syncedProfile: UserProfile? = null,
)

class AuthViewModel(
    private val userRepository: UserRepository,
    private val auth: FirebaseAuth = Firebase.auth,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun selectMode(mode: AuthMode) {
        _uiState.update { it.copy(mode = mode, errorMessage = null, infoMessage = null) }
    }

    fun selectRole(role: UserRole) {
        _uiState.update { it.copy(selectedRole = role, errorMessage = null) }
    }

    fun setBusy(busy: Boolean) {
        _uiState.update { it.copy(isBusy = busy) }
    }

    fun showError(message: String) {
        _uiState.update { it.copy(isBusy = false, errorMessage = message, infoMessage = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null, profileSyncError = null) }
    }

    fun onSignedIn() {
        val user = auth.currentUser ?: return
        val masked = SecurityLogger.maskEmailForDisplay(user.email)
        _uiState.update {
            it.copy(
                isBusy = false,
                errorMessage = null,
                isEmailVerified = user.isEmailVerified,
                maskedEmail = masked,
                profileSyncError = null,
            )
        }
        syncUserProfile()
    }

    private fun syncUserProfile() {
        val user = auth.currentUser ?: return
        viewModelScope.launch {
            val result = userRepository.ensureUserProfile(
                displayName = user.displayName,
                selectedRole = _uiState.value.selectedRole,
            )
            result.fold(
                onSuccess = { profile ->
                    _uiState.update {
                        it.copy(
                            syncedProfile = profile,
                            selectedRole = profile.parsedRole,
                            profileSyncError = null,
                        )
                    }
                },
                onFailure = {
                    _uiState.update {
                        it.copy(
                            profileSyncError = "Profile sync delayed. Your role is kept locally until reconnected."
                        )
                    }
                }
            )
        }
    }

    fun refreshEmailVerificationStatus() {
        val user = auth.currentUser ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, verificationNotice = null, errorMessage = null) }
            try {
                user.reload().await()
                val refreshed = auth.currentUser
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        isEmailVerified = refreshed?.isEmailVerified == true,
                        maskedEmail = SecurityLogger.maskEmailForDisplay(refreshed?.email),
                        verificationNotice = if (refreshed?.isEmailVerified == true) {
                            "Email verification confirmed."
                        } else {
                            "Still pending verification. Check your inbox and spam folder."
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                SecurityLogger.warn("Auth", "Failed to reload email verification status")
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = "Unable to refresh status right now. Please retry.")
                }
            }
        }
    }

    fun sendVerificationEmail() {
        val user = auth.currentUser ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, verificationNotice = null, errorMessage = null) }
            try {
                user.sendEmailVerification().await()
                SecurityLogger.info("Auth", "Verification email requested")
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        verificationNotice = "Verification email sent. Check your inbox and tap Refresh Status.",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                SecurityLogger.warn("Auth", "Failed to send verification email")
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = "Could not send verification email right now. Please wait a moment and retry.",
                    )
                }
            }
        }
    }

    fun continueFromVerification() {
        _uiState.update { it.copy(hasPassedVerificationGate = true, verificationNotice = null) }
    }

    fun openVerificationStatusScreen() {
        val user = auth.currentUser
        _uiState.update {
            it.copy(
                hasPassedVerificationGate = false,
                isEmailVerified = user?.isEmailVerified == true,
                maskedEmail = SecurityLogger.maskEmailForDisplay(user?.email),
                verificationNotice = null,
            )
        }
    }

    fun onSignedOut() {
        _uiState.value = AuthUiState()
    }
}
