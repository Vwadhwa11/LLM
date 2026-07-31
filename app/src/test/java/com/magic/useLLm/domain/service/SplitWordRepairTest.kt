package com.magic.useLLm.domain.service

import org.junit.Assert.assertEquals
import org.junit.Test

class SplitWordRepairTest {
    @Test
    fun testsPortugueseBpeSplits() {
        assertEquals("matemático", SplitWordRepair.repair("matem ático"))
        assertEquals("criador", SplitWordRepair.repair("cri ador"))
        assertEquals("computadores", SplitWordRepair.repair("comput adores"))
        assertEquals("cientista", SplitWordRepair.repair("cient ista"))
        assertEquals("computação", SplitWordRepair.repair("comput ação"))
    }
}
