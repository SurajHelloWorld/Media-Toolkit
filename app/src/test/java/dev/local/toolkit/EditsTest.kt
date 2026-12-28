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
    fun onlyStillImagesCanStartJobs() {
        assertEquals(5, Tool.entries.size)
        for (tool in Tool.entries) {
            assertFalse(tool.acceptsSource(still.copy(mime = "audio/flac")))
            assertFalse(tool.acceptsSource(still.copy(mime = "video/mp4")))
        }
        assertFalse(Tool.Repack.acceptsSource(still))
        assertTrue(Tool.Repack.acceptsSource(still.copy(mime = "image/jpeg")))
        assertTrue(Tool.Restore.acceptsSource(still.copy(mime = "image/jxl")))
    }

    @Test
    fun upgradeKeepsPhotoJobsInMixedHistory() {
        val photo = Entry(still, Options(Tool.Resize, width = "320"), active = false)
        val json = com.google.gson.Gson().toJson(photo)
        val old = json.replace("Resize", "Video")
        assertEquals(listOf(photo), imageHistory("[$old,$json,{}]"))
    }

    @Test
    fun fidelityRewardsDetailAndMatchedColor() {
        val image = IntArray(16 * 16) { if (it % 2 == 0) 0x2060ff else 0xffae40 }
        val blurred = IntArray(image.size) { 0x808080 }
        val tinted = image.map { it xor 0x0000ff }.toIntArray()
        val exact = similarity(image, image, 16, 16)
        assertEquals(1.0, exact, 0.00001)
        assertTrue(exact > similarity(image, blurred, 16, 16))
        assertTrue(exact > similarity(image, tinted, 16, 16))
    }

    @Test
    fun batchResetsStalePreviewAndAppliesOneSettingPerDistinctPhoto() {
        val a = still.copy(uri = "a", mime = "image/jpeg")
        val b = still.copy(uri = "b", alpha = true)
        val settings = Options(Tool.Target).fit25Kb()
        val before = Draft(listOf(a), settings, candidate = Candidate(java.io.File("old"), "stale"))
        val merged = before.withAdditionalPhotos(listOf(a, b, b), emptyList())
        assertNull(merged.candidate)
        assertEquals(listOf(a, b), merged.sources)
        assertFalse("HEIC" in merged.sources.outputFormats())
        val entries = merged.exportEntries()
        assertEquals(2, entries.size)
        assertTrue(
            entries.all {
                it.options.bytes == 25000L && it.options.format == "JPEG" && it.prepared == null
            }
        )
        assertNotEquals(entries.first().id, entries.last().id)
        val prepared =
            merged.copy(candidate = Candidate(java.io.File("first"), "preview")).exportEntries()
        assertEquals("first", prepared[0].prepared)
        assertNull(prepared[1].prepared)
    }
}
