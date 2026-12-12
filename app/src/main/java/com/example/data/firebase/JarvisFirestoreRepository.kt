package com.example.data.firebase

import android.util.Log
import com.example.data.model.BlueprintLimits
import com.example.data.model.ChatMessageDoc
import com.example.data.model.ConversationSummary
import com.example.data.model.JarvisMode
import com.example.data.model.SourceLink
import com.example.data.model.UiChatMessage
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

private const val TAG = "JarvisFirestoreRepo"

class JarvisFirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    private fun requireUserId(expectedUid: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("L'utilisateur doit être connecté avec Google.")
        if (expectedUid != null) {
            check(uid == expectedUid) { "Changement de compte détecté ; écriture annulée." }
        }
        return validateId(uid, "utilisateur")
    }

    private fun validateId(id: String, label: String): String {
        val trimmed = id.trim()
        require(
            trimmed.isNotEmpty() &&
                trimmed.length <= BlueprintLimits.ID_MAX_LENGTH &&
                BlueprintLimits.ID_REGEX.matches(trimmed)
        ) { "Identifiant $label invalide." }
        return trimmed
    }

    fun newConversationId(): String = UUID.randomUUID().toString()

    suspend fun ensureUserProfile(user: FirebaseUser): Result<String> {
        val uid = user.uid.trim()
        val path = "users/$uid"
        return try {
            val validUid = requireUserId(uid)
            val email = (user.email ?: "").trim().take(BlueprintLimits.EMAIL_MAX_LENGTH)
            require(email.length >= BlueprintLimits.EMAIL_MIN_LENGTH) {
                "Adresse e-mail Google vérifiée requise."
            }
            val displayName = (user.displayName ?: "").trim().take(BlueprintLimits.DISPLAY_NAME_MAX_LENGTH)
            val docRef = db.collection("users").document(validUid)
            val snap = docRef.get().await()

            if (!snap.exists()) {
                val payload = buildMap<String, Any> {
                    put("uid", validUid)
                    put("email", email)
                    if (displayName.isNotEmpty()) put("displayName", displayName)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(payload).await()
                return Result.success("")
            }

            val profile = snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val needsUpdate = profile?.email != email ||
                (displayName.isNotEmpty() && profile?.displayName != displayName)

            if (needsUpdate) {
                val updates = buildMap<String, Any> {
                    put("email", email)
                    if (displayName.isNotEmpty()) put("displayName", displayName)
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(updates).await()
            }

            Result.success(profile?.memoryNote.orEmpty())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveUserMemoryNote(uid: String, memoryNote: String): Result<String> {
        val path = "users/$uid"
        return try {
            val validUid = requireUserId(uid)
            val safeNote = memoryNote.trim().take(BlueprintLimits.MEMORY_NOTE_MAX_LENGTH)
            db.collection("users").document(validUid).update(
                mapOf(
                    "memoryNote" to safeNote,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(safeNote)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeConversations(uid: String): Flow<List<ConversationSummary>> = flow {
        val validUid = requireUserId(uid)
        val path = "users/$validUid/conversations"
        emitAll(
            db.collection("users")
                .document(validUid)
                .collection("conversations")
                .whereEqualTo("ownerId", validUid)
                .limit(50)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ConversationSummary::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    ).sortedByDescending { conv ->
                        conv.updatedAt ?: conv.createdAt ?: Timestamp(0, 0)
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == validUid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun loadConversationMessages(
        uid: String,
        conversationId: String,
    ): Result<List<UiChatMessage>> {
        val path = "users/$uid/conversations/$conversationId/messages"
        return try {
            val validUid = requireUserId(uid)
            val validConvId = validateId(conversationId, "conversation")

            val snapshot = db.collection("users")
                .document(validUid)
                .collection("conversations")
                .document(validConvId)
                .collection("messages")
                .whereEqualTo("ownerId", validUid)
                .limit(100)
                .get()
                .await()

            val docs = snapshot.toObjects(
                ChatMessageDoc::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            ).sortedWith(
                compareBy<ChatMessageDoc>(
                    { it.createdAt?.seconds ?: 0L },
                    { it.createdAt?.nanoseconds ?: 0 },
                    { if (it.role == "user") 0 else 1 },
                    { it.id },
                )
            )

            val uiMessages = docs.map { doc ->
                val (cleanContent, parsedSources) = if (doc.role == "assistant") {
                    splitPersistedSources(doc.content)
                } else {
                    doc.content to emptyList()
                }
                UiChatMessage(
                    id = doc.id,
                    role = if (doc.role == "assistant") "assistant" else "user",
                    content = cleanContent,
                    mode = doc.mode?.let { JarvisMode.fromWire(it) },
                    modelUsed = doc.modelUsed,
                    sources = parsedSources,
                    isStreaming = false,
                )
            }
            Result.success(uiMessages)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun renameConversation(
        uid: String,
        conversationId: String,
        title: String,
    ): Result<String> {
        val path = "users/$uid/conversations/$conversationId"
        return try {
            val validUid = requireUserId(uid)
            val validConvId = validateId(conversationId, "conversation")
            val safeTitle = title.trim()
                .replace(Regex("\\s+"), " ")
                .take(BlueprintLimits.TITLE_MAX_LENGTH)
                .ifEmpty { "Conversation" }

            db.collection("users")
                .document(validUid)
                .collection("conversations")
                .document(validConvId)
                .update(
                    mapOf(
                        "title" to safeTitle,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(safeTitle)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteConversation(uid: String, conversationId: String): Result<Unit> {
        val path = "users/$uid/conversations/$conversationId"
        return try {
            val validUid = requireUserId(uid)
            val validConvId = validateId(conversationId, "conversation")
            val convRef = db.collection("users")
                .document(validUid)
                .collection("conversations")
                .document(validConvId)

            val msgsSnap = convRef.collection("messages")
                .whereEqualTo("ownerId", validUid)
                .limit(100)
                .get()
                .await()

            if (!msgsSnap.isEmpty) {
                val batch = db.batch()
                msgsSnap.documents.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            convRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveExchange(
        uid: String,
        conversationId: String,
        isNewConversation: Boolean,
        titleSource: String,
        userContent: String,
        assistantContent: String,
        mode: JarvisMode,
        modelUsed: String,
        previousMessageCount: Int,
    ): Result<Pair<String, String>> {
        val convPath = "users/$uid/conversations/$conversationId"
        return try {
            val validUid = requireUserId(uid)
            val validConvId = validateId(conversationId, "conversation")

            val safeTitle = titleSource.trim()
                .replace(Regex("\\s+"), " ")
                .ifEmpty { "Nouvelle conversation" }
                .take(BlueprintLimits.TITLE_MAX_LENGTH)
            val safeUserContent = userContent.trim()
                .ifEmpty { "Message" }
                .take(BlueprintLimits.CONTENT_MAX_LENGTH)
            val safeAssistantContent = assistantContent.trim()
                .ifEmpty { "Je n'ai pas pu produire de réponse." }
                .take(BlueprintLimits.CONTENT_MAX_LENGTH)
            val safeModelUsed = modelUsed.trim()
                .ifEmpty { "gemini-4-hydrogen" }
                .take(BlueprintLimits.MODEL_MAX_LENGTH)

            val convRef = db.collection("users")
                .document(validUid)
                .collection("conversations")
                .document(validConvId)
            val userMsgRef = convRef.collection("messages").document()
            val assistantMsgRef = convRef.collection("messages").document()

            val nextCount = (previousMessageCount.coerceAtLeast(0) + 2).coerceAtMost(10000)
            val batch = db.batch()

            if (isNewConversation) {
                batch.set(
                    convRef,
                    mapOf(
                        "ownerId" to validUid,
                        "title" to safeTitle,
                        "lastMode" to mode.wireValue,
                        "messageCount" to nextCount,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            } else {
                batch.update(
                    convRef,
                    mapOf(
                        "lastMode" to mode.wireValue,
                        "messageCount" to nextCount,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }

            batch.set(
                userMsgRef,
                mapOf(
                    "ownerId" to validUid,
                    "conversationId" to validConvId,
                    "role" to "user",
                    "content" to safeUserContent,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )

            batch.set(
                assistantMsgRef,
                mapOf(
                    "ownerId" to validUid,
                    "conversationId" to validConvId,
                    "role" to "assistant",
                    "content" to safeAssistantContent,
                    "mode" to mode.wireValue,
                    "modelUsed" to safeModelUsed,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )

            batch.commit().await()
            Result.success(userMsgRef.id to assistantMsgRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, convPath)
            Result.failure(e)
        }
    }

    suspend fun replaceAssistantMessage(
        uid: String,
        conversationId: String,
        oldMessageId: String?,
        assistantContent: String,
        mode: JarvisMode,
        modelUsed: String,
        messageCount: Int,
    ): Result<String> {
        val convPath = "users/$uid/conversations/$conversationId"
        return try {
            val validUid = requireUserId(uid)
            val validConvId = validateId(conversationId, "conversation")

            val convRef = db.collection("users")
                .document(validUid)
                .collection("conversations")
                .document(validConvId)
            val newAssistantRef = convRef.collection("messages").document()

            val safeAssistantContent = assistantContent.trim()
                .ifEmpty { "Je n'ai pas pu produire de réponse." }
                .take(BlueprintLimits.CONTENT_MAX_LENGTH)
            val safeModelUsed = modelUsed.trim()
                .ifEmpty { "gemini-4-hydrogen" }
                .take(BlueprintLimits.MODEL_MAX_LENGTH)

            val batch = db.batch()
            if (!oldMessageId.isNullOrBlank() &&
                !oldMessageId.startsWith("streaming_") &&
                !oldMessageId.startsWith("temp_") &&
                BlueprintLimits.ID_REGEX.matches(oldMessageId)
            ) {
                batch.delete(convRef.collection("messages").document(oldMessageId))
            }

            batch.set(
                newAssistantRef,
                mapOf(
                    "ownerId" to validUid,
                    "conversationId" to validConvId,
                    "role" to "assistant",
                    "content" to safeAssistantContent,
                    "mode" to mode.wireValue,
                    "modelUsed" to safeModelUsed,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )

            batch.update(
                convRef,
                mapOf(
                    "lastMode" to mode.wireValue,
                    "messageCount" to messageCount.coerceIn(1, 10000),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )

            batch.commit().await()
            Result.success(newAssistantRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to replace assistant message", e)
            handleFirestoreError(e, OperationType.WRITE, convPath)
            Result.failure(e)
        }
    }

    private fun splitPersistedSources(raw: String): Pair<String, List<SourceLink>> {
        val marker = "\n\nSources :\n"
        val idx = raw.indexOf(marker)
        if (idx < 0) return raw to emptyList()
        val body = raw.substring(0, idx).trim()
        val sourcesBlock = raw.substring(idx + marker.length)
        val links = sourcesBlock.lineSequence()
            .mapNotNull { line ->
                val cleaned = line.trim().removePrefix("- ").trim()
                val splitIdx = cleaned.lastIndexOf(" : https://").takeIf { it >= 0 }
                    ?: cleaned.lastIndexOf(" : http://")
                if (splitIdx > 0) {
                    val title = cleaned.substring(0, splitIdx).trim()
                    val uri = cleaned.substring(splitIdx + 3).trim()
                    if (uri.startsWith("http://") || uri.startsWith("https://")) {
                        SourceLink(title = title.ifEmpty { uri }, uri = uri)
                    } else null
                } else null
            }
            .toList()
        return if (links.isEmpty()) raw to emptyList() else body to links
    }
}
