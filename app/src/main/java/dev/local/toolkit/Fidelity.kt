package dev.local.toolkit

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import java.io.File
import kotlin.math.*

// Compare the actual decoded JPEG against the transformed input at a common display size.
// The bounded reference fits in 1 MiB, independent of the original photo dimensions.
internal class Fidelity {
    private var reference = IntArray(0)
    private var width = 0
    private var height = 0

    fun capture(bitmap: Bitmap) {
        if (reference.isNotEmpty()) return
        val scale = min(1.0, 512.0 / max(bitmap.width, bitmap.height))
        width = max(1, (bitmap.width * scale).roundToInt())
        height = max(1, (bitmap.height * scale).roundToInt())
        reference = pixels(bitmap)
    }

    private fun pixels(bitmap: Bitmap): IntArray {
        val scaled = bitmap.scale(width, height, filter = true)
        val result = IntArray(width * height)
        scaled.getPixels(result, 0, width, 0, 0, width, height)
        if (scaled !== bitmap) scaled.recycle()
        return result
    }

    fun score(file: File): Double {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val options =
            BitmapFactory.Options().apply {
                inSampleSize = 1
                while (max(bounds.outWidth, bounds.outHeight) / inSampleSize > 1024) inSampleSize *=
                    2
            }
        val decoded = BitmapFactory.decodeFile(file.path, options) ?: error("Unreadable JPEG")
        val sample =
            try {
                pixels(decoded)
            } finally {
                decoded.recycle()
            }
        return similarity(reference, sample, width, height)
    }
}

// Local luminance SSIM over 8 × 8 tiles plus a small penalty for colour shifts.
internal fun similarity(a: IntArray, b: IntArray, width: Int, height: Int): Double {
    fun y(pixel: Int) =
        ((pixel shr 16 and 255) * 77 + (pixel shr 8 and 255) * 150 + (pixel and 255) * 29) / 256.0
    var sum = 0.0
    var colourError = 0.0
    for (top in 0 until height step 8) for (left in 0 until width step 8) {
        var sx = 0.0
        var sy = 0.0
        var xx = 0.0
        var yy = 0.0
        var xy = 0.0
        var n = 0
        for (row in top until min(top + 8, height)) for (col in left until min(left + 8, width)) {
            val i = row * width + col
            val x = y(a[i])
            val z = y(b[i])
            sx += x
            sy += z
            xx += x * x
            yy += z * z
            xy += x * z
            n++
            for (shift in 0..16 step 8) {
                val delta = (a[i] shr shift and 255) - (b[i] shr shift and 255)
                colourError += delta * delta
            }
        }
        val u = sx / n
        val v = sy / n
        val luminance = (2 * u * v + 6.5025) / (u * u + v * v + 6.5025)
        val structure = (2 * (xy / n - u * v) + 58.5225) / ((xx + yy) / n - u * u - v * v + 58.5225)
        sum += n * luminance * structure
    }
    return (sum - colourError / (3 * 255.0 * 255.0)) / a.size
}
