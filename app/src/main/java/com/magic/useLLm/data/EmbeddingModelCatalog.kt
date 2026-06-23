package com.magic.useLLm.data

data class EmbeddingModel(
    val id: String,
    val displayName: String,
    val hfRepoId: String,
    val tfliteFilename: String,
    val tokenizerFilename: String,
    /** When the tokenizer is hosted in a different HF repo than the .tflite file. */
    val tokenizerRepoId: String = hfRepoId,
    val licenseRepoIds: List<String>,
    val downloadSizeLabel: String,
    val minFreeBytes: Long,
    val embeddingDim: Int,
) {
    fun fileUrl(filename: String, repoId: String = hfRepoId): String =
        "https://huggingface.co/$repoId/resolve/main/$filename"

    fun tokenizerFileUrl(): String = fileUrl(tokenizerFilename, tokenizerRepoId)
}

object EmbeddingModelCatalog {
    val MULTILINGUAL_E5_SMALL = EmbeddingModel(
        id = "multilingual_e5_small",
        displayName = "multilingual-e5-small (384-dim, PT)",
        hfRepoId = "Bombek1/multilingual-e5-small-litert",
        tfliteFilename = "intfloat_multilingual-e5-small.tflite",
        tokenizerFilename = "sentencepiece.bpe.model",
        tokenizerRepoId = "intfloat/multilingual-e5-small",
        licenseRepoIds = listOf(
            "intfloat/multilingual-e5-small",
            "Bombek1/multilingual-e5-small-litert",
        ),
        downloadSizeLabel = "~449 MB + tokenizer",
        minFreeBytes = 550L * 1024 * 1024,
        embeddingDim = 384,
    )

    val default: EmbeddingModel = MULTILINGUAL_E5_SMALL
}
