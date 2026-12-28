package dev.local.toolkit

import org.junit.Assert.*
import org.junit.Test

class EditsTest {
    private val still = Source("", "photo.png", 0, "image/png", 800, 600)

    @Test
    fun percentagesApplyPerSourceAndTransformsAffectOutputSize() {
        val options =
            Options(
                Tool.Resize,
                width = "50",
                resizePercent = true,
                cropPercent = 50,
                rotation = 90,
            )
        assertEquals(Dimensions(150, 200), options.imageDimensions(still))
        assertEquals(Dimensions(75, 100), options.imageDimensions(still.copy(w = 400, h = 300)))
        assertEquals(
            Dimensions(800, 600),
            Options(Tool.Quality, cropPercent = 0).imageDimensions(still),
        )
    }

    @Test
    fun decodeExposesOnlyPcmContainers() {
        val options = Options(Tool.Decode, format = "AAC")
        assertEquals(listOf("WAV", "Wave64"), options.audioOutputChoices)
        assertEquals("wav", options.ext)
        assertEquals("w64", options.copy(format = "Wave64").ext)
    }

    @Test
    fun encodingAndVideoCompressionHaveDedicatedEntryPoints() {
        assertEquals(listOf("AAC", "Ogg Vorbis", "FLAC"), Options(Tool.Audio).audioOutputChoices)
        assertEquals(
            listOf(Tool.Audio, Tool.Decode),
            Tool.entries.filter { it.mime == "audio" && it.availableForNewJobs },
        )
        assertEquals(
            listOf(Tool.Video),
            Tool.entries.filter { it.mime == "video" && it.availableForNewJobs },
        )
    }
}
