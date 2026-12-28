@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package dev.local.toolkit

import android.content.*
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.*
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.*
import kotlinx.coroutines.*

@Composable
fun Files(d: Draft, vm: Editor) {
    var expand by rememberSaveable { mutableStateOf(false) }
    if (d.sources.size > 1)
        TextButton({ expand = !expand }) {
            Text("${d.sources.size} files · " + if (expand) "Collapse" else "Review")
        }
    if (expand || d.sources.size == 1 || d.options == null)
        d.sources.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (d.options == null || d.sources.size > 1)
                        Text(s.name, style = MaterialTheme.typography.titleSmall)
                    Hint("${size(s.size)} · ${s.details}")
                }
                if (d.sources.size > 1)
                    IconButton({ vm.reset(Draft(d.sources - s, d.options)) }) {
                        Icon(Icons.Default.Close, "Remove " + s.name)
                    }
            }
        }
}

@Composable
fun Preview(s: Source, c: Candidate?) {
    val ctx = LocalContext.current
    if (s.mime.startsWith("image")) {
        var zoom by rememberSaveable { mutableStateOf(false) }
        val images by
            produceState<Pair<android.graphics.Bitmap?, android.graphics.Bitmap?>?>(null, s, c) {
                value =
                    withContext(Dispatchers.IO) {
                        runCatching {
                                ctx.decode(s, preview = true) to
                                    c?.let {
                                        val options =
                                            BitmapFactory.Options().apply {
                                                inSampleSize = maxOf(1, maxOf(s.w, s.h) / 900)
                                            }
                                        BitmapFactory.decodeFile(it.file.path, options)
                                    }
                            }
                            .getOrNull()
                    }
            }
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable { zoom = !zoom }
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOfNotNull(images?.first, images?.second).forEachIndexed { i, img ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        img.asImageBitmap(),
                        if (i == 0) "Original" else "Candidate",
                        Modifier.fillMaxWidth().height(if (zoom) 380.dp else 180.dp),
                        contentScale =
                            if (zoom) androidx.compose.ui.layout.ContentScale.Crop
                            else androidx.compose.ui.layout.ContentScale.Fit,
                    )
                    Hint(if (i == 0) "Original" else "Candidate")
                }
            }
            if (images == null) Hint("Source preview")
        }
    } else {
        val video = s.mime.startsWith("video")
        var playing by remember { mutableStateOf(false) }
        val view =
            remember(s) {
                VideoView(ctx).apply {
                    setVideoURI(Uri.parse(s.uri))
                    setMediaController(MediaController(ctx).also { it.setAnchorView(this) })
                    setOnPreparedListener { it.seekTo(1) }
                    setOnCompletionListener { playing = false }
                    setOnErrorListener { _, _, _ ->
                        playing = false
                        Toast.makeText(ctx, "Preview unavailable", Toast.LENGTH_SHORT).show()
                        true
                    }
                }
            }
        DisposableEffect(view) { onDispose { view.stopPlayback() } }
        AndroidView(
            factory = { view },
            modifier =
                Modifier.fillMaxWidth()
                    .height(if (video) 210.dp else 1.dp)
                    .clip(RoundedCornerShape(14.dp)),
        )
        OutlinedButton({
            if (view.isPlaying) {
                view.pause()
                playing = false
            } else {
                view.start()
                playing = true
            }
        }) {
            Icon(if (playing) Icons.Default.Close else Icons.Default.PlayArrow, null)
            Text(if (playing) "Pause source" else "Play source")
        }
    }
}

@Composable
fun NumberField(label: String, text: String, decimal: Boolean = false, set: (String) -> Unit) {
    OutlinedTextField(
        text,
        { v -> if (v.length <= 10 && v.all { it in '0'..'9' || decimal && it == '.' }) set(v) },
        Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        keyboardOptions =
            KeyboardOptions(
                keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number
            ),
    )
}

@Composable
fun EditorPanel(d: Draft, o: Options, vm: Editor, wide: Boolean) {
    val s = d.sources.first()
    var advanced by rememberSaveable { mutableStateOf(false) }
    val preview: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth()) {
            Text(
                s.name.substringBeforeLast('.'),
                Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            if ('.' in s.name)
                Text(
                    "." + s.name.substringAfterLast('.').take(12),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                )
        }
        Preview(s, d.candidate)
        Files(d, vm)
    }
    val inspector: @Composable () -> Unit = {
        Choices(listOf("Normal", "Advanced"), if (advanced) "Advanced" else "Normal") {
            advanced = it == "Advanced"
        }
        if (o.image) {
            if (o.tool != Tool.Resize)
                Choices(
                    listOf("Quality", "Target size"),
                    if (o.target) "Target size" else "Quality",
                ) {
                    vm.edit(o.copy(tool = if (it == "Quality") Tool.Quality else Tool.Target))
                }
            if (o.target) {
                NumberField("Target (${o.unit})", o.amount, true) { vm.edit(o.copy(amount = it)) }
                Choices(
                    if (advanced || o.unit == "B") listOf("KB", "MB", "B") else listOf("KB", "MB"),
                    o.unit,
                ) {
                    vm.edit(o.copy(unit = it))
                }
                Hint(o.bytes?.let { "$it bytes" } ?: "Enter 1–50,000,000 whole bytes.")
                FlowRow {
                    listOf(20, 50, 100, 200).forEach { kb ->
                        TextButton({ vm.edit(o.copy(amount = "$kb", unit = "KB")) }) {
                            Text("$kb KB")
                        }
                    }
                }
                Choices(listOf("Exact", "At most"), if (o.exact) "Exact" else "At most") {
                    vm.edit(o.copy(exact = it == "Exact"))
                }
                Hint(
                    if (o.exact) "May add non-rendering padding to reach the exact byte count."
                    else "Keeps a matching smaller original unchanged."
                )
            }
            if (o.tool == Tool.Resize) {
                NumberField("Width in pixels", o.width) { vm.edit(o.copy(width = it)) }
                val w = o.width.toIntOrNull() ?: 0
                Hint(
                    "Linked height · ${kotlin.math.round(w.toDouble()*s.h/s.w).toInt()} px for first image"
                )
                if (d.sources.any { it.w < w })
                    Text("Enlarging can soften details.", color = MaterialTheme.colorScheme.error)
            }
            Section("Output format")
            Choices(
                if (d.sources.any { it.alpha }) listOf("PNG") else listOf("JPEG", "PNG"),
                o.format,
            ) {
                vm.edit(o.copy(format = it))
            }
            if (o.format == "JPEG" && (!o.target || advanced)) {
                val q = if (o.target) o.minQuality else o.quality
                Text((if (o.target) "Minimum quality" else "Quality") + " · $q")
                Slider(
                    q.toFloat(),
                    {
                        vm.edit(
                            if (o.target) o.copy(minQuality = it.toInt())
                            else o.copy(quality = it.toInt())
                        )
                    },
                    valueRange = 1f..100f,
                )
            }
            Hint("Re-encoding removes metadata. JPEG is lossy. PNG preserves transparency.")
            if (d.sources.size > 1 && o.target)
                Hint("Preview shows the first file. Each remaining file is checked independently.")
            if (d.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            d.candidate?.let {
                Section("Verified candidate · ${it.file.length()} bytes")
                Hint(it.info)
            }
            if (d.message.isNotBlank()) {
                Text(d.message, color = MaterialTheme.colorScheme.error)
                if (o.exact) TextButton({ vm.edit(o.copy(exact = false)) }) { Text("Use At most") }
            }
        } else {
            if (o.video) {
                val presets =
                    linkedMapOf(
                        "Smallest file" to "1800",
                        "Balanced" to "4800",
                        "High quality" to "9000",
                        "Custom" to o.videoRate,
                    )
                var pending by remember { mutableStateOf("") }
                fun applyPreset(name: String) {
                    vm.edit(
                        o.copy(
                            preset = name,
                            videoRate = presets.getValue(name),
                            audioRate = if (name == "Custom") o.audioRate else 128,
                        )
                    )
                }
                if (pending.isNotBlank())
                    AlertDialog(
                        onDismissRequest = { pending = "" },
                        title = { Text("Replace custom rates?") },
                        text = {
                            Text(
                                "Video ${o.videoRate} → ${presets[pending]} kb/s" +
                                    if (o.tool == Tool.Video) "\nAudio ${o.audioRate} → 128 kb/s"
                                    else ""
                            )
                        },
                        confirmButton = {
                            TextButton({
                                applyPreset(pending)
                                pending = ""
                            }) {
                                Text("Apply")
                            }
                        },
                        dismissButton = { TextButton({ pending = "" }) { Text("Keep custom") } },
                    )
                presets.forEach { (name, rate) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable {
                            if (o.preset == "Custom" && name != "Custom") pending = name
                            else applyPreset(name)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(name == o.preset, null)
                        Spacer(Modifier.width(12.dp))
                        Text(name, Modifier.weight(1f))
                        Hint("$rate kb/s")
                    }
                }
                Hint(
                    when (o.preset) {
                        "Balanced" -> "Keeps resolution with moderate detail loss."
                        "High quality" -> "More detail and larger files."
                        "Smallest file" -> "Lower bitrate can blur motion."
                        else -> "Choose your own bitrate."
                    }
                )
                if (advanced || o.preset == "Custom")
                    NumberField("Video kb/s · 100–100000", o.videoRate) {
                        vm.edit(o.copy(videoRate = it, preset = "Custom"))
                    }
            }
            if (o.tool != Tool.Mute && (!o.video || advanced || o.preset == "Custom")) {
                Section("AAC bitrate · kb/s")
                Choices(listOf("64", "96", "128", "192", "256"), o.audioRate.toString()) {
                    vm.edit(o.copy(audioRate = it.toInt(), preset = "Custom"))
                }
            }
            val estimate = o.estimate(s)
            Section(if (o.video) "MP4 · H.264 · ${s.w} × ${s.h}" else "M4A · AAC")
            Hint(
                if (estimate == null || !o.valid()) "Size depends on content."
                else
                    "About ${size(estimate)} for first file" +
                        if (s.size > 0 && estimate >= s.size) " · May increase size" else ""
            )
            Hint("Lossy export · Other tracks and tags may be removed.")
        }
        if (advanced) {
            Section("FFmpeg equivalent · approximate")
            val command =
                when {
                    o.image ->
                        "ffmpeg -i input " +
                            (if (o.tool == Tool.Resize) "-vf scale=${o.width}:-1 " else "") +
                            "-frames:v 1 output.${o.ext}"
                    else ->
                        "ffmpeg -i input " +
                            (if (o.video) "-c:v libx264 -b:v ${o.videoRate}k " else "-vn ") +
                            (if (o.tool == Tool.Mute) "-an "
                            else "-c:a aac -b:a ${o.audioRate}k ") +
                            "output.${o.ext}"
                }
            Text(
                command,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                fontSize = 14.sp,
            )
            Hint(
                "Android encoders run locally. Quality settings and byte searches have no direct command equivalent."
            )
        }
        Spacer(Modifier.height(24.dp))
    }
    if (wide)
        Row(
            Modifier.fillMaxSize().padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                preview()
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                inspector()
            }
        }
    else
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            preview()
            inspector()
        }
}

@Composable
fun History(app: Toolkit, jobs: List<Entry>, reuse: (Entry) -> Unit) {
    val ctx = LocalContext.current
    fun open(e: Entry, share: Boolean) {
        val uri = Uri.parse(e.uri)
        runCatching {
                val mime = ctx.contentResolver.getType(uri) ?: error("Missing")
                val i =
                    if (share)
                        Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                    else Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                ctx.startActivity(if (share) Intent.createChooser(i, "Share export") else i)
            }
            .onFailure {
                Toast.makeText(ctx, "File or compatible app unavailable", Toast.LENGTH_LONG).show()
            }
    }
    LazyColumn(
        Modifier.widthIn(max = 680.dp).fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
    ) {
        if (jobs.isEmpty())
            item {
                Text("No exports yet", style = MaterialTheme.typography.titleLarge)
                Hint("Choose files in Tools to start an export.")
            }
        listOf(true, false).forEach { active ->
            val group = jobs.filter { it.active == active }
            if (group.isNotEmpty()) item { Section(if (active) "In progress" else "History") }
            items(group, key = { it.id }) { e ->
                Row(
                    Modifier.padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Illustration(e.options.tool.mime.replaceFirstChar { it.uppercase() })
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(e.source.name, style = MaterialTheme.typography.titleMedium)
                        Hint(e.options.tool.title)
                        Text(
                            e.status,
                            color =
                                if (e.status.startsWith("Failed")) MaterialTheme.colorScheme.error
                                else accent,
                        )
                        if (active) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            if (e.status != "Verifying and saving")
                                TextButton({ app.cancel(e) }) { Text("Cancel") }
                        } else {
                            if (e.uri != "") {
                                Hint(
                                    "${size(e.source.size)} → ${size(e.length)} · ${e.length} bytes"
                                )
                                Hint(e.info + "\nDownloads / Media Toolkit")
                            }
                            FlowRow {
                                if (e.uri != "") {
                                    TextButton({ open(e, false) }) { Text("Open") }
                                    TextButton({ open(e, true) }) { Text("Share") }
                                } else
                                    TextButton({
                                        app.enqueue(listOf(Entry(e.source, e.options)))
                                    }) {
                                        Text("Retry")
                                    }
                                TextButton({ reuse(e) }) { Text("Edit settings") }
                            }
                        }
                    }
                }
                HorizontalDivider()
            }
        }
    }
}
