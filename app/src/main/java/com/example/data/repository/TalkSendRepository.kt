package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.MessageDeliveryStatus
import com.example.data.model.PersonalVoiceProfile
import com.example.data.model.PocObservedOutcome
import com.example.data.model.PocVariant
import com.example.data.model.RecentContact
import com.example.data.model.UserSettings
import com.example.data.model.VoiceMessageRecord
import com.example.data.model.VoiceMode
import com.example.data.model.VoiceSampleType
import com.example.data.model.WhatsAppPocRun
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class TalkSendRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    fun observeUserSettings(userId: String): Flow<UserSettings?> =
        db.collection("users").document(userId)
            .snapshots()
            .map { snapshot ->
                if (!snapshot.exists()) null
                else snapshot.toObject(UserSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }

    fun observeRecentContacts(userId: String): Flow<List<RecentContact>> =
        db.collection("users").document(userId)
            .collection("recentContacts")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(RecentContact::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }

    fun observeVoiceMessages(userId: String): Flow<List<VoiceMessageRecord>> =
        db.collection("users").document(userId)
            .collection("voiceMessages")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(VoiceMessageRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }

    fun observeVoiceProfiles(userId: String): Flow<List<PersonalVoiceProfile>> =
        db.collection("users").document(userId)
            .collection("voiceProfiles")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(PersonalVoiceProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }

    fun observePocRuns(userId: String): Flow<List<WhatsAppPocRun>> =
        db.collection("users").document(userId)
            .collection("pocResults")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(WhatsAppPocRun::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }

    suspend fun ensureUserSettings(displayName: String): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val safeName = displayName.trim().take(100)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "voiceMode" to VoiceMode.NATURAL_AI.name,
                    "selectedVoiceId" to "aria_warm",
                    "speakingSpeed" to 1.0,
                    "personalVoiceConsent" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateVoicePreferences(
        voiceMode: VoiceMode,
        selectedVoiceId: String,
        speakingSpeed: Double
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val path = "users/$uid"
        return try {
            val boundedSpeed = speakingSpeed.coerceIn(0.5, 2.0)
            val boundedVoiceId = selectedVoiceId.trim().ifBlank { "aria_warm" }.take(60)
            db.collection("users").document(uid).update(
                mapOf(
                    "voiceMode" to voiceMode.name,
                    "selectedVoiceId" to boundedVoiceId,
                    "speakingSpeed" to boundedSpeed,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setPersonalVoiceConsent(granted: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val path = "users/$uid"
        return try {
            val updates = mutableMapOf<String, Any>(
                "personalVoiceConsent" to granted,
                "consentUpdatedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!granted) {
                updates["voiceMode"] = VoiceMode.NATURAL_AI.name
            }
            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertRecentContact(
        displayName: String,
        phoneNumber: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val safeName = displayName.trim().ifBlank { "Unknown" }.take(120)
        val safePhone = phoneNumber.trim().ifBlank { "No number" }.take(40)
        val contactId = buildSafeContactId(safeName, safePhone)
        val path = "users/$uid/recentContacts/$contactId"
        return try {
            val docRef = db.collection("users").document(uid)
                .collection("recentContacts").document(contactId)
            val existing = docRef.get().await()
            val initials = safeName.split(" ")
                .filter { it.isNotBlank() }
                .take(2)
                .joinToString("") { it.first().uppercase() }
                .ifBlank { "?" }
                .take(4)

            if (existing.exists()) {
                val currentCount = (existing.getLong("usageCount") ?: 0L).coerceAtMost(99999L)
                docRef.update(
                    mapOf(
                        "displayName" to safeName,
                        "phoneNumber" to safePhone,
                        "initials" to initials,
                        "usageCount" to currentCount + 1L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to safeName,
                        "phoneNumber" to safePhone,
                        "initials" to initials,
                        "usageCount" to 1L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveVoiceMessage(
        messageId: String?,
        recipientName: String,
        recipientPhone: String,
        messageText: String,
        voiceMode: VoiceMode,
        voiceLabel: String,
        durationMs: Long,
        deliveryStatus: MessageDeliveryStatus,
        localFileName: String,
        mimeType: String,
        waveformPeaks: List<Double>
    ): Result<String> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val docId = messageId?.takeIf { it.isNotBlank() } ?: "msg_${UUID.randomUUID()}"
        val path = "users/$uid/voiceMessages/$docId"
        return try {
            val docRef = db.collection("users").document(uid)
                .collection("voiceMessages").document(docId)
            val safePeaks = waveformPeaks.take(64).map { it.coerceIn(0.05, 1.0) }
            val safeName = recipientName.trim().ifBlank { "Contact" }.take(120)
            val safePhone = recipientPhone.trim().ifBlank { "Unknown" }.take(40)
            val safeText = messageText.trim().ifBlank { "Voice message" }.take(2000)
            val safeVoiceLabel = voiceLabel.trim().ifBlank { voiceMode.label }.take(80)
            val safeDuration = durationMs.coerceIn(0L, 600_000L)
            val safeFile = localFileName.trim().take(160)
            val safeMime = mimeType.trim().take(80)

            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "recipientName" to safeName,
                        "recipientPhone" to safePhone,
                        "messageText" to safeText,
                        "voiceMode" to voiceMode.name,
                        "voiceLabel" to safeVoiceLabel,
                        "durationMs" to safeDuration,
                        "deliveryStatus" to deliveryStatus.name,
                        "localFileName" to safeFile,
                        "mimeType" to safeMime,
                        "waveformPeaks" to safePeaks,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "recipientName" to safeName,
                        "recipientPhone" to safePhone,
                        "messageText" to safeText,
                        "voiceMode" to voiceMode.name,
                        "voiceLabel" to safeVoiceLabel,
                        "durationMs" to safeDuration,
                        "deliveryStatus" to deliveryStatus.name,
                        "localFileName" to safeFile,
                        "mimeType" to safeMime,
                        "waveformPeaks" to safePeaks,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMessageStatus(
        messageId: String,
        deliveryStatus: MessageDeliveryStatus
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val path = "users/$uid/voiceMessages/$messageId"
        return try {
            require(messageId.isNotBlank()) { "messageId must not be blank" }
            db.collection("users").document(uid)
                .collection("voiceMessages").document(messageId)
                .update(
                    mapOf(
                        "deliveryStatus" to deliveryStatus.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteVoiceMessage(messageId: String): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val path = "users/$uid/voiceMessages/$messageId"
        return try {
            require(messageId.isNotBlank()) { "messageId must not be blank" }
            db.collection("users").document(uid)
                .collection("voiceMessages").document(messageId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearAllVoiceMessages(): Result<List<String>> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val path = "users/$uid/voiceMessages"
        return try {
            val docs = db.collection("users").document(uid)
                .collection("voiceMessages").get().await()
            val fileNames = docs.documents.mapNotNull { it.getString("localFileName") }
            val batch = db.batch()
            docs.documents.forEach { batch.delete(it.reference) }
            batch.commit().await()
            Result.success(fileNames)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveVoiceProfile(
        label: String,
        sampleType: VoiceSampleType,
        transcript: String,
        durationMs: Long,
        localFileName: String
    ): Result<String> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val docId = "vp_${UUID.randomUUID()}"
        val path = "users/$uid/voiceProfiles/$docId"
        return try {
            require(localFileName.isNotBlank()) { "localFileName required" }
            db.collection("users").document(uid)
                .collection("voiceProfiles").document(docId)
                .set(
                    mapOf(
                        "userId" to uid,
                        "label" to label.trim().ifBlank { "Personal Voice Take" }.take(80),
                        "sampleType" to sampleType.name,
                        "transcript" to transcript.trim().take(1000),
                        "durationMs" to durationMs.coerceIn(0L, 300_000L),
                        "localFileName" to localFileName.trim().take(160),
                        "consentGranted" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteVoiceProfile(profileId: String): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val path = "users/$uid/voiceProfiles/$profileId"
        return try {
            db.collection("users").document(uid)
                .collection("voiceProfiles").document(profileId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearAllVoiceProfiles(): Result<List<String>> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val path = "users/$uid/voiceProfiles"
        return try {
            val docs = db.collection("users").document(uid)
                .collection("voiceProfiles").get().await()
            val fileNames = docs.documents.mapNotNull { it.getString("localFileName") }
            val batch = db.batch()
            docs.documents.forEach { batch.delete(it.reference) }
            batch.commit().await()
            Result.success(fileNames)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun recordPocRun(
        variant: PocVariant,
        notes: String
    ): Result<String> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val docId = "poc_${UUID.randomUUID()}"
        val path = "users/$uid/pocResults/$docId"
        return try {
            db.collection("users").document(uid)
                .collection("pocResults").document(docId)
                .set(
                    mapOf(
                        "userId" to uid,
                        "variantId" to variant.name,
                        "containerFormat" to variant.containerFormat.take(40),
                        "mimeType" to variant.mimeType.take(80),
                        "targetPackage" to variant.targetPackage.take(80),
                        "observedOutcome" to PocObservedOutcome.PENDING_DEVICE_TEST.name,
                        "notes" to notes.trim().take(500),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePocOutcome(
        runId: String,
        outcome: PocObservedOutcome,
        notes: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val path = "users/$uid/pocResults/$runId"
        return try {
            db.collection("users").document(uid)
                .collection("pocResults").document(runId)
                .update(
                    mapOf(
                        "observedOutcome" to outcome.name,
                        "notes" to notes.trim().take(500),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private fun buildSafeContactId(name: String, phone: String): String {
        val raw = "${name}_${phone}".lowercase()
            .replace(Regex("[^a-z0-9_\\-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
        return raw.ifBlank { "contact_${UUID.randomUUID()}" }.take(100)
    }
}
