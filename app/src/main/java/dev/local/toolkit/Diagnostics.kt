package dev.local.toolkit

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.util.Date
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// A probe must not compete with a real export for hardware instances.
val videoSlot = Mutex()

@Composable
fun VideoPreflight(source: Source, o: Options, advanced: Boolean) {
    if (!o.valid()) return
    val summary by
        produceState<String?>(null, source, o, advanced) {
            value = null
            delay(180)
            value =
                withContext(Dispatchers.Default) {
                    try {
                        val route =
                            nextRoute(
                                candidates(source, o),
                                o.acceleration ?: "Automatic",
                                emptySet(),
                            )
                        if (advanced)
                            "Expected · ${route.label}\nDecode · ${route.decoder.name}\nEncode · ${route.encoder.name}"
                        else ""
                    } catch (e: Exception) {
                        e.message ?: "Unable to check device codecs."
                    }
                }
        }
    summary?.takeIf { it.isNotBlank() }?.let { Hint(it) }
}

suspend fun Context.checkDevice(mode: String, hevc: Boolean): String =
    withContext(Dispatchers.IO) {
        val sourceFile = File.createTempFile("media-check-", ".mp4", cacheDir)
        val output = File(sourceFile.path + ".mp4")
        try {
            assets.open("codec-check.mp4").use { input ->
                sourceFile.outputStream().use { input.copyTo(it) }
            }
            val source =
                Source(
                    android.net.Uri.fromFile(sourceFile).toString(),
                    "codec-check.mp4",
                    sourceFile.length(),
                    "video/mp4",
                    1280,
                    720,
                    1000,
                    videoMime = AVC,
                    fps = 30f,
                )
            val opts = Options(Tool.Video, videoRate = "2500", hevc = hevc, acceleration = mode)
            val start = SystemClock.elapsedRealtime()
            val route = withTimeout(45000) { runVideo(source, opts, output) {} }
            verifyVideo(output, source, opts)
            "Passed · ${output.length()} bytes · ${SystemClock.elapsedRealtime()-start} ms\n$route"
        } finally {
            sourceFile.delete()
            output.delete()
        }
    }

@Composable
fun DeviceTest(app: Toolkit, mode: String) {
    val scope = rememberCoroutineScope()
    val entries by app.entries.collectAsStateWithLifecycle()
    var running by remember { mutableStateOf<Job?>(null) }
    var report by remember { mutableStateOf("") }
    val device = remember {
        val chip =
            if (Build.VERSION.SDK_INT >= 31) " · ${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}"
            else ""
        "${Build.MANUFACTURER} ${Build.MODEL}$chip · Android ${Build.VERSION.RELEASE}"
    }
    Text(device, style = MaterialTheme.typography.titleSmall)
    Hint(
        "Use bundled clips to test H.264, HEVC, VP9 and AV1 decoding, or run a 720p export and playback check."
    )
    if (running == null) {
        fun launchTest(title: String, test: suspend () -> String) {
            report = ""
            running =
                scope
                    .launch(start = CoroutineStart.LAZY) {
                        try {
                            val header =
                                "$device\n$title · $mode · ${DateFormat.getTimeFormat(app).format(Date())}"
                            val result =
                                try {
                                    videoSlot.withLock { test() }
                                } catch (e: TimeoutCancellationException) {
                                    "Timed out. Try another processing mode."
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    "Failed · ${e.message ?: "Codec unavailable"}"
                                }
                            report = "$header\n$result"
                        } finally {
                            running = null
                        }
                    }
                    .also { it.start() }
        }
        val available = entries.none { it.active }
        OutlinedButton(
            enabled = available,
            onClick = { launchTest("Decoder test") { app.checkDecoders(mode) } },
        ) {
            Text("Test video decoders")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (codec in listOf(AVC, HEVC)) {
                OutlinedButton(
                    enabled = available,
                    onClick = {
                        launchTest("${codecLabel(codec)} export") {
                            app.checkDevice(mode, codec == HEVC)
                        }
                    },
                ) {
                    Text("Test ${codecLabel(codec)}")
                }
            }
        }
        if (entries.any { it.active }) Hint("Tests are available after queued exports finish.")
    } else {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        TextButton(onClick = { running?.cancel() }) { Text("Cancel test") }
    }
    if (report.isNotBlank())
        SelectionContainer { Text(report, style = MaterialTheme.typography.bodyMedium) }
}
