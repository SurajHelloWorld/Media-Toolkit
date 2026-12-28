package dev.local.toolkit

import android.graphics.*
import android.net.Uri
import android.os.Looper
import java.io.File
import java.time.Duration
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class RenderFixture {
    protected fun render(name: String, theme: String, edit: Boolean = false) {
        val app = RuntimeEnvironment.getApplication() as Toolkit
        app.prefs.edit().putString("theme", theme).putBoolean("motion", false).apply()
        val ctrl = Robolectric.buildActivity(MainActivity::class.java).create()
        val activity = ctrl.get()
        val root = activity.window.decorView
        if (edit) {
            val file = File(app.cacheDir, "sample.png")
            val bmp = Bitmap.createBitmap(800, 500, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.rgb(159, 162, 237))
            canvas.drawCircle(510f, 200f, 110f, Paint().apply { color = Color.rgb(255, 229, 160) })
            canvas.drawOval(
                -80f,
                210f,
                880f,
                810f,
                Paint().apply { color = Color.rgb(64, 60, 146) },
            )
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val src =
                Source(
                    Uri.fromFile(file).toString(),
                    "A very long photo title from a family vacation by the sea 2026.png",
                    file.length(),
                    "image/png",
                    800,
                    500,
                )
            val options = Options(Tool.Target, format = "PNG")
            val candidate =
                kotlinx.coroutines.runBlocking {
                    app.encode(src, options, File(app.cacheDir, "preview.png")) {}
                }
            Assert.assertEquals(50000L, candidate.file.length())
            activity.editor.reset(Draft(listOf(src), options, candidate = candidate))
        }
        ctrl.start().resume().visible()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150))

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(800))
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        fun draw() {
            root.draw(Canvas(bitmap))
        }
        draw()
        if (edit) {
            fun loaded(): Boolean {
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                return pixels.count { it == Color.rgb(64, 60, 146) } > 500
            }
            for (attempt in 1..35) {
                if (loaded()) break
                Thread.sleep(80)
                root.requestLayout()
                root.invalidate()
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(120))
                draw()
            }
            File("build/$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            Assert.assertTrue("Expected the rendered photo in $name", loaded())
        }
        val out = File("build/$name.png")
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Assert.assertTrue(out.length() > 5000)
        ctrl.pause().stop().destroy()
    }

}

class StudioTest:RenderFixture(){
    @Test fun night() = render("night", "Dark")





    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun compact() {
        RuntimeEnvironment.setFontScale(1.45f)
        try {
            render("compact", "Black")
        } finally {
            RuntimeEnvironment.setFontScale(1f)
        }
    }
}

class PhoneEditorTest : RenderFixture() {
    @Test fun compare() = render("compare", "Light", true)
}

class TabletEditorTest : RenderFixture() {
    @Test @Config(qualifiers = "w920dp-h720dp-mdpi") fun wide() = render("wide", "Dark", true)
}
