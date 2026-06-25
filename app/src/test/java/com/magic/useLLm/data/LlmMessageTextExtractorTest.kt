package com.magic.useLLm.data

import com.magic.useLLm.data.llm.LlmMessageTextExtractor
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Message
import org.junit.Assert.assertEquals
import org.junit.Test

class LlmMessageTextExtractorTest {

    @Test
    fun insertsSpacesBetweenWordChunks() {
        val assembler = LlmMessageTextExtractor.StreamAssembler()
        val chunks = listOf("Tiradentes", ",", "cujo", "nome", "verdadeiro", "era", "Joaquim")
        val output = buildString {
            chunks.forEach { chunk ->
                append(assembler.consume(modelChunk(chunk)).answerText)
            }
        }
        assertEquals("Tiradentes, cujo nome verdadeiro era Joaquim", output)
    }

    @Test
    fun cumulativeSingleContentEmitsSuffixOnly() {
        val assembler = LlmMessageTextExtractor.StreamAssembler()
        assertEquals("Tiradentes", assembler.consume(modelChunk("Tiradentes")).answerText)
        assertEquals(", cujo", assembler.consume(modelChunk("Tiradentes,cujo")).answerText)
    }

    @Test
    fun cumulativeMultiPartContentEmitsNewPartsOnly() {
        val assembler = LlmMessageTextExtractor.StreamAssembler()
        assembler.consume(modelChunk(listOf("Tiradentes")))
        val delta = assembler.consume(
            modelChunk(listOf("Tiradentes", ",", "cujo", "nome")),
        ).answerText
        assertEquals(", cujo nome", delta)
    }

    @Test
    fun preservesExistingLeadingSpace() {
        val assembler = LlmMessageTextExtractor.StreamAssembler()
        val first = assembler.consume(modelChunk("Olá")).answerText
        val second = assembler.consume(modelChunk(" mundo")).answerText
        assertEquals("Olá mundo", first + second)
    }

    @Test
    fun doesNotBreakSubWordCumulativeFragments() {
        val assembler = LlmMessageTextExtractor.StreamAssembler()
        val output = buildString {
            listOf("cél", "célu", "célula").forEach { cumulative ->
                append(assembler.consume(modelChunk(cumulative)).answerText)
            }
        }
        assertEquals("célula", output)
    }

    @Test
    fun doesNotBreakAccentSubWordFragments() {
        val assembler = LlmMessageTextExtractor.StreamAssembler()
        val output = buildString {
            listOf("f", "fó", "fórm", "fórmula").forEach { cumulative ->
                append(assembler.consume(modelChunk(cumulative)).answerText)
            }
        }
        assertEquals("fórmula", output)
    }

    @Test
    fun gluesShortMultiPartSuffixWithoutSpace() {
        val assembler = LlmMessageTextExtractor.StreamAssembler()
        assembler.consume(modelChunk(listOf("mathematic")))
        val delta = assembler.consume(modelChunk(listOf("mathematic", "ian"))).answerText
        assertEquals("ian", delta)
    }

    @Test
    fun insertsSpaceAfterSingleLetterArticle() {
        val assembler = LlmMessageTextExtractor.StreamAssembler()
        val first = assembler.consume(modelChunk("A")).answerText
        val second = assembler.consume(modelChunk("tabela")).answerText
        assertEquals("A tabela", first + second)
    }

    private fun modelChunk(text: String): Message =
        Message.model(Contents.of(Content.Text(text)))

    private fun modelChunk(parts: List<String>): Message =
        Message.model(Contents.of(parts.map { Content.Text(it) }))
}
