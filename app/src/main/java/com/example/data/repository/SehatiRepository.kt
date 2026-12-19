package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.core.AppConstants
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.core.isVerifiedOwner
import com.example.data.model.NoteDraft
import com.example.data.model.OwnerNote
import com.example.data.model.SavedConsultation
import com.google.firebase.Firebase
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

class SehatiRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("يرجى تسجيل الدخول بحساب Google أولاً.")
    }

    private fun requireOwnerUid(): String {
        val user = auth.currentUser
            ?: throw IllegalStateException("يرجى تسجيل الدخول بحساب المالك أولاً.")
        if (!user.isVerifiedOwner()) {
            throw SecurityException("هذه العملية متاحة لمالك التطبيق المعتمد فقط.")
        }
        return user.uid
    }

    fun observePublishedNotes(): Flow<List<OwnerNote>> = flow {
        val uid = requireUserId()
        val path = AppConstants.COLLECTION_OWNER_NOTES
        emitAll(
            db.collection(path)
                .whereEqualTo("published", true)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        OwnerNote::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<OwnerNote> { it.pinned }
                            .thenByDescending { it.createdAt?.seconds ?: 0L }
                            .thenByDescending { it.createdAt?.nanoseconds ?: 0 }
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeOwnerNotes(): Flow<List<OwnerNote>> = flow {
        val uid = requireOwnerUid()
        val path = AppConstants.COLLECTION_OWNER_NOTES
        emitAll(
            db.collection(path)
                .whereEqualTo("authorId", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        OwnerNote::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<OwnerNote> { it.pinned }
                            .thenByDescending { it.createdAt?.seconds ?: 0L }
                            .thenByDescending { it.createdAt?.nanoseconds ?: 0 }
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveOwnerNote(draft: NoteDraft): Result<Unit> {
        var docPath = AppConstants.COLLECTION_OWNER_NOTES
        return try {
            val uid = requireOwnerUid()
            val cleanTitle = draft.title.trim()
            val cleanBody = draft.body.trim()
            val cleanUrl = draft.attachmentUrl.trim()
            val cleanLabel = draft.attachmentLabel.trim()

            require(cleanTitle.isNotEmpty() && cleanTitle.length <= AppConstants.NOTE_TITLE_MAX) {
                "العنوان مطلوب ويجب ألا يتجاوز ${AppConstants.NOTE_TITLE_MAX} حرفاً."
            }
            require(cleanBody.isNotEmpty() && cleanBody.length <= AppConstants.NOTE_BODY_MAX) {
                "نص الملاحظة مطلوب ويجب ألا يتجاوز ${AppConstants.NOTE_BODY_MAX} حرفاً."
            }
            if (cleanUrl.isNotEmpty()) {
                require(cleanUrl.startsWith("https://") && cleanUrl.length in 8..AppConstants.ATTACHMENT_URL_MAX) {
                    "الرابط المرفق يجب أن يبدأ بـ https:// وألا يتجاوز ${AppConstants.ATTACHMENT_URL_MAX} حرفاً."
                }
            }
            if (cleanLabel.isNotEmpty()) {
                require(cleanLabel.length <= AppConstants.ATTACHMENT_LABEL_MAX) {
                    "وصف الرابط يجب ألا يتجاوز ${AppConstants.ATTACHMENT_LABEL_MAX} حرفاً."
                }
            }

            if (draft.id.isNullOrBlank()) {
                val docRef = db.collection(AppConstants.COLLECTION_OWNER_NOTES).document()
                docPath = docRef.path
                val payload = buildMap<String, Any> {
                    put("authorId", uid)
                    put("title", cleanTitle)
                    put("body", cleanBody)
                    put("category", draft.category.wireValue)
                    put("priority", draft.priority.wireValue)
                    put("pinned", draft.pinned)
                    put("published", draft.published)
                    if (cleanUrl.isNotEmpty()) put("attachmentUrl", cleanUrl)
                    if (cleanLabel.isNotEmpty() && cleanUrl.isNotEmpty()) put("attachmentLabel", cleanLabel)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(payload).await()
            } else {
                val docRef = db.collection(AppConstants.COLLECTION_OWNER_NOTES).document(draft.id)
                docPath = docRef.path
                val updates = buildMap<String, Any> {
                    put("title", cleanTitle)
                    put("body", cleanBody)
                    put("category", draft.category.wireValue)
                    put("priority", draft.priority.wireValue)
                    put("pinned", draft.pinned)
                    put("published", draft.published)
                    put("attachmentUrl", if (cleanUrl.isNotEmpty()) cleanUrl else FieldValue.delete())
                    put(
                        "attachmentLabel",
                        if (cleanLabel.isNotEmpty() && cleanUrl.isNotEmpty()) cleanLabel else FieldValue.delete()
                    )
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val op = if (draft.id.isNullOrBlank()) OperationType.CREATE else OperationType.UPDATE
            handleFirestoreError(e, op, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleNotePublished(noteId: String, published: Boolean): Result<Unit> {
        val docPath = "${AppConstants.COLLECTION_OWNER_NOTES}/$noteId"
        return try {
            requireOwnerUid()
            require(noteId.isNotBlank()) { "معرّف الملاحظة غير صالح." }
            db.document(docPath).update(
                mapOf(
                    "published" to published,
                    "updatedAt" to FieldValue.serverTimestamp(),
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

    suspend fun toggleNotePinned(noteId: String, pinned: Boolean): Result<Unit> {
        val docPath = "${AppConstants.COLLECTION_OWNER_NOTES}/$noteId"
        return try {
            requireOwnerUid()
            require(noteId.isNotBlank()) { "معرّف الملاحظة غير صالح." }
            db.document(docPath).update(
                mapOf(
                    "pinned" to pinned,
                    "updatedAt" to FieldValue.serverTimestamp(),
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

    suspend fun deleteOwnerNote(noteId: String): Result<Unit> {
        val docPath = "${AppConstants.COLLECTION_OWNER_NOTES}/$noteId"
        return try {
            requireOwnerUid()
            require(noteId.isNotBlank()) { "معرّف الملاحظة غير صالح." }
            db.document(docPath).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeSavedConsultations(): Flow<List<SavedConsultation>> = flow {
        val uid = requireUserId()
        val path = "${AppConstants.COLLECTION_USERS}/$uid/${AppConstants.SUBCOLLECTION_SAVED_CONSULTATIONS}"
        emitAll(
            db.collection(AppConstants.COLLECTION_USERS)
                .document(uid)
                .collection(AppConstants.SUBCOLLECTION_SAVED_CONSULTATIONS)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SavedConsultation::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<SavedConsultation> { it.createdAt?.seconds ?: 0L }
                            .thenByDescending { it.createdAt?.nanoseconds ?: 0 }
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveConsultation(
        title: String,
        kind: String,
        query: String,
        answer: String
    ): Result<Unit> {
        var docPath = "${AppConstants.COLLECTION_USERS}/unauthenticated/${AppConstants.SUBCOLLECTION_SAVED_CONSULTATIONS}"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().ifEmpty { "استشارة صحية" }.take(AppConstants.NOTE_TITLE_MAX)
            val cleanKind = if (kind in setOf("chat", "lab", "report")) kind else "chat"
            val cleanQuery = query.trim().take(AppConstants.CONSULTATION_QUERY_MAX).ifEmpty { "صورة مرفقة" }
            val cleanAnswer = answer.trim().take(AppConstants.CONSULTATION_ANSWER_MAX)
            require(cleanAnswer.isNotEmpty()) { "لا يوجد رد لحفظه." }

            val docRef = db.collection(AppConstants.COLLECTION_USERS)
                .document(uid)
                .collection(AppConstants.SUBCOLLECTION_SAVED_CONSULTATIONS)
                .document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "title" to cleanTitle,
                    "kind" to cleanKind,
                    "query" to cleanQuery,
                    "answer" to cleanAnswer,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteSavedConsultation(consultationId: String): Result<Unit> {
        var docPath = "${AppConstants.COLLECTION_USERS}/unauthenticated/${AppConstants.SUBCOLLECTION_SAVED_CONSULTATIONS}/$consultationId"
        return try {
            val uid = requireUserId()
            require(consultationId.isNotBlank()) { "معرّف الاستشارة غير صالح." }
            val docRef = db.collection(AppConstants.COLLECTION_USERS)
                .document(uid)
                .collection(AppConstants.SUBCOLLECTION_SAVED_CONSULTATIONS)
                .document(consultationId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
