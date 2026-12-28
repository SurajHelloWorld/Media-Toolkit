package dev.local.toolkit

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.PowerManager
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.core.content.edit
import androidx.media3.transformer.ExportException
import java.io.File
import kotlinx.coroutines.*

val strategies = listOf("Automatic", "Hardware only", "Software only", "Maximum quality")

data class VideoUnit(
    val name: String,
    val mime: String,
    val encoder: Boolean,
    val hardware: Boolean,
    val detail: String,
)

interface CapabilitySource {
    fun inventory(): List<VideoUnit>
}

object AndroidCodecs : CapabilitySource {
    @Volatile private var cache: List<VideoUnit>? = null

    fun invalidate() {
        cache = null
    }

    override fun inventory(): List<VideoUnit> {
        cache?.let {
            return it
        }
        val rows =
            MediaCodecList(MediaCodecList.REGULAR_CODECS)
                .codecInfos
                .filterNot { it.isAlias }
                .flatMap { codec ->
                    codec.supportedTypes
                        .filter { it.startsWith("video/") }
                        .map { mime ->
                            val detail =
                                runCatching {
                                        val cap = codec.getCapabilitiesForType(mime)
                                        val v = cap.videoCapabilities!!
                                        val modes =
                                            if (codec.isEncoder)
                                                listOf("CQ", "VBR", "CBR")
                                                    .filterIndexed { i, _ ->
                                                        cap.encoderCapabilities!!
                                                            .isBitrateModeSupported(i)
                                                    }
                                                    .joinToString()
                                            else ""
                                        val fps =
                                            runCatching {
                                                    v.getSupportedFrameRatesFor(1920, 1080)
                                                        .toString()
                                                }
                                                .getOrDefault("unreported")
                                        val profiles =
                                            cap.profileLevels.joinToString {
                                                "${it.profile}/${it.level}"
                                            }
                                        val surface =
                                            MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface in
                                                cap.colorFormats
                                        "Width ${v.supportedWidths} · height ${v.supportedHeights}\nAlignment ${v.widthAlignment} × ${v.heightAlignment} · 1080p fps $fps\n${v.bitrateRange} b/s $modes\nProfiles/levels $profiles\nSurface $surface · up to ${cap.maxSupportedInstances} instances"
                                    }
                                    .getOrDefault("Limits unavailable")
                            VideoUnit(
                                codec.name,
                                mime,
                                codec.isEncoder,
                                codec.isHardwareAccelerated,
                                detail,
                            )
                        }
                }
        cache = rows
        return rows
    }
}

fun <T> chooseCodecs(
    items: List<T>,
    mode: String,
    hardware: (T) -> Boolean,
    software: (T) -> Boolean,
): List<T> =
    when (mode) {
        "Hardware only" -> items.filter(hardware)
        "Software only" -> items.filter(software)
        "Maximum quality" -> items.sortedByDescending(software)
        else -> items.sortedByDescending(hardware)
    }

@Composable
fun HardwareSettings(app: Toolkit) {
    var mode by remember { mutableStateOf(app.prefs.getString("accel", "Automatic")!!) }
    var expanded by remember { mutableStateOf(false) }
    var notices by remember { mutableStateOf(false) }
    TextButton({ notices = true }) { Text("Open-source notices") }
    if (notices) {
        val contents by
            produceState("Loading…") {
                value =
                    withContext(Dispatchers.IO) {
                        app.assets.open("notices.txt").bufferedReader().use { it.readText() }
                    }
            }
        AlertDialog(
            onDismissRequest = { notices = false },
            title = { Text("Open-source notices") },
            text = {
                androidx.compose.foundation.lazy.LazyColumn {
                    val lines = contents.chunked(1800)
                    items(lines.size) { Text(lines[it]) }
                }
            },
            confirmButton = { TextButton({ notices = false }) { Text("Close") } },
        )
    }
    Section("Advanced · video acceleration")
    Choices(strategies, mode) {
        mode = it
        app.prefs.edit { putString("accel", it) }
    }
    Hint(
        "Applies to new video jobs. Maximum quality prefers software at your chosen bitrate. Only one export runs at a time."
    )
    TextButton({ expanded = !expanded }) {
        Text(if (expanded) "Hide hardware capabilities" else "Hardware capabilities")
    }
    if (expanded) {
        val units by
            produceState<List<VideoUnit>?>(null) {
                value =
                    withContext(Dispatchers.Default) {
                        runCatching { AndroidCodecs.inventory() }.getOrDefault(emptyList())
                    }
            }
        Hint(
            "Reported by Android. Actual initialization depends on the file and available resources."
        )
        DeviceTest(app, mode)
        if (units == null) LinearProgressIndicator()
        if (units?.isEmpty() == true) Hint("No video capabilities reported.")
        units
            .orEmpty()
            .groupBy { it.mime }
            .toSortedMap()
            .forEach { (mime, list) ->
                var open by remember(mime) { mutableStateOf(false) }
                fun available(encode: Boolean) =
                    if (list.any { it.hardware && it.encoder == encode }) "Yes" else "No"
                Link(
                    codecLabel(mime),
                    "Hardware decode ${available(false)} · encode ${available(true)}",
                ) {
                    open = !open
                }
                if (open)
                    list.forEach {
                        Text(
                            (if (it.encoder) "Encode" else "Decode") +
                                " · " +
                                (if (it.hardware) "Hardware" else "Other") +
                                "\n" +
                                it.name
                        )
                        Hint(it.detail)
                    }
            }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
suspend fun Context.runVideo(s: Source, o: Options, file: File, stage: (String) -> Unit): String {
    val mode = o.acceleration ?: "Automatic"
    val power = getSystemService(PowerManager::class.java)
    require(power.currentThermalStatus < PowerManager.THERMAL_STATUS_SEVERE) {
        "Device is hot. Cool down and retry."
    }
    val pool = candidates(s, o)
    val excluded = mutableSetOf<String>()
    val failures = mutableListOf<String>()
    repeat(3) { attempt ->
        currentCoroutineContext().ensureActive()
        require(power.currentThermalStatus < PowerManager.THERMAL_STATUS_SEVERE) {
            "Device is too hot to encode. Let it cool and retry."
        }
        val path =
            try {
                nextRoute(pool, mode, excluded)
            } catch (e: IllegalStateException) {
                error((failures + e.message).joinToString(" · "))
            }
        stage((if (attempt > 0) "Retry · " else "Starting · ") + path.label)
        try {
            val result = transcode(s, o, file, path, stage)
            val actual =
                if (result.first == path.decoder.name && result.second == path.encoder.name)
                    path.label
                else "Video export"
            return listOf(
                    "$actual · ${codecLabel(o.outputCodec)}",
                    "Decoder · ${result.first?:"Unreported"}",
                    "Encoder · ${result.second?:"Unreported"}",
                )
                .plus(failures)
                .joinToString("\n")
        } catch (e: ExportException) {
            AndroidCodecs.invalidate()
            val rejected =
                when (e.errorCode) {
                    in 3000..3999 -> path.decoder
                    in 4000..4999 -> path.encoder
                    else -> error("Export stopped · ${e.errorCodeName}")
                }
            failures += "${rejected.name} · ${e.errorCodeName}"
            if (mode != "Automatic" || attempt == 2) error(failures.joinToString("\n"))
            excluded += rejected.name
            if (file.exists()) check(file.delete()) { "Could not clear the incomplete output." }
        }
    }
    error("No remaining codec pair")
}
