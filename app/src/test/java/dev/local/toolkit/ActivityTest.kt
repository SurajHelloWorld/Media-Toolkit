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
            ctx.encode(s, Options(Tool.Resize, width = "400"), out) {}
            Assert.assertEquals(225, BitmapFactory.decodeFile(out.path).height)
        }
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
}
