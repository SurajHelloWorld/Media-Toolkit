package dev.local.toolkit

import android.content.*
import android.graphics.*
import android.net.Uri
import android.provider.*
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.heifwriter.HeifWriter
import com.awxkee.jxlcoder.*
import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import kotlin.math.*
import kotlinx.coroutines.*

suspend fun Context.readSource(uri: Uri): Source {
    val r = contentResolver
    var name = "Media"
    var length = -1L
    r.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
        ?.use {
            if (it.moveToFirst()) {
                name = it.getString(0) ?: "Media"
                if (!it.isNull(1)) length = it.getLong(1)
            }
        }
    val mime = r.getType(uri) ?: ""
    require(mime.isEmpty() || mime.startsWith("image/") || mime == "application/octet-stream") {
        "Choose a still image."
    }
    val s = Source(uri.toString(), name, length, mime)
    inspectNative(s)?.let {
        return it
    }
    var detected = mime
    var w = 0
    var h = 0
    val probe =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(r, uri)) { decoder, info, _ ->
            require(
                !info.isAnimated &&
                    info.mimeType in
                        listOf(
                            "image/jpeg",
                            "image/png",
                            "image/webp",
                            "image/heic",
                            "image/heif",
                            "image/avif",
                        )
            ) {
                "Choose a supported still image."
            }
            detected = info.mimeType
            w = info.size.width
            h = info.size.height
            decoder.setTargetSampleSize(max(1, max(w, h) / 128))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    val result =
        s.copy(mime = detected, w = w, h = h, alpha = probe.hasAlpha(), details = "$w × $h")
    probe.recycle()
    return result
}

data class Candidate(
    val file: File,
    val info: String,
    val quality: Int? = null,
    val width: Int = 0,
)

suspend fun Context.decode(
    s: Source,
    width: Int = 0,
    preview: Boolean = false,
    o: Options = Options(Tool.Quality),
): Bitmap {
    if (s.special || s.mime == "image/jxl") {
        val w = if (preview) min(900, s.w) else if (width > 0) width else s.w
        val h = max(1, (w.toDouble() * s.h / s.w).roundToInt())
        require(w.toLong() * h <= Runtime.getRuntime().maxMemory() / 16) {
            "Resize first or export directly to 16-bit PNG."
        }
        if (s.special)
            return specialBitmap(
                s,
                if (width > 0)
                    o.copy(tool = Tool.Resize, width = width.toString(), resizePercent = false)
                else o,
                preview,
            )
        return JxlCoder.decodeSampled(boundedImage(s), w, h)
    }
    return ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, s.uri.toUri())) {
        d,
        i,
        _ ->
        val w =
            when {
                preview -> min(900, i.size.width)
                width > 0 -> width
                else -> i.size.width
            }
        val h = max(1, (w.toDouble() * i.size.height / i.size.width).roundToInt())
        val limit = min(24_000_000L, Runtime.getRuntime().maxMemory() / 14)
        require(w.toLong() * h <= limit) {
            "Image exceeds the memory budget. Resize to a smaller width first."
        }
        d.setTargetSize(w, h)
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
    }
}

suspend fun Context.encode(s: Source, o: Options, file: File, stage: (String) -> Unit): Candidate {
    val tags =
        if (o.stripTags || o.tool == Tool.Repack || o.tool == Tool.Restore) emptyMap()
        else readImageTags(s)
    val widths = o.trialWidths(s)
    if (!o.canFit) {
        for (width in widths) {
            currentCoroutineContext().ensureActive()
            try {
                return encodeWidth(s, o, file, if (width == s.w) 0 else width, tags, stage)
            } catch (miss: SizeMiss) {
                if (width == widths.last()) {
                    val advice =
                        if (!o.allowResize) "Enable Allow resizing to keep the same target."
                        else "Increase the target or resize first."
                    error("Smallest tested file is ${miss.measured} bytes. $advice")
                }
            }
        }
    }
    val limit = min(24_000_000L, Runtime.getRuntime().maxMemory() / 16)
    val first =
        widths.indexOfFirst { w ->
            w.toLong() * max(1, (w.toDouble() * s.h / s.w).roundToInt()) <= limit
        }
    require(first >= 0) { "Image exceeds the memory budget." }
    val fidelity = if (o.format == "JPEG") Fidelity() else null
    val trial = File(file.path + ".fit")
    var selected: Candidate? = null
    var bestScore = Double.NEGATIVE_INFINITY
    var comparisons = 0
    var smallest = Long.MAX_VALUE
    val tested = mutableSetOf<Int>()
    suspend fun attempt(index: Int): Long? {
        currentCoroutineContext().ensureActive()
        tested.add(index)
        val width = widths[index]
        stage("Fitting to ${o.bytes} bytes · $width px")
        val result =
            try {
                encodeWidth(s, o, trial, width, tags, stage, fidelity)
            } catch (miss: SizeMiss) {
                smallest = min(smallest, miss.measured)
                return miss.measured
            }
        // A copy keeps every original pixel. PNG keeps the largest fitting dimensions.
        val score =
            when {
                result.quality == null && fidelity != null -> Double.POSITIVE_INFINITY
                fidelity == null -> width.toDouble()
                else -> {
                    comparisons++
                    fidelity.score(trial)
                }
            }
        if (score > bestScore || (score == bestScore && width > (selected?.width ?: 0))) {
            Files.move(trial.toPath(), file.toPath(), REPLACE_EXISTING)
            selected = result.copy(file = file, width = width)
            bestScore = score
        }
        return null
    }
    try {
        // Jump by measured byte ratio, then search back toward the last oversized trial.
        var oversized = first - 1
        var fit = first
        while (true) {
            val bytes = attempt(fit) ?: break
            oversized = fit
            if (fit == widths.lastIndex) {
                val advice =
                    if (tags.isNotEmpty()) "Try removing EXIF or increasing the target."
                    else "Increase the target or choose another format."
                error("Smallest tested file is $smallest bytes. $advice")
            }
            val guess = max(1, (widths[fit] * sqrt(o.bytes!!.toDouble() / bytes)).toInt())
            do {
                fit++
            } while (widths[fit] > guess)
        }
        while (fit - oversized > 1 && bestScore != Double.POSITIVE_INFINITY) {
            val middle = (fit + oversized) / 2
            if (attempt(middle) == null) fit = middle else oversized = middle
        }
        if (fidelity != null && (selected?.quality ?: 100) < 92) {
            for (offset in listOf(1, 2, 4)) {
                val index = fit + offset
                if (index > widths.lastIndex || (selected?.quality ?: 100) >= 95) break
                if (index !in tested) attempt(index)
            }
        }
        val selectedFile = checkNotNull(selected)
        val winner =
            if (selectedFile.quality == null) selectedFile
            else selectedFile.copy(info = finishCandidate(file, o, tags, selectedFile.info))
        return if (comparisons > 1)
            winner.copy(
                info = winner.info + "\nCompared $comparisons JPEG previews for detail and color"
            )
        else winner
    } finally {
        trial.delete()
    }
}

private class SizeMiss(val measured: Long) : Exception()

private val Options.canFit
    get() = target && allowResize && format in listOf("JPEG", "PNG")

// Export verification uses the same set of permitted widths as the encoder.
private fun Options.trialWidths(s: Source): List<Int> {
    if (canFit)
        return generateSequence(s.w) { w -> if (w <= 1) null else max(1, (w * 0.9).toInt()) }
            .toList()
    if (target && allowResize && format in listOf("HEIC", "JPEG XL"))
        return listOf(s.w, max(1, s.w * 90 / 100), max(1, s.w * 75 / 100), max(1, s.w / 2))
            .distinct()
    return listOf(imageWidth(s))
}

private suspend fun Context.encodeWidth(
    s: Source,
    o: Options,
    file: File,
    trialWidth: Int,
    tags: Map<String, String>,
    stage: (String) -> Unit,
    fidelity: Fidelity? = null,
): Candidate {
    if (o.tool == Tool.Repack || o.tool == Tool.Restore) {
        val src = boundedImage(s)
        JxlCoder.isJXL(src)
        val data =
            if (o.tool == Tool.Repack) {
                require(s.mime == "image/jpeg")
                val encoded = JxlCoder.Convenience.construct(src)
                require(JxlCoder.Convenience.reconstructJPEG(encoded).contentEquals(src)) {
                    "JPEG reconstruction failed"
                }
                encoded
            } else JxlCoder.Convenience.reconstructJPEG(src)
        file.writeBytes(data)
        return Candidate(
            file,
            if (o.tool == Tool.Repack) "Byte-for-byte JPEG reconstruction checked"
            else "Reconstructed JPEG",
        )
    }
    if (o.format in listOf("TIFF 16", "PNG 16", "JP2")) {
        stage("Software · " + o.format)
        render(s, o, file)
        validateStill(file, o, s)
        require(!o.target || accepts(file.length(), o.bytes!!, o.exact)) {
            "Measured ${file.length()} bytes. This format cannot reach the requested size. Try At most or resize."
        }
        val metadata = if (tags.isEmpty()) "" else "\nThis output cannot carry the source EXIF tags"
        return Candidate(file, o.format + " · ${file.length()} bytes" + metadata)
    }
    val png = o.format == "PNG"
    val fixed = png || (o.format == "JPEG XL" && o.lossless)
    val target = if (o.target) o.bytes!! else 0L
    val same =
        s.mime == o.outputMime &&
            !o.lossless &&
            !o.stripTags &&
            o.effectiveCrop == 100 &&
            o.rotation == 0 &&
            !o.flip
    if (o.target && same && accepts(s.size, target, o.exact)) {
        require(s.w.toLong() * s.h <= Runtime.getRuntime().maxMemory() / 10) {
            "Image exceeds the verification memory budget. Resize first."
        }
        contentResolver.openInputStream(s.uri.toUri())!!.use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        require(accepts(file.length(), target, o.exact)) { "Source size changed. Choose it again." }
        return Candidate(file, "Original unchanged")
    }
    if (
        o.canFit &&
            same &&
            o.exact &&
            s.size in 1 until target &&
            target <= 12_000_000L &&
            target - s.size <= 1_000_000L &&
            s.w.toLong() * s.h <= Runtime.getRuntime().maxMemory() / 16
    ) {
        val raw = boundedImage(s)
        val padded = pad(raw, target.toInt(), png)
        if (padded != null) {
            verifyPadding(raw, padded)
            file.writeBytes(padded)
            return Candidate(file, "Original pixels preserved · ${target-raw.size} padding bytes")
        }
    }
    require(png || o.format in listOf("JPEG XL", "JPEG") || !s.alpha) {
        "Transparency requires PNG."
    }
    val bitmap =
        transformBitmap(
            decode(s, if (o.tool == Tool.Resize) o.imageWidth(s) else trialWidth, o = o),
            o,
        )
    fidelity?.capture(bitmap)
    val saveExif = o.format in listOf("JPEG", "PNG")
    val tmp = if (o.target) File(file.path + ".trial") else file
    var best = -1
    var smallest = Long.MAX_VALUE
    try {
        var low = o.minQuality
        var high = 100
        for (step in 0..8) {
            currentCoroutineContext().ensureActive()
            if (low > high) break
            val q =
                when {
                    fixed -> 100
                    !o.target -> o.quality
                    o.canFit && step == 0 -> low
                    o.canFit -> (low + high) / 2
                    step == 0 -> 100
                    step == 1 -> low
                    else -> (low + high) / 2
                }
            stage(if (png) "Encoding PNG" else "Testing quality $q")
            if (o.format == "JPEG XL") {
                val data =
                    JxlCoder.encode(
                        bitmap,
                        if (s.alpha) JxlChannelsConfiguration.RGBA
                        else JxlChannelsConfiguration.RGB,
                        if (o.lossless) JxlCompressionOption.LOSSLESS
                        else JxlCompressionOption.LOSSY,
                        JxlEffort.entries[o.effort.coerceIn(1, 9) - 1],
                        q,
                    )
                tmp.writeBytes(data)
            } else if (o.format == "HEIC") {
                tmp.delete()
                HeifWriter.Builder(
                        tmp.path,
                        bitmap.width,
                        bitmap.height,
                        HeifWriter.INPUT_MODE_BITMAP,
                    )
                    .setQuality(q)
                    .build()
                    .use { writer ->
                        writer.start()
                        writer.addBitmap(bitmap)
                        writer.stop(30000)
                    }
            } else
                tmp.outputStream().buffered().use {
                    check(
                        bitmap.compress(
                            if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,
                            q,
                            it,
                        )
                    )
                }
            // Fresh PNG/JPEG encodes have no source EXIF. Restoring it adds bytes,
            // so an oversized trial can skip the metadata rewrite.
            if (saveExif && (!o.target || tmp.length() <= target))
                writeImageTags(tmp, tags, bitmap.width, bitmap.height)
            val n = tmp.length()
            smallest = min(smallest, n)
            val gap = target - n
            val shortGap = o.canFit && o.exact && gap in 1L..(if (png) 11L else 3L)
            if (!o.target || (n <= target && !shortGap)) {
                if (q > best) {
                    if (o.target) Files.move(tmp.toPath(), file.toPath(), REPLACE_EXISTING)
                    best = q
                }
                low = q + 1
            } else high = q - 1
            if (!o.target || fixed || best == 100) break
        }
        if (best < 0) throw SizeMiss(smallest)
        val info =
            "${bitmap.width} × ${bitmap.height} · " +
                if (fixed) o.format else "${o.format} quality $best"
        return Candidate(
            file,
            if (o.canFit) info else finishCandidate(file, o, tags, info),
            quality = best,
        )
    } finally {
        bitmap.recycle()
        if (o.target) tmp.delete()
    }
}

private fun finishCandidate(
    file: File,
    o: Options,
    tags: Map<String, String>,
    info: String,
): String {
    var paddingInfo = ""
    if (o.target && o.exact && file.length() != o.bytes) {
        val target = checkNotNull(o.bytes)
        val png = o.format == "PNG"
        require(png || o.format == "JPEG") {
            "Measured ${file.length()} bytes. Exact padding is unavailable. Use At most."
        }
        val gap = target - file.length()
        require(gap <= 1_000_000 && target <= 12_000_000) {
            "Found ${file.length()} bytes. Padding exceeds the safety limit. Use At most."
        }
        val raw = file.readBytes()
        val padded =
            pad(raw, target.toInt(), png)
                ?: error("Found ${raw.size} bytes. Padding cannot fit. Use At most.")
        verifyPadding(raw, padded)
        file.writeBytes(padded)
        paddingInfo = " · $gap padding bytes"
    }
    val metadata =
        when {
            o.stripTags -> "Source EXIF omitted"
            o.format in listOf("JPEG", "PNG") -> imageTagReport(file, tags)
            tags.isNotEmpty() -> "This output cannot carry the source EXIF tags"
            else -> "No supported source EXIF tags found"
        }
    return "$info$paddingInfo\n$metadata"
}

private fun verifyPadding(raw: ByteArray, padded: ByteArray) {
    val before = BitmapFactory.decodeByteArray(raw, 0, raw.size)
    val after = BitmapFactory.decodeByteArray(padded, 0, padded.size)
    try {
        require(before != null && after != null && before.sameAs(after)) {
            "Padding validation failed. Use At most."
        }
    } finally {
        before?.recycle()
        after?.recycle()
    }
}

private suspend fun digest(input: InputStream): ByteArray =
    input.use {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = it.read(buffer)
            if (n < 0) break
            md.update(buffer, 0, n)
        }
        md.digest()
    }

suspend fun Context.publish(s: Source, o: Options, file: File): Uri {
    val r = contentResolver
    require(file.length() > 0) { "Empty output" }
    if (o.target) require(accepts(file.length(), o.bytes!!, o.exact)) { "Byte check failed" }
    if (o.format in listOf("TIFF 16", "PNG 16", "JP2")) validateStill(file, o, s)
    else {
        val decoded =
            (if (o.ext == "jxl") JxlCoder.decode(file.readBytes())
            else BitmapFactory.decodeFile(file.path)) ?: error("Unreadable image")
        val baseWidths = o.trialWidths(s)
        val oriented =
            baseWidths.any { o.imageDimensions(s, it) == Dimensions(decoded.width, decoded.height) }
        val preservedRotation =
            (o.target || o.tool == Tool.Restore || o.tool == Tool.Repack) &&
                decoded.width == s.h &&
                decoded.height == s.w
        require(oriented || preservedRotation) { "Unexpected image dimensions" }
        decoded.recycle()
    }
    val values =
        ContentValues().apply {
            put(
                MediaStore.MediaColumns.DISPLAY_NAME,
                s.name.substringBeforeLast('.').take(60) + "-export." + o.ext,
            )
            put(MediaStore.MediaColumns.MIME_TYPE, o.outputMime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/Media Toolkit")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
    val uri =
        r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("Can't create output")
    try {
        val expected = MessageDigest.getInstance("SHA-256")
        r.openOutputStream(uri)!!.use { out ->
            file.inputStream().use { input ->
                val buffer = ByteArray(65536)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    expected.update(buffer, 0, n)
                    out.write(buffer, 0, n)
                }
            }
        }
        require(expected.digest().contentEquals(digest(r.openInputStream(uri)!!))) {
            "Destination check failed"
        }
        check(
            r.update(
                uri,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null,
            ) == 1
        )
        return uri
    } catch (t: Throwable) {
        runCatching { r.delete(uri, null, null) }
        throw t
    }
}

private fun transformBitmap(source: Bitmap, o: Options): Bitmap {
    val width = cropSize(source.width, o.effectiveCrop)
    val height = cropSize(source.height, o.effectiveCrop)
    val matrix =
        Matrix().apply {
            if (o.flip) setScale(-1f, 1f)
            postRotate(o.rotation.toFloat())
        }
    val result =
        Bitmap.createBitmap(
            source,
            (source.width - width) / 2,
            (source.height - height) / 2,
            width,
            height,
            matrix,
            true,
        )
    if (result !== source) source.recycle()
    if (o.format == "JPEG" && result.hasAlpha()) {
        val opaque = createBitmap(result.width, result.height)
        Canvas(opaque).apply {
            drawColor(Color.WHITE)
            drawBitmap(result, 0f, 0f, null)
        }
        opaque.setHasAlpha(false)
        result.recycle()
        return opaque
    }
    return result
}
