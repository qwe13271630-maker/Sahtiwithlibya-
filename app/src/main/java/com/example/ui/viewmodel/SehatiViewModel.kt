package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AnalysisKind
import com.example.data.model.ChatMessage
import com.example.data.model.NoteDraft
import com.example.data.model.OwnerNote
import com.example.data.model.SavedConsultation
import com.example.data.model.UiState
import com.example.data.repository.MedicalAiRepository
import com.example.data.repository.SehatiRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "SehatiViewModel"

class SehatiViewModel(
    private val repository: SehatiRepository,
    private val aiRepository: MedicalAiRepository,
    val isOwner: Boolean,
) : ViewModel() {

    // Live published owner notes visible to all signed-in users
    val publishedNotesState: StateFlow<UiState<List<OwnerNote>>> = repository.observePublishedNotes()
        .map<List<OwnerNote>, UiState<List<OwnerNote>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            emit(UiState.Error(root.message ?: "تعذر تحميل الملاحظات حالياً."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    // Live owner-managed notes (including drafts), only subscribed when signed in as verified owner
    val ownerNotesState: StateFlow<UiState<List<OwnerNote>>> = if (isOwner) {
        repository.observeOwnerNotes()
            .map<List<OwnerNote>, UiState<List<OwnerNote>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                emit(UiState.Error(root.message ?: "تعذر تحميل لوحة المالك."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )
    } else {
        MutableStateFlow<UiState<List<OwnerNote>>>(UiState.Success(emptyList())).asStateFlow()
    }

    // Private per-user saved consultations
    val savedConsultationsState: StateFlow<UiState<List<SavedConsultation>>> =
        repository.observeSavedConsultations()
            .map<List<SavedConsultation>, UiState<List<SavedConsultation>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                emit(UiState.Error(root.message ?: "تعذر تحميل المحفوظات."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    // Chat state (kept ephemeral in memory unless user explicitly saves an answer)
    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _isChatSending = MutableStateFlow(false)
    val isChatSending: StateFlow<Boolean> = _isChatSending.asStateFlow()

    // Lab & Radiology report analysis state
    private val _analysisState = MutableStateFlow<UiState<String>>(UiState.Idle)
    val analysisState: StateFlow<UiState<String>> = _analysisState.asStateFlow()

    private val _lastAnalysisKind = MutableStateFlow(AnalysisKind.LAB)
    val lastAnalysisKind: StateFlow<AnalysisKind> = _lastAnalysisKind.asStateFlow()

    private val _lastAnalysisQuery = MutableStateFlow("")
    val lastAnalysisQuery: StateFlow<String> = _lastAnalysisQuery.asStateFlow()

    private val _lastAnalysisSaved = MutableStateFlow(false)
    val lastAnalysisSaved: StateFlow<Boolean> = _lastAnalysisSaved.asStateFlow()

    // Owner dashboard transient UI feedback
    private val _ownerActionBusy = MutableStateFlow(false)
    val ownerActionBusy: StateFlow<Boolean> = _ownerActionBusy.asStateFlow()

    private val _aiDraftBusy = MutableStateFlow(false)
    val aiDraftBusy: StateFlow<Boolean> = _aiDraftBusy.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    fun consumeToast() {
        _toastMessage.value = null
    }

    fun sendChatMessage(rawText: String, attachedImage: Bitmap?) {
        val text = rawText.trim()
        if ((text.isEmpty() && attachedImage == null) || _isChatSending.value) return

        val historySnapshot = _chatMessages.value
        val displayQuery = if (text.isNotEmpty()) text else "أرجو شرح الصورة الطبية المرفقة"
        val userMsgId = UUID.randomUUID().toString()
        val aiMsgId = UUID.randomUUID().toString()

        _chatMessages.update {
            it + ChatMessage(
                id = userMsgId,
                isUser = true,
                text = displayQuery,
                hasAttachment = attachedImage != null
            ) + ChatMessage(
                id = aiMsgId,
                isUser = false,
                text = "",
                isStreaming = true
            )
        }
        _isChatSending.value = true

        viewModelScope.launch {
            try {
                val finalReply = aiRepository.streamMedicalChat(
                    historyMessages = historySnapshot,
                    userMessage = text,
                    attachedImage = attachedImage,
                    onChunk = { accumulated ->
                        _chatMessages.update { list ->
                            list.map { msg ->
                                if (msg.id == aiMsgId) {
                                    msg.copy(text = accumulated, isStreaming = true)
                                } else msg
                            }
                        }
                    }
                )
                if (finalReply.isBlank()) {
                    updateChatError(aiMsgId, "لم يصل رد من المساعد الطبي الآن. حاول مرة أخرى.")
                } else {
                    _chatMessages.update { list ->
                        list.map { msg ->
                            if (msg.id == aiMsgId) {
                                msg.copy(
                                    text = finalReply,
                                    isStreaming = false,
                                    isError = false,
                                    queryForSave = displayQuery
                                )
                            } else msg
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat timed out after fallback", e)
                updateChatError(aiMsgId, "انتهى وقت الانتظار. يرجى المحاولة مرة أخرى.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat AI failed", e)
                updateChatError(aiMsgId, "تعذر الرد الآن: ${e.localizedMessage ?: "خطأ غير متوقع"}")
            } finally {
                _isChatSending.value = false
            }
        }
    }

    private fun updateChatError(messageId: String, errorText: String) {
        _chatMessages.update { list ->
            list.map { msg ->
                if (msg.id == messageId) {
                    msg.copy(text = errorText, isError = true, isStreaming = false)
                } else msg
            }
        }
    }

    fun clearChat() {
        if (!_isChatSending.value) {
            _chatMessages.value = emptyList()
        }
    }

    fun saveChatAnswer(message: ChatMessage) {
        if (message.saved || message.isError || message.isStreaming || message.text.isBlank()) return
        viewModelScope.launch {
            val title = message.queryForSave.take(50).ifBlank { "استشارة طبية" }
            val result = repository.saveConsultation(
                title = title,
                kind = "chat",
                query = message.queryForSave.ifBlank { "استشارة صحية" },
                answer = message.text
            )
            result.onSuccess {
                _chatMessages.update { list ->
                    list.map { if (it.id == message.id) it.copy(saved = true) else it }
                }
                _toastMessage.value = "تم حفظ الاستشارة في محفوظاتك الخاصة"
            }.onFailure { e ->
                _toastMessage.value = e.message ?: "تعذر حفظ الاستشارة"
            }
        }
    }

    fun analyzeReport(kind: AnalysisKind, rawText: String, attachedImage: Bitmap?) {
        val text = rawText.trim()
        if (text.isEmpty() && attachedImage == null) {
            _analysisState.value = UiState.Error("اكتب نص التقرير أو اختر صورة التقرير أولاً.")
            return
        }
        _lastAnalysisKind.value = kind
        _lastAnalysisQuery.value = text.ifEmpty { "صورة ${kind.labelAr} مرفقة" }
        _lastAnalysisSaved.value = false
        _analysisState.value = UiState.Loading

        viewModelScope.launch {
            try {
                val finalResult = aiRepository.streamAnalysis(
                    kind = kind,
                    rawText = text,
                    attachedImage = attachedImage,
                    onChunk = { accumulated ->
                        _analysisState.value = UiState.Streaming(accumulated)
                    }
                )
                if (finalResult.isNotBlank()) {
                    _analysisState.value = UiState.Success(finalResult)
                } else {
                    _analysisState.value = UiState.Error("لم يتم استلام شرح من الذكاء الاصطناعي. حاول مجدداً.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Analysis timed out", e)
                _analysisState.value = UiState.Error("انتهت مهلة التحليل. يرجى المحاولة مرة أخرى.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Analysis AI failed", e)
                _analysisState.value = UiState.Error(
                    "تعذر الشرح الآن: ${e.localizedMessage ?: "خطأ غير متوقع"}"
                )
            }
        }
    }

    fun saveLastAnalysis() {
        val state = _analysisState.value
        if (state !is UiState.Success || _lastAnalysisSaved.value) return
        val kind = _lastAnalysisKind.value
        val wireKind = if (kind == AnalysisKind.REPORT) "report" else "lab"
        viewModelScope.launch {
            val result = repository.saveConsultation(
                title = "شرح ${kind.labelAr}",
                kind = wireKind,
                query = _lastAnalysisQuery.value,
                answer = state.data
            )
            result.onSuccess {
                _lastAnalysisSaved.value = true
                _toastMessage.value = "تم حفظ الشرح في محفوظاتك الخاصة"
            }.onFailure { e ->
                _toastMessage.value = e.message ?: "تعذر حفظ الشرح"
            }
        }
    }

    fun deleteSavedConsultation(id: String) {
        viewModelScope.launch {
            repository.deleteSavedConsultation(id)
                .onSuccess { _toastMessage.value = "تم حذف العنصر من المحفوظات" }
                .onFailure { _toastMessage.value = it.message ?: "تعذر الحذف" }
        }
    }

    // --- Owner Dashboard Operations ---

    fun saveOwnerNote(draft: NoteDraft, onSuccess: () -> Unit) {
        if (!isOwner || _ownerActionBusy.value) return
        _ownerActionBusy.value = true
        viewModelScope.launch {
            try {
                val result = repository.saveOwnerNote(draft)
                result.onSuccess {
                    _toastMessage.value = when {
                        draft.id != null -> "تم تحديث الملاحظة بنجاح"
                        draft.published -> "تم نشر الملاحظة مباشرة للمستخدمين"
                        else -> "تم حفظ المسودة في لوحة المالك"
                    }
                    onSuccess()
                }.onFailure { e ->
                    _toastMessage.value = e.message ?: "تعذر حفظ الملاحظة"
                }
            } finally {
                _ownerActionBusy.value = false
            }
        }
    }

    fun toggleNotePublished(note: OwnerNote) {
        if (!isOwner) return
        viewModelScope.launch {
            val next = !note.published
            repository.toggleNotePublished(note.id, next)
                .onSuccess {
                    _toastMessage.value = if (next) "تم نشر الملاحظة للمستخدمين" else "تم تحويلها إلى مسودة مخفية"
                }
                .onFailure { _toastMessage.value = it.message ?: "تعذر تغيير حالة النشر" }
        }
    }

    fun toggleNotePinned(note: OwnerNote) {
        if (!isOwner) return
        viewModelScope.launch {
            val next = !note.pinned
            repository.toggleNotePinned(note.id, next)
                .onSuccess {
                    _toastMessage.value = if (next) "تم تثبيت الملاحظة في الأعلى" else "تم إلغاء التثبيت"
                }
                .onFailure { _toastMessage.value = it.message ?: "تعذر تغيير التثبيت" }
        }
    }

    fun deleteOwnerNote(noteId: String) {
        if (!isOwner) return
        viewModelScope.launch {
            repository.deleteOwnerNote(noteId)
                .onSuccess { _toastMessage.value = "تم حذف الملاحظة" }
                .onFailure { _toastMessage.value = it.message ?: "تعذر الحذف" }
        }
    }

    fun polishOwnerDraftWithAi(title: String, body: String, onPolished: (String) -> Unit) {
        if (!isOwner || body.trim().isEmpty() || _aiDraftBusy.value) return
        _aiDraftBusy.value = true
        viewModelScope.launch {
            try {
                val polished = aiRepository.improveOwnerDraft(title.trim(), body.trim())
                if (polished.isNotBlank()) {
                    onPolished(polished)
                    _toastMessage.value = "تم تحسين الصياغة بالذكاء الاصطناعي"
                } else {
                    _toastMessage.value = "تعذر تحسين النص حالياً"
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Draft assist timed out", e)
                _toastMessage.value = "انتهت المهلة، حاول مرة أخرى"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Draft assist failed", e)
                _toastMessage.value = "تعذر تحسين النص: ${e.localizedMessage ?: "خطأ"}"
            } finally {
                _aiDraftBusy.value = false
            }
        }
    }
}
