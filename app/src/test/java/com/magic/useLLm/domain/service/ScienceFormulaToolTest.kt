package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.ScienceFormulaTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScienceFormulaToolTest {

    @Test
    fun calculatesDensity() {
        val result = ScienceFormulaTool.trySolve("calcule densidade massa 10 kg volume 2 m³")
        assertNotNull(result)
        assertEquals(5.0, result!!.answer.filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 0.0, 0.01)
    }

    @Test
    fun calculatesOhmCurrent() {
        val result = ScienceFormulaTool.trySolve("tensão 12 volts resistência 4 ohms corrente")
        assertNotNull(result)
        assertEquals("I = 3 A", result!!.answer)
    }

    @Test
    fun calculatesBatteryResistorCircuit() {
        val query = "A 12 V battery is connected to a 6 Ω resistor. Calculate current and power"
        val result = ScienceFormulaTool.trySolve(query)
        assertNotNull(result)
        assertTrue(result!!.answer.contains("I = 2 A"))
        assertTrue(result.answer.contains("P = 24 W"))
    }

    @Test
    fun calculatesUniformAcceleration() {
        val query = "A car starts from rest and accelerates uniformly at 2 m/s² for 10 seconds. " +
            "Calculate final velocity and distance traveled"
        val result = ScienceFormulaTool.trySolve(query)
        assertNotNull(result)
        assertTrue(result!!.answer.contains("v = 20 m/s"))
        assertTrue(result.answer.contains("s = 100 m"))
    }

    @Test
    fun calculatesMolesFromMass() {
        val result = ScienceFormulaTool.trySolve("Calculate the number of moles in 88 g of CO2")
        assertNotNull(result)
        assertTrue(result!!.answer.startsWith("n = "))
        assertTrue(result.answer.contains("mol"))
    }

    @Test
    fun ignoresHistoryQuestion() {
        assertNull(ScienceFormulaTool.trySolve("quem foi tiradentes"))
    }
}
