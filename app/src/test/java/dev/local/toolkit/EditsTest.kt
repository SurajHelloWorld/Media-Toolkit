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
}
