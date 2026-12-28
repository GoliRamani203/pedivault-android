package com.example.data

import com.example.model.AiAssistantRequest
import com.example.model.AiAssistantScope
import com.example.model.DoctorAiContext
import com.example.model.ParentAiContext
import com.example.model.ShareCategory
import kotlinx.coroutines.delay

/**
 * Single boundary interface for all PediVault AI Assistant requests.
 * Live Gemini responses via Firebase AI Logic can be plugged in here once Firebase is enabled.
 *
 * PRIVACY: Implementations must NEVER log prompts, OTPs, session tokens, or raw medical fields.
 */
interface AiRepository {
    val isLiveAiConnected: Boolean
    suspend fun generateReply(request: AiAssistantRequest): Result<String>
}

/**
 * Placeholder implementation used when Firebase setup has been declined.
 * Returns clearly labeled sample preview responses strictly grounded in the provided scope
 * without calling any external REST endpoint or embedding any API key.
 */
class PlaceholderAiRepository : AiRepository {
    override val isLiveAiConnected: Boolean = false

    override suspend fun generateReply(request: AiAssistantRequest): Result<String> {
        delay(320L)
        return when (request.scope) {
            AiAssistantScope.PARENT -> {
                val ctx = request.parentContext
                    ?: return Result.failure(
                        IllegalStateException("Select a child profile to generate a record-grounded summary.")
                    )
                Result.success(buildParentSampleReply(request.prompt, ctx))
            }

            AiAssistantScope.DOCTOR_VIEWER -> {
                val ctx = request.doctorContext
                    ?: return Result.failure(
                        IllegalStateException("An active verified share session is required.")
                    )
                Result.success(buildDoctorSampleReply(request.prompt, ctx))
            }
        }
    }

    private fun buildParentSampleReply(prompt: String, ctx: ParentAiContext): String {
        val lower = prompt.lowercase()
        val allergyLine = if (ctx.hasAllergies) {
            "Allergies on file: ${ctx.allergies.trim()}."
        } else {
            "Allergies on file: None currently listed."
        }
        val notesLine = ctx.notes?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { "\nCaregiver note: $it" }
            .orEmpty()

        val body = when {
            "vaccin" in lower || "immuniz" in lower || "record" in lower -> buildString {
                appendLine("Profile snapshot for ${ctx.childName} (DOB: ${ctx.dateOfBirth}):")
                appendLine("• Basic profile, blood group (${ctx.bloodGroup}), and emergency contact are saved in your private vault.")
                appendLine("• Structured immunization logs, prescriptions, and lab reports are not yet uploaded in PediVault.")
                appendLine("• Next step: Bring your clinic vaccine card to your pediatrician visit to confirm which routine doses or boosters are due.")
            }

            "question" in lower || "visit" in lower || "ask" in lower -> buildString {
                appendLine("Suggested questions to ask ${ctx.childName}'s pediatrician:")
                appendLine("1. Based on DOB ${ctx.dateOfBirth}, are any routine vaccines or wellness screenings due soon?")
                if (ctx.hasAllergies) {
                    appendLine("2. Regarding the noted allergy (${ctx.allergies.trim()}), should we review an updated action plan or avoidance tips?")
                } else {
                    appendLine("2. Are there any seasonal allergy signs or nutrition milestones we should watch for?")
                }
                appendLine("3. Are there specific symptoms that would warrant a follow-up visit sooner than scheduled?")
            }

            "allerg" in lower || "safety" in lower -> buildString {
                appendLine("Allergy & safety overview for ${ctx.childName}:")
                appendLine("• $allergyLine")
                if (ctx.hasAllergies) {
                    appendLine("• Keep this profile updated and share only the Allergies category when checking in at a clinic.")
                    appendLine("• Confirm with your pediatrician which emergency steps apply if exposure occurs.")
                } else {
                    appendLine("• No allergies are recorded right now. Update this profile anytime a new reaction is confirmed by a clinician.")
                }
            }

            else -> buildString {
                appendLine("Plain-language profile summary for ${ctx.childName}:")
                appendLine("• Date of Birth: ${ctx.dateOfBirth}")
                appendLine("• Blood Group: ${ctx.bloodGroup}")
                appendLine("• $allergyLine$notesLine")
                appendLine("This overview helps organize details before your appointment—always confirm clinical questions with your pediatrician.")
            }
        }

        return "$SAMPLE_PREFIX\n$body".trimEnd()
    }

    private fun buildDoctorSampleReply(prompt: String, ctx: DoctorAiContext): String {
        val lower = prompt.lowercase()
        val allowed = ctx.allowedCategories.toSet()
        val patientLabel = if (ShareCategory.PROFILE in allowed) {
            ctx.scopedFields["patientLabel"].orEmpty().ifBlank { "Shared Patient" }
        } else {
            "Shared Patient (Name not shared)"
        }

        val body = when {
            "allerg" in lower -> {
                if (ShareCategory.ALLERGIES in allowed && ctx.scopedFields.containsKey("allergies")) {
                    buildString {
                        appendLine("Allergy Callout ($patientLabel):")
                        appendLine("• ${ctx.scopedFields["allergies"].orEmpty()}")
                        appendLine("Source: Permitted session scope only. Verify directly with parent/caregiver.")
                    }
                } else {
                    "Allergies were not shared in this session's permitted scope (${ctx.allowedRecordIds.size} selected categories)."
                }
            }

            "highlight" in lower || "chronolog" in lower || "timeline" in lower -> buildString {
                appendLine("Shared Record Highlights ($patientLabel):")
                if (ShareCategory.PROFILE in allowed && ctx.scopedFields.containsKey("dateOfBirth")) {
                    appendLine("• DOB on file: ${ctx.scopedFields["dateOfBirth"].orEmpty()}")
                }
                if (ShareCategory.NOTES in allowed && ctx.scopedFields.containsKey("notes")) {
                    appendLine("• Caregiver notes: ${ctx.scopedFields["notes"].orEmpty()}")
                }
                if (ShareCategory.IMMUNIZATIONS in allowed) {
                    appendLine("• Immunizations: ${ctx.scopedFields["immunizationsStatus"].orEmpty()}")
                }
                if (ShareCategory.PRESCRIPTIONS in allowed) {
                    appendLine("• Prescriptions: ${ctx.scopedFields["prescriptionsStatus"].orEmpty()}")
                }
                if (ShareCategory.LAB_REPORTS in allowed) {
                    appendLine("• Lab Reports: ${ctx.scopedFields["labReportsStatus"].orEmpty()}")
                }
                appendLine("No dated clinical encounters are attached in this preview session.")
            }

            "scope" in lower || "missing" in lower || "gap" in lower -> buildString {
                appendLine("Session Scope Overview (${ctx.allowedCategories.size} permitted):")
                appendLine("• Shared: ${ctx.allowedCategories.joinToString(", ") { it.displayLabel }}")
                val omitted = ShareCategory.entries.filterNot { it in allowed }
                if (omitted.isNotEmpty()) {
                    appendLine("• Not shared: ${omitted.joinToString(", ") { it.displayLabel }}")
                }
            }

            else -> buildString {
                appendLine("Concise Clinical Handoff ($patientLabel):")
                if (ShareCategory.PROFILE in allowed && ctx.scopedFields.containsKey("dateOfBirth")) {
                    appendLine("• DOB: ${ctx.scopedFields["dateOfBirth"].orEmpty()}")
                }
                if (ShareCategory.BLOOD_GROUP in allowed && ctx.scopedFields.containsKey("bloodGroup")) {
                    appendLine("• Blood Group: ${ctx.scopedFields["bloodGroup"].orEmpty()}")
                }
                if (ShareCategory.ALLERGIES in allowed && ctx.scopedFields.containsKey("allergies")) {
                    appendLine("• Allergy Callout: ${ctx.scopedFields["allergies"].orEmpty()}")
                }
                if (ShareCategory.EMERGENCY_CONTACT in allowed && ctx.scopedFields.containsKey("emergencyContactName")) {
                    appendLine("• Emergency Contact: ${ctx.scopedFields["emergencyContactName"].orEmpty()} • ${ctx.scopedFields["emergencyContactPhone"].orEmpty()}")
                }
                if (ShareCategory.NOTES in allowed && ctx.scopedFields.containsKey("notes")) {
                    appendLine("• Notes: ${ctx.scopedFields["notes"].orEmpty()}")
                }
                appendLine("Non-diagnostic summary grounded strictly in ${ctx.allowedRecordIds.size} parent-selected record categories.")
            }
        }

        return "$SAMPLE_PREFIX\n$body".trimEnd()
    }

    private companion object {
        const val SAMPLE_PREFIX = "[Sample preview — Connect Firebase for live Gemini]"
    }
}
