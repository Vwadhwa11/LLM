package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.RagRetriever
import com.magic.useLLm.domain.model.RagNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RagRetrieverTest {

    @Test
    fun buildPromptIncludesRelevantChunk() {
        val notes = listOf(
            RagNote("1", "Canudos", "A revolta ocorreu em Canudos, Bahia, entre 1896 e 1897.", updatedAtMillis = 0L),
            RagNote("2", "Math", "2+2=4", updatedAtMillis = 1L),
        )
        val prompt = RagRetriever.buildPrompt("onde ocorreu a revolta de canudos?", notes)
        assertTrue(prompt.contains("Canudos"))
        assertTrue(prompt.contains("Bahia"))
        assertTrue(prompt.contains("STUDENT QUESTION:"))
        assertTrue(prompt.contains("REFERENCE NOTES:"))
    }

    @Test
    fun typoTiradentesMatchesNote() {
        val notes = listOf(
            RagNote(
                id = "1",
                title = "Tiradentes",
                content = "Tiradentes foi Joaquim José da Silva Xavier, líder da Inconfidência Mineira.",
                updatedAtMillis = 0L,
            ),
        )
        val chunks = RagRetriever.retrieveChunks(notes, "quem foi tiridentes")
        assertTrue(chunks.isNotEmpty())
    }

    @Test
    fun genericQuestionSkipsUnrelatedNotes() {
        val notes = listOf(
            RagNote(
                "1",
                "Canudos",
                "A revolta ocorreu em Canudos, Bahia, entre 1896 e 1897.",
                updatedAtMillis = 0L,
            ),
        )
        assertTrue(RagRetriever.retrieveChunks(notes, "Why does Earth orbit the Sun?").isEmpty())
        assertEquals(
            "Why does Earth orbit the Sun?",
            RagRetriever.buildPrompt("Why does Earth orbit the Sun?", notes),
        )
    }

    @Test
    fun shortGreetingSkipsRag() {
        val notes = listOf(
            RagNote("1", "Big", "x".repeat(2000), updatedAtMillis = 0L),
        )
        assertEquals("hi", RagRetriever.buildPrompt("hi", notes))
        assertTrue(RagRetriever.retrieveChunks(notes, "hi").isEmpty())
    }

    @Test
    fun atomQuestionMatchesChemistryNote() {
        val notes = listOf(
            RagNote(
                id = "chem",
                title = "Química — Átomos",
                content = "Estrutura do átomo: próton, nêutron, elétron. Número atômico define o elemento.",
                subject = "Química",
                chapter = "Átomos",
                updatedAtMillis = 0L,
            ),
            RagNote(
                id = "bio",
                title = "Biologia — Fundamentos",
                content = "Célula: unidade básica da vida.",
                subject = "Biologia",
                chapter = "Fundamentos",
                updatedAtMillis = 1L,
            ),
        )
        val chunks = RagRetriever.retrieveChunks(notes, "o que é um átomo?")
        assertTrue(chunks.isNotEmpty())
        assertTrue(chunks.first().title.contains("Química"))
    }

    @Test
    fun stemCellQuestionPrefersBiologyOverPhysics() {
        val notes = listOf(
            RagNote(
                id = "physics",
                title = "Física — Mecânica",
                content = "Segunda lei: uma força resultante atua sobre o corpo.",
                subject = "Física",
                chapter = "Mecânica",
                updatedAtMillis = 0L,
            ),
            RagNote(
                id = "bio",
                title = "Biologia — Fundamentos",
                content = "Célula tronco: célula não especializada capaz de se dividir e diferenciar.",
                subject = "Biologia",
                chapter = "Fundamentos",
                updatedAtMillis = 1L,
            ),
        )
        val chunks = RagRetriever.retrieveChunks(notes, "o que é uma célula tronco?")
        assertTrue(chunks.isNotEmpty())
        assertTrue(chunks.first().title.contains("Biologia"))
    }

    @Test
    fun englishStemCellUsesExpandedQuery() {
        val notes = listOf(
            RagNote(
                id = "bio",
                title = "Biologia — Fundamentos",
                content = "Célula tronco: célula não especializada capaz de se dividir.",
                subject = "Biologia",
                chapter = "Fundamentos",
                updatedAtMillis = 0L,
            ),
        )
        val chunks = RagRetriever.retrieveChunks(notes, "what is a stem cell?", expandQuery = true)
        assertTrue(chunks.isNotEmpty())
    }

    @Test
    fun softwareTestingMatchesDevelopmentNote() {
        val notes = listOf(
            RagNote(
                id = "sw",
                title = "Desenvolvimento de Software",
                content = "Fundamentos de testes de software: testes unitários, integração e regressão.",
                subject = "Tecnologia",
                chapter = "Programação",
                updatedAtMillis = 0L,
            ),
        )
        val chunks = RagRetriever.retrieveChunks(notes, "quais os fundamentos de testes de software?")
        assertTrue(chunks.isNotEmpty())
    }

    @Test
    fun chunksSplitLongNote() {
        val body = buildString {
            repeat(30) {
                append("Parágrafo $it sobre Olinda em Pernambuco e Canudos na Bahia em 1897. ")
                append("\n\n")
            }
        }
        val note = RagNote("1", "História", body, updatedAtMillis = 0L)
        val chunks = RagRetriever.chunkNote(note)
        assertTrue(chunks.size >= 2)
        assertTrue(chunks.all { it.text.length <= RagRetriever.MAX_CHUNK_CHARS + 200 })
    }
}
