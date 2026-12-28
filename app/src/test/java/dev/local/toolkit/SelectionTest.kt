package dev.local.toolkit

import org.junit.Assert.*
import org.junit.Test

class SelectionTest {
    private fun select(mode: String, input: List<String>) =
        chooseCodecs(input, mode, { it == "chip" }, { it == "cpu" })

    @Test
    fun automaticAndHybrid() {
        assertEquals(listOf("chip", "cpu"), select("Automatic", listOf("cpu", "chip")))
        assertEquals("cpu", select("Automatic", listOf("cpu")).first())
        assertEquals("cpu", select("Maximum quality", listOf("chip", "cpu")).first())
    }

    @Test
    fun strictModesExcludeUnknownImplementations() {
        assertTrue(select("Hardware only", listOf("cpu", "unknown")).isEmpty())
        assertTrue(select("Software only", listOf("chip", "unknown")).isEmpty())
        assertEquals(listOf("chip"), select("Hardware only", listOf("cpu", "chip")))
    }

    @Test
    fun audioFormatsAndRates() {
        val o = Options(Tool.Audio)
        assertEquals("audio/mp4", o.outputMime)
        assertEquals("ogg", o.copy(format = "Ogg Vorbis").ext)
        assertEquals("w64", o.copy(format = "Wave64").ext)
        assertEquals("wav", o.copy(format = "WAV").ext)
        assertTrue(o.copy(rate = "384000").valid())
        assertFalse(o.copy(rate = "0").valid())
        assertEquals(6, pcm.size)
    }
}
