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
fun Preview(s: Source, c: Candidate?, o: Options) {
    val ctx = LocalContext.current
    var zoom by rememberSaveable { mutableStateOf(false) }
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
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable { zoom = !zoom }
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf("Original" to original, "Candidate" to candidate)
            .filter { it.second != null }
            .forEach { (label, image) ->
                val img = requireNotNull(image)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        img.asImageBitmap(),
                        label,
                        Modifier.fillMaxWidth().height(if (zoom) 380.dp else 180.dp),
                        contentScale =
                            if (zoom) androidx.compose.ui.layout.ContentScale.Crop
                            else androidx.compose.ui.layout.ContentScale.Fit,
                    )
                    Hint(label)
                }
            }
        if (original == null && candidate == null)
            Hint("Image preview unavailable while loading or decoding.")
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
        Preview(s, d.candidate, o)
        Files(d, vm)
    }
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
            if (o.tool != Tool.Resize)
                Choices(
                    listOf("Quality", "Target size"),
                    if (o.target) "Target size" else "Quality",
                ) {
                    vm.edit(o.copy(tool = if (it == "Quality") Tool.Quality else Tool.Target))
                }
            if (o.target) {
                NumberField("Target (${o.unit})", o.amount, true) { vm.edit(o.copy(amount = it)) }
                Choices(listOf("KB", "MB", "B"), o.unit) { vm.edit(o.copy(unit = it)) }
                Hint(o.bytes?.let { "$it bytes" } ?: "Enter 1–50,000,000 whole bytes.")
                FlowRow {
                    listOf(10, 20, 30, 50, 100, 200, 500, 1000).forEach { kb ->
                        TextButton({ vm.edit(o.copy(amount = "$kb", unit = "KB")) }) {
                            Text(if (kb == 1000) "1 MB" else "$kb KB")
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
            if (o.target && o.format in listOf("JPEG", "PNG", "HEIC", "JPEG XL")) {
                CheckLine("Allow resizing", o.allowResize) { vm.edit(o.copy(allowResize = it)) }
                if (o.allowResize)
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
                if (advanced) {
                    Text("Center crop · keep ${o.effectiveCrop}% of each side")
                    ValueSlider(
                        o.effectiveCrop.toFloat(),
                        { vm.edit(o.copy(cropPercent = it.roundToInt())) },
                        25f..100f,
                        74,
                    )
                }
                if (o.valid()) {
                    val dimensions = o.imageDimensions(s)
                    Hint("First image output · ${dimensions.width} × ${dimensions.height}")
                }
                if (!o.target) OutlinedButton(
                    onClick = vm::preview,
                    enabled = o.valid() && !d.busy && d.sources.all { o.editIssue(it) == null },
                ) {
                    Text("Preview edit")
                }
            }
            Section("Output format")
            Choices(
                buildList {
                    if (d.sources.none { it.alpha }) add("JPEG")
                    add("PNG")
                    add("JPEG XL")
                    if (d.sources.none { it.alpha }) {
                        add("HEIC")
                        if (
                            d.sources.all {
                                it.special ||
                                    it.mime in listOf("image/jpeg", "image/png", "image/webp")
                            }
                        )
                            add("JP2")
                    }
                    if (d.sources.all { it.special }) {
                        add("TIFF 16")
                        add("PNG 16")
                    }
                },
                o.format,
            ) {
                vm.edit(o.copy(format = it, allowResize = false))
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
            if (o.format in listOf("JPEG", "PNG") && advanced) {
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
                Hint("Preview shows the first file. Each remaining file is checked independently.")
            if (d.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            d.candidate?.let {
                Section("Verified candidate · ${it.file.length()} bytes")
                Hint(it.info)
            }
            if (d.message.isNotBlank()) {
                Text(d.message, color = MaterialTheme.colorScheme.error)
                if (o.target && o.exact)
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
fun History(app: Toolkit, jobs: List<Entry>, reuse: (Entry) -> Unit) {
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
    LazyColumn(
        Modifier.widthIn(max = 680.dp).fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
    ) {
        if (jobs.isEmpty())
            item {
                Text("No exports yet", style = MaterialTheme.typography.titleLarge)
                Hint("Choose photos to start an export.")
            }
        listOf(true, false).forEach { active ->
            val group = jobs.filter { it.active == active }
            if (group.isNotEmpty()) item { Section(if (active) "In progress" else "History") }
            items(group, key = { it.id }) { e ->
                Row(
                    Modifier.padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Illustration()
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

@Composable
fun CheckLine(label: String, selected: Boolean, update: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(selected, update)
        Text(label)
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
