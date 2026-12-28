package com.example.security

import android.util.Log

/**
 * Privacy-first logging helper.
 * Never logs PII, email addresses, child names, dates of birth, blood groups,
 * allergies, emergency contacts, tokens, or raw document payloads to Logcat.
 */
object SecurityLogger {
    private const val DEFAULT_TAG = "PediVaultSecurity"

    fun info(category: String, message: String) {
        Log.i(DEFAULT_TAG, "[$category] $message")
    }

    fun warn(category: String, message: String) {
        Log.w(DEFAULT_TAG, "[$category] $message")
    }

    fun error(category: String, errorCode: String) {
        Log.e(DEFAULT_TAG, "[$category] errorCode=$errorCode")
    }

    /**
     * Masks an email address for UI display only (never sent to Logcat).
     */
    fun maskEmailForDisplay(email: String?): String {
        if (email.isNullOrBlank()) return "No email on file"
        val parts = email.split("@")
        if (parts.size != 2) return "***"
        val local = parts[0]
        val maskedLocal = if (local.length <= 2) "${local.first()}*" else "${local.take(2)}***"
        return "$maskedLocal@${parts[1]}"
    }
}
