package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ShareMode(val label: String, val description: String) {
    QR(
        label = "QR Code",
        description = "Auto-rotating session code scanned by the doctor's camera.",
    ),
    OTP(
        label = "One-Time Code",
        description = "Standalone 6-digit access code when scanning isn't preferred.",
    );

    companion object {
        fun fromRaw(raw: String?): ShareMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: QR
    }
}

enum class ShareDuration(val minutes: Int, val label: String) {
    MIN_15(15, "15 min"),
    MIN_30(30, "30 min"),
    HOUR_1(60, "1 hour");

    companion object {
        fun fromMinutes(minutes: Int): ShareDuration =
            entries.firstOrNull { it.minutes == minutes } ?: MIN_30
    }
}

enum class ShareCategory(
    val displayLabel: String,
    val description: String,
    val isProfileField: Boolean = true,
) {
    PROFILE("Basic Profile & DOB", "Child's name and date of birth"),
    BLOOD_GROUP("Blood Group", "ABO/Rh blood type"),
    ALLERGIES("Allergies", "Recorded food, drug, and environmental allergies"),
    EMERGENCY_CONTACT("Emergency Contact", "Primary caregiver name and phone number"),
    NOTES("Pediatric Notes", "Caregiver notes on the profile"),
    IMMUNIZATIONS("Immunizations", "Vaccine log summary (coming soon)", isProfileField = false),
    PRESCRIPTIONS("Prescriptions", "Medication list (coming soon)", isProfileField = false),
    LAB_REPORTS("Lab Reports", "Lab & visit summaries (coming soon)", isProfileField = false);

    companion object {
        val defaultSelection: Set<ShareCategory> = setOf(
            PROFILE,
            BLOOD_GROUP,
            ALLERGIES,
            EMERGENCY_CONTACT,
        )

        fun fromRaw(raw: String?): ShareCategory? =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
    }
}

@Keep
@IgnoreExtraProperties
data class ShareSession(
    @DocumentId val id: String = "",
    val ownerUserId: String = "",
    val childId: String = "",
    val mode: String = ShareMode.QR.name,
    val selectedCategories: List<String> = emptyList(),
    val selectedRecordIds: List<String> = emptyList(),
    val scopedSnapshot: Map<String, String> = emptyMap(),
    val durationMinutes: Long = 30L,
    val shareRefId: String? = null,
    val parentRefHashes: List<String> = emptyList(),
    val qrTokenHash: String? = null,
    @ServerTimestamp val qrRotatedAt: Timestamp? = null,
    val otpHash: String? = null,
    val failedAttempts: Long = 0L,
    val maxAttempts: Long = 5L,
    val revoked: Boolean = false,
    val expiresAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val isRevoked: Boolean
        get() = revoked

    val parsedMode: ShareMode
        get() = ShareMode.fromRaw(mode)

    val parsedCategories: List<ShareCategory>
        get() = selectedCategories.mapNotNull { ShareCategory.fromRaw(it) }

    val effectiveRecordIds: List<String>
        get() = selectedRecordIds.ifEmpty { selectedCategories }
}

/**
 * In-memory active parent sharing credentials.
 * Plaintext qrToken and otpCode live ONLY in memory inside the parent's UI state
 * and are NEVER persisted in Firestore or logged to Logcat.
 */
data class ActiveParentShare(
    val sessionId: String,
    val childId: String,
    val childDisplayName: String,
    val mode: ShareMode,
    val selectedCategories: Set<ShareCategory>,
    val duration: ShareDuration,
    val expiresAtMillis: Long,
    val shareRefId: String? = null,
    val parentRefHashes: List<String> = emptyList(),
    val qrToken: String? = null,
    val qrRotatedAtMillis: Long? = null,
    val otpCode: String? = null,
    val otpLookupHash: String? = null,
    val revoked: Boolean = false,
)

/**
 * Scoped read-only medical view delivered to the Doctor / Viewer after validating
 * either a rotating QR session reference or a Parent Reference + 6-digit OTP.
 */
data class ScopedDoctorView(
    val sessionId: String,
    val accessMode: ShareMode,
    val categories: List<ShareCategory>,
    val selectedRecordIds: List<String>,
    val fields: Map<String, String>,
    val expiresAtMillis: Long,
    val durationMinutes: Int,
)

sealed interface DoctorAccessError {
    data class InvalidInput(val message: String) : DoctorAccessError
    data class NotFoundOrExpired(val message: String) : DoctorAccessError
    data class Revoked(val message: String) : DoctorAccessError
    data class RotatedToken(val message: String) : DoctorAccessError
    data class LockedOut(val remainingSeconds: Long, val message: String) : DoctorAccessError
    data class NetworkError(val message: String) : DoctorAccessError
}
