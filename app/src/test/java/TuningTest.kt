package com.bogdash.swagplayer

import com.bogdash.engine.Tuning
import com.bogdash.engine.restoredIndex
import org.junit.Assert.*
import org.junit.Test

class TuningTest {
    @Test fun flagship() = assertEquals(Tuning.LARGE, Tuning.select(false, 512, 11200, false))
    @Test fun midrange() = assertEquals(Tuning.NORMAL, Tuning.select(false, 256, 5600, false))
    @Test fun saverWins() = assertEquals(0L, Tuning.select(false, 512, 11200, true).preloadUs)
    @Test fun pressureWins() = assertEquals(Tuning.LIGHT, Tuning.select(true, 512, 11200, false))
    @Test fun smallHeap() = assertEquals(Tuning.LIGHT, Tuning.select(false, 128, 5600, false))
    private val queue = listOf("a","b","c")
    @Test fun keepPosition() = assertEquals(0 to true, restoredIndex(queue, setOf("b","c"), 1))
    @Test fun revoked() = assertEquals(1 to false, restoredIndex(queue, setOf("a","c"), 1))
    @Test fun empty() = assertNull(restoredIndex(queue, emptySet(), 0))
}
