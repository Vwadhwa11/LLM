package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.QueryLanguage
import java.util.Locale

/**
 * Deterministic physics/chemistry formula calculations for school exercises.
 */
object ScienceFormulaTool {

    data class Result(
        val formula: String,
        val steps: List<String>,
        val answer: String,
    )

    private val number = """(\d+(?:[.,]\d+)?)"""

    fun trySolve(query: String): Result? {
        val normalized = query.replace(",", ".")
            .replace("₂", "2")
            .replace("₃", "3")
        return tryOhmCircuit(normalized)
            ?: tryUniformAcceleration(normalized)
            ?: tryMolesFromMass(normalized)
            ?: tryMolarMass(normalized)
            ?: tryDensity(normalized)
            ?: tryWeight(normalized)
            ?: tryKineticEnergy(normalized)
            ?: tryOhm(normalized)
            ?: tryDilution(normalized)
    }

    private fun tryOhmCircuit(query: String): Result? {
        if (!query.contains(Regex("""(?i)resistor|resist[eê]ncia|ohm|battery|bateria|volts?|Ω"""))) {
            return null
        }
        val voltage = unitValue(query, """(?i)(\d+(?:\.\d+)?)\s*V\b""")
        val resistance = unitValue(query, """(?i)(\d+(?:\.\d+)?)\s*(?:Ω|ohms?)""")
        if (voltage == null || resistance == null || resistance == 0.0) return null

        val current = voltage / resistance
        val power = voltage * current
        val wantsPower = query.contains(Regex("""(?i)power|pot[eê]ncia|dissipated|dissipada"""))
        val portuguese = QueryLanguage.isPortuguese(query)

        val steps = if (portuguese) {
            buildList {
                add("Passo 1: Corrente com Lei de Ohm")
                add("I = U / R = ${fmt(voltage)} V / ${fmt(resistance)} Ω")
                add("I = ${fmt(current)} A")
                if (wantsPower) {
                    add("Passo 2: Potência elétrica")
                    add("P = U × I = ${fmt(voltage)} V × ${fmt(current)} A")
                    add("P = ${fmt(power)} W")
                }
            }
        } else {
            buildList {
                add("Step 1: Current using Ohm's Law")
                add("I = V / R = ${fmt(voltage)} V / ${fmt(resistance)} Ω")
                add("I = ${fmt(current)} A")
                if (wantsPower) {
                    add("Step 2: Electrical power")
                    add("P = V × I = ${fmt(voltage)} V × ${fmt(current)} A")
                    add("P = ${fmt(power)} W")
                }
            }
        }

        val answer = if (wantsPower) {
            "I = ${fmt(current)} A, P = ${fmt(power)} W"
        } else {
            "I = ${fmt(current)} A"
        }
        return format(query, "I = U / R, P = U × I", steps, answer)
    }

    private fun tryUniformAcceleration(query: String): Result? {
        if (!query.contains(Regex("""(?i)accelerat|acelera|velocity|velocidade|distance|dist[aâ]ncia"""))) {
            return null
        }
        val acceleration = unitValue(query, """(?i)(\d+(?:\.\d+)?)\s*m/s²""") ?:
            unitValue(query, """(?i)(\d+(?:\.\d+)?)\s*m/s2""")
        val time = unitValue(query, """(?i)(\d+(?:\.\d+)?)\s*(?:seconds?|segundos?)\b""")
        if (acceleration == null || time == null) return null

        val fromRest = query.contains(Regex("""(?i)from rest|starts from rest|parte do repouso|inicia do repouso"""))
        val initialVelocity = if (fromRest) 0.0 else unitValue(query, """(?i)u\s*=\s*(\d+(?:\.\d+)?)""") ?: 0.0
        val finalVelocity = initialVelocity + acceleration * time
        val distance = initialVelocity * time + 0.5 * acceleration * time * time
        val wantsDistance = query.contains(Regex("""(?i)distance|dist[aâ]ncia"""))
        val wantsVelocity = query.contains(Regex("""(?i)velocity|velocidade|final"""))
        val portuguese = QueryLanguage.isPortuguese(query)

        val steps = if (portuguese) {
            buildList {
                if (wantsVelocity || (!wantsDistance && wantsVelocity)) {
                    add("Passo 1: Velocidade final")
                    add("v = u + a t = ${fmt(initialVelocity)} + ${fmt(acceleration)} × ${fmt(time)}")
                    add("v = ${fmt(finalVelocity)} m/s")
                }
                if (wantsDistance) {
                    add(if (wantsVelocity) "Passo 2: Distância" else "Passo 1: Distância")
                    add("s = u t + ½ a t² = ${fmt(initialVelocity)}×${fmt(time)} + ½×${fmt(acceleration)}×${fmt(time)}²")
                    add("s = ${fmt(distance)} m")
                }
            }
        } else {
            buildList {
                if (wantsVelocity || wantsDistance) {
                    add("Step 1: Final velocity")
                    add("v = u + a t = ${fmt(initialVelocity)} + ${fmt(acceleration)} × ${fmt(time)}")
                    add("v = ${fmt(finalVelocity)} m/s")
                }
                if (wantsDistance) {
                    add("Step 2: Distance traveled")
                    add("s = u t + ½ a t² = ${fmt(initialVelocity)}×${fmt(time)} + ½×${fmt(acceleration)}×${fmt(time)}²")
                    add("s = ${fmt(distance)} m")
                }
            }
        }

        val answer = buildString {
            if (wantsVelocity || wantsDistance) append("v = ${fmt(finalVelocity)} m/s")
            if (wantsDistance) {
                if (isNotEmpty()) append(", ")
                append("s = ${fmt(distance)} m")
            }
        }
        if (answer.isEmpty()) return null
        return format(query, "v = u + a t, s = u t + ½ a t²", steps, answer)
    }

    private fun tryMolesFromMass(query: String): Result? {
        if (!query.contains(Regex("""(?i)mol|moles?"""))) return null
        val massGrams = unitValue(query, """(?i)(\d+(?:\.\d+)?)\s*g\b""") ?: return null
        val molarMass = when {
            query.contains(Regex("""(?i)CO₂|CO2""")) -> 44.01
            query.contains(Regex("""(?i)H₂O|H2O""")) -> 18.0
            query.contains(Regex("""(?i)NaCl""")) -> 58.44
            else -> return null
        }
        val moles = massGrams / molarMass
        val portuguese = QueryLanguage.isPortuguese(query)
        val steps = if (portuguese) {
            listOf(
                "Passo 1: Massa molar ≈ ${fmt(molarMass)} g/mol",
                "Passo 2: n = massa / massa molar = ${fmt(massGrams)} / ${fmt(molarMass)}",
                "n = ${fmt(moles)} mol",
            )
        } else {
            listOf(
                "Step 1: Molar mass ≈ ${fmt(molarMass)} g/mol",
                "Step 2: n = mass / molar mass = ${fmt(massGrams)} / ${fmt(molarMass)}",
                "n = ${fmt(moles)} mol",
            )
        }
        return format(query, "n = m / M", steps, "n = ${fmt(moles)} mol")
    }

    private fun tryMolarMass(query: String): Result? {
        if (!query.contains(Regex("""(?i)molar mass|massa molar"""))) return null
        return when {
            query.contains(Regex("""(?i)CO₂|CO2""")) -> format(
                query,
                "M(CO₂) = 12.01 + 2×16.00",
                listOf("M = 12.01 + 2 × 16.00 = 44.01 g/mol"),
                "M = 44.01 g/mol",
            )
            query.contains(Regex("""(?i)H₂O|H2O""")) -> format(
                query,
                "M(H₂O) = 2×1.01 + 16.00",
                listOf("M = 2 × 1.01 + 16.00 = 18.02 g/mol"),
                "M = 18.02 g/mol",
            )
            else -> null
        }
    }

    private fun unitValue(query: String, pattern: String): Double? =
        Regex(pattern).find(query)?.groupValues?.get(1)?.toDouble()

    private fun tryDensity(query: String): Result? {
        val mass = Regex("""(?i)massa\s*[=:]?\s*$number\s*kg""").find(query)?.groupValues?.get(1)?.toDouble()
            ?: Regex("""(?i)$number\s*kg""").find(query)?.groupValues?.get(1)?.toDouble()
        val volume = Regex("""(?i)volume\s*[=:]?\s*$number\s*m³""").find(query)?.groupValues?.get(1)?.toDouble()
            ?: Regex("""(?i)$number\s*m³""").findAll(query).lastOrNull()?.groupValues?.get(1)?.toDouble()
        if (mass == null || volume == null || volume == 0.0) return null
        if (!query.contains(Regex("""(?i)densidade|density|ρ"""))) return null

        val density = mass / volume
        return format(
            query = query,
            formula = "ρ = m / V",
            steps = listOf(
                "ρ = ${fmt(mass)} kg / ${fmt(volume)} m³",
                "ρ = ${fmt(density)} kg/m³",
            ),
            answer = "ρ = ${fmt(density)} kg/m³",
        )
    }

    private fun tryWeight(query: String): Result? {
        if (!query.contains(Regex("""(?i)peso|weight"""))) return null
        val mass = Regex("""(?i)massa\s*[=:]?\s*$number\s*kg""").find(query)?.groupValues?.get(1)?.toDouble()
            ?: Regex("""(?i)$number\s*kg""").find(query)?.groupValues?.get(1)?.toDouble()
            ?: return null
        val g = Regex("""(?i)g\s*[=:]?\s*$number""").find(query)?.groupValues?.get(1)?.toDouble() ?: 9.8
        val weight = mass * g
        return format(
            query = query,
            formula = "P = m × g",
            steps = listOf(
                "P = ${fmt(mass)} kg × ${fmt(g)} m/s²",
                "P = ${fmt(weight)} N",
            ),
            answer = "P = ${fmt(weight)} N",
        )
    }

    private fun tryKineticEnergy(query: String): Result? {
        if (!query.contains(Regex("""(?i)energia\s+cin[eé]tica|kinetic\s+energy|Ec"""))) return null
        val mass = Regex("""(?i)massa\s*[=:]?\s*$number\s*kg""").find(query)?.groupValues?.get(1)?.toDouble()
            ?: return null
        val velocity = Regex("""(?i)velocidade\s*[=:]?\s*$number\s*m/s""").find(query)?.groupValues?.get(1)?.toDouble()
            ?: Regex("""(?i)$number\s*m/s""").find(query)?.groupValues?.get(1)?.toDouble()
            ?: return null
        val energy = 0.5 * mass * velocity * velocity
        return format(
            query = query,
            formula = "Ec = ½ m v²",
            steps = listOf(
                "Ec = ½ × ${fmt(mass)} × ${fmt(velocity)}²",
                "Ec = ${fmt(energy)} J",
            ),
            answer = "Ec = ${fmt(energy)} J",
        )
    }

    private fun tryOhm(query: String): Result? {
        if (!query.contains(Regex("""(?i)ohm|corrente|tens[aã]o|resist[eê]ncia|volts?|amperes?"""))) {
            return null
        }
        val voltage = extract(query, """(?i)(?:tens[aã]o|volts?)\s*[=:]?\s*$number""")
        val current = extract(query, """(?i)(?:corrente|amperes?|amp[eè]res?)\s*[=:]?\s*$number""")
        val resistance = extract(query, """(?i)(?:resist[eê]ncia|ohms?)\s*[=:]?\s*$number""")

        return when {
            voltage != null && resistance != null && resistance != 0.0 -> {
                val i = voltage / resistance
                format(
                    query = query,
                    formula = "I = U / R",
                    steps = listOf(
                        "I = ${fmt(voltage)} V / ${fmt(resistance)} Ω",
                        "I = ${fmt(i)} A",
                    ),
                    answer = "I = ${fmt(i)} A",
                )
            }
            voltage != null && current != null && current != 0.0 -> {
                val r = voltage / current
                format(
                    query = query,
                    formula = "R = U / I",
                    steps = listOf(
                        "R = ${fmt(voltage)} V / ${fmt(current)} A",
                        "R = ${fmt(r)} Ω",
                    ),
                    answer = "R = ${fmt(r)} Ω",
                )
            }
            current != null && resistance != null -> {
                val u = current * resistance
                format(
                    query = query,
                    formula = "U = R × I",
                    steps = listOf(
                        "U = ${fmt(resistance)} Ω × ${fmt(current)} A",
                        "U = ${fmt(u)} V",
                    ),
                    answer = "U = ${fmt(u)} V",
                )
            }
            else -> null
        }
    }

    private fun tryDilution(query: String): Result? {
        if (!query.contains(Regex("""(?i)dilui[cç][aã]o|C1V1|concentra[cç][aã]o"""))) return null
        val c1 = extract(query, """(?i)C1\s*[=:]?\s*$number""")
        val v1 = extract(query, """(?i)V1\s*[=:]?\s*$number""")
        val c2 = extract(query, """(?i)C2\s*[=:]?\s*$number""")
        val v2 = extract(query, """(?i)V2\s*[=:]?\s*$number""")

        return when {
            c1 != null && v1 != null && c2 != null && c2 != 0.0 -> {
                val result = c1 * v1 / c2
                format(
                    query = query,
                    formula = "C₁V₁ = C₂V₂",
                    steps = listOf(
                        "V₂ = C₁V₁ / C₂ = ${fmt(c1)} × ${fmt(v1)} / ${fmt(c2)}",
                        "V₂ = ${fmt(result)}",
                    ),
                    answer = "V₂ = ${fmt(result)}",
                )
            }
            c1 != null && v1 != null && v2 != null && v2 != 0.0 -> {
                val result = c1 * v1 / v2
                format(
                    query = query,
                    formula = "C₁V₁ = C₂V₂",
                    steps = listOf(
                        "C₂ = C₁V₁ / V₂ = ${fmt(c1)} × ${fmt(v1)} / ${fmt(v2)}",
                        "C₂ = ${fmt(result)}",
                    ),
                    answer = "C₂ = ${fmt(result)}",
                )
            }
            else -> null
        }
    }

    private fun extract(query: String, pattern: String): Double? =
        Regex(pattern).find(query)?.groupValues?.get(1)?.toDouble()

    private fun format(query: String, formula: String, steps: List<String>, answer: String): Result {
        val portuguese = QueryLanguage.isPortuguese(query)
        val header = if (portuguese) "Fórmula: $formula" else "Formula: $formula"
        val answerLine = if (portuguese) "Resposta: $answer" else "Answer: $answer"
        return Result(
            formula = formula,
            steps = listOf(header) + steps + answerLine,
            answer = answer,
        )
    }

    private fun fmt(value: Double): String {
        if (value == value.toLong().toDouble()) return value.toLong().toString()
        return String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
    }
}
