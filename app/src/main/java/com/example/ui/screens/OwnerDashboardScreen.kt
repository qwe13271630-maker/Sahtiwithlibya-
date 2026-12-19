package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PublicOff
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppConstants
import com.example.data.model.NoteCategory
import com.example.data.model.NoteDraft
import com.example.data.model.NotePriority
import com.example.data.model.OwnerNote
import com.example.data.model.UiState
import com.example.ui.components.categoryIcon
import com.example.ui.components.formatArabicTimestamp
import com.example.ui.components.noteAccentColors

private enum class OwnerFilter(val labelAr: String) {
    ALL("الكل"),
    PUBLISHED("منشورة"),
    DRAFTS("مسودات"),
    URGENT("عاجلة"),
}

@Composable
fun OwnerDashboardScreen(
    ownerNotesState: UiState<List<OwnerNote>>,
    isSaving: Boolean,
    isAiPolishing: Boolean,
    onSaveNote: (NoteDraft, () -> Unit) -> Unit,
    onTogglePublished: (OwnerNote) -> Unit,
    onTogglePinned: (OwnerNote) -> Unit,
    onDeleteNote: (String) -> Unit,
    onPolishDraft: (String, String, (String) -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeFilter by remember { mutableStateOf(OwnerFilter.ALL) }
    var editingDraft by remember { mutableStateOf<NoteDraft?>(null) }
    var noteToDelete by remember { mutableStateOf<OwnerNote?>(null) }

    val allNotes = (ownerNotesState as? UiState.Success)?.data.orEmpty()
    val publishedCount = allNotes.count { it.published }
    val draftCount = allNotes.count { !it.published }
    val pinnedCount = allNotes.count { it.pinned }

    val visibleNotes = when (activeFilter) {
        OwnerFilter.ALL -> allNotes
        OwnerFilter.PUBLISHED -> allNotes.filter { it.published }
        OwnerFilter.DRAFTS -> allNotes.filter { !it.published }
        OwnerFilter.URGENT -> allNotes.filter { it.priorityEnum == NotePriority.URGENT }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 780.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.AdminPanelSettings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "لوحة تحكم المالك",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "أي ملاحظة أو إعلان تنشره هنا يظهر فوراً في لوحة جميع المستخدمين.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatTile("الكل", allNotes.size.toString(), Modifier.weight(1f))
                            StatTile("منشورة", publishedCount.toString(), Modifier.weight(1f))
                            StatTile("مسودات", draftCount.toString(), Modifier.weight(1f))
                            StatTile("مثبّتة", pinnedCount.toString(), Modifier.weight(1f))
                        }

                        Spacer(Modifier.height(14.dp))

                        Button(
                            onClick = { editingDraft = NoteDraft() },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("owner_compose_new_note_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "كتابة ملاحظة أو إعلان جديد",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(OwnerFilter.entries) { filter ->
                        FilterChip(
                            selected = activeFilter == filter,
                            onClick = { activeFilter = filter },
                            label = { Text(filter.labelAr) }
                        )
                    }
                }
            }

            when (ownerNotesState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = ownerNotesState.message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }
                is UiState.Success -> {
                    if (visibleNotes.isEmpty()) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Campaign,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = "لا توجد ملاحظات في هذا القسم",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "اضغط على «كتابة ملاحظة أو إعلان جديد» للبدء بنشر رسائلك للمستخدمين.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        items(visibleNotes, key = { it.id }) { note ->
                            OwnerManageNoteCard(
                                note = note,
                                onEdit = {
                                    editingDraft = NoteDraft(
                                        id = note.id,
                                        title = note.title,
                                        body = note.body,
                                        category = note.categoryEnum,
                                        priority = note.priorityEnum,
                                        pinned = note.pinned,
                                        published = note.published,
                                        attachmentUrl = note.attachmentUrl.orEmpty(),
                                        attachmentLabel = note.attachmentLabel.orEmpty()
                                    )
                                },
                                onTogglePublished = { onTogglePublished(note) },
                                onTogglePinned = { onTogglePinned(note) },
                                onDelete = { noteToDelete = note }
                            )
                        }
                    }
                }
                else -> Unit
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    editingDraft?.let { draft ->
        OwnerComposeNoteSheet(
            initialDraft = draft,
            isSaving = isSaving,
            isAiPolishing = isAiPolishing,
            onDismiss = { editingDraft = null },
            onSave = { updatedDraft ->
                onSaveNote(updatedDraft) { editingDraft = null }
            },
            onPolishDraft = onPolishDraft
        )
    }

    noteToDelete?.let { note ->
        AlertDialog(
            onDismissRequest = { noteToDelete = null },
            title = { Text("حذف الملاحظة؟") },
            text = { Text("سيتم حذف «${note.title}» نهائياً ولن تظهر للمستخدمين بعد الآن.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteNote(note.id)
                        noteToDelete = null
                    }
                ) {
                    Text("حذف")
                }
            },
            dismissButton = {
                TextButton(onClick = { noteToDelete = null }) {
                    Text("إلغاء")
                }
            }
        )
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun OwnerManageNoteCard(
    note: OwnerNote,
    onEdit: () -> Unit,
    onTogglePublished: () -> Unit,
    onTogglePinned: () -> Unit,
    onDelete: () -> Unit
) {
    val (badgeBg, badgeFg) = noteAccentColors(note)
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            1.dp,
            if (note.pinned) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = badgeBg, shape = RoundedCornerShape(999.dp)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = categoryIcon(note.categoryEnum),
                                contentDescription = null,
                                tint = badgeFg,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = note.categoryEnum.labelAr,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeFg
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        color = if (note.published) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = if (note.published) "منشورة" else "مسودة",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (note.published) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Text(
                    text = formatArabicTimestamp(note.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = note.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = note.body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onTogglePinned) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = if (note.pinned) "إلغاء التثبيت" else "تثبيت",
                        tint = if (note.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onTogglePublished) {
                    Icon(
                        imageVector = if (note.published) Icons.Rounded.PublicOff else Icons.Rounded.Public,
                        contentDescription = if (note.published) "إخفاء كمسودة" else "نشر للمستخدمين",
                        tint = if (note.published) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "تعديل الملاحظة",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "حذف الملاحظة",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OwnerComposeNoteSheet(
    initialDraft: NoteDraft,
    isSaving: Boolean,
    isAiPolishing: Boolean,
    onDismiss: () -> Unit,
    onSave: (NoteDraft) -> Unit,
    onPolishDraft: (String, String, (String) -> Unit) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember(initialDraft) { mutableStateOf(initialDraft.title) }
    var body by remember(initialDraft) { mutableStateOf(initialDraft.body) }
    var category by remember(initialDraft) { mutableStateOf(initialDraft.category) }
    var priority by remember(initialDraft) { mutableStateOf(initialDraft.priority) }
    var pinned by remember(initialDraft) { mutableStateOf(initialDraft.pinned) }
    var published by remember(initialDraft) { mutableStateOf(initialDraft.published) }
    var attachmentUrl by remember(initialDraft) { mutableStateOf(initialDraft.attachmentUrl) }
    var attachmentLabel by remember(initialDraft) { mutableStateOf(initialDraft.attachmentLabel) }

    val urlValid = attachmentUrl.isBlank() ||
        (attachmentUrl.trim().startsWith("https://") && attachmentUrl.trim().length in 8..AppConstants.ATTACHMENT_URL_MAX)
    val canSave = title.isNotBlank() && body.isNotBlank() && urlValid && !isSaving

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (initialDraft.id == null) "نشر ملاحظة / إعلان جديد" else "تعديل الملاحظة",
                    style = MaterialTheme.typography.titleLarge
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "إغلاق")
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { if (it.length <= AppConstants.NOTE_TITLE_MAX) title = it },
                label = { Text("العنوان") },
                placeholder = { Text("مثال: نصائح للوقاية من الإنفلونزا الموسمية") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("owner_note_title_input")
            )

            OutlinedTextField(
                value = body,
                onValueChange = { if (it.length <= AppConstants.NOTE_BODY_MAX) body = it },
                label = { Text("نص الملاحظة للمستخدمين") },
                placeholder = { Text("اكتب رسالتك أو ملخص البحث هنا...") },
                minLines = 4,
                maxLines = 8,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("owner_note_body_input")
            )

            OutlinedButton(
                onClick = { onPolishDraft(title, body) { polished -> body = polished } },
                enabled = body.isNotBlank() && !isAiPolishing,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("owner_ai_polish_button")
            ) {
                if (isAiPolishing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("جاري تحسين الصياغة...")
                } else {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("حسّن الصياغة بالذكاء الاصطناعي")
                }
            }

            Text("التصنيف", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(NoteCategory.entries) { item ->
                    FilterChip(
                        selected = category == item,
                        onClick = { category = item },
                        label = { Text(item.labelAr) }
                    )
                }
            }

            Text("الأهمية", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NotePriority.entries.forEach { item ->
                    FilterChip(
                        selected = priority == item,
                        onClick = { priority = item },
                        label = { Text(item.labelAr) }
                    )
                }
            }

            OutlinedTextField(
                value = attachmentUrl,
                onValueChange = { if (it.length <= AppConstants.ATTACHMENT_URL_MAX) attachmentUrl = it },
                label = { Text("رابط مرفق أو بحث (اختياري • https://)") },
                isError = !urlValid,
                supportingText = if (!urlValid) {
                    { Text("يجب أن يبدأ الرابط بـ https://") }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (attachmentUrl.isNotBlank()) {
                OutlinedTextField(
                    value = attachmentLabel,
                    onValueChange = { if (it.length <= AppConstants.ATTACHMENT_LABEL_MAX) attachmentLabel = it },
                    label = { Text("نص زر الرابط (مثال: تحميل الدراسة)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("تثبيت في أعلى لوحة المستخدمين", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = pinned, onCheckedChange = { pinned = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("نشر مباشر الآن لجميع المستخدمين", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = published, onCheckedChange = { published = it })
            }

            Button(
                onClick = {
                    onSave(
                        NoteDraft(
                            id = initialDraft.id,
                            title = title,
                            body = body,
                            category = category,
                            priority = priority,
                            pinned = pinned,
                            published = published,
                            attachmentUrl = attachmentUrl,
                            attachmentLabel = attachmentLabel
                        )
                    )
                },
                enabled = canSave,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("owner_publish_note_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("جاري الحفظ...")
                } else {
                    Text(
                        text = when {
                            initialDraft.id != null -> "حفظ التعديلات"
                            published -> "نشر الآن للمستخدمين"
                            else -> "حفظ كمسودة"
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
