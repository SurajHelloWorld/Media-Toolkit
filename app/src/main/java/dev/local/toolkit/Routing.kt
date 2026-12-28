package dev.local.toolkit

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat

const val AVC = "video/avc"
const val HEVC = "video/hevc"

fun codecLabel(mime: String) =
    when (mime) {
        AVC -> "H.264"
        HEVC -> "HEVC"
        "video/av01" -> "AV1"
        "video/x-vnd.on2.vp9" -> "VP9"
        "video/x-vnd.on2.vp8" -> "VP8"
        else -> mime.substringAfter('/').uppercase()
    }

val Options.outputCodec
    get() = if (!copyVideo && hevc) HEVC else AVC

data class Implementation(val name: String, val hardware: Boolean, val software: Boolean)

data class Route(val decoder: Implementation, val encoder: Implementation) {
    val label
        get() =
            when {
                decoder.hardware && encoder.hardware -> "Hardware accelerated"
                decoder.software && encoder.software -> "Software processing"
                decoder.hardware || encoder.hardware -> "Hybrid processing"
                else -> "Device codecs"
            }
}

fun planRoute(
    decoders: List<Implementation>,
    encoders: List<Implementation>,
    mode: String,
    excluded: Set<String> = emptySet(),
): Route {
    fun pick(list: List<Implementation>, direction: String): Implementation =
        chooseCodecs(list.filterNot { it.name in excluded }, mode, { it.hardware }, { it.software })
            .firstOrNull()
            ?: error(
                "No compatible $direction for $mode. Try another codec, bitrate or acceleration setting."
            )
    return Route(pick(decoders, "decoder"), pick(encoders, "encoder"))
}

data class Candidates(val readers: List<Implementation>, val writers: List<Implementation>)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun candidates(s: Source, o: Options): Candidates {
    require(!s.hdr) {
        "HDR needs a verified HDR path. Use stream copy on compatible files or choose an SDR source."
    }
    val sourceMime =
        s.videoMime
            ?: s.details.split(" · ").firstOrNull { it.startsWith("video/") }
            ?: error("Choose the video again to read its format.")
    val rate =
        o.videoRate.toIntOrNull()?.takeIf { it in 100..100000 } ?: error("Enter 100–100000 kb/s.")
    val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
    val preferredDecoderNames =
        androidx.media3.exoplayer.mediacodec.MediaCodecSelector.DEFAULT.getDecoderInfos(
                sourceMime,
                false,
                false,
            )
            .map { it.name }
    val preferredEncoderNames =
        androidx.media3.transformer.EncoderUtil.getSupportedEncoders(o.outputCodec).map { it.name }
    fun usable(encode: Boolean): List<Implementation> {
        val mime = if (encode) o.outputCodec else sourceMime
        return codecs.mapNotNull { codec ->
            if (codec.isAlias || codec.isEncoder != encode || mime !in codec.supportedTypes)
                return@mapNotNull null
            val ok =
                runCatching {
                        val caps = codec.getCapabilitiesForType(mime)
                        val video = caps.videoCapabilities ?: return@runCatching false
                        val fmt = MediaFormat.createVideoFormat(mime, s.w, s.h)
                        if (s.fps > 0) {
                            if (!video.areSizeAndRateSupported(s.w, s.h, s.fps.toDouble()))
                                return@runCatching false
                            fmt.setFloat(MediaFormat.KEY_FRAME_RATE, s.fps)
                        } else if (!video.isSizeSupported(s.w, s.h)) return@runCatching false
                        if (encode) {
                            if (!video.bitrateRange.contains(rate * 1000)) return@runCatching false
                            if (
                                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface !in
                                    caps.colorFormats
                            )
                                return@runCatching false
                            if (
                                caps.encoderCapabilities?.isBitrateModeSupported(
                                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
                                ) != true
                            )
                                return@runCatching false
                            fmt.setInteger(MediaFormat.KEY_BIT_RATE, rate * 1000)
                        } else if (s.profile > 0) {
                            fmt.setInteger(MediaFormat.KEY_PROFILE, s.profile)
                            if (s.level > 0) fmt.setInteger(MediaFormat.KEY_LEVEL, s.level)
                        }
                        caps.isFormatSupported(fmt)
                    }
                    .getOrDefault(false)
            if (ok) Implementation(codec.name, codec.isHardwareAccelerated, codec.isSoftwareOnly)
            else null
        }
    }
    val decoders = usable(false).associateBy { it.name }
    val encoders = usable(true).associateBy { it.name }
    return Candidates(
        preferredDecoderNames.mapNotNull(decoders::get),
        preferredEncoderNames.mapNotNull(encoders::get),
    )
}

fun nextRoute(pool: Candidates, mode: String, failed: Set<String>) =
    planRoute(pool.readers, pool.writers, mode, failed)
