package com.example.model

enum class AiAssistantScope {
    PARENT,
    DOCTOR_VIEWER,
}

data class AiQuickAction(
    val id: String,
    val label: String,
    val prompt: String,
)

data class AiChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isSampleResponse: Boolean = false,
    val isError: Boolean = false,
    val timestampMillis: Long = System.currentTimeMillis(),
)

sealed interface AiResponseState {
    data object Idle : AiResponseState
    data object Generating : AiResponseState
    data class Error(val message: String) : AiResponseState
}

/**
 * Strictly scoped Parent context built exclusively from the signed-in parent's
 * owned Firestore child profile.
 */
data class ParentAiContext(
    val parentId: String,
    val childId: String,
    val childName: String,
    val dateOfBirth: String,
    val bloodGroup: String,
    val allergies: String,
    val hasAllergies: Boolean,
    val notes: String?,
)

/**
 * Strictly scoped Doctor / Viewer context built exclusively from the verified
 * share session's allowed selectedRecordIds / categories.
 * Unselected fields are never passed into this context.
 */
data class DoctorAiContext(
    val shareSessionId: String,
    val allowedRecordIds: List<String>,
    val allowedCategories: List<ShareCategory>,
    val scopedFields: Map<String, String>,
    val accessMode: ShareMode,
)

data class AiAssistantRequest(
    val scope: AiAssistantScope,
    val prompt: String,
    val history: List<AiChatMessage>,
    val parentContext: ParentAiContext? = null,
    val doctorContext: DoctorAiContext? = null,
)

object AiQuickActions {
    val parentActions: List<AiQuickAction> = listOf(
        AiQuickAction(
            id = "parent_summary",
            label = "Plain-language summary",
            prompt = "Give me a plain-language summary of this child's health profile.",
        ),
        AiQuickAction(
            id = "parent_vaccines",
            label = "Vaccination & records",
            prompt = "Summarize what vaccination and medical records are currently on file.",
        ),
        AiQuickAction(
            id = "parent_questions",
            label = "Questions for pediatrician",
            prompt = "Suggest helpful questions I can ask the pediatrician at the next visit.",
        ),
        AiQuickAction(
            id = "parent_allergies",
            label = "Allergy safety checklist",
            prompt = "Review the allergies listed on file and suggest practical safety reminders.",
        ),
    )

    val doctorActions: List<AiQuickAction> = listOf(
        AiQuickAction(
            id = "doctor_handoff",
            label = "Clinical handoff summary",
            prompt = "Provide a concise clinical handoff summary using only the shared records.",
        ),
        AiQuickAction(
            id = "doctor_allergies",
            label = "Allergy callouts",
            prompt = "Highlight any allergy information permitted in this shared session.",
        ),
        AiQuickAction(
            id = "doctor_highlights",
            label = "Record highlights",
            prompt = "List chronological highlights from the records allowed in this session.",
        ),
        AiQuickAction(
            id = "doctor_gaps",
            label = "Shared scope overview",
            prompt = "Summarize which record categories are included and which are not shared.",
        ),
    )
}
