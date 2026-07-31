package com.magic.useLLm.data.repository

import android.content.Context
import com.magic.useLLm.data.local.rag.RagDatabase
import com.magic.useLLm.data.local.rag.RagDocumentEntity
import com.magic.useLLm.data.local.rag.RagSourceType
import com.magic.useLLm.domain.model.RagNote
import com.magic.useLLm.domain.repository.RagRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.UUID

class RagRepositoryImpl(context: Context) : RagRepository {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val dao = RagDatabase.get(appContext).ragDao()

    override suspend fun isRagEnabled(): Boolean = withContext(Dispatchers.IO) {
        prefs.getBoolean(KEY_RAG_ENABLED, true)
    }

    override suspend fun setRagEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        prefs.edit().putBoolean(KEY_RAG_ENABLED, enabled).apply()
    }

    override suspend fun getAllNotes(): List<RagNote> = withContext(Dispatchers.IO) {
        migrateLegacyNotesIfNeeded()
        dao.getDocumentsBySource(RagSourceType.NOTE.name).map { doc ->
            RagNote(
                id = doc.id,
                title = doc.title,
                content = doc.body,
                subject = doc.subject,
                chapter = doc.chapter,
                grade = doc.grade,
                updatedAtMillis = doc.updatedAt,
            )
        }
    }

    override suspend fun addNote(
        title: String,
        content: String,
        subject: String,
        chapter: String,
        grade: String,
    ): RagNote = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val note = RagNote(
            id = UUID.randomUUID().toString(),
            title = title.trim().ifEmpty { "Note" },
            content = content.trim(),
            subject = subject.trim(),
            chapter = chapter.trim(),
            grade = grade.trim(),
            updatedAtMillis = now,
        )
        val doc = RagDocumentEntity(
            id = note.id,
            sourceType = RagSourceType.NOTE.name,
            title = note.title,
            body = note.content,
            subject = note.subject,
            chapter = note.chapter,
            grade = note.grade,
            createdAt = now,
            updatedAt = now,
            contentHash = "",
        )
        dao.insertDocument(doc)
        note
    }

    override suspend fun deleteNote(id: String) = withContext(Dispatchers.IO) {
        dao.deleteDocument(id)
    }

    override suspend fun chunkCount(): Int = withContext(Dispatchers.IO) {
        dao.chunkCountBySource(RagSourceType.NOTE.name)
    }

    override suspend fun documentCount(): Int = withContext(Dispatchers.IO) {
        dao.documentCount()
    }

    override suspend fun isCorpusEmpty(): Boolean = withContext(Dispatchers.IO) {
        dao.chunkCountBySource(RagSourceType.NOTE.name) == 0
    }

    override suspend fun hasDocument(id: String): Boolean = withContext(Dispatchers.IO) {
        dao.getDocument(id) != null
    }

    override suspend fun getBundledContentHash(id: String): String? = withContext(Dispatchers.IO) {
        dao.getDocument(id)?.contentHash?.takeIf { it.isNotBlank() }
    }

    override suspend fun upsertBundledNote(
        id: String,
        title: String,
        content: String,
        subject: String,
        chapter: String,
        grade: String,
    ): RagNote = withContext(Dispatchers.IO) {
        val existing = dao.getDocument(id)
        val now = System.currentTimeMillis()
        val contentHash = content.hashCode().toString()
        val note = RagNote(
            id = id,
            title = title.trim(),
            content = content.trim(),
            subject = subject.trim(),
            chapter = chapter.trim(),
            grade = grade.trim(),
            updatedAtMillis = now,
        )
        val doc = RagDocumentEntity(
            id = note.id,
            sourceType = RagSourceType.NOTE.name,
            title = note.title,
            body = note.content,
            subject = note.subject,
            chapter = note.chapter,
            grade = note.grade,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            contentHash = contentHash,
        )
        dao.insertDocument(doc)
        note
    }

    private suspend fun migrateLegacyNotesIfNeeded() {
        if (prefs.getBoolean(KEY_MIGRATED, false)) return
        val raw = prefs.getString(KEY_NOTES_JSON, null) ?: run {
            prefs.edit().putBoolean(KEY_MIGRATED, true).apply()
            return
        }
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val note = RagNote(
                    id = obj.getString("id"),
                    title = obj.getString("title"),
                    content = obj.getString("content"),
                    updatedAtMillis = obj.getLong("updatedAtMillis"),
                )
                dao.insertDocument(
                    RagDocumentEntity(
                        id = note.id,
                        sourceType = RagSourceType.NOTE.name,
                        title = note.title,
                        body = note.content,
                        createdAt = note.updatedAtMillis,
                        updatedAt = note.updatedAtMillis,
                        contentHash = "",
                    ),
                )
            }
        } catch (_: Exception) {
        }
        prefs.edit()
            .remove(KEY_NOTES_JSON)
            .putBoolean(KEY_MIGRATED, true)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "rag_notes_prefs"
        private const val KEY_NOTES_JSON = "notes_json"
        private const val KEY_RAG_ENABLED = "rag_enabled"
        private const val KEY_MIGRATED = "notes_migrated_to_room"
    }
}
