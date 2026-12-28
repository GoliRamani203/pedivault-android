package com.example.security

import android.net.Uri
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom

data class ParsedQrReference(
    val sessionId: String,
    val token: String,
)

/**
 * Cryptographic and privacy helpers for independent QR & OTP sharing.
 * NEVER logs raw OTPs, QR tokens, hashes, or medical fields to Logcat.
 */
object ShareSecurity {
    private const val QR_SCHEME = "pedivault"
    private const val QR_HOST = "share"
    private const val PARAM_SESSION_ID = "sid"
    private const val PARAM_TOKEN = "tok"

    const val QR_ROTATION_INTERVAL_MS = 30L * 60L * 1000L // 30 minutes
    const val QR_ROTATION_CLOCK_SKEW_MS = 60L * 1000L // 1 minute tolerance
    const val OTP_LENGTH = 6
    const val MAX_OTP_ATTEMPTS = 5
    const val LOCAL_LOCKOUT_MS = 60L * 1000L // 1 minute local cooldown after 5 invalid guesses

    private val secureRandom = SecureRandom()
    private val safeIdRegex = Regex("^[a-zA-Z0-9_\\-]{1,128}$")
    private val otpRegex = Regex("^[0-9]{6}$")
    private val emailLikeRegex = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    private val shareRefAlphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    const val SHARE_REF_PREFIX = "PV-"

    fun generateOpaqueQrToken(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    fun generateOtpCode(): String {
        val value = secureRandom.nextInt(1_000_000)
        return value.toString().padStart(OTP_LENGTH, '0')
    }

    fun generateShareRefId(): String {
        val chars = CharArray(6) {
            shareRefAlphabet[secureRandom.nextInt(shareRefAlphabet.length)]
        }
        return "$SHARE_REF_PREFIX${String(chars)}"
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
        val hex = StringBuilder(digest.size * 2)
        for (byte in digest) {
            hex.append(String.format("%02x", byte))
        }
        return hex.toString()
    }

    fun hashQrToken(token: String): String =
        sha256Hex("pedivault-qr:$token")

    fun hashOtpLookup(otpDigits: String): String =
        sha256Hex("pedivault-lookup:$otpDigits")

    fun hashSessionOtp(sessionId: String, otpDigits: String): String =
        sha256Hex("pedivault-session:$sessionId:$otpDigits")

    /**
     * Normalizes a Parent Reference (registered email, phone number, or short share ref ID)
     * into a canonical form for deterministic SHA-256 hashing.
     * Returns null if the input does not match any supported format.
     */
    fun normalizeParentReference(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 128) return null
        if (trimmed.contains("@")) {
            val lower = trimmed.lowercase()
            return if (emailLikeRegex.matches(lower)) "email:$lower" else null
        }
        val hasLetters = trimmed.any { it.isLetter() }
        if (!hasLetters) {
            val digits = trimmed.filter { it.isDigit() }
            return if (digits.length in 7..15) "phone:$digits" else null
        }
        val upper = trimmed.uppercase()
        return if (safeIdRegex.matches(upper) && upper.length in 4..128) "ref:$upper" else null
    }

    fun hashParentReference(raw: String): String? {
        val canonical = normalizeParentReference(raw) ?: return null
        return sha256Hex("pedivault-parent-ref:$canonical")
    }

    fun isValidParentReference(raw: String): Boolean =
        normalizeParentReference(raw) != null

    fun isSafeSessionId(raw: String): Boolean =
        safeIdRegex.matches(raw.trim())

    fun sanitizeParentReferenceInput(raw: String): String =
        raw.take(128)

    fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(
            a.toByteArray(Charsets.UTF_8),
            b.toByteArray(Charsets.UTF_8),
        )
    }

    /**
     * Encodes ONLY a short-lived opaque session reference inside the QR code.
     * Raw medical data is NEVER embedded in the QR payload.
     */
    fun buildQrPayload(sessionId: String, token: String): String {
        return Uri.Builder()
            .scheme(QR_SCHEME)
            .authority(QR_HOST)
            .appendQueryParameter(PARAM_SESSION_ID, sessionId)
            .appendQueryParameter(PARAM_TOKEN, token)
            .build()
            .toString()
    }

    fun parseQrPayload(raw: String): ParsedQrReference? {
        return try {
            val uri = Uri.parse(raw.trim())
            if (uri.scheme != QR_SCHEME || uri.authority != QR_HOST) return null
            val sid = uri.getQueryParameter(PARAM_SESSION_ID)?.trim().orEmpty()
            val tok = uri.getQueryParameter(PARAM_TOKEN)?.trim().orEmpty()
            if (!safeIdRegex.matches(sid) || tok.length !in 20..128) return null
            ParsedQrReference(sessionId = sid, token = tok)
        } catch (_: Exception) {
            null
        }
    }

    fun sanitizeOtpInput(raw: String): String =
        raw.filter { it.isDigit() }.take(OTP_LENGTH)

    fun isValidOtpFormat(raw: String): Boolean =
        otpRegex.matches(raw.trim())

    fun formatOtpDisplay(otp: String): String {
        val clean = sanitizeOtpInput(otp)
        return if (clean.length == 6) "${clean.take(3)} ${clean.drop(3)}" else clean
    }

    fun formatCountdown(secondsRemaining: Long): String {
        val safe = secondsRemaining.coerceAtLeast(0L)
        val mins = safe / 60L
        val secs = safe % 60L
        return String.format("%02d:%02d", mins, secs)
    }
}
