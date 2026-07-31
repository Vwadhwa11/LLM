package com.magic.useLLm.data.llm

import com.sentencepiece.Model
import com.sentencepiece.Scoring
import com.sentencepiece.SentencePieceAlgorithm
import java.io.File

/**
 * XLM-RoBERTa tokenizer for [intfloat/multilingual-e5-small] using a SentencePiece BPE model.
 * Wraps piece ids with BOS/EOS and pads to the model sequence length.
 */
class E5Tokenizer(modelFile: File) {

    private val model = Model.parseFrom(modelFile.toPath())
    private val algorithm = SentencePieceAlgorithm(true, Scoring.HIGHEST_SCORE)

    fun encode(text: String, maxLength: Int = MAX_SEQ_LEN): EncodedInput {
        val pieceIds = model.encodeNormalized(text.trim(), algorithm)
        val ids = ArrayList<Long>(maxLength)
        ids.add(BOS_ID)
        for (id in pieceIds) {
            if (ids.size >= maxLength - 1) break
            ids.add(id.toLong())
        }
        ids.add(EOS_ID)
        while (ids.size < maxLength) {
            ids.add(PAD_ID)
        }
        val inputIds = LongArray(maxLength) { ids[it] }
        val attentionMask = LongArray(maxLength) { if (inputIds[it] == PAD_ID) 0L else 1L }
        return EncodedInput(inputIds, attentionMask)
    }

    data class EncodedInput(
        val inputIds: LongArray,
        val attentionMask: LongArray,
    )

    companion object {
        const val MAX_SEQ_LEN = 512
        private const val BOS_ID = 0L
        private const val PAD_ID = 1L
        private const val EOS_ID = 2L
    }
}
