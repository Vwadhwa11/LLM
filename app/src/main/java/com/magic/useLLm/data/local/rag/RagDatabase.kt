package com.magic.useLLm.data.local.rag

import android.content.Context
import com.magic.useLLm.domain.service.ConversationTitleBuilder
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        RagDocumentEntity::class,
        RagChunkEntity::class,
        RagEmbeddingEntity::class,
        ChatMessageEntity::class,
        ConversationEntity::class,
        UserProfileEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class RagDatabase : RoomDatabase() {
    abstract fun ragDao(): RagDao

    companion object {
        @Volatile
        private var instance: RagDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE rag_documents ADD COLUMN subject TEXT NOT NULL DEFAULT ''",
                )
                db.execSQL(
                    "ALTER TABLE rag_documents ADD COLUMN chapter TEXT NOT NULL DEFAULT ''",
                )
                db.execSQL(
                    "ALTER TABLE rag_documents ADD COLUMN grade TEXT NOT NULL DEFAULT ''",
                )
                db.execSQL(
                    "ALTER TABLE rag_embeddings ADD COLUMN embeddingModelId TEXT NOT NULL DEFAULT ''",
                )
                // Old EmbeddingGemma vectors (768-dim) are incompatible with multilingual-e5-small.
                db.execSQL("DELETE FROM rag_embeddings")
                createDocumentMetadataIndexes(db)
            }
        }

        /** Repairs DBs that reached v2 before index creation was added to the 1→2 migration. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                createDocumentMetadataIndexes(db)
            }
        }

        private const val LEGACY_CONVERSATION_ID = "legacy"

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS conversations (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_conversations_updatedAt ON conversations (updatedAt)",
                )
                db.execSQL(
                    "ALTER TABLE chat_messages ADD COLUMN conversationId TEXT NOT NULL DEFAULT '$LEGACY_CONVERSATION_ID'",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_chat_messages_conversationId ON chat_messages (conversationId)",
                )

                val now = System.currentTimeMillis()
                var createdAt = now
                var updatedAt = now
                db.query("SELECT MIN(timestamp), MAX(timestamp) FROM chat_messages").use { cursor ->
                    if (cursor.moveToFirst() && !cursor.isNull(0)) {
                        createdAt = cursor.getLong(0)
                        updatedAt = cursor.getLong(1)
                    }
                }

                var title = ConversationTitleBuilder.IMPORTED_TITLE
                db.query(
                    "SELECT text FROM chat_messages WHERE role = 'User' ORDER BY timestamp ASC LIMIT 1",
                ).use { cursor ->
                    if (cursor.moveToFirst() && !cursor.isNull(0)) {
                        title = ConversationTitleBuilder.fromFirstUserMessage(cursor.getString(0))
                    }
                }

                val escapedTitle = title.replace("'", "''")
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO conversations (id, title, createdAt, updatedAt)
                    VALUES ('$LEGACY_CONVERSATION_ID', '$escapedTitle', $createdAt, $updatedAt)
                    """.trimIndent(),
                )
            }
        }

        private fun createDocumentMetadataIndexes(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_rag_documents_subject ON rag_documents (subject)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_rag_documents_chapter ON rag_documents (chapter)",
            )
        }

        fun get(context: Context): RagDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    RagDatabase::class.java,
                    "rag_knowledge.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { instance = it }
            }
    }
}
