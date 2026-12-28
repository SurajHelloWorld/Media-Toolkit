package dev.local.toolkit

import android.content.Context
import android.graphics.*
import androidx.core.net.toUri
import com.awxkee.jxlcoder.*
import java.io.File
import kotlin.math.*
import kotlinx.coroutines.*
import org.json.JSONObject

val rawTypes =
    setOf(
        "dng",
        "cr2",
        "cr3",
        "nef",
        "nrw",
        "arw",
        "sr2",
        "srf",
        "raf",
        "rw2",
        "orf",
        "pef",
        "srw",
        "3fr",
        "fff",
    )
val jpTypes = setOf("jp2", "j2k", "j2c", "jpx")
val pcm =
    linkedMapOf(
        "8-bit" to "pcm_u8",
        "16-bit" to "pcm_s16le",
        "24-bit" to "pcm_s24le",
        "32-bit" to "pcm_s32le",
        "Float 32" to "pcm_f32le",
        "Float 64" to "pcm_f64le",
    )
val Source.suffix
    get() = name.substringAfterLast('.', "").lowercase()
val Source.raw
    get() = mime == "image/x-sensor"
val Source.special
    get() = raw || mime == "image/jp2" || mime == "image/tiff"
val Options.audioOutputChoices: List<String>
    get() =
        when (tool) {
            Tool.Decode -> listOf("WAV", "Wave64")
            Tool.Audio -> listOf("AAC", "Ogg Vorbis", "FLAC")
            else -> listOf("AAC", "WAV", "Wave64", "FLAC", "Ogg Vorbis", "Copy audio")
        }

val Options.audioFormat
    get() =
        when {
            tool == Tool.Decode -> format.takeIf { it in listOf("WAV", "Wave64") } ?: "WAV"
            format in listOf("WAV", "Wave64", "Ogg Vorbis", "FLAC", "Copy audio") -> format
            else -> "AAC"
        }
val Options.outputMime
    get() =
        when (ext) {
            "mp4" -> "video/mp4"
            "m4a" -> "audio/mp4"
            "wav",
            "w64" -> "audio/wav"
            "flac" -> "audio/flac"
            "ogg" -> "audio/ogg"
            "jp2" -> "image/jp2"
            "tif" -> "image/tiff"
            "jxl" -> "image/jxl"
            "jpg" -> "image/jpeg"
            "heic" -> "image/heic"
            else -> "image/png"
        }

fun Context.worker(name: String) = File(applicationInfo.nativeLibraryDir, "lib$name.so")

private suspend fun Context.runTool(name: String, args: List<String>): String {
    val report = File.createTempFile("media-log", null, cacheDir)
    val exe = worker(name)
    require(exe.canExecute()) { "Native $name is unavailable on this device." }
    val proc =
        ProcessBuilder(listOf(exe.absolutePath) + args)
            .directory(cacheDir)
            .redirectErrorStream(true)
            .redirectOutput(report)
            .start()
    try {
        while (proc.isAlive) {
            delay(75)
            require(report.length() < 1_000_000) { "Too much diagnostic output" }
        }
        val text = report.bufferedReader().use { it.readText().trim() }
        check(proc.exitValue() == 0) {
            "$name could not process this format or configuration (code ${proc.exitValue()}). " +
                text.takeLast(120).replace(cacheDir.path, "…")
        }
        return text
    } finally {
        if (proc.isAlive) proc.destroyForcibly()
        report.delete()
    }
}

private suspend fun Context.ff(input: File, args: List<String>, out: File? = null) {
    runTool(
        "ffmpeg",
        listOf(
            "-nostdin",
            "-v",
            "error",
            "-xerror",
            "-y",
            "-threads",
            "2",
            "-filter_threads",
            "2",
            "-protocol_whitelist",
            "file",
            "-i",
            input.path,
            "-threads",
            "2",
        ) + args + (out?.path ?: "-"),
    )
}

private suspend fun Context.probeTags(input: File): Map<String, String> =
    mediaTags(
        JSONObject(
            runTool(
                "ffprobe",
                listOf(
                    "-v",
                    "error",
                    "-protocol_whitelist",
                    "file",
                    "-show_entries",
                    "format_tags:stream=codec_type:stream_tags",
                    "-of",
                    "json",
                    input.path,
                ),
            )
        )
    )

suspend fun Context.preserveVideoTags(
    source: Source,
    output: File,
    stage: (String) -> Unit,
): String {
    stage("Reading source metadata")
    val tags =
        try {
            withInput(source) { probeTags(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return "Source container metadata could not be read"
        }
    if (tags.isEmpty()) return metadataReport(tags, emptyMap())
    val tagged = File.createTempFile("media-tagged-", ".mp4", cacheDir)
    try {
        stage("Preserving MP4 metadata")
        ff(
            output,
            listOf("-map", "0", "-c", "copy", "-movflags", "+use_metadata_tags") +
                metadataArguments(tags),
            tagged,
        )
        val report = metadataReport(tags, probeTags(tagged))
        check(tagged.renameTo(output)) {
            "Could not replace the staged export with the tagged copy."
        }
        return report
    } finally {
        tagged.delete()
    }
}

private suspend fun Context.probe(input: File, track: String): JSONObject {
    val result =
        runTool(
            "ffprobe",
            listOf(
                "-v",
                "error",
                "-protocol_whitelist",
                "file",
                "-select_streams",
                "$track:0",
                "-show_entries",
                "stream=codec_name,width,height,pix_fmt,channels,sample_rate,duration,bits_per_raw_sample",
                "-of",
                "json",
                input.path,
            ),
        )
    return JSONObject(result).getJSONArray("streams").optJSONObject(0)
        ?: error("Required track is missing.")
}

private suspend fun <T> Context.withInput(s: Source, action: suspend (File) -> T): T {
    val suffix = s.suffix.takeIf { it.matches(Regex("[a-z0-9]{1,6}")) } ?: "bin"
    val file = File.createTempFile("media-src", ".$suffix", cacheDir)
    try {
        if (s.size > 0) {
            val storage = getSystemService(android.os.storage.StorageManager::class.java)
            val volume = storage.getUuidForPath(cacheDir)
            require(s.size < storage.getAllocatableBytes(volume)) {
                "Free space for a temporary source copy."
            }
            storage.allocateBytes(volume, s.size)
        }
        contentResolver.openInputStream(s.uri.toUri())!!.use { input ->
            file.outputStream().use { out ->
                val buf = ByteArray(65536)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                }
            }
        }
        return action(file)
    } finally {
        file.delete()
    }
}

suspend fun Context.inspectNative(s: Source): Source? {
    if (s.suffix == "jxl" || s.mime == "image/jxl") {
        val data = boundedImage(s)
        val sz = JxlCoder.getSize(data) ?: error("Invalid JPEG XL")
        require(sz.width.toLong() * sz.height <= 40_000_000) { "JPEG XL exceeds the image budget" }
        val alpha = JxlCoder.decodeSampled(data, 64, 64).hasAlpha()
        return s.copy(
            w = sz.width,
            h = sz.height,
            mime = "image/jxl",
            alpha = alpha,
            details = "${sz.width} × ${sz.height} · JPEG XL",
        )
    }
    if (s.suffix in rawTypes)
        return withInput(s) { input ->
            val fields = runTool("develop", listOf(input.path, "info")).split(" ", limit = 3)
            val w = fields[0].toInt()
            val h = fields[1].toInt()
            s.copy(mime = "image/x-sensor", w = w, h = h, details = "$w × $h · " + fields.last())
        }
    if (s.suffix in jpTypes || s.suffix in setOf("tiff", "tif"))
        return withInput(s) { input ->
            val stream = probe(input, "v")
            val w = stream.getInt("width")
            val h = stream.getInt("height")
            val codec = stream.getString("codec_name")
            require(codec == "jpeg2000" || codec == "tiff")
            val pix = stream.optString("pix_fmt")
            s.copy(
                w = w,
                h = h,
                mime = if (codec == "tiff") "image/tiff" else "image/jp2",
                alpha = pix.contains("a") && !pix.startsWith("gray"),
                details = "$w × $h · $pix",
            )
        }
    if (
        s.suffix in setOf("wav", "wave", "w64", "oga", "ogg", "flac") && !s.mime.startsWith("video")
    )
        return withInput(s) { input ->
            val a = probe(input, "a")
            s.copy(
                mime = "audio/" + s.suffix,
                duration = (a.optDouble("duration", 0.0) * 1000).toLong(),
                details =
                    "${a.getString("codec_name")} · ${a.getInt("sample_rate")} Hz · ${a.getInt("channels")} ch",
            )
        }
    return null
}

fun Context.boundedImage(s: Source): ByteArray {
    val limit = min(32_000_000L, Runtime.getRuntime().maxMemory() / 8)
    require(s.size in 1..limit) { "Choose an image with known size below $limit bytes." }
    return contentResolver.openInputStream(s.uri.toUri())!!.use {
        val data = ByteArray(s.size.toInt())
        java.io.DataInputStream(it).readFully(data)
        check(it.read() == -1)
        data
    }
}

suspend fun Context.nativeAudio(
    s: Source,
    o: Options,
    file: File,
    stage: (String) -> Unit,
): String =
    withInput(s) { input ->
        val src = probe(input, "a")
        val tags = if (o.stripTags) emptyMap() else probeTags(input)
        val sampleRate = src.getInt("sample_rate")
        val channels = src.getInt("channels")
        val type = src.getString("codec_name")
        val rate = if (o.tool == Tool.Decode) sampleRate else o.rate?.toIntOrNull() ?: sampleRate
        require(rate in 8000..384000)
        val args = mutableListOf("-map", "0:a:0", "-map_metadata", if (o.stripTags) "-1" else "0")
        if (o.stripTags) args += listOf("-map_metadata:s", "-1", "-map_chapters", "-1")
        val codec =
            when (o.audioFormat) {
                "WAV",
                "Wave64" -> pcm.getValue(o.depth ?: "16-bit")
                "Ogg Vorbis" -> "libvorbis"
                "FLAC" -> "flac"
                "Copy audio" -> {
                    require(type == "aac") { "Stream copy needs an AAC source." }
                    "copy"
                }
                else -> "aac"
            }
        if (codec == "copy" || (codec == type && rate == sampleRate && codec.startsWith("pcm"))) {
            args += listOf("-c:a", "copy")
            stage("Stream copy")
        } else {
            stage("Software · $codec")
            args += listOf("-c:a", codec, "-ar", "$rate")
            when (codec) {
                "libvorbis" -> args += listOf("-q:a", o.vorbis.coerceIn(0, 10).toString())
                "aac" -> args += listOf("-b:a", "${o.audioRate}k")
                "flac" -> args += listOf("-sample_fmt", if (o.depth == "16-bit") "s16" else "s32")
                else ->
                    if (codec == "pcm_s16le" || codec == "pcm_u8")
                        args +=
                            listOf(
                                "-af",
                                "aresample=dither_method=triangular:osf=" +
                                    if (codec == "pcm_s16le") "s16" else "u8",
                            )
            }
        }
        if (o.audioFormat == "WAV") args += listOf("-rf64", "auto")
        args += metadataArguments(tags)
        ff(input, args, file)
        stage("Checking audio")
        val result = probe(file, "a")
        val wanted =
            when (codec) {
                "libvorbis" -> "vorbis"
                "copy" -> type
                else -> codec
            }
        require(
            result.getString("codec_name") == wanted &&
                result.getInt("sample_rate") == rate &&
                result.getInt("channels") == channels
        ) {
            "Output codec, rate or channels changed."
        }
        val seconds = src.optDouble("duration", 0.0)
        if (seconds > 0)
            require(abs(result.optDouble("duration", 0.0) - seconds) < 0.25) {
                "Output duration mismatch"
            }
        ff(file, listOf("-map", "0:a:0", "-f", "null"))
        val tagReport =
            if (o.stripTags) "Source tags omitted" else metadataReport(tags, probeTags(file))
        "${if("copy" in args)"Stream copy" else "Software"} · $wanted · $rate Hz · $channels ch\n$tagReport"
    }

suspend fun Context.render(s: Source, o: Options, out: File, preview: Boolean = false) =
    withInput(s) { input ->
        val tiff = File(input.path + ".tiff")
        try {
            if (s.raw) {
                runTool(
                    "develop",
                    listOf(
                        input.path,
                        tiff.path,
                        if (preview) "1" else "0",
                        if (o.autoWB) "1" else "0",
                        o.ev.coerceIn(-3, 3).toString(),
                        if (o.fastRaw) "0" else "3",
                        if (o.highlights) "2" else "0",
                    ),
                )
            }
            val args = mutableListOf("-frames:v", "1", "-update", "1", "-f", "image2")
            val filters = buildList {
                if (preview || o.tool == Tool.Resize) {
                    val width = if (preview) min(900, s.w) else o.imageWidth(s)
                    val height = (width.toDouble() * s.h / s.w).roundToInt().coerceAtLeast(1)
                    add("scale=$width:$height")
                }
                if (!preview && o.format in listOf("PNG 16", "TIFF 16", "JP2")) {
                    if (o.effectiveCrop != 100) {
                        val factor = o.effectiveCrop / 100.0
                        add("crop=max(1\\,round(iw*$factor)):max(1\\,round(ih*$factor)):exact=1")
                    }
                    if (o.flip) add("hflip")
                    when (o.rotation) {
                        90 -> add("transpose=clock")
                        180 -> {
                            add("hflip")
                            add("vflip")
                        }
                        270 -> add("transpose=cclock")
                    }
                }
            }
            if (filters.isNotEmpty()) args += listOf("-vf", filters.joinToString(","))
            when (o.format) {
                "TIFF 16" ->
                    args +=
                        listOf("-c:v", "tiff", "-pix_fmt", if (s.alpha) "rgba64le" else "rgb48le")
                "PNG 16" ->
                    args +=
                        listOf("-c:v", "png", "-pix_fmt", if (s.alpha) "rgba64be" else "rgb48be")
                "JP2" -> {
                    require(!s.alpha) { "JP2 cannot preserve alpha" }
                    args +=
                        listOf(
                            "-c:v",
                            "jpeg2000",
                            "-pred",
                            "1",
                            "-format",
                            "jp2",
                            "-pix_fmt",
                            "rgb24",
                        )
                }
                else -> args += listOf("-c:v", "png", "-pix_fmt", if (s.alpha) "rgba" else "rgb24")
            }
            ff(if (s.raw) tiff else input, args, out)
        } finally {
            tiff.delete()
        }
    }

suspend fun Context.specialBitmap(s: Source, o: Options, preview: Boolean): Bitmap {
    val file = File.createTempFile("media-render", ".png", cacheDir)
    try {
        render(s, o.copy(format = "PNG"), file, preview)
        return BitmapFactory.decodeFile(file.path) ?: error("Invalid rendered image")
    } finally {
        file.delete()
    }
}

suspend fun Context.validateStill(file: File, o: Options, s: Source) {
    val stream = probe(file, "v")
    require(o.imageDimensions(s) == Dimensions(stream.getInt("width"), stream.getInt("height"))) {
        "Unexpected image dimensions"
    }
    val expected =
        when (o.format) {
            "JP2" -> "jpeg2000"
            "TIFF 16" -> "tiff"
            else -> "png"
        }
    require(stream.getString("codec_name") == expected)
    if (o.format.endsWith("16")) require(stream.getString("pix_fmt").contains(Regex("48|64")))
    ff(file, listOf("-frames:v", "1", "-f", "null"))
}

suspend fun Context.copySilent(s: Source, file: File, stage: (String) -> Unit): String =
    withInput(s) { input ->
        stage("Stream copy · H.264")
        ff(input, listOf("-map", "0:v:0", "-c:v", "copy", "-an", "-f", "mp4"), file)
        "Stream copy · H.264 · audio removed"
    }
