package com.example.data

import com.example.model.ActiveParentShare
import com.example.model.ChildProfile
import com.example.model.DoctorAccessError
import com.example.model.ScopedDoctorView
import com.example.model.ShareCategory
import com.example.model.ShareDuration
import com.example.model.ShareMode
import com.example.model.ShareSession
import com.example.security.OperationType
import com.example.security.SecurityLogger
import com.example.security.ShareSecurity
import com.example.security.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date

sealed interface DoctorSessionStatus {
    data object Active : DoctorSessionStatus
    data object Revoked : DoctorSessionStatus
    data object Expired : DoctorSessionStatus
    data object Locked : DoctorSessionStatus
}

sealed interface DoctorVerifyResult {
    data class Success(val view: ScopedDoctorView) : DoctorVerifyResult
    data class Failure(val error: DoctorAccessError) : DoctorVerifyResult
}

/**
 * Manages independent QR and OTP share sessions in Cloud Firestore.
 * Plaintext QR tokens and OTP codes are never persisted or logged to Logcat.
 */
class ShareRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before managing share sessions.")
    }

    /**
     * Builds a strictly scoped snapshot map containing ONLY the selected category fields.
     * Unselected medical data physically does not exist on the share session document.
     */
    private fun buildScopedSnapshot(
        child: ChildProfile,
        categories: Set<ShareCategory>,
    ): Map<String, String> {
        val map = mutableMapOf<String, String>()
        if (ShareCategory.PROFILE in categories) {
            map["patientLabel"] = child.fullName.trim().take(100)
            map["dateOfBirth"] = child.dateOfBirth.trim().take(16)
        } else {
            map["patientLabel"] = "Shared Patient"
        }
        if (ShareCategory.BLOOD_GROUP in categories) {
            map["bloodGroup"] = child.bloodGroup.trim().take(16)
        }
        if (ShareCategory.ALLERGIES in categories) {
            map["allergies"] = child.allergies.trim().ifEmpty { "No known allergies" }.take(500)
        }
        if (ShareCategory.EMERGENCY_CONTACT in categories) {
            map["emergencyContactName"] = child.emergencyContactName.trim().take(80)
            map["emergencyContactPhone"] = child.emergencyContactPhone.trim().take(25)
        }
        if (ShareCategory.NOTES in categories) {
            map["notes"] = child.notes?.trim().takeIf { !it.isNullOrEmpty() }?.take(500)
                ?: "No additional notes on file."
        }
        if (ShareCategory.IMMUNIZATIONS in categories) {
            map["immunizationsStatus"] = "No uploaded immunization records attached yet."
        }
        if (ShareCategory.PRESCRIPTIONS in categories) {
            map["prescriptionsStatus"] = "No uploaded prescriptions attached yet."
        }
        if (ShareCategory.LAB_REPORTS in categories) {
            map["labReportsStatus"] = "No uploaded lab or visit reports attached yet."
        }
        return map
    }

    suspend fun createQrSession(
        child: ChildProfile,
        categories: Set<ShareCategory>,
        duration: ShareDuration,
    ): Result<ActiveParentShare> {
        var docPath = "share_sessions"
        return try {
            val uid = requireUserId()
            require(child.id.isNotBlank()) { "Please select a child profile." }
            require(categories.isNotEmpty()) { "Select at least one category to share." }

            val sessionRef = db.collection("share_sessions").document()
            docPath = sessionRef.path
            val qrToken = ShareSecurity.generateOpaqueQrToken()
            val qrHash = ShareSecurity.hashQrToken(qrToken)
            val nowMillis = System.currentTimeMillis()
            val expiresAtMillis = nowMillis + (duration.minutes * 60L * 1000L)
            val expiresTimestamp = Timestamp(Date(expiresAtMillis))
            val scopedSnapshot = buildScopedSnapshot(child, categories)

            val selectedIds = categories.map { it.name }
            val payload = mapOf(
                "ownerUserId" to uid,
                "childId" to child.id,
                "mode" to ShareMode.QR.name,
                "selectedCategories" to selectedIds,
                "selectedRecordIds" to selectedIds,
                "scopedSnapshot" to scopedSnapshot,
                "durationMinutes" to duration.minutes,
                "qrTokenHash" to qrHash,
                "qrRotatedAt" to FieldValue.serverTimestamp(),
                "failedAttempts" to 0L,
                "maxAttempts" to ShareSecurity.MAX_OTP_ATTEMPTS.toLong(),
                "revoked" to false,
                "expiresAt" to expiresTimestamp,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            sessionRef.set(payload).await()
            SecurityLogger.info("Share", "QR share session created")

            Result.success(
                ActiveParentShare(
                    sessionId = sessionRef.id,
                    childId = child.id,
                    childDisplayName = child.fullName,
                    mode = ShareMode.QR,
                    selectedCategories = categories,
                    duration = duration,
                    expiresAtMillis = expiresAtMillis,
                    qrToken = qrToken,
                    qrRotatedAtMillis = nowMillis,
                    revoked = false,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(IllegalStateException(msg, e))
        }
    }

    suspend fun rotateQrToken(session: ActiveParentShare): Result<ActiveParentShare> {
        val docPath = "share_sessions/${session.sessionId}"
        return try {
            requireUserId()
            require(session.mode == ShareMode.QR && !session.revoked) { "Only active QR sessions can rotate." }
            val newToken = ShareSecurity.generateOpaqueQrToken()
            val newHash = ShareSecurity.hashQrToken(newToken)
            val nowMillis = System.currentTimeMillis()

            db.collection("share_sessions").document(session.sessionId)
                .update(
                    mapOf(
                        "qrTokenHash" to newHash,
                        "qrRotatedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()

            SecurityLogger.info("Share", "QR token rotated")
            Result.success(
                session.copy(
                    qrToken = newToken,
                    qrRotatedAtMillis = nowMillis,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(IllegalStateException(msg, e))
        }
    }

    suspend fun createOtpSession(
        child: ChildProfile,
        categories: Set<ShareCategory>,
        duration: ShareDuration,
    ): Result<ActiveParentShare> {
        var docPath = "share_sessions"
        return try {
            val uid = requireUserId()
            require(child.id.isNotBlank()) { "Please select a child profile." }
            require(categories.isNotEmpty()) { "Select at least one category to share." }

            val sessionRef = db.collection("share_sessions").document()
            docPath = sessionRef.path
            val otpDigits = ShareSecurity.generateOtpCode()
            val shareRefId = ShareSecurity.generateShareRefId()
            val lookupHash = ShareSecurity.hashOtpLookup(otpDigits)
            val sessionOtpHash = ShareSecurity.hashSessionOtp(sessionRef.id, otpDigits)
            val nowMillis = System.currentTimeMillis()
            val expiresAtMillis = nowMillis + (duration.minutes * 60L * 1000L)
            val expiresTimestamp = Timestamp(Date(expiresAtMillis))
            val scopedSnapshot = buildScopedSnapshot(child, categories)
            val selectedIds = categories.map { it.name }

            val parentRefHashes = buildList {
                ShareSecurity.hashParentReference(shareRefId)?.let { add(it) }
                auth.currentUser?.email?.let { ShareSecurity.hashParentReference(it)?.let { h -> add(h) } }
                auth.currentUser?.phoneNumber?.let { ShareSecurity.hashParentReference(it)?.let { h -> add(h) } }
            }.distinct().take(5)

            val sessionPayload = mapOf(
                "ownerUserId" to uid,
                "childId" to child.id,
                "mode" to ShareMode.OTP.name,
                "selectedCategories" to selectedIds,
                "selectedRecordIds" to selectedIds,
                "scopedSnapshot" to scopedSnapshot,
                "durationMinutes" to duration.minutes,
                "shareRefId" to shareRefId,
                "parentRefHashes" to parentRefHashes,
                "otpHash" to sessionOtpHash,
                "failedAttempts" to 0L,
                "maxAttempts" to ShareSecurity.MAX_OTP_ATTEMPTS.toLong(),
                "revoked" to false,
                "expiresAt" to expiresTimestamp,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            val lookupRef = db.collection("otp_lookups").document(lookupHash)
            val lookupPayload = mapOf(
                "ownerUserId" to uid,
                "sessionId" to sessionRef.id,
                "revoked" to false,
                "expiresAt" to expiresTimestamp,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            db.runBatch { batch ->
                batch.set(sessionRef, sessionPayload)
                batch.set(lookupRef, lookupPayload)
                parentRefHashes.forEach { refHash ->
                    val refDoc = db.collection("parent_ref_lookups").document(refHash)
                    batch.set(refDoc, lookupPayload)
                }
            }.await()

            SecurityLogger.info("Share", "OTP share session created")

            Result.success(
                ActiveParentShare(
                    sessionId = sessionRef.id,
                    childId = child.id,
                    childDisplayName = child.fullName,
                    mode = ShareMode.OTP,
                    selectedCategories = categories,
                    duration = duration,
                    expiresAtMillis = expiresAtMillis,
                    shareRefId = shareRefId,
                    parentRefHashes = parentRefHashes,
                    otpCode = otpDigits,
                    otpLookupHash = lookupHash,
                    revoked = false,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(IllegalStateException(msg, e))
        }
    }

    suspend fun revokeSession(session: ActiveParentShare): Result<Unit> {
        val docPath = "share_sessions/${session.sessionId}"
        return try {
            requireUserId()
            val sessionRef = db.collection("share_sessions").document(session.sessionId)
            val updateFields = mapOf(
                "revoked" to true,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (session.mode == ShareMode.OTP) {
                db.runBatch { batch ->
                    batch.update(sessionRef, updateFields)
                    session.otpLookupHash?.takeIf { it.isNotBlank() }?.let { lookupHash ->
                        batch.update(db.collection("otp_lookups").document(lookupHash), updateFields)
                    }
                    session.parentRefHashes.forEach { refHash ->
                        batch.update(db.collection("parent_ref_lookups").document(refHash), updateFields)
                    }
                }.await()
            } else {
                sessionRef.update(updateFields).await()
            }
            SecurityLogger.info("Share", "Share session revoked")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(IllegalStateException(msg, e))
        }
    }

    /**
     * Doctor Mode 1: Resolves an opaque QR session reference and validates:
     * signature/hash match, 30-minute rotation window, revocation, and expiry.
     */
    suspend fun verifyQrReference(rawPayload: String): DoctorVerifyResult {
        val parsed = ShareSecurity.parseQrPayload(rawPayload)
            ?: return DoctorVerifyResult.Failure(
                DoctorAccessError.InvalidInput("Not a valid PediVault QR session code.")
            )

        val docPath = "share_sessions/${parsed.sessionId}"
        return try {
            requireUserId()
            val snapshot = db.collection("share_sessions").document(parsed.sessionId).get().await()
            if (!snapshot.exists()) {
                return DoctorVerifyResult.Failure(
                    DoctorAccessError.NotFoundOrExpired("This QR session was not found or has expired.")
                )
            }
            val session = snapshot.toObject(
                ShareSession::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            ) ?: return DoctorVerifyResult.Failure(
                DoctorAccessError.NotFoundOrExpired("Unable to read this share session.")
            )

            if (session.parsedMode != ShareMode.QR) {
                return DoctorVerifyResult.Failure(
                    DoctorAccessError.InvalidInput("This reference is not a QR sharing session.")
                )
            }
            if (session.revoked) {
                return DoctorVerifyResult.Failure(
                    DoctorAccessError.Revoked("Access has been revoked by the parent.")
                )
            }
            val now = System.currentTimeMillis()
            val expiresAtMillis = session.expiresAt?.toDate()?.time ?: 0L
            if (expiresAtMillis <= now) {
                return DoctorVerifyResult.Failure(
                    DoctorAccessError.NotFoundOrExpired("This sharing session has expired.")
                )
            }
            val storedHash = session.qrTokenHash
            val scannedHash = ShareSecurity.hashQrToken(parsed.token)
            if (storedHash.isNullOrBlank() || !ShareSecurity.constantTimeEquals(storedHash, scannedHash)) {
                return DoctorVerifyResult.Failure(
                    DoctorAccessError.RotatedToken("This QR code has rotated. Please scan the parent's latest code.")
                )
            }
            val rotatedAtMillis = session.qrRotatedAt?.toDate()?.time ?: now
            if (now - rotatedAtMillis > ShareSecurity.QR_ROTATION_INTERVAL_MS + ShareSecurity.QR_ROTATION_CLOCK_SKEW_MS) {
                return DoctorVerifyResult.Failure(
                    DoctorAccessError.RotatedToken("This QR token passed its 30-minute window. Ask the parent to refresh.")
                )
            }

            SecurityLogger.info("Share", "QR session verified successfully")
            DoctorVerifyResult.Success(
                ScopedDoctorView(
                    sessionId = session.id,
                    accessMode = ShareMode.QR,
                    categories = session.parsedCategories,
                    selectedRecordIds = session.effectiveRecordIds,
                    fields = session.scopedSnapshot,
                    expiresAtMillis = expiresAtMillis,
                    durationMinutes = session.durationMinutes.toInt(),
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            handleFirestoreError(e, OperationType.GET, docPath)
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                DoctorVerifyResult.Failure(
                    DoctorAccessError.Revoked("This session is revoked, expired, or no longer accessible.")
                )
            } else {
                DoctorVerifyResult.Failure(
                    DoctorAccessError.NetworkError("Unable to reach Cloud Firestore. Please try again.")
                )
            }
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            DoctorVerifyResult.Failure(
                DoctorAccessError.NetworkError("Could not validate QR code. Please try again.")
            )
        }
    }

    /**
     * Doctor Mode 2: Validates Parent Reference (phone, email, or short share reference ID)
     * plus 6-digit OTP against the matching share_sessions record:
     * - isRevoked == false
     * - now < expiresAt
     * - failedAttempts < 5
     * - constant-time OTP hash match
     * Increments failedAttempts on OTP mismatch. Never logs OTPs, references, or medical fields.
     */
    suspend fun verifyOtpWithParentReference(
        rawParentReference: String,
        rawOtp: String,
    ): DoctorVerifyResult {
        val cleanRef = rawParentReference.trim()
        val refHash = ShareSecurity.hashParentReference(cleanRef)
        if (cleanRef.isBlank() || refHash == null) {
            return DoctorVerifyResult.Failure(
                DoctorAccessError.InvalidInput(
                    "Enter the parent's phone number, email address, or share reference ID."
                )
            )
        }

        val cleanOtp = ShareSecurity.sanitizeOtpInput(rawOtp)
        if (!ShareSecurity.isValidOtpFormat(cleanOtp)) {
            return DoctorVerifyResult.Failure(
                DoctorAccessError.InvalidInput("Enter all 6 digits of the one-time passcode.")
            )
        }

        return try {
            requireUserId()

            var resolvedSessionId = ""
            val refSnap = db.collection("parent_ref_lookups").document(refHash).get().await()
            if (refSnap.exists()) {
                if (refSnap.getBoolean("revoked") == true) {
                    return DoctorVerifyResult.Failure(
                        DoctorAccessError.Revoked("Access has been revoked by the parent.")
                    )
                }
                val refExpiry = refSnap.getTimestamp("expiresAt")?.toDate()?.time ?: 0L
                if (refExpiry <= System.currentTimeMillis()) {
                    return DoctorVerifyResult.Failure(
                        DoctorAccessError.NotFoundOrExpired("This sharing session has expired.")
                    )
                }
                resolvedSessionId = refSnap.getString("sessionId").orEmpty()
            } else if (ShareSecurity.isSafeSessionId(cleanRef)) {
                // Support direct Firestore session ID fallback if pasted directly.
                resolvedSessionId = cleanRef
            }

            if (resolvedSessionId.isBlank()) {
                return DoctorVerifyResult.Failure(
                    DoctorAccessError.NotFoundOrExpired(
                        "No active sharing session found for that Parent Reference."
                    )
                )
            }

            val sessionSnap = db.collection("share_sessions").document(resolvedSessionId).get().await()
            if (!sessionSnap.exists()) {
                return DoctorVerifyResult.Failure(
                    DoctorAccessError.NotFoundOrExpired("No active sharing session found.")
                )
            }
            val session = sessionSnap.toObject(
                ShareSession::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            ) ?: return DoctorVerifyResult.Failure(
                DoctorAccessError.NotFoundOrExpired("Unable to open this shared session.")
            )

            if (session.parsedMode != ShareMode.OTP) {
                return DoctorVerifyResult.Failure(
                    DoctorAccessError.InvalidInput("This reference is not an OTP sharing session.")
                )
            }
            if (session.isRevoked) {
                return DoctorVerifyResult.Failure(
                    DoctorAccessError.Revoked("Access has been revoked by the parent.")
                )
            }
            val now = System.currentTimeMillis()
            val sessionExpiry = session.expiresAt?.toDate()?.time ?: 0L
            if (now >= sessionExpiry) {
                return DoctorVerifyResult.Failure(
                    DoctorAccessError.NotFoundOrExpired("This sharing session has expired.")
                )
            }
            val maxAttempts = session.maxAttempts.coerceAtMost(ShareSecurity.MAX_OTP_ATTEMPTS.toLong())
            if (session.failedAttempts >= maxAttempts) {
                return DoctorVerifyResult.Failure(
                    DoctorAccessError.LockedOut(0L, "Maximum verification attempts (5) reached for this session.")
                )
            }

            val expectedHash = session.otpHash
            val computedHash = ShareSecurity.hashSessionOtp(session.id, cleanOtp)
            if (expectedHash.isNullOrBlank() || !ShareSecurity.constantTimeEquals(expectedHash, computedHash)) {
                recordFailedAttempt(session.id)
                val remaining = (maxAttempts - (session.failedAttempts + 1L)).coerceAtLeast(0L)
                return if (remaining <= 0L) {
                    DoctorVerifyResult.Failure(
                        DoctorAccessError.LockedOut(
                            ShareSecurity.LOCAL_LOCKOUT_MS / 1000L,
                            "Incorrect OTP. Maximum verification attempts reached.",
                        )
                    )
                } else {
                    DoctorVerifyResult.Failure(
                        DoctorAccessError.InvalidInput(
                            "Incorrect 6-digit OTP. $remaining attempt${if (remaining == 1L) "" else "s"} remaining."
                        )
                    )
                }
            }

            SecurityLogger.info("Share", "OTP session verified via parent reference")
            DoctorVerifyResult.Success(
                ScopedDoctorView(
                    sessionId = session.id,
                    accessMode = ShareMode.OTP,
                    categories = session.parsedCategories,
                    selectedRecordIds = session.effectiveRecordIds,
                    fields = session.scopedSnapshot,
                    expiresAtMillis = sessionExpiry,
                    durationMinutes = session.durationMinutes.toInt(),
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            handleFirestoreError(e, OperationType.GET, "parent_ref_lookups/{refHash}")
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                DoctorVerifyResult.Failure(
                    DoctorAccessError.Revoked("Access denied: this session is revoked, expired, or locked.")
                )
            } else {
                DoctorVerifyResult.Failure(
                    DoctorAccessError.NetworkError("Unable to verify code right now. Please try again.")
                )
            }
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "parent_ref_lookups/{refHash}")
            DoctorVerifyResult.Failure(
                DoctorAccessError.NetworkError("Unable to verify code right now. Please try again.")
            )
        }
    }

    /**
     * Observes a verified share session in real time so parent revocation or expiry
     * immediately locks the Doctor read-only view and clears AI Assistant context.
     */
    fun observeSessionStatus(sessionId: String): Flow<DoctorSessionStatus> =
        db.collection("share_sessions").document(sessionId)
            .snapshots()
            .map { snapshot ->
                if (!snapshot.exists()) return@map DoctorSessionStatus.Expired
                val session = snapshot.toObject(
                    ShareSession::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                ) ?: return@map DoctorSessionStatus.Expired
                when {
                    session.isRevoked -> DoctorSessionStatus.Revoked
                    session.failedAttempts >= session.maxAttempts -> DoctorSessionStatus.Locked
                    (session.expiresAt?.toDate()?.time ?: 0L) <= System.currentTimeMillis() ->
                        DoctorSessionStatus.Expired
                    else -> DoctorSessionStatus.Active
                }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                if (firestoreError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    emit(DoctorSessionStatus.Revoked)
                }
            }

    private suspend fun recordFailedAttempt(sessionId: String) {
        try {
            db.collection("share_sessions").document(sessionId)
                .update(
                    mapOf(
                        "failedAttempts" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
        } catch (_: Exception) {
            SecurityLogger.warn("Share", "Could not increment failed attempt counter")
        }
    }
}
