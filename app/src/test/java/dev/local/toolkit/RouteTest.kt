package dev.local.toolkit

import org.junit.Assert.*
import org.junit.Test

class RouteTest {
    private val d = Implementation("decoder", true, false)
    private val e = Implementation("encoder", true, false)
    private val sd = Implementation("cpu decoder", false, true)
    private val se = Implementation("cpu encoder", false, true)
    private val pool = Candidates(listOf(sd, d), listOf(se, e))

    @Test
    fun independentDirections() {
        assertEquals(Route(d, e), nextRoute(pool, "Automatic", emptySet()))
        assertEquals(Route(sd, e), nextRoute(pool, "Automatic", setOf(d.name)))
        assertEquals(Route(d, se), nextRoute(pool, "Automatic", setOf(e.name)))
        assertEquals(Route(sd, se), nextRoute(pool, "Automatic", setOf(d.name, e.name)))
    }

    @Test
    fun strictHardwareDoesNotUseSoftware() {
        assertTrue(runCatching { nextRoute(pool, "Hardware only", setOf(e.name)) }.isFailure)
        assertTrue(runCatching { nextRoute(pool, "Software only", setOf(sd.name)) }.isFailure)
    }

    @Test
    fun neverRetryRejectedCandidates() {
        assertTrue(runCatching { nextRoute(pool, "Automatic", setOf(e.name, se.name)) }.isFailure)
    }

    @Test
    fun decodeDoesNotImplyEncode() {
        assertTrue(
            runCatching { nextRoute(Candidates(listOf(d), emptyList()), "Automatic", emptySet()) }
                .isFailure
        )
    }

    @Test
    fun formatStaysExplicit() {
        assertEquals(AVC, Options(Tool.Video).outputCodec)
        assertEquals(HEVC, Options(Tool.Video, hevc = true).outputCodec)
        assertEquals(AVC, Options(Tool.Mute, hevc = true, copyVideo = true).outputCodec)
    }
}
