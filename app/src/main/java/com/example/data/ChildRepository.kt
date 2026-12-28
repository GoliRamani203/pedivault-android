package com.example.data

import com.example.model.ChildFormInput
import com.example.model.ChildProfile
import com.example.security.InputValidator
import com.example.security.OperationType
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

class ChildRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    private fun requireUserId(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before writing child records.")
        check(uid == expectedUserId) { "Authenticated user changed; refusing cross-user operation." }
        return uid
    }

    /**
     * Observes strictly /users/{userId}/children using path-wildcard ownership isolation.
     */
    fun observeChildren(userId: String): Flow<List<ChildProfile>> =
        db.collection("users").document(userId).collection("children")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    ChildProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                if (auth.currentUser?.uid == userId && (firestoreError ?: error) is Exception) {
                    handleFirestoreError(firestoreError ?: error, OperationType.LIST, "users/$userId/children")
                }
                throw error
            }

    suspend fun addChild(userId: String, input: ChildFormInput): Result<Unit> {
        var docPath = "users/$userId/children"
        return try {
            val uid = requireUserId(userId)
            val validation = InputValidator.validateChildForm(input)
            require(validation.isValid) {
                validation.fieldErrors.values.firstOrNull() ?: "Invalid child profile details."
            }
            val docRef = db.collection("users").document(uid).collection("children").document()
            docPath = docRef.path

            val trimmedNotes = input.notes.trim().ifEmpty { null }
            @Suppress("UNCHECKED_CAST")
            val payload = mapOf(
                "userId" to uid,
                "fullName" to input.fullName.trim(),
                "dateOfBirth" to input.dateOfBirth.trim(),
                "bloodGroup" to input.bloodGroup,
                "allergies" to input.allergies.trim(),
                "emergencyContactName" to input.emergencyContactName.trim(),
                "emergencyContactPhone" to input.emergencyContactPhone.trim(),
                "notes" to trimmedNotes,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null } as Map<String, Any>

            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val friendlyMessage = handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(IllegalStateException(friendlyMessage, e))
        }
    }

    suspend fun updateChild(userId: String, childId: String, input: ChildFormInput): Result<Unit> {
        var docPath = "users/$userId/children/$childId"
        return try {
            val uid = requireUserId(userId)
            require(childId.isNotBlank()) { "Child profile ID is required." }
            val validation = InputValidator.validateChildForm(input)
            require(validation.isValid) {
                validation.fieldErrors.values.firstOrNull() ?: "Invalid child profile details."
            }
            val docRef = db.collection("users").document(uid).collection("children").document(childId)
            docPath = docRef.path

            val trimmedNotes = input.notes.trim()
            val updateMap = mutableMapOf<String, Any>(
                "fullName" to input.fullName.trim(),
                "dateOfBirth" to input.dateOfBirth.trim(),
                "bloodGroup" to input.bloodGroup,
                "allergies" to input.allergies.trim(),
                "emergencyContactName" to input.emergencyContactName.trim(),
                "emergencyContactPhone" to input.emergencyContactPhone.trim(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            // Keep notes empty string or FieldValue.delete() if cleared so optional field passes schema cleanly.
            updateMap["notes"] = if (trimmedNotes.isEmpty()) FieldValue.delete() else trimmedNotes

            docRef.update(updateMap).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val friendlyMessage = handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(IllegalStateException(friendlyMessage, e))
        }
    }

    suspend fun deleteChild(userId: String, childId: String): Result<Unit> {
        var docPath = "users/$userId/children/$childId"
        return try {
            val uid = requireUserId(userId)
            require(childId.isNotBlank()) { "Child profile ID is required." }
            val docRef = db.collection("users").document(uid).collection("children").document(childId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val friendlyMessage = handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(IllegalStateException(friendlyMessage, e))
        }
    }
}
