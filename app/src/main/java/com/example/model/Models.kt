package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class UserRole(val displayLabel: String, val subtitle: String) {
    PARENT(
        displayLabel = "Parent / Guardian",
        subtitle = "Add and manage child health profiles privately.",
    ),
    VIEWER(
        displayLabel = "Doctor / Viewer",
        subtitle = "Read-only workspace for shared QR + OTP access.",
    );

    companion object {
        fun fromRaw(raw: String?): UserRole =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PARENT
    }
}

enum class BloodGroup(val label: String) {
    A_POS("A+"),
    A_NEG("A-"),
    B_POS("B+"),
    B_NEG("B-"),
    AB_POS("AB+"),
    AB_NEG("AB-"),
    O_POS("O+"),
    O_NEG("O-"),
    UNKNOWN("Unknown");

    companion object {
        fun fromRaw(raw: String?): BloodGroup =
            entries.firstOrNull { it.label.equals(raw, ignoreCase = true) } ?: UNKNOWN

        val allLabels: List<String> = entries.map { it.label }
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val role: String = UserRole.PARENT.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedRole: UserRole
        get() = UserRole.fromRaw(role)
}

@Keep
@IgnoreExtraProperties
data class ChildProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fullName: String = "",
    val dateOfBirth: String = "",
    val bloodGroup: String = BloodGroup.UNKNOWN.label,
    val allergies: String = "",
    val emergencyContactName: String = "",
    val emergencyContactPhone: String = "",
    val notes: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val hasAllergies: Boolean
        get() = allergies.isNotBlank() &&
            !allergies.trim().equals("none", ignoreCase = true) &&
            !allergies.trim().equals("n/a", ignoreCase = true)

    val parsedBloodGroup: BloodGroup
        get() = BloodGroup.fromRaw(bloodGroup)
}

data class ChildFormInput(
    val fullName: String,
    val dateOfBirth: String,
    val bloodGroup: String,
    val allergies: String,
    val emergencyContactName: String,
    val emergencyContactPhone: String,
    val notes: String,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
