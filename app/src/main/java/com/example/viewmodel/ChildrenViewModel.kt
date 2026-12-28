package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ChildRepository
import com.example.data.UserRepository
import com.example.model.ChildFormInput
import com.example.model.ChildProfile
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.security.InputValidator
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChildrenActionState(
    val isSaving: Boolean = false,
    val fieldErrors: Map<String, String> = emptyMap(),
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

class ChildrenViewModel(
    private val childRepository: ChildRepository,
    private val userRepository: UserRepository,
    private val currentUserId: String,
) : ViewModel() {

    private val _actionState = MutableStateFlow(ChildrenActionState())
    val actionState: StateFlow<ChildrenActionState> = _actionState.asStateFlow()

    val userProfile: StateFlow<UserProfile?> = userRepository.observeUserProfile(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(null)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = null,
        )

    val childrenState: StateFlow<UiState<List<ChildProfile>>> = childRepository.observeChildren(currentUserId)
        .map<List<ChildProfile>, UiState<List<ChildProfile>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            val message = when ((rootError as? FirebaseFirestoreException)?.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "You do not have permission to view these profiles."
                FirebaseFirestoreException.Code.UNAVAILABLE ->
                    "Offline or unable to reach Cloud Firestore. Please retry."
                else ->
                    "Unable to load child profiles right now."
            }
            emit(UiState.Error(message))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading,
        )

    fun saveChild(
        editingChildId: String?,
        input: ChildFormInput,
        fallbackRole: UserRole,
        onSuccess: () -> Unit,
    ) {
        val effectiveRole = userProfile.value?.parsedRole ?: fallbackRole
        if (effectiveRole == UserRole.VIEWER) {
            _actionState.update { it.copy(errorMessage = "Viewer accounts have read-only access.") }
            return
        }

        val validation = InputValidator.validateChildForm(input)
        if (!validation.isValid) {
            _actionState.update { it.copy(fieldErrors = validation.fieldErrors, errorMessage = null) }
            return
        }

        viewModelScope.launch {
            _actionState.update { it.copy(isSaving = true, fieldErrors = emptyMap(), errorMessage = null) }
            val result = if (editingChildId.isNullOrBlank()) {
                childRepository.addChild(currentUserId, input)
            } else {
                childRepository.updateChild(currentUserId, editingChildId, input)
            }
            result.fold(
                onSuccess = {
                    val label = if (editingChildId.isNullOrBlank()) {
                        "Child profile saved securely."
                    } else {
                        "Child profile updated."
                    }
                    _actionState.update {
                        it.copy(isSaving = false, statusMessage = label, fieldErrors = emptyMap())
                    }
                    onSuccess()
                },
                onFailure = { error ->
                    _actionState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.message ?: "Could not save profile. Please try again.",
                        )
                    }
                }
            )
        }
    }

    fun deleteChild(childId: String) {
        viewModelScope.launch {
            _actionState.update { it.copy(isSaving = true, errorMessage = null) }
            val result = childRepository.deleteChild(currentUserId, childId)
            result.fold(
                onSuccess = {
                    _actionState.update {
                        it.copy(isSaving = false, statusMessage = "Child profile removed.")
                    }
                },
                onFailure = { error ->
                    _actionState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.message ?: "Could not delete profile.",
                        )
                    }
                }
            )
        }
    }

    fun clearFieldErrors() {
        _actionState.update { it.copy(fieldErrors = emptyMap(), errorMessage = null) }
    }

    fun clearStatusMessage() {
        _actionState.update { it.copy(statusMessage = null) }
    }

    fun clearErrorMessage() {
        _actionState.update { it.copy(errorMessage = null) }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
