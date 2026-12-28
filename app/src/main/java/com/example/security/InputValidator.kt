package com.example.security

import com.example.model.BloodGroup
import com.example.model.ChildFormInput
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ValidationResult(
    val isValid: Boolean,
    val fieldErrors: Map<String, String> = emptyMap(),
)

/**
 * Mirrors firestore.rules constraints 1:1 so invalid entries are caught cleanly on-device
 * before touching Cloud Firestore.
 */
object InputValidator {
    private val DATE_REGEX = Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")
    private val PHONE_ALLOWED_REGEX = Regex("^[+0-9()\\-\\s]+$")

    const val MAX_DISPLAY_NAME = 80
    const val MAX_FULL_NAME = 100
    const val MAX_ALLERGIES = 500
    const val MAX_CONTACT_NAME = 80
    const val MIN_CONTACT_PHONE = 5
    const val MAX_CONTACT_PHONE = 25
    const val MAX_NOTES = 500

    fun sanitizeDisplayName(raw: String?): String {
        val cleaned = raw?.trim().orEmpty()
        return if (cleaned.isEmpty()) "Caregiver" else cleaned.take(MAX_DISPLAY_NAME)
    }

    fun validateChildForm(input: ChildFormInput): ValidationResult {
        val errors = mutableMapOf<String, String>()

        val name = input.fullName.trim()
        if (name.isEmpty()) {
            errors["fullName"] = "Full name is required."
        } else if (name.length > MAX_FULL_NAME) {
            errors["fullName"] = "Full name must be $MAX_FULL_NAME characters or fewer."
        }

        val dob = input.dateOfBirth.trim()
        if (!DATE_REGEX.matches(dob) || !isRealPastOrTodayDate(dob)) {
            errors["dateOfBirth"] = "Enter a valid past date (YYYY-MM-DD)."
        }

        if (input.bloodGroup !in BloodGroup.allLabels) {
            errors["bloodGroup"] = "Select a valid blood group."
        }

        if (input.allergies.trim().length > MAX_ALLERGIES) {
            errors["allergies"] = "Allergies must be $MAX_ALLERGIES characters or fewer."
        }

        val contactName = input.emergencyContactName.trim()
        if (contactName.isEmpty()) {
            errors["emergencyContactName"] = "Emergency contact name is required."
        } else if (contactName.length > MAX_CONTACT_NAME) {
            errors["emergencyContactName"] = "Contact name must be $MAX_CONTACT_NAME characters or fewer."
        }

        val contactPhone = input.emergencyContactPhone.trim()
        if (contactPhone.length < MIN_CONTACT_PHONE || contactPhone.length > MAX_CONTACT_PHONE) {
            errors["emergencyContactPhone"] = "Enter a valid phone number ($MIN_CONTACT_PHONE-$MAX_CONTACT_PHONE characters)."
        } else if (!PHONE_ALLOWED_REGEX.matches(contactPhone)) {
            errors["emergencyContactPhone"] = "Use digits, spaces, +, -, or parentheses only."
        }

        if (input.notes.trim().length > MAX_NOTES) {
            errors["notes"] = "Notes must be $MAX_NOTES characters or fewer."
        }

        return ValidationResult(
            isValid = errors.isEmpty(),
            fieldErrors = errors,
        )
    }

    private fun isRealPastOrTodayDate(isoDate: String): Boolean {
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                isLenient = false
            }
            val parsed = sdf.parse(isoDate) ?: return false
            !parsed.after(Date())
        } catch (_: Exception) {
            false
        }
    }
}
