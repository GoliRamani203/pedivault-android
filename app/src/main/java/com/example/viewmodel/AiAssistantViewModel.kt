package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiRepository
import com.example.data.PlaceholderAiRepository
import com.example.model.AiAssistantRequest
import com.example.model.AiAssistantScope
import com.example.model.AiChatMessage
import com.example.model.AiQuickAction
import com.example.model.AiQuickActions
import com.example.model.AiResponseState
import com.example.model.ChildProfile
import com.example.model.DoctorAiContext
import com.example.model.ParentAiContext
import com.example.model.ScopedDoctorView
import com.example.security.SecurityLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class AiAssistantUiState(
    val scope: AiAssistantScope = AiAssistantScope.PARENT,
    val isLiveAiConnected: Boolean = false,
    val parentId: String = "",
    val selectedChildId: String? = null,
    val activeDoctorSessionId: String? = null,
    val isDoctorSessionLocked: Boolean = true,
    val doctorLockReason: String? = null,
    val promptInput: String = "",
    val messages: List<AiChatMessage> = emptyList(),
    val responseState: AiResponseState = AiResponseState.Idle,
) {
    val quickActions: List<AiQuickAction>
        get() = if (scope == AiAssistantScope.PARENT) {
            AiQuickActions.parentActions
        } else {
            AiQuickActions.doctorActions
        }

    val isInputEnabled: Boolean
        get() = when (scope) {
            AiAssistantScope.PARENT -> !selectedChildId.isNullOrBlank()
            AiAssistantScope.DOCTOR_VIEWER -> !isDoctorSessionLocked && !activeDoctorSessionId.isNullOrBlank()
        }
}

/**
 * Shared AI Assistant ViewModel supporting both Parent and Doctor/Viewer scopes.
 * - Parent scope binds strictly to parentId + selected childId from owned Firestore records.
 * - Doctor/Viewer scope requires an active verified shareSessionId and immediately clears
 *   and locks context if the session expires or is revoked.
 * - Never logs prompts, OTPs, session tokens, or medical payloads to Logcat.
 */
class AiAssistantViewModel(
    private val aiRepository: AiRepository = PlaceholderAiRepository(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AiAssistantUiState(isLiveAiConnected = aiRepository.isLiveAiConnected)
    )
    val uiState: StateFlow<AiAssistantUiState> = _uiState.asStateFlow()

    fun syncContext(
        scope: AiAssistantScope,
        parentId: String,
        children: List<ChildProfile>,
        doctorView: ScopedDoctorView?,
        doctorSessionEndReason: String?,
    ) {
        val current = _uiState.value
        if (current.scope != scope) {
            // Switching between Parent and Doctor scopes clears conversation to prevent cross-scope leakage.
            _uiState.update {
                it.copy(
                    scope = scope,
                    parentId = parentId,
                    messages = emptyList(),
                    promptInput = "",
                    responseState = AiResponseState.Idle,
                )
            }
        }

        if (scope == AiAssistantScope.PARENT) {
            val validChildId = current.selectedChildId?.takeIf { id -> children.any { it.id == id } }
                ?: children.firstOrNull()?.id
            val childChanged = current.selectedChildId != null &&
                validChildId != null &&
                current.selectedChildId != validChildId
            _uiState.update {
                it.copy(
                    scope = AiAssistantScope.PARENT,
                    parentId = parentId,
                    selectedChildId = validChildId,
                    activeDoctorSessionId = null,
                    isDoctorSessionLocked = true,
                    doctorLockReason = null,
                    messages = if (childChanged) emptyList() else it.messages,
                    responseState = if (childChanged) AiResponseState.Idle else it.responseState,
                )
            }
        } else {
            if (doctorView == null) {
                // Immediately lock and clear assistant context when no verified session exists
                // (e.g., before unlock, on manual close, expiry, or parent revocation).
                if (!current.isDoctorSessionLocked ||
                    current.activeDoctorSessionId != null ||
                    current.messages.isNotEmpty() ||
                    current.doctorLockReason != doctorSessionEndReason
                ) {
                    _uiState.update {
                        it.copy(
                            scope = AiAssistantScope.DOCTOR_VIEWER,
                            activeDoctorSessionId = null,
                            isDoctorSessionLocked = true,
                            doctorLockReason = doctorSessionEndReason,
                            promptInput = "",
                            messages = emptyList(),
                            responseState = AiResponseState.Idle,
                        )
                    }
                }
            } else {
                val sessionChanged = current.activeDoctorSessionId != doctorView.sessionId
                _uiState.update {
                    it.copy(
                        scope = AiAssistantScope.DOCTOR_VIEWER,
                        activeDoctorSessionId = doctorView.sessionId,
                        isDoctorSessionLocked = false,
                        doctorLockReason = null,
                        messages = if (sessionChanged) emptyList() else it.messages,
                        promptInput = if (sessionChanged) "" else it.promptInput,
                        responseState = if (sessionChanged) AiResponseState.Idle else it.responseState,
                    )
                }
            }
        }
    }

    fun selectParentChild(childId: String) {
        val current = _uiState.value
        if (current.selectedChildId == childId) return
        _uiState.update {
            it.copy(
                selectedChildId = childId,
                messages = emptyList(),
                promptInput = "",
                responseState = AiResponseState.Idle,
            )
        }
    }

    fun updatePromptInput(text: String) {
        _uiState.update { it.copy(promptInput = text.take(MAX_PROMPT_LENGTH)) }
    }

    fun clearChat() {
        _uiState.update {
            it.copy(
                messages = emptyList(),
                promptInput = "",
                responseState = AiResponseState.Idle,
            )
        }
        SecurityLogger.info("AI", "Assistant conversation cleared")
    }

    fun sendPrompt(
        promptOverride: String? = null,
        parentChildren: List<ChildProfile>,
        doctorView: ScopedDoctorView?,
    ) {
        val state = _uiState.value
        if (state.responseState is AiResponseState.Generating) return

        val prompt = (promptOverride ?: state.promptInput).trim()
        if (prompt.isEmpty()) return

        val request = when (state.scope) {
            AiAssistantScope.PARENT -> {
                val child = parentChildren.firstOrNull { it.id == state.selectedChildId }
                    ?: return
                AiAssistantRequest(
                    scope = AiAssistantScope.PARENT,
                    prompt = prompt,
                    history = state.messages,
                    parentContext = ParentAiContext(
                        parentId = state.parentId,
                        childId = child.id,
                        childName = child.fullName,
                        dateOfBirth = child.dateOfBirth,
                        bloodGroup = child.bloodGroup,
                        allergies = child.allergies,
                        hasAllergies = child.hasAllergies,
                        notes = child.notes,
                    ),
                )
            }

            AiAssistantScope.DOCTOR_VIEWER -> {
                if (state.isDoctorSessionLocked || doctorView == null) {
                    return
                }
                AiAssistantRequest(
                    scope = AiAssistantScope.DOCTOR_VIEWER,
                    prompt = prompt,
                    history = state.messages,
                    doctorContext = DoctorAiContext(
                        shareSessionId = doctorView.sessionId,
                        allowedRecordIds = doctorView.selectedRecordIds,
                        allowedCategories = doctorView.categories,
                        scopedFields = doctorView.fields,
                        accessMode = doctorView.accessMode,
                    ),
                )
            }
        }

        val userMsg = AiChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = prompt,
        )

        _uiState.update {
            it.copy(
                promptInput = if (promptOverride == null) "" else it.promptInput,
                messages = it.messages + userMsg,
                responseState = AiResponseState.Generating,
            )
        }

        viewModelScope.launch {
            try {
                val result = aiRepository.generateReply(request)
                // Re-check that Doctor session has not been revoked/expired mid-flight before displaying output.
                if (state.scope == AiAssistantScope.DOCTOR_VIEWER &&
                    (_uiState.value.isDoctorSessionLocked ||
                        _uiState.value.activeDoctorSessionId != request.doctorContext?.shareSessionId)
                ) {
                    return@launch
                }
                result.fold(
                    onSuccess = { reply ->
                        val aiMsg = AiChatMessage(
                            id = UUID.randomUUID().toString(),
                            isUser = false,
                            text = reply,
                            isSampleResponse = !aiRepository.isLiveAiConnected,
                        )
                        _uiState.update {
                            it.copy(
                                messages = it.messages + aiMsg,
                                responseState = AiResponseState.Idle,
                            )
                        }
                        SecurityLogger.info("AI", "Assistant response rendered")
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                responseState = AiResponseState.Error(
                                    error.message ?: "Could not generate a response right now."
                                ),
                            )
                        }
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                SecurityLogger.warn("AI", "Assistant generation failed")
                _uiState.update {
                    it.copy(
                        responseState = AiResponseState.Error("Unable to complete request. Please try again.")
                    )
                }
            }
        }
    }

    private companion object {
        const val MAX_PROMPT_LENGTH = 600
    }
}
