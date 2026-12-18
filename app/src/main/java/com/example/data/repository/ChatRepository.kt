package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.AiModelOption
import com.example.data.model.ChatMessage
import com.example.data.model.ChatThread
import com.example.data.model.GeneratedImageRecord
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ChatRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireMatchedUserId(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(uid == expectedUserId) { "Authenticated user mismatch; refusing cross-user access." }
        return uid
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        requireMatchedUserId(userId)
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(user: FirebaseUser): Result<Unit> {
        val docPath = "users/${user.uid}"
        return try {
            val uid = requireMatchedUserId(user.uid)
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            val safeName = (user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
                ?: "NovaChat User").take(100)
            val safeEmail = (user.email ?: "").take(254)
            val safeAvatar = user.photoUrl?.toString()?.take(500)

            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "email" to safeEmail,
                    "name" to safeName,
                    "avatarUrl" to safeAvatar,
                    "customInstructions" to "",
                    "preferredModel" to AiModelOption.HYDROGEN.modelId,
                    "darkMode" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "email" to safeEmail,
                    "name" to safeName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!safeAvatar.isNullOrBlank()) {
                    updates["avatarUrl"] = safeAvatar
                }
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateUserPreferences(
        userId: String,
        customInstructions: String? = null,
        preferredModel: String? = null,
        darkMode: Boolean? = null
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            requireMatchedUserId(userId)
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (customInstructions != null) {
                updates["customInstructions"] = customInstructions.take(2000)
            }
            if (preferredModel != null) {
                updates["preferredModel"] = preferredModel.take(64)
            }
            if (darkMode != null) {
                updates["darkMode"] = darkMode
            }
            db.collection("users").document(userId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    fun observeChats(userId: String): Flow<List<ChatThread>> = flow {
        requireMatchedUserId(userId)
        val path = "users/$userId/chats"
        emitAll(
            db.collection("users").document(userId).collection("chats")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ChatThread::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMessages(userId: String, chatId: String): Flow<List<ChatMessage>> = flow {
        requireMatchedUserId(userId)
        require(chatId.isNotBlank()) { "chatId must not be blank" }
        val path = "users/$userId/chats/$chatId/messages"
        emitAll(
            db.collection("users").document(userId)
                .collection("chats").document(chatId)
                .collection("messages")
                .orderBy("orderIndex", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeGeneratedImages(userId: String): Flow<List<GeneratedImageRecord>> = flow {
        requireMatchedUserId(userId)
        val path = "users/$userId/generatedImages"
        emitAll(
            db.collection("users").document(userId)
                .collection("generatedImages")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(GeneratedImageRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun newChatId(userId: String): String =
        db.collection("users").document(userId).collection("chats").document().id

    fun newMessageId(userId: String, chatId: String): String =
        db.collection("users").document(userId)
            .collection("chats").document(chatId)
            .collection("messages").document().id

    suspend fun createChat(
        userId: String,
        chatId: String,
        title: String,
        model: String,
        persona: String,
        lastMessagePreview: String
    ): Result<Unit> {
        val docPath = "users/$userId/chats/$chatId"
        return try {
            requireMatchedUserId(userId)
            val payload = mapOf(
                "userId" to userId,
                "title" to title.ifBlank { "New Chat" }.take(120),
                "model" to model.take(64),
                "persona" to persona.take(64),
                "pinned" to false,
                "lastMessagePreview" to lastMessagePreview.take(300),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.document(docPath).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun renameChat(userId: String, chatId: String, newTitle: String): Result<Unit> {
        val docPath = "users/$userId/chats/$chatId"
        return try {
            requireMatchedUserId(userId)
            val trimmed = newTitle.trim().ifBlank { "Untitled Chat" }.take(120)
            db.document(docPath).update(
                mapOf(
                    "title" to trimmed,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleChatPinned(userId: String, chatId: String, pinned: Boolean): Result<Unit> {
        val docPath = "users/$userId/chats/$chatId"
        return try {
            requireMatchedUserId(userId)
            db.document(docPath).update(
                mapOf(
                    "pinned" to pinned,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateChatModel(userId: String, chatId: String, model: String): Result<Unit> {
        val docPath = "users/$userId/chats/$chatId"
        return try {
            requireMatchedUserId(userId)
            db.document(docPath).update(
                mapOf(
                    "model" to model.take(64),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateChatPreview(userId: String, chatId: String, preview: String): Result<Unit> {
        val docPath = "users/$userId/chats/$chatId"
        return try {
            requireMatchedUserId(userId)
            db.document(docPath).update(
                mapOf(
                    "lastMessagePreview" to preview.take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createMessage(
        userId: String,
        chatId: String,
        messageId: String,
        role: String,
        content: String,
        model: String,
        orderIndex: Long,
        attachmentNames: List<String> = emptyList(),
        attachmentTypes: List<String> = emptyList(),
        generatedImageBase64: String? = null
    ): Result<Unit> {
        val docPath = "users/$userId/chats/$chatId/messages/$messageId"
        return try {
            requireMatchedUserId(userId)
            val safeNames = attachmentNames.take(5).map { it.take(120) }
            val safeTypes = attachmentTypes.take(5).map { it.take(80) }
            val payload = mutableMapOf<String, Any?>(
                "userId" to userId,
                "chatId" to chatId,
                "role" to role,
                "content" to content.take(50000),
                "model" to model.take(64),
                "feedback" to "none",
                "orderIndex" to orderIndex,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (safeNames.isNotEmpty()) {
                payload["attachmentNames"] = safeNames
                payload["attachmentTypes"] = safeTypes
            }
            if (!generatedImageBase64.isNullOrBlank() && generatedImageBase64.length <= 600000) {
                payload["generatedImageBase64"] = generatedImageBase64
            }
            val cleanPayload = payload.filterValues { it != null } as Map<String, Any>
            db.document(docPath).set(cleanPayload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateMessageContent(
        userId: String,
        chatId: String,
        messageId: String,
        content: String,
        model: String? = null,
        generatedImageBase64: String? = null
    ): Result<Unit> {
        val docPath = "users/$userId/chats/$chatId/messages/$messageId"
        return try {
            requireMatchedUserId(userId)
            val updates = mutableMapOf<String, Any>(
                "content" to content.take(50000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (model != null) {
                updates["model"] = model.take(64)
            }
            if (generatedImageBase64 != null && generatedImageBase64.length <= 600000) {
                updates["generatedImageBase64"] = generatedImageBase64
            }
            db.document(docPath).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateMessageFeedback(
        userId: String,
        chatId: String,
        messageId: String,
        feedback: String
    ): Result<Unit> {
        val docPath = "users/$userId/chats/$chatId/messages/$messageId"
        return try {
            requireMatchedUserId(userId)
            val safeFeedback = if (feedback in listOf("none", "liked", "disliked")) feedback else "none"
            db.document(docPath).update(
                mapOf(
                    "feedback" to safeFeedback,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMessagesFromIndex(
        userId: String,
        chatId: String,
        fromOrderIndex: Long
    ): Result<Unit> {
        val path = "users/$userId/chats/$chatId/messages"
        return try {
            requireMatchedUserId(userId)
            val snapshot = db.collection("users").document(userId)
                .collection("chats").document(chatId)
                .collection("messages")
                .whereGreaterThanOrEqualTo("orderIndex", fromOrderIndex)
                .get()
                .await()
            if (!snapshot.isEmpty) {
                snapshot.documents.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { doc -> batch.delete(doc.reference) }
                    batch.commit().await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteChat(userId: String, chatId: String): Result<Unit> {
        val chatPath = "users/$userId/chats/$chatId"
        return try {
            requireMatchedUserId(userId)
            val messagesSnap = db.collection("users").document(userId)
                .collection("chats").document(chatId)
                .collection("messages")
                .get()
                .await()
            messagesSnap.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
                batch.commit().await()
            }
            db.document(chatPath).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, chatPath)
            Result.failure(e)
        }
    }

    suspend fun saveGeneratedImage(
        userId: String,
        chatId: String?,
        prompt: String,
        imageBase64: String,
        model: String
    ): Result<Unit> {
        val colRef = db.collection("users").document(userId).collection("generatedImages")
        val docRef = colRef.document()
        return try {
            requireMatchedUserId(userId)
            if (imageBase64.length > 600000) {
                return Result.failure(IllegalArgumentException("Compressed image exceeds storage bound"))
            }
            val payload = mutableMapOf<String, Any?>(
                "userId" to userId,
                "chatId" to chatId?.takeIf { it.isNotBlank() }?.take(128),
                "prompt" to prompt.trim().ifBlank { "Generated image" }.take(2000),
                "imageBase64" to imageBase64,
                "model" to model.take(64),
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteGeneratedImage(userId: String, imageId: String): Result<Unit> {
        val docPath = "users/$userId/generatedImages/$imageId"
        return try {
            requireMatchedUserId(userId)
            db.document(docPath).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
