package com.magic.useLLm.presentation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import android.net.Uri
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.magic.useLLm.domain.model.RagNote
import com.magic.useLLm.domain.model.UserProfile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RagNotesSheet(
    visible: Boolean,
    ragEnabled: Boolean,
    notes: List<RagNote>,
    ragChunkCount: Int,
    ragIndexing: Boolean,
    ragIndexingError: String? = null,
    isEmbeddingOnDevice: Boolean,
    userProfile: UserProfile,
    onDismiss: () -> Unit,
    onRagEnabledChange: (Boolean) -> Unit,
    onAddNote: (title: String, content: String, subject: String, chapter: String, grade: String) -> Unit,
    onImportDocument: (Uri) -> Unit,
    onDeleteNote: (String) -> Unit,
    onSaveProfile: (UserProfile) -> Unit,
    onDownloadEmbedding: () -> Unit,
) {
    if (!visible) return

    var showAddDialog by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onImportDocument(uri)
    }

    var profileName by remember(userProfile) { mutableStateOf(userProfile.studentName) }
    var profileGrade by remember(userProfile) { mutableStateOf(userProfile.grade) }
    var profileSubjects by remember(userProfile) { mutableStateOf(userProfile.subjects) }
    var profileLocale by remember(userProfile) { mutableStateOf(userProfile.locale) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        // Single LazyColumn avoids "infinity maximum height" crash (nested scroll in Column).
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Knowledge base (RAG)",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "Only your notes are indexed for RAG. Import TXT/PDF files or type notes manually.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "status") {
                RagIndexStatusCard(
                    isEmbeddingOnDevice = isEmbeddingOnDevice,
                    ragIndexing = ragIndexing,
                    ragChunkCount = ragChunkCount,
                    ragIndexingError = ragIndexingError,
                    onDownloadEmbedding = onDownloadEmbedding,
                )
            }

            item(key = "rag_toggle") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Use knowledge in answers", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = if (ragEnabled) "RAG on" else "RAG off",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = ragEnabled,
                        onCheckedChange = onRagEnabledChange,
                    )
                }
            }

            item(key = "profile_header") {
                Text(text = "Student profile", style = MaterialTheme.typography.titleMedium)
            }

            item(key = "profile_name") {
                OutlinedTextField(
                    value = profileName,
                    onValueChange = { profileName = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item(key = "profile_grade") {
                OutlinedTextField(
                    value = profileGrade,
                    onValueChange = { profileGrade = it },
                    label = { Text("Grade / year") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item(key = "profile_subjects") {
                OutlinedTextField(
                    value = profileSubjects,
                    onValueChange = { profileSubjects = it },
                    label = { Text("Subjects") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item(key = "profile_locale") {
                OutlinedTextField(
                    value = profileLocale,
                    onValueChange = { profileLocale = it },
                    label = { Text("Language / locale") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item(key = "profile_save") {
                TextButton(
                    onClick = {
                        onSaveProfile(
                            UserProfile(
                                studentName = profileName,
                                grade = profileGrade,
                                subjects = profileSubjects,
                                locale = profileLocale,
                            ),
                        )
                    },
                    enabled = !ragIndexing,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (ragIndexing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                        Text("Save profile")
                    }
                }
            }

            item(key = "notes_header") {
                Text(text = "Notes", style = MaterialTheme.typography.titleMedium)
            }

            item(key = "add_note") {
                Button(
                    onClick = { showAddDialog = true },
                    enabled = !ragIndexing,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text("Add note", modifier = Modifier.padding(start = 8.dp))
                }
            }

            item(key = "import_file") {
                Button(
                    onClick = {
                        importLauncher.launch(arrayOf("text/plain", "application/pdf"))
                    },
                    enabled = !ragIndexing,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null)
                    Text("Import TXT or PDF", modifier = Modifier.padding(start = 8.dp))
                }
            }

            if (notes.isEmpty()) {
                item(key = "notes_empty") {
                    Text(
                        text = if (isEmbeddingOnDevice) {
                            "No notes yet. Type a note or import a TXT/PDF from your textbook."
                        } else {
                            "Download the embedding model first, then add notes to index for semantic search."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(notes, key = { it.id }) { note ->
                    RagNoteCard(
                        note = note,
                        onDelete = { onDeleteNote(note.id) },
                        deleteEnabled = !ragIndexing,
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddNoteDialog(
            isEmbeddingOnDevice = isEmbeddingOnDevice,
            onDismiss = { showAddDialog = false },
            onSave = { title, content, subject, chapter, grade ->
                onAddNote(title, content, subject, chapter, grade)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun RagIndexStatusCard(
    isEmbeddingOnDevice: Boolean,
    ragIndexing: Boolean,
    ragChunkCount: Int,
    ragIndexingError: String?,
    onDownloadEmbedding: () -> Unit,
) {
    if (!isEmbeddingOnDevice) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Embedding model required to index notes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onDownloadEmbedding,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Download embedding model (~449 MB)")
            }
        }
        return
    }

    val containerColor = when {
        ragIndexingError != null -> MaterialTheme.colorScheme.errorContainer
        ragIndexing -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val statusLine = when {
        ragIndexingError != null -> "Indexing failed"
        ragIndexing -> "Indexing knowledge…"
        ragChunkCount > 0 -> "$ragChunkCount chunk(s) ready for search"
        else -> "No note chunks indexed yet — add a note"
    }

    Surface(
        color = containerColor,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (ragIndexing) {
                CircularProgressIndicator(strokeWidth = 2.dp)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "multilingual-e5-small ready",
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = statusLine,
                    style = MaterialTheme.typography.bodySmall,
                )
                ragIndexingError?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun RagNoteCard(
    note: RagNote,
    onDelete: () -> Unit,
    deleteEnabled: Boolean,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = note.title,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDelete, enabled = deleteEnabled) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Delete note",
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
            val metadata = listOfNotNull(
                note.subject.takeIf { it.isNotBlank() }?.let { "Subject: $it" },
                note.chapter.takeIf { it.isNotBlank() }?.let { "Chapter: $it" },
                note.grade.takeIf { it.isNotBlank() }?.let { "Grade: $it" },
            ).joinToString(" · ")
            if (metadata.isNotEmpty()) {
                Text(
                    text = metadata,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = note.content,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 6,
            )
        }
    }
}

@Composable
private fun AddNoteDialog(
    isEmbeddingOnDevice: Boolean,
    onDismiss: () -> Unit,
    onSave: (title: String, content: String, subject: String, chapter: String, grade: String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("") }
    var chapter by remember { mutableStateOf("") }
    var grade by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add note") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isEmbeddingOnDevice) {
                    Text(
                        text = "The note will be saved. Download the embedding model from the knowledge sheet to index it for RAG.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    placeholder = { Text("e.g. Guerra de Canudos") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text("Subject (optional)") },
                    placeholder = { Text("e.g. Biologia") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = chapter,
                    onValueChange = { chapter = it },
                    label = { Text("Chapter (optional)") },
                    placeholder = { Text("e.g. Divisão celular") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = grade,
                    onValueChange = { grade = it },
                    label = { Text("Grade (optional)") },
                    placeholder = { Text("e.g. 9") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Content") },
                    placeholder = { Text("Facts, dates, places…") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(title, content, subject, chapter, grade) },
                enabled = content.trim().isNotEmpty(),
            ) {
                Text("Save & index")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
