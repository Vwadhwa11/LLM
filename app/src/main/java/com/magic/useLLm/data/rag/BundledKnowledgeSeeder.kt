package com.magic.useLLm.data.rag

import android.content.Context
import com.magic.useLLm.domain.model.RagNote
import com.magic.useLLm.domain.repository.RagRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Seeds built-in curriculum notes from assets so RAG has grounded facts on first launch.
 * Each subject/chapter is a separate note for better retrieval on small models.
 * Re-upserts bundled notes when asset content changes.
 */
class BundledKnowledgeSeeder(
    private val context: Context,
    private val ragRepository: RagRepository,
) {

    private data class BundledAsset(
        val id: String,
        val assetPath: String,
        val title: String,
        val subject: String,
        val chapter: String,
        val grade: String = "6-9",
    )

    suspend fun seedAllIfNeeded(): List<RagNote> = withContext(Dispatchers.IO) {
        BUNDLED_ASSETS.mapNotNull { asset -> seedOrUpdateAsset(asset) }
    }

    suspend fun seedIfNeeded(): RagNote? = seedAllIfNeeded().firstOrNull()

    private suspend fun seedOrUpdateAsset(asset: BundledAsset): RagNote? {
        val content = context.assets.open(asset.assetPath)
            .bufferedReader()
            .use { it.readText() }
            .trim()
        if (content.isEmpty()) return null

        val contentHash = content.hashCode().toString()
        val existingHash = ragRepository.getBundledContentHash(asset.id)
        if (existingHash == contentHash) return null

        return ragRepository.upsertBundledNote(
            id = asset.id,
            title = asset.title,
            content = content,
            subject = asset.subject,
            chapter = asset.chapter,
            grade = asset.grade,
        )
    }

    companion object {
        const val BUNDLED_BRAZIL_HISTORY_ID = "bundled-brazil-history-civics"

        private val BUNDLED_ASSETS = listOf(
            BundledAsset(
                id = BUNDLED_BRAZIL_HISTORY_ID,
                assetPath = "rag/brazil_history_civics.txt",
                title = "Brasil — História e Cívica",
                subject = "História",
                chapter = "Brasil",
            ),
            BundledAsset(
                id = "bundled-brazil-presidents",
                assetPath = "rag/brazil_presidents.txt",
                title = "Brasil — Presidentes",
                subject = "História",
                chapter = "Presidentes",
            ),
            BundledAsset(
                id = "bundled-brazil-politics",
                assetPath = "rag/brazil_politics.txt",
                title = "Brasil — Política e Partidos",
                subject = "História",
                chapter = "Política",
            ),
            BundledAsset(
                id = "bundled-physics-mechanics",
                assetPath = "rag/physics_mechanics.txt",
                title = "Física — Mecânica",
                subject = "Física",
                chapter = "Mecânica",
            ),
            BundledAsset(
                id = "bundled-physics-electricity",
                assetPath = "rag/physics_electricity.txt",
                title = "Física — Eletricidade",
                subject = "Física",
                chapter = "Eletricidade",
            ),
            BundledAsset(
                id = "bundled-physics-waves-thermo",
                assetPath = "rag/physics_waves_thermo.txt",
                title = "Física — Ondas e Termologia",
                subject = "Física",
                chapter = "Ondas",
            ),
            BundledAsset(
                id = "bundled-chemistry-atoms",
                assetPath = "rag/chemistry_atoms.txt",
                title = "Química — Átomos",
                subject = "Química",
                chapter = "Átomos",
            ),
            BundledAsset(
                id = "bundled-chemistry-reactions",
                assetPath = "rag/chemistry_reactions.txt",
                title = "Química — Reações",
                subject = "Química",
                chapter = "Reações",
            ),
            BundledAsset(
                id = "bundled-math-algebra",
                assetPath = "rag/math_algebra.txt",
                title = "Matemática — Álgebra",
                subject = "Matemática",
                chapter = "Álgebra",
            ),
            BundledAsset(
                id = "bundled-biology-basics",
                assetPath = "rag/biology_basics.txt",
                title = "Biologia — Fundamentos",
                subject = "Biologia",
                chapter = "Fundamentos",
            ),
            BundledAsset(
                id = "bundled-portuguese-language",
                assetPath = "rag/portuguese_language.txt",
                title = "Português — Melhoria da Língua",
                subject = "Português",
                chapter = "Gramática",
            ),
            BundledAsset(
                id = "bundled-text-revision-exams",
                assetPath = "rag/text_revision_exams.txt",
                title = "Revisão de Texto e Provas",
                subject = "Português",
                chapter = "Revisão",
            ),
            BundledAsset(
                id = "bundled-enem-preparation",
                assetPath = "rag/enem_preparation.txt",
                title = "ENEM — Preparação e Redação",
                subject = "Português",
                chapter = "ENEM",
                grade = "10-12",
            ),
            BundledAsset(
                id = "bundled-brazil-cuisine",
                assetPath = "rag/brazil_cuisine.txt",
                title = "Brasil — Cultura e Culinária",
                subject = "Cultura",
                chapter = "Culinária",
            ),
            BundledAsset(
                id = "bundled-brazil-finance",
                assetPath = "rag/brazil_finance.txt",
                title = "Finanças — Investir com Segurança",
                subject = "Finanças",
                chapter = "Investimentos",
            ),
            BundledAsset(
                id = "bundled-brazil-tourism",
                assetPath = "rag/brazil_tourism.txt",
                title = "Brasil — Turismo",
                subject = "Geografia",
                chapter = "Turismo",
            ),
            BundledAsset(
                id = "bundled-brazil-current-events",
                assetPath = "rag/brazil_current_events.txt",
                title = "Brasil — Sociedade e Atualidades",
                subject = "História",
                chapter = "Atualidades",
            ),
            BundledAsset(
                id = "bundled-software-development",
                assetPath = "rag/software_development.txt",
                title = "Desenvolvimento de Software",
                subject = "Tecnologia",
                chapter = "Programação",
            ),
            BundledAsset(
                id = "bundled-ai-machine-learning",
                assetPath = "rag/ai_machine_learning.txt",
                title = "IA e Aprendizado de Máquina",
                subject = "Tecnologia",
                chapter = "Inteligência Artificial",
            ),
            BundledAsset(
                id = "bundled-economics-taxes",
                assetPath = "rag/economics_taxes.txt",
                title = "Economia e Impostos no Brasil",
                subject = "Finanças",
                chapter = "Economia",
            ),
        )
    }
}
