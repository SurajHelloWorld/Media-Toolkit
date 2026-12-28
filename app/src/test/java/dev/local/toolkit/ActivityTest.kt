package dev.local.toolkit

import android.graphics.*
import android.os.Looper
import java.io.File
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ActivityTest {
    @Test
    fun launch() {
        val ctrl = Robolectric.buildActivity(MainActivity::class.java).setup()
        val root = ctrl.get().window.decorView
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        val b = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(b))
        val out = File("build/home.png")
        out.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Assert.assertTrue(out.length() > 5000)
        ctrl.pause().stop().destroy()
    }

    @Test
    fun importValidatesGenericFilesAndRejectsOtherMedia() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        val file = File(ctx.cacheDir, "photo.bin")
        file.outputStream().use {
            Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888)
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        val contents = file.readBytes()
        for ((index, type) in
            listOf("audio/flac", "video/mp4", "application/octet-stream").withIndex()) {
            val name = "photo$index"
            val provider = Destination(file, type)
            provider.attachInfo(ctx, android.content.pm.ProviderInfo().apply { authority = name })
            org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(name, provider)
            val uri = android.net.Uri.parse("content://$name/1")
            if (index == 2) {
                val photo = ctx.readSource(uri)
                Assert.assertEquals("image/png", photo.mime)
                Assert.assertEquals(64, photo.w)
                Assert.assertEquals(32, photo.h)
            } else {
                Assert.assertEquals(
                    "Choose a still image.",
                    runCatching { ctx.readSource(uri) }.exceptionOrNull()?.message,
                )
            }
        }
        Assert.assertArrayEquals(contents, file.readBytes())
    }

    @Test
    fun encodeFixtures() {
        val ctx = RuntimeEnvironment.getApplication()
        val b = Bitmap.createBitmap(800, 450, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(b)
        canvas.drawColor(Color.rgb(51, 105, 110))
        canvas.drawCircle(100f, 110f, 60f, Paint().apply { color = Color.WHITE })
        val source = File(ctx.cacheDir, "source.jpg")
        source.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val s =
            Source(
                android.net.Uri.fromFile(source).toString(),
                "source.jpg",
                source.length(),
                "image/jpeg",
                800,
                450,
            )
        val out = File(ctx.cacheDir, "candidate.jpg")
        runBlocking {
            ctx.encode(s, Options(Tool.Target), out) {}
            Assert.assertEquals(50000L, out.length())
            Assert.assertEquals(800, BitmapFactory.decodeFile(out.path).width)
            val destination = File(ctx.cacheDir, "destination.jpg")
            val provider = Destination(destination)
            provider.attachInfo(
                ctx,
                android.content.pm.ProviderInfo().apply { authority = "media" },
            )
            org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(
                "media",
                provider,
            )
            ctx.publish(s, Options(Tool.Target), out)
            Assert.assertTrue(provider.published)
            Assert.assertArrayEquals(out.readBytes(), destination.readBytes())
            provider.corrupt = true
            provider.published = false
            Assert.assertTrue(runCatching { ctx.publish(s, Options(Tool.Target), out) }.isFailure)
            Assert.assertFalse(provider.published)
            Assert.assertTrue(provider.removed)
            ctx.encode(s, Options(Tool.Target, exact = false), out) {}
            Assert.assertArrayEquals(source.readBytes(), out.readBytes())
            val edited =
                Options(Tool.Target, exact = false, cropPercent = 50, rotation = 90, flip = true)
            ctx.encode(s, edited, out) {}
            val cropped = BitmapFactory.decodeFile(out.path)
            Assert.assertEquals(225, cropped.width)
            Assert.assertEquals(400, cropped.height)
            ctx.encode(s, Options(Tool.Resize, width = "400"), out) {}
            Assert.assertEquals(225, BitmapFactory.decodeFile(out.path).height)
        }
    }

    @Test
    fun preservesExifThroughResizeAndExactTarget() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        val original = File(ctx.cacheDir, "tagged.jpg")
        val bitmap = Bitmap.createBitmap(320, 200, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.GREEN)
        original.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        val tags =
            mapOf(
                "Make" to "Test camera",
                "Artist" to "Test author",
                "DateTimeOriginal" to "2025:05:06 10:11:12",
                "GPSLatitude" to "37/1,15/1,0/1",
                "GPSLatitudeRef" to "N",
            )
        writeImageTags(original, tags, 320, 200)
        val source =
            Source(
                android.net.Uri.fromFile(original).toString(),
                original.name,
                original.length(),
                "image/jpeg",
                320,
                200,
            )
        val initial = ctx.readImageTags(source)
        tags.forEach { (name, value) -> Assert.assertEquals(value, initial[name]) }

        val output = File(ctx.cacheDir, "tagged-output.png")
        ctx.encode(source, Options(Tool.Resize, width = "160", format = "PNG"), output) {}
        val resized = androidx.exifinterface.media.ExifInterface(output)
        Assert.assertEquals("160", resized.getAttribute("ImageWidth"))
        Assert.assertEquals("100", resized.getAttribute("ImageLength"))
        Assert.assertEquals(
            "${initial.size} metadata tags verified",
            imageTagReport(output, initial),
        )

        ctx.encode(source, Options(Tool.Target, format = "PNG"), output) {}
        Assert.assertEquals(50_000L, output.length())
        Assert.assertEquals(
            "${initial.size} metadata tags verified",
            imageTagReport(output, initial),
        )

        ctx.encode(
            source,
            Options(Tool.Resize, width = "160", format = "PNG", stripTags = true),
            output,
        ) {}
        Assert.assertNull(
            androidx.exifinterface.media.ExifInterface(output).getAttribute("GPSLatitude")
        )
    }

    @Test
    fun padding() {
        for (png in listOf(true, false)) {
            val image = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            image.setPixel(3, 4, 0x7fee9012)
            val stream = java.io.ByteArrayOutputStream()
            image.compress(
                if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,
                90,
                stream,
            )
            val bytes = stream.toByteArray()
            val expected = BitmapFactory.decodeStream(bytes.inputStream())
            val min = if (png) 12 else 4
            Assert.assertNull(pad(bytes, bytes.size + min - 1, png))
            for (gap in listOf(min, 65537, 65538, 65539, 65540, 131075, 50000 - bytes.size)) {
                val encoded = pad(bytes, bytes.size + gap, png)!!
                Assert.assertEquals(bytes.size + gap, encoded.size)
                val actual = BitmapFactory.decodeStream(encoded.inputStream())
                for (x in 0..7) for (y in 0..7) Assert.assertEquals(
                    expected.getPixel(x, y),
                    actual.getPixel(x, y),
                )
            }
        }
    }

    @Test
    fun exact25KbPreservesExifAndPublishesBelowHalfWidth() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        val input = File(ctx.cacheDir, "detailed.png")
        val random = java.util.Random(25)
        val pixels = IntArray(1800 * 1200) { random.nextInt() or Color.BLACK }
        val bmp = Bitmap.createBitmap(pixels, 1800, 1200, Bitmap.Config.ARGB_8888)
        input.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        writeImageTags(input, mapOf("Artist" to "Photo test"), 1800, 1200)
        val original = input.readBytes()
        val src =
            Source(
                android.net.Uri.fromFile(input).toString(),
                input.name,
                input.length(),
                "image/png",
                1800,
                1200,
            )
        for (format in listOf("JPEG", "PNG")) {
            val o = Options(Tool.Target, format = format).fit25Kb()
            val out = File(ctx.cacheDir, "fit." + o.ext)
            val candidate = ctx.encode(src, o, out) {}
            val decoded = BitmapFactory.decodeFile(out.path)
            Assert.assertTrue(decoded.width in 1 until 900)
            Assert.assertEquals(25000L, out.length())
            Assert.assertEquals(
                "Photo test",
                androidx.exifinterface.media.ExifInterface(out).getAttribute("Artist"),
            )
            val dest = File(ctx.cacheDir, "delivered." + o.ext)
            val provider = Destination(dest, o.outputMime)
            provider.attachInfo(
                ctx,
                android.content.pm.ProviderInfo().apply { authority = "media" },
            )
            org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(
                "media",
                provider,
            )
            ctx.publish(src, o, out)
            Assert.assertTrue(provider.published)
            Assert.assertArrayEquals(out.readBytes(), dest.readBytes())
            Assert.assertEquals(25000L, dest.length())
            println("$format from ${src.size} bytes to ${dest.length()} bytes · ${candidate.info}")
            decoded.recycle()
        }
        Assert.assertArrayEquals(original, input.readBytes())
    }

    @Test
    fun batchConvertsDifferentSourcesToJpegAndRetainsSmallOriginalPixels() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        val sources =
            listOf("jpeg", "png").map { ext ->
                val file = File(ctx.cacheDir, "fixture.$ext")
                val bmp = Bitmap.createBitmap(240, 180, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(if (ext == "png") Color.TRANSPARENT else Color.BLUE)
                file.outputStream().use {
                    bmp.compress(
                        if (ext == "png") Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,
                        90,
                        it,
                    )
                }
                bmp.recycle()
                Source(
                    android.net.Uri.fromFile(file).toString(),
                    file.name,
                    file.length(),
                    "image/$ext",
                    240,
                    180,
                    alpha = ext == "png",
                )
            }
        val settings = Options(Tool.Quality, format = "JPEG")
        val jobs = Draft(sources, settings).exportEntries()
        for ((idx, job) in jobs.withIndex()) {
            val out = File(ctx.cacheDir, "batch-$idx.jpg")
            ctx.encode(job.source, job.options, out) {}
            val bitmap = BitmapFactory.decodeFile(out.path)
            Assert.assertEquals(240, bitmap.width)
            Assert.assertEquals(180, bitmap.height)
            Assert.assertEquals(255, out.inputStream().use { it.read() })
            if (idx == 1) Assert.assertEquals(Color.WHITE, bitmap.getPixel(100, 100))
            bitmap.recycle()
        }
        val exact = File(ctx.cacheDir, "padded.jpg")
        ctx.encode(sources.first(), Options(Tool.Target).fit25Kb(), exact) {}
        Assert.assertEquals(25000L, exact.length())
        val original = BitmapFactory.decodeFile(File(ctx.cacheDir, "fixture.jpeg").path)
        Assert.assertTrue(original.sameAs(BitmapFactory.decodeFile(exact.path)))
    }
}
