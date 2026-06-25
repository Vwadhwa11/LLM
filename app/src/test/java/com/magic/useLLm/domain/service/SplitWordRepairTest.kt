package com.magic.useLLm.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitWordRepairTest {

    @Test
    fun repairsMathematicianSplit() {
        val input = "British mathematic ian and computer scientist"
        assertEquals(
            "British mathematician and computer scientist",
            SplitWordRepair.repair(input),
        )
    }

    @Test
    fun repairsShortSuffixOnly() {
        val input = "mathematic ian"
        assertEquals("mathematician", SplitWordRepair.repair(input))
    }

    @Test
    fun leavesNormalWordsUntouched() {
        val input = "computer scientist and crypt analyst"
        assertEquals(input, SplitWordRepair.repair(input))
    }
}
