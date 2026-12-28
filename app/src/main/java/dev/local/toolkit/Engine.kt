package dev.local.toolkit

import android.content.*
import android.graphics.*
import android.media.*
import android.net.Uri
import android.provider.*
import androidx.media3.common.MediaItem
import androidx.media3.transformer.*
import java.io.*
import java.security.MessageDigest
import kotlin.math.*
import kotlinx.coroutines.*

fun Context.readSource(uri: Uri): Source {
    val r = contentResolver
    runCatching { r.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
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
    val s = Source(uri.toString(), name, length, mime)
    if (mime.startsWith("image/")) {
        var w = 0
        var h = 0
        val probe =
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(r, uri)) { decoder, info, _ ->
                require(
                    !info.isAnimated &&
                        info.mimeType in listOf("image/jpeg", "image/png", "image/webp")
                ) {
                    "Choose a still JPEG, PNG or WebP."
                }
                w = info.size.width
                h = info.size.height
                decoder.setTargetSampleSize(max(1, max(w, h) / 128))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        return s.copy(w = w, h = h, alpha = probe.hasAlpha(), details = "$w × $h")
    }
    require(mime.startsWith("audio/") || mime.startsWith("video/")) { "Unsupported media type" }
    val ex = MediaExtractor()
    try {
        ex.setDataSource(this, uri, null)
        val tracks = (0 until ex.trackCount).map { ex.getTrackFormat(it) }
        val v =
            tracks.firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("video") == true }
        val a =
            tracks.firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio") == true }
        require(a != null || v != null) { "No readable media tracks" }
        require((v != null) == mime.startsWith("video/")) { "Unexpected track type" }
        val w = v?.getInteger(MediaFormat.KEY_WIDTH) ?: 0
        val h = v?.getInteger(MediaFormat.KEY_HEIGHT) ?: 0
        val desc =
            listOfNotNull(
                    v?.let { "$w × $h" },
                    a?.let {
                        "${it.getInteger(MediaFormat.KEY_SAMPLE_RATE)} Hz · ${it.getInteger(MediaFormat.KEY_CHANNEL_COUNT)} ch"
                    },
                )
                .joinToString(" · ")
        val ms =
            tracks.maxOfOrNull {
                runCatching { it.getLong(MediaFormat.KEY_DURATION) }.getOrDefault(0L)
            }!! / 1000
        return s.copy(w = w, h = h, duration = ms, details = "$desc · ${ms/1000}s")
    } finally {
        ex.release()
    }
}

data class Candidate(val file: File, val info: String)

fun Context.decode(s: Source, width: Int = 0, preview: Boolean = false): Bitmap {
    return ImageDecoder.decodeBitmap(
        ImageDecoder.createSource(contentResolver, Uri.parse(s.uri))
    ) { d, i, _ ->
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
    val png = o.format == "PNG"
    val target = if (o.target) o.bytes!! else 0L
    val same = s.mime == if (png) "image/png" else "image/jpeg"
    if (o.target && same && accepts(s.size, target, o.exact)) {
        require(s.w.toLong() * s.h <= Runtime.getRuntime().maxMemory() / 10) {
            "Image exceeds the verification memory budget. Resize first."
        }
        contentResolver.openInputStream(Uri.parse(s.uri))!!.use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        require(accepts(file.length(), target, o.exact)) { "Source size changed. Choose it again." }
        return Candidate(file, "Original unchanged")
    }
    require(png || !s.alpha) { "Transparency requires PNG." }
    val bitmap = decode(s, if (o.tool == Tool.Resize) o.width.toInt() else 0)
    val tmp = File(file.path + ".trial")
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
                    png -> 100
                    !o.target -> o.quality
                    step == 0 -> 100
                    step == 1 -> low
                    else -> (low + high) / 2
                }
            stage(if (png) "Encoding PNG" else "Testing quality $q")
            tmp.outputStream().buffered().use {
                check(
                    bitmap.compress(
                        if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,
                        q,
                        it,
                    )
                )
            }
            val n = tmp.length()
            smallest = min(smallest, n)
            if (!o.target || n <= target) {
                if (q > best) {
                    tmp.copyTo(file, true)
                    best = q
                }
                low = q + 1
            } else high = q - 1
            if (!o.target || png || best == 100) break
        }
        require(best >= 0) {
            "Smallest tested file is $smallest bytes. Increase the limit or resize first."
        }
        bitmap.recycle()
        var info =
            "${bitmap.width} × ${bitmap.height} · " + if (png) "PNG" else "JPEG quality $best"
        if (o.target && o.exact && file.length() != target) {
            val gap = target - file.length()
            require(gap <= 1_000_000 && target <= 12_000_000) {
                "Found ${file.length()} bytes. Padding exceeds the safety limit. Use At most."
            }
            val raw = file.readBytes()
            val padded =
                pad(raw, target.toInt(), png)
                    ?: error("Found ${raw.size} bytes. Padding cannot fit. Use At most.")
            val before = BitmapFactory.decodeByteArray(raw, 0, raw.size)
            val after = BitmapFactory.decodeByteArray(padded, 0, padded.size)
            require(before != null && after != null && before.sameAs(after)) {
                "Padding validation failed. Use At most."
            }
            before.recycle()
            after.recycle()
            file.writeBytes(padded)
            info += " · $gap padding bytes"
        }
        return Candidate(file, info)
    } finally {
        bitmap.recycle()
        tmp.delete()
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
suspend fun Context.transcode(s: Source, o: Options, file: File, stage: (String) -> Unit) =
    withContext(Dispatchers.Main) {
        val done = CompletableDeferred<Unit>()
        val encoder =
            DefaultEncoderFactory.Builder(this@transcode)
                .setEnableFallback(false)
                .setRequestedAudioEncoderSettings(
                    AudioEncoderSettings.Builder().setBitrate(o.audioRate * 1000).build()
                )
        if (o.video)
            encoder.setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder().setBitrate(o.videoRate.toInt() * 1000).build()
            )
        val builder = Transformer.Builder(this@transcode).setEncoderFactory(encoder.build())
        if (o.video) builder.setVideoMimeType("video/avc")
        if (o.tool != Tool.Mute) builder.setAudioMimeType("audio/mp4a-latm")
        val transformer =
            builder
                .addListener(
                    object : Transformer.Listener {
                        override fun onCompleted(
                            composition: Composition,
                            exportResult: ExportResult,
                        ) {
                            done.complete(Unit)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException,
                        ) {
                            done.completeExceptionally(
                                IllegalStateException(
                                    "Device could not convert this file (${exportException.errorCodeName}). Try another rate or source."
                                )
                            )
                        }
                    }
                )
                .build()
        val item =
            EditedMediaItem.Builder(MediaItem.fromUri(s.uri))
                .setRemoveVideo(!o.video)
                .setRemoveAudio(o.tool == Tool.Mute)
                .build()
        try {
            transformer.start(item, file.absolutePath)
            val progress = ProgressHolder()
            while (!done.isCompleted) {
                if (transformer.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE)
                    stage("Encoding ${progress.progress}%")
                delay(350)
            }
            done.await()
        } finally {
            if (!done.isCompleted) transformer.cancel()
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
    if (o.image) {
        val decoded = BitmapFactory.decodeFile(file.path) ?: error("Unreadable image")
        val expectedW = if (o.tool == Tool.Resize) o.width.toInt() else s.w
        val expectedH = max(1, (expectedW.toDouble() * s.h / s.w).roundToInt())
        val oriented = decoded.width == expectedW && decoded.height == expectedH
        val preservedRotation = o.target && decoded.width == s.h && decoded.height == s.w
        require(oriented || preservedRotation) { "Unexpected image dimensions" }
        decoded.recycle()
    } else {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(file.path)
            val tracks =
                (0 until ex.trackCount).map {
                    ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)
                }
            require(
                ("video/avc" in tracks) == o.video &&
                    (o.video || "audio/mp4a-latm" in tracks) &&
                    (o.tool != Tool.Mute || tracks.size == 1) &&
                    (o.tool != Tool.Video ||
                        !s.details.contains(" Hz") ||
                        "audio/mp4a-latm" in tracks)
            ) {
                "Unexpected output tracks"
            }
            ex.selectTrack(0)
            require(ex.sampleSize > 0) { "Empty track" }
        } finally {
            ex.release()
        }
    }
    val values =
        ContentValues().apply {
            put(
                MediaStore.MediaColumns.DISPLAY_NAME,
                s.name.substringBeforeLast('.').take(60) + "-export." + o.ext,
            )
            put(
                MediaStore.MediaColumns.MIME_TYPE,
                when {
                    o.video -> "video/mp4"
                    !o.image -> "audio/mp4"
                    else -> "image/" + o.format.lowercase()
                },
            )
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/Media Toolkit")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
    val uri =
        r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("Can't create output")
    try {
        r.openOutputStream(uri)!!.use { out ->
            file.inputStream().use { input ->
                val buffer = ByteArray(65536)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                }
            }
        }
        require(digest(file.inputStream()).contentEquals(digest(r.openInputStream(uri)!!))) {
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
