package dev.local.toolkit

import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.CRC32

enum class Tool(val title: String, val mime: String) {
    Resize("Resize image", "image"),
    Quality("Convert image", "image"),
    Target("Target size", "image"),
    Repack("Lossless JPEG recompression", "image"),
    Restore("Reconstruct JPEG", "image"),
    Audio("Encode audio", "audio"),
    Video("Compress video", "video"),
    Decode("Decode to PCM", "audio"),
    Extract("Extract audio", "video"),
    Mute("Remove audio", "video");

    val availableForNewJobs
        get() = this != Mute && this != Extract
}

data class Source(
    val uri: String,
    val name: String,
    val size: Long,
    val mime: String,
    val w: Int = 0,
    val h: Int = 0,
    val duration: Long = 0,
    val details: String = "",
    val alpha: Boolean = false,
    val videoMime: String? = null,
    val fps: Float = 0f,
    val profile: Int = 0,
    val level: Int = 0,
    val hdr: Boolean = false,
)

data class Options(
    val tool: Tool,
    val format: String = "JPEG",
    val width: String = "",
    val quality: Int = 88,
    val amount: String = "50",
    val unit: String = "KB",
    val exact: Boolean = true,
    val minQuality: Int = 40,
    val videoRate: String = "4800",
    val audioRate: Int = 128,
    val preset: String = "Balanced",
    val rate: String? = null,
    val depth: String? = "16-bit",
    val vorbis: Int = 5,
    val stripTags: Boolean = false,
    val autoWB: Boolean = false,
    val highlights: Boolean = false,
    val fastRaw: Boolean = false,
    val ev: Int = 0,
    val lossless: Boolean = false,
    val effort: Int = 5,
    val acceleration: String? = null,
    val copyVideo: Boolean = false,
    val hevc: Boolean = false,
    val allowResize: Boolean = false,
    val resizePercent: Boolean = false,
    val cropPercent: Int = 100,
    val rotation: Int = 0,
    val flip: Boolean = false,
) {
    val image
        get() = tool.mime == "image"

    val video
        get() = tool == Tool.Video || tool == Tool.Mute

    val target
        get() = tool == Tool.Target

    val ext
        get() =
            when {
                video -> "mp4"
                !image ->
                    when (audioFormat) {
                        "WAV" -> "wav"
                        "Wave64" -> "w64"
                        "Ogg Vorbis" -> "ogg"
                        "FLAC" -> "flac"
                        else -> "m4a"
                    }
                tool == Tool.Repack || format == "JPEG XL" -> "jxl"
                format == "JP2" -> "jp2"
                format == "TIFF 16" -> "tif"
                format == "HEIC" -> "heic"
                format == "JPEG" -> "jpg"
                else -> "png"
            }

    val bytes
        get() =
            runCatching {
                    amount
                        .toBigDecimal()
                        .movePointRight(
                            when (unit) {
                                "MB" -> 6
                                "KB" -> 3
                                else -> 0
                            }
                        )
                        .longValueExact()
                }
                .getOrNull()
                ?.takeIf { it in 1..50_000_000 }

    fun valid() =
        when {
            target -> bytes != null
            !image && !video && rate != null -> rate.toIntOrNull() in 8000..384000
            tool == Tool.Resize -> width.toIntOrNull() in 1..(if (resizePercent) 400 else 12000)
            video -> videoRate.toIntOrNull() in 100..100000
            else -> true
        }

    fun estimate(s: Source) =
        if (s.duration > 0 && !image)
            s.duration *
                ((if (video) videoRate.toLongOrNull() ?: 0 else 0) +
                    (if (tool == Tool.Mute) 0 else audioRate)) / 8
        else null
}

fun size(n: Long) =
    when {
        n < 0 -> "Unknown size"
        n < 1000 -> "$n B"
        n < 1000000 -> String.format(Locale.US, "%.1f KB", n / 1000.0)
        else -> String.format(Locale.US, "%.2f MB", n / 1e6)
    }

fun accepts(length: Long, limit: Long, exact: Boolean) =
    length == limit || (!exact && length in 1 until limit)

// COM after SOI, or an ancillary private chunk immediately before IEND.
fun pad(data: ByteArray, target: Int, png: Boolean): ByteArray? {
    val gap = target - data.size
    if (gap == 0) return data
    if (gap !in 1..1_000_000) return null
    val out = ByteArrayOutputStream(target)
    fun int32(n: Long) {
        for (i in 3 downTo 0) out.write((n shr (8 * i)).toInt())
    }
    if (png) {
        if (
            gap < 12 ||
                data.size < 20 ||
                String(data, data.size - 8, 4, Charsets.US_ASCII) != "IEND"
        )
            return null
        out.write(data, 0, data.size - 12)
        int32(gap - 12L)
        val chunk = "mtPk".toByteArray() + ByteArray(gap - 12)
        out.write(chunk)
        int32(CRC32().apply { update(chunk) }.value)
        out.write(data, data.size - 12, 12)
    } else {
        if (gap < 4 || data.size < 2 || data[0] != (-1).toByte() || data[1] != 0xd8.toByte())
            return null
        out.write(data, 0, 2)
        var left = gap
        while (left > 0) {
            val segment = if (left > 65537) minOf(65537, left - 4) else left
            out.write(255)
            out.write(254)
            out.write((segment - 2) shr 8)
            out.write(segment - 2)
            out.write(ByteArray(segment - 4))
            left -= segment
        }
        out.write(data, 2, data.size - 2)
    }
    return out.toByteArray().also { check(it.size == target) }
}
