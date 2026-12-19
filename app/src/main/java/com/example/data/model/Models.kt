package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class NoteCategory(val wireValue: String, val labelAr: String) {
    ANNOUNCEMENT("announcement", "إعلان"),
    NOTE("note", "ملاحظة طبية"),
    RESEARCH("research", "بحث علمي"),
    ALERT("alert", "تنبيه سلامة");

    companion object {
        fun fromWire(value: String?): NoteCategory =
            entries.firstOrNull { it.wireValue == value } ?: NOTE
    }
}

enum class NotePriority(val wireValue: String, val labelAr: String) {
    NORMAL("normal", "عادي"),
    IMPORTANT("important", "مهم"),
    URGENT("urgent", "عاجل");

    companion object {
        fun fromWire(value: String?): NotePriority =
            entries.firstOrNull { it.wireValue == value } ?: NORMAL
    }
}

enum class AnalysisKind(val wireValue: String, val labelAr: String, val hintAr: String) {
    LAB("lab", "نتيجة تحليل", "مثال: Hemoglobin 10.2 g/dL (12-16)\nFerritin 9 ng/mL (15-150)"),
    REPORT("report", "تقرير أشعة", "مثال: MRI Brain: mild periventricular white matter hyperintensities..."),
    MEDS("meds", "استفسار أدوية", "مثال: اسم الدواء كما هو مكتوب على العلبة لمعرفة استخدامه العام واحتياطاته (بدون وصف جرعات)");

    companion object {
        fun fromWire(value: String?): AnalysisKind =
            entries.firstOrNull { it.wireValue == value } ?: LAB
    }
}

@Keep
@IgnoreExtraProperties
data class OwnerNote(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val title: String = "",
    val body: String = "",
    val category: String = NoteCategory.NOTE.wireValue,
    val priority: String = NotePriority.NORMAL.wireValue,
    val pinned: Boolean = false,
    val published: Boolean = true,
    val attachmentUrl: String? = null,
    val attachmentLabel: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val categoryEnum: NoteCategory get() = NoteCategory.fromWire(category)
    val priorityEnum: NotePriority get() = NotePriority.fromWire(priority)
}

@Keep
@IgnoreExtraProperties
data class SavedConsultation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val kind: String = "chat",
    val query: String = "",
    val answer: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class ChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isError: Boolean = false,
    val isStreaming: Boolean = false,
    val hasAttachment: Boolean = false,
    val saved: Boolean = false,
    val queryForSave: String = "",
)

sealed interface UiState<out T> {
    data object Idle : UiState<Nothing>
    data object Loading : UiState<Nothing>
    data class Streaming(val text: String) : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class NoteDraft(
    val id: String? = null,
    val title: String = "",
    val body: String = "",
    val category: NoteCategory = NoteCategory.ANNOUNCEMENT,
    val priority: NotePriority = NotePriority.NORMAL,
    val pinned: Boolean = false,
    val published: Boolean = true,
    val attachmentUrl: String = "",
    val attachmentLabel: String = "",
)
