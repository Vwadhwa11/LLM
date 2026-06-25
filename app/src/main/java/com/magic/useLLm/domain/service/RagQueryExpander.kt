package com.magic.useLLm.domain.service

/**
 * Adds bilingual curriculum terms so English queries can match Portuguese study notes.
 */
object RagQueryExpander {

  private val phraseReplacements = listOf(
    "stem cell" to "célula tronco",
    "stem cells" to "células tronco",
    "software testing" to "testes de software fundamentos",
    "software test" to "testes de software",
    "quadratic formula" to "fórmula de bhaskara",
    "bhaskara" to "bhaskara fórmula",
    "dna replication" to "replicação DNA",
    "periodic table" to "tabela periódica",
    "ohms law" to "lei de ohm",
    "ohm's law" to "lei de ohm",
  )

  private val wordReplacements = mapOf(
    "atom" to "átomo",
    "atoms" to "átomos",
    "molecule" to "molécula",
    "molecules" to "moléculas",
    "cell" to "célula",
    "cells" to "células",
    "stem" to "tronco",
    "physics" to "física",
    "chemistry" to "química",
    "biology" to "biologia",
    "history" to "história",
    "testing" to "testes",
    "software" to "software",
    "developer" to "desenvolvedor",
    "development" to "desenvolvimento",
    "equation" to "equação",
    "formula" to "fórmula",
    "energy" to "energia",
    "force" to "força",
    "velocity" to "velocidade",
    "gravity" to "gravidade",
    "president" to "presidente",
    "republic" to "república",
    "independence" to "independência",
  )

  fun expand(query: String): String {
    var expanded = query.trim()
    if (expanded.isEmpty()) return expanded

    val lower = expanded.lowercase()
    val additions = mutableListOf<String>()

    for ((phrase, pt) in phraseReplacements) {
      if (lower.contains(phrase)) {
        additions.add(pt)
      }
    }

    val words = Regex("""[\p{L}\p{N}]+""")
      .findAll(lower)
      .map { it.value }
      .toSet()

    for (word in words) {
      wordReplacements[word]?.let { additions.add(it) }
    }

    if (additions.isEmpty()) return expanded
    return "$expanded ${additions.distinct().joinToString(" ")}"
  }
}
