@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package dev.local.toolkit

import android.content.*
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.*
import android.widget.Toast
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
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
import androidx.core.net.toUri
import androidx.lifecycle.*
import kotlin.math.roundToInt
import kotlinx.coroutines.*

@Composable
fun Files(d: Draft, vm: Editor) {
    var expand by rememberSaveable { mutableStateOf(false) }
    if (d.sources.size > 1)
        TextButton({ expand = !expand }) {
            Text("${d.sources.size} files · " + if (expand) "Collapse" else "Review")
        }
    if (expand || d.sources.size == 1)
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
fun Preview(s: Source, c: Candidate?, o: Options) {
    val ctx = LocalContext.current

    val original by
        produceState<android.graphics.Bitmap?>(null, s, o.ev, o.autoWB, o.fastRaw, o.highlights) {
            value = null
            value =
                withContext(Dispatchers.IO) {
                    runCatching { ctx.decode(s, preview = true, o = o) }
                        .onFailure { if (it is CancellationException) throw it }
                        .getOrNull()
                }
        }
    val candidate by
        produceState<android.graphics.Bitmap?>(null, c, o.ext) {
            value = null
            if (c != null)
                value =
                    withContext(Dispatchers.IO) {
                        runCatching {
                                val file = c.file
                                when (o.ext) {
                                    "jxl" -> {
                                        require(
                                            file.length() in
                                                1..minOf(
                                                        32_000_000,
                                                        Runtime.getRuntime().maxMemory() / 8,
                                                    )
                                        )
                                        com.awxkee.jxlcoder.JxlCoder.decodeSampled(
                                            file.readBytes(),
                                            900,
                                            900,
                                        )
                                    }
                                    "jp2",
                                    "tif" ->
                                        ctx.specialBitmap(
                                            s.copy(
                                                uri = Uri.fromFile(file).toString(),
                                                name = "candidate." + o.ext,
                                                size = file.length(),
                                                mime = o.outputMime,
                                                w = o.imageDimensions(s).width,
                                                h = o.imageDimensions(s).height,
                                            ),
                                            o,
                                            true,
                                        )
                                    else -> {
                                        val bounds =
                                            BitmapFactory.Options().apply {
                                                inJustDecodeBounds = true
                                            }
                                        BitmapFactory.decodeFile(file.path, bounds)
                                        val options =
                                            BitmapFactory.Options().apply {
                                                inSampleSize =
                                                    maxOf(
                                                        1,
                                                        maxOf(bounds.outWidth, bounds.outHeight) /
                                                            900,
                                                    )
                                            }
                                        BitmapFactory.decodeFile(file.path, options)
                                    }
                                }
                            }
                            .onFailure { if (it is CancellationException) throw it }
                            .getOrNull()
                    }
        }
    Compare(original, candidate, s)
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
    LaunchedEffect(o, s) {
        if (
            o.target &&
                o.valid() &&
                d.candidate == null &&
                !d.busy &&
                d.message.isEmpty() &&
                !s.special &&
                s.w.toLong() * s.h <= 12_000_000 &&
                o.format in listOf("JPEG", "PNG")
        ) {
            delay(650)
            val now = vm.state.value
            if (
                now.options == o &&
                    now.sources.firstOrNull() == s &&
                    now.candidate == null &&
                    !now.busy &&
                    now.message.isBlank()
            )
                vm.preview()
        }
    }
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
        Preview(s, d.candidate, o)
        if (d.sources.size > 1) Files(d, vm)
        Row(
            Modifier.fillMaxWidth()
                .clip(panel)
                .background(MaterialTheme.colorScheme.surface)
                .padding(15.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Original · " + s.mime.substringAfter('/').uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                )
                Hint(s.details.ifBlank { "${s.w} × ${s.h}" })
                Hint(size(s.size))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    "Output · " + o.format,
                    style = MaterialTheme.typography.labelLarge,
                    color = accent,
                )
                if (o.valid() && !(o.target && o.allowResize)) {
                    val dim = o.imageDimensions(s)
                    Hint("${dim.width} × ${dim.height}")
                }
                Hint(
                    d.candidate?.let { size(it.file.length()) }
                        ?: when {
                            o.target -> "Awaiting result"
                            o.tool == Tool.Repack || o.tool == Tool.Restore -> "Measured on export"
                            else -> "Preview to measure"
                        }
                )
            }
        }
    }
    val addPhotos =
        rememberLauncherForActivityResult(OpenMultipleDocuments()) { vm.load(it, append = true) }
    val inspector: @Composable () -> Unit = {
        if (o.tool == Tool.Repack || o.tool == Tool.Restore) {
            Text(
                if (o.tool == Tool.Repack) "JPEG → reversible JPEG XL"
                else "JPEG XL → original JPEG"
            )
            Hint(
                if (o.tool == Tool.Repack)
                    "Every export is reconstructed and compared byte for byte."
                else "Requires a JPEG XL containing reconstruction data."
            )
        } else {
            Choices(listOf("Normal", "Advanced"), if (advanced) "Advanced" else "Normal") {
                advanced = it == "Advanced"
            }
            if (o.tool != Tool.Resize)
                Choices(
                    listOf("Quality", "Target size"),
                    if (o.target) "Target size" else "Quality",
                ) {
                    vm.edit(o.copy(tool = if (it == "Quality") Tool.Quality else Tool.Target))
                }
            if (o.target) TargetCard(s, o, vm, d.candidate)
            if (o.tool == Tool.Quality || o.target) {
                OutlinedButton(
                    { addPhotos.launch(arrayOf("image/*", "application/octet-stream")) },
                    enabled = !d.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.Add, null)
                    Text("Add photos · ${d.sources.size} selected")
                }
            }
            Section(
                if (d.sources.size > 1) "Output for all ${d.sources.size} photos"
                else "Output format"
            )
            Choices(remember(d.sources) { d.sources.outputFormats() }, o.format) {
                vm.edit(o.copy(format = it))
            }
            if (o.format == "JPEG" && d.sources.any { it.alpha })
                Hint("JPEG replaces transparency with white. Choose PNG to keep it.")
            if (d.sources.size > 1)
                Hint(
                    "Preview shows the first photo. Each photo is exported separately as ${o.format}."
                )
            if (d.sources.any { it.raw }) {
                Section("RAW development")
                Choices(listOf("Camera WB", "Auto WB"), if (o.autoWB) "Auto WB" else "Camera WB") {
                    vm.edit(o.copy(autoWB = it == "Auto WB"))
                }
                Text("Exposure · ${o.ev} EV")
                ValueSlider(
                    o.ev.toFloat(),
                    { vm.edit(o.copy(ev = it.toInt())) },
                    valueRange = -3f..3f,
                    steps = 5,
                )
                if (advanced) {
                    Choices(listOf("AHD", "Linear"), if (o.fastRaw) "Linear" else "AHD") {
                        vm.edit(o.copy(fastRaw = it == "Linear"))
                    }
                    CheckLine("Blend highlights", o.highlights) { vm.edit(o.copy(highlights = it)) }
                }
                TextButton({
                    vm.edit(o.copy(ev = 0, autoWB = false, fastRaw = false, highlights = false))
                }) {
                    Text("Reset development")
                }
                Hint("Half-size sensor preview. Choose PNG 16 or TIFF 16 for full precision.")
            }
            if (o.target && o.format in listOf("JPEG", "PNG", "HEIC", "JPEG XL")) {
                CheckLine("Allow resizing", o.allowResize) { vm.edit(o.copy(allowResize = it)) }
                if (o.allowResize && o.format in listOf("JPEG", "PNG"))
                    Hint(
                        if (o.format == "JPEG")
                            "Compares detail and color at different sizes to find a close match."
                        else
                            "Keeps the largest tested dimensions that fit. PNG uses lossless encoding."
                    )
                else if (o.allowResize)
                    Hint(
                        "Try original size, then " +
                            listOf(90, 75, 50).joinToString { "${maxOf(1,s.w*it/100)} px" } +
                            " wide for the first image."
                    )
            }
            if (o.tool == Tool.Resize) {
                Choices(listOf("Pixels", "Percent"), if (o.resizePercent) "Percent" else "Pixels") {
                    vm.edit(
                        o.copy(
                            resizePercent = it == "Percent",
                            width = if (it == "Percent") "100" else s.w.toString(),
                        )
                    )
                }
                NumberField(if (o.resizePercent) "Scale percent" else "Width in pixels", o.width) {
                    vm.edit(o.copy(width = it))
                }
                if (o.valid() && d.sources.any { o.imageWidth(it) > it.w }) {
                    Text("Enlarging can soften details.", color = MaterialTheme.colorScheme.error)
                }
            }
            if (!o.target || o.effectiveCrop != 100 || o.flip || o.rotation != 0) {
                RotationField(o.rotation) { vm.edit(o.copy(rotation = it)) }
                CheckLine("Mirror horizontally", o.flip) { vm.edit(o.copy(flip = it)) }
                AnimatedVisibility(
                    advanced,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Column {
                        Text("Center crop · keep ${o.effectiveCrop}% of each side")
                        ValueSlider(
                            o.effectiveCrop.toFloat(),
                            { vm.edit(o.copy(cropPercent = it.roundToInt())) },
                            25f..100f,
                            74,
                        )
                    }
                }
                if (o.valid()) {
                    val dimensions = o.imageDimensions(s)
                    Hint("First image output · ${dimensions.width} × ${dimensions.height}")
                }
                if (!o.target)
                    OutlinedButton(
                        onClick = vm::preview,
                        enabled = o.valid() && !d.busy && d.sources.all { o.editIssue(it) == null },
                    ) {
                        Text("Preview edit")
                    }
            }
            if (o.format == "JPEG XL") {
                CheckLine("Lossless pixel encoding", o.lossless) { vm.edit(o.copy(lossless = it)) }
                if (advanced) {
                    Text("Encoder effort · ${o.effort}")
                    ValueSlider(
                        o.effort.toFloat(),
                        { vm.edit(o.copy(effort = it.toInt())) },
                        valueRange = 1f..9f,
                        steps = 7,
                    )
                }
            }
            if (o.format == "HEIC") Hint("Requires a compatible device HEIC encoder.")
            if (o.format == "JP2") Hint("Reversible JPEG 2000 transform · 8-bit RGB input")
            if (
                o.format in listOf("JPEG", "HEIC", "JPEG XL") &&
                    !(o.format == "JPEG XL" && o.lossless) &&
                    (!o.target || advanced)
            ) {
                val q = if (o.target) o.minQuality else o.quality
                Text((if (o.target) "Minimum quality" else "Quality") + " · $q")
                ValueSlider(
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
            if (o.format in listOf("JPEG", "PNG") && (advanced || o.stripTags)) {
                CheckLine("Remove source EXIF, including location", o.stripTags) {
                    vm.edit(o.copy(stripTags = it))
                }
            }
            Hint(
                if (o.format in listOf("JPEG", "PNG"))
                    if (o.stripTags) "Source EXIF will be removed, including location."
                    else
                        "Keeps supported EXIF tags by default. Orientation and dimensions follow the export."
                else
                    "This encoder cannot copy source EXIF. Choose JPEG or PNG to keep supported tags."
            )
            if (d.sources.size > 1 && o.target)
                Hint("The size limit applies to each photo, not the entire batch.")
            if (d.busy) Processing("Preparing preview")
            d.candidate?.let {
                Section("Verified candidate · ${it.file.length()} bytes")
                Hint(it.info)
            }
            if (d.message.isNotBlank()) {
                Text(d.message, color = MaterialTheme.colorScheme.error)
                if (o.target && !o.allowResize && o.format in listOf("JPEG", "PNG"))
                    TextButton({ vm.edit(o.copy(allowResize = true)) }) { Text("Fit by resizing") }
                else if (o.target && o.exact && d.message.contains("At most"))
                    TextButton({ vm.edit(o.copy(exact = false)) }) { Text("Use At most") }
            }
        }
        d.sources
            .firstNotNullOfOrNull { source -> o.editIssue(source)?.let { "${source.name} · $it" } }
            ?.let { Text(it, color = MaterialTheme.colorScheme.error) }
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
fun History(app: Toolkit, jobs: List<Entry>, another: () -> Unit, reuse: (Entry) -> Unit) {
    val ctx = LocalContext.current
    fun open(e: Entry, share: Boolean) {
        val uri = e.uri.toUri()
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
    var query by rememberSaveable { mutableStateOf("") }
    val groups =
        jobs
            .filter {
                it.source.name.contains(query, true) || it.options.tool.title.contains(query, true)
            }
            .groupBy {
                when {
                    it.active && it.status == "Queued" -> "Queued"
                    it.active -> "Processing"
                    it.uri.isNotEmpty() -> "Completed"
                    it.status == "Canceled" -> "Canceled"
                    else -> "Needs attention"
                }
            }
    LazyColumn(
        Modifier.widthIn(max = 680.dp).fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
    ) {
        if (jobs.isEmpty())
            item {
                Column(
                    Modifier.fillMaxWidth().padding(top = 58.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Landscape(Modifier.size(122.dp, 92.dp).clip(panel))
                    Text("No exports yet", style = MaterialTheme.typography.titleLarge)
                    Hint("Your photo exports will appear here.")
                    OutlinedButton(another) { Text("Choose photos") }
                }
            }
        else
            item {
                if (jobs.size > 4 || query.isNotBlank())
                    OutlinedTextField(
                        query,
                        { query = it },
                        Modifier.fillMaxWidth(),
                        label = { Text("Find a photo or tool") },
                        singleLine = true,
                    )
                if (groups.isEmpty()) Hint("No matching jobs.")
            }
        for (name in listOf("Processing", "Queued", "Needs attention", "Completed", "Canceled")) {
            val group = groups[name] ?: continue
            item(key = name) { Section("$name · ${group.size}") }
            items(group, key = { it.id }) { e ->
                var expanded by rememberSaveable(e.id) { mutableStateOf(false) }
                val photo by
                    produceState<android.graphics.Bitmap?>(null, e.uri, e.id) {
                        val uri = e.uri.ifEmpty { e.source.uri }
                        value =
                            withContext(Dispatchers.IO) {
                                runCatching {
                                        ctx.contentResolver.loadThumbnail(
                                            uri.toUri(),
                                            android.util.Size(160, 160),
                                            null,
                                        )
                                    }
                                    .getOrNull()
                            }
                    }
                Column(
                    (if (LocalMotion.current) Modifier.animateItem() else Modifier)
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val thumb = photo
                        if (thumb != null)
                            Image(
                                thumb.asImageBitmap(),
                                null,
                                Modifier.size(54.dp).clip(RoundedCornerShape(14.dp)),
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            )
                        else ToolIcon(e.options.tool)
                        Column(Modifier.weight(1f)) {
                            Text(
                                e.source.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = if (expanded) Int.MAX_VALUE else 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                            Hint(
                                e.options.tool.title +
                                    " · " +
                                    e.source.mime.substringAfter('/').uppercase() +
                                    " → " +
                                    e.options.format
                            )
                        }
                        if (e.uri.isNotEmpty()) DoneMark()
                    }
                    if (e.active) {
                        if (e.started > 0) {
                            val seconds by
                                produceState(0L, e.started) {
                                    while (true) {
                                        value = (SystemClock.elapsedRealtime() - e.started) / 1000
                                        delay(1000)
                                    }
                                }
                            Processing(e.status + " · " + seconds + " s")
                        } else Hint("Waiting in queue")
                        if (e.status != "Verifying and saving")
                            TextButton({ app.cancel(e) }) { Text("Cancel") }
                    } else {
                        if (e.uri.isNotEmpty()) {
                            SizeMeter(e.source.size, e.length, true)
                            Hint(
                                "${size(e.source.size)} → ${size(e.length)}" +
                                    if (e.elapsed > 0) " · ${e.elapsed} ms" else ""
                            )
                        } else
                            Text(
                                e.status,
                                color =
                                    if (e.status == "Canceled") accent
                                    else MaterialTheme.colorScheme.error,
                            )
                        FlowRow {
                            if (e.uri.isNotEmpty()) {
                                TextButton({ open(e, false) }) { Text("Open") }
                                TextButton({ open(e, true) }) { Text("Share") }
                            } else
                                TextButton({ app.enqueue(listOf(Entry(e.source, e.options))) }) {
                                    Text("Retry")
                                }
                            TextButton({ reuse(e) }) { Text("Edit settings") }
                            TextButton({ expanded = !expanded }) {
                                Text(if (expanded) "Less" else "Details")
                            }
                        }
                        AnimatedVisibility(expanded) {
                            Column {
                                Hint("Original · ${e.source.details}")
                                if (e.uri.isNotEmpty()) {
                                    Hint("${e.length} bytes · Downloads / Media Toolkit")
                                    Text(e.info, style = MaterialTheme.typography.bodySmall)
                                    TextButton({
                                        runCatching {
                                                ctx.startActivity(
                                                    Intent(
                                                        android.app.DownloadManager
                                                            .ACTION_VIEW_DOWNLOADS
                                                    )
                                                )
                                            }
                                            .onFailure {
                                                Toast.makeText(
                                                        ctx,
                                                        "Open Downloads in your Files app",
                                                        Toast.LENGTH_LONG,
                                                    )
                                                    .show()
                                            }
                                    }) {
                                        Text("Open Downloads")
                                    }
                                }
                            }
                        }
                    }
                }
                HorizontalDivider()
            }
        }
        if (jobs.isNotEmpty()) item { TextButton(another) { Text("Process another photo") } }
    }
}

@Composable
fun DoneMark() {
    val color = success
    val progress = remember { Animatable(0f) }
    val enabled = LocalMotion.current
    LaunchedEffect(enabled) {
        if (enabled) progress.animateTo(1f, tween(440)) else progress.snapTo(1f)
    }
    Canvas(Modifier.size(30.dp)) {
        drawCircle(color.copy(alpha = .13f))
        val t = progress.value
        val a = Offset(size.width * .24f, size.height * .5f)
        val b = Offset(size.width * .44f, size.height * .68f)
        val c = Offset(size.width * .77f, size.height * .32f)
        drawLine(color, a, a + (b - a) * (t * 3).coerceAtMost(1f), 2.dp.toPx(), StrokeCap.Round)
        if (t > 1f / 3)
            drawLine(color, b, b + (c - b) * ((t * 3 - 1) / 2), 2.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
fun CheckLine(label: String, selected: Boolean, update: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 52.dp)
            .toggleable(
                selected,
                role = androidx.compose.ui.semantics.Role.Switch,
                onValueChange = update,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Switch(selected, null)
    }
}

@Composable
private fun ValueSlider(
    value: Float,
    change: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
) {
    val state = remember(valueRange, steps) { SliderState(value, steps, valueRange) }
    state.value = value
    Slider(state, change)
}

@Composable
private fun RotationField(value: Int, change: (Int) -> Unit) {
    Section("Rotate clockwise")
    Choices(listOf("0°", "90°", "180°", "270°"), "$value°") { change(it.removeSuffix("°").toInt()) }
}
