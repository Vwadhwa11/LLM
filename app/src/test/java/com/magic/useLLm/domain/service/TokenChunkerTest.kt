package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.TokenChunker
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenChunkerTest {

    @Test
    fun chunksLongNoteIntoMultiplePieces() {
        val body = buildString {
            repeat(40) {
                append("Paragraph $it about Canudos in Bahia during 1896. ")
                append("Tiradentes led the Inconfidência Mineira in Minas Gerais. ")
                append("\n\n")
            }
        }
        val chunks = TokenChunker().chunk(body)
        assertTrue(chunks.size >= 2)
        assertTrue(chunks.all { it.tokenCount <= TokenChunker.CHUNK_SIZE_TOKENS })
        assertTrue(chunks.all { it.text.length <= TokenChunker.MAX_CHUNK_CHARS })
    }

    @Test
    fun emptyBodyReturnsEmpty() {
        assertTrue(TokenChunker().chunk("   ").isEmpty())
    }

    @Test
    fun clampForEmbeddingCapsLongPaste() {
        val long = "Canudos ".repeat(500)
        val clamped = TokenChunker.clampForEmbedding(long)
        assertTrue(clamped.length <= TokenChunker.MAX_CHUNK_CHARS)
    }
}
