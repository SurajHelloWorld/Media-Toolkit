package dev.local.toolkit

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.view.Surface
import java.io.File
import kotlinx.coroutines.*

private val decoderFixtures =
    listOf(
        "H.264" to "decode-avc.mp4",
        "HEVC" to "decode-hevc.mp4",
        "VP9" to "decode-vp9.webm",
        "AV1" to "decode-av1.mp4",
    )

suspend fun Context.checkDecoders(mode: String): String =
    withContext(Dispatchers.IO) {
        val rows = mutableListOf<String>()
        for ((label, asset) in decoderFixtures) {
            currentCoroutineContext().ensureActive()
            val file = File.createTempFile("media-decoder-", ".clip", cacheDir)
            val extractor = MediaExtractor()
            try {
                assets.open(asset).use { source -> file.outputStream().use { source.copyTo(it) } }
                extractor.setDataSource(file.path)
                val format = extractor.getTrackFormat(0)
                val mime = requireNotNull(format.getString(MediaFormat.KEY_MIME))
                val eligible =
                    MediaCodecList(MediaCodecList.REGULAR_CODECS)
                        .codecInfos
                        .filter { !it.isEncoder && !it.isAlias && mime in it.supportedTypes }
                        .filter { codec ->
                            runCatching {
                                    codec.getCapabilitiesForType(mime).isFormatSupported(format)
                                }
                                .getOrDefault(false)
                        }
                val available =
                    chooseCodecs(
                        eligible,
                        mode,
                        { it.isHardwareAccelerated },
                        { it.isSoftwareOnly },
                    )
                val failures = mutableListOf<String>()
                var passed: String? = null
                for (info in available.take(3)) {
                    try {
                        withTimeout(5000L) { decodeFrames(extractor, format, info.name) }
                        val kind =
                            when {
                                info.isHardwareAccelerated -> "hardware"
                                info.isSoftwareOnly -> "software"
                                else -> "unclassified"
                            }
                        passed = "Passed · ${info.name} ($kind)"
                        break
                    } catch (_: TimeoutCancellationException) {
                        currentCoroutineContext().ensureActive()
                        failures += "${info.name} timed out"
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failures += "${info.name} failed"
                    }
                }
                val summary = passed ?: if (available.isEmpty()) "No matching decoder" else "Failed"
                rows +=
                    "$label · $summary" +
                        if (failures.isEmpty()) "" else "\n  " + failures.joinToString(", ")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                rows += "$label · Fixture could not be opened"
            } finally {
                extractor.release()
                file.delete()
            }
        }
        rows.joinToString("\n")
    }

private suspend fun decodeFrames(extractor: MediaExtractor, format: MediaFormat, name: String) {
    extractor.selectTrack(0)
    extractor.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
    val texture = SurfaceTexture(false)
    try {
        val surface = Surface(texture)
        try {
            val codec = MediaCodec.createByCodecName(name)
            try {
                codec.configure(format, surface, null, 0)
                codec.start()
                val info = MediaCodec.BufferInfo()
                var sentEnd = false
                var frames = 0
                while (frames < 3) {
                    currentCoroutineContext().ensureActive()
                    if (!sentEnd) {
                        val index = codec.dequeueInputBuffer(10_000)
                        if (index >= 0) {
                            val buffer = requireNotNull(codec.getInputBuffer(index))
                            val size = extractor.readSampleData(buffer, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(
                                    index,
                                    0,
                                    0,
                                    0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                sentEnd = true
                            } else {
                                codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val index = codec.dequeueOutputBuffer(info, 10_000)
                    if (index >= 0) {
                        val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        if (
                            info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0
                        )
                            frames++
                        codec.releaseOutputBuffer(index, false)
                        check(!end || frames >= 3) { "Insufficient decoded frames" }
                    }
                }
            } finally {
                codec.release()
            }
        } finally {
            surface.release()
        }
    } finally {
        texture.release()
    }
}
