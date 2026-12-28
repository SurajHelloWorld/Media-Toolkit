package dev.local.toolkit

import org.junit.Assert.*
import org.junit.Test

class ModelTest {
    @Test
    fun boundaries() {
        for (n in 49999L..50001L) {
            assertEquals(n == 50000L, accepts(n, 50000, true))
            assertEquals(n <= 50000L, accepts(n, 50000, false))
        }
        val a = Options(Tool.Target)
        assertEquals(50000L, a.bytes)
        assertEquals(a.bytes, a.copy(unit = "MB", amount = "0.05").bytes)
        assertNull(a.copy(amount = "0.0001").bytes)
        assertFalse(a.copy(amount = "-1").valid())
        assertEquals(
            73920000L,
            Options(Tool.Video).estimate(Source("", "", 0, "", duration = 120000)),
        )
    }
}
