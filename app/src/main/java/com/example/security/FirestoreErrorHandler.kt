package com.example.security

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

/**
 * Logs structured JSON diagnostics for Firestore errors while strictly redacting PII
 * (emails and user/medical document content are never written to Logcat).
 */
fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?,
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = try {
        FirebaseAuth.getInstance().currentUser
    } catch (_: Exception) {
        null
    }

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", "[redacted]")
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("authenticated", currentUser != null)
        put("email", "[redacted]")
        put("emailVerified", currentUser?.isEmailVerified ?: false)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorCode = (rootError as? FirebaseFirestoreException)?.code?.name ?: rootError.javaClass.simpleName
    val safePath = path?.let { redactPathIds(it) } ?: "unknown"

    val errorInfoJson = JSONObject().apply {
        put("errorCode", errorCode)
        put("operationType", operationType.value)
        put("path", safePath)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return when ((rootError as? FirebaseFirestoreException)?.code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "Access denied by security rules. Please verify you are signed into the owning account."
        FirebaseFirestoreException.Code.UNAVAILABLE ->
            "Cloud database is temporarily unavailable. Check your connection and retry."
        FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
            "Database quota temporarily reached. Please try again later."
        else ->
            "Unable to complete this secure database request. Please try again."
    }
}

private fun redactPathIds(rawPath: String): String {
    val segments = rawPath.split("/").filter { it.isNotBlank() }
    return segments.mapIndexed { index, segment ->
        when {
            index > 0 && segments[index - 1] == "users" -> "{userId}"
            index > 0 && segments[index - 1] == "children" -> "{childId}"
            index > 0 && segments[index - 1] == "share_sessions" -> "{sessionId}"
            index > 0 && segments[index - 1] == "otp_lookups" -> "{otpHash}"
            else -> segment
        }
    }.joinToString("/")
}
