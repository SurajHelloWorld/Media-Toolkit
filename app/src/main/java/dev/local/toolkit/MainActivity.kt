@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package dev.local.toolkit

import android.content.*
import android.os.*
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.*
import androidx.core.content.edit
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*

class MainActivity : ComponentActivity() {
    private val editor by
        viewModels<Editor> {
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>) =
                    Editor(application as Toolkit) as T
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as Toolkit
        setContent {
            var theme by rememberSaveable {
                mutableStateOf(app.prefs.getString("theme", "System")!!)
            }
            val dark = theme == "Dark" || theme == "System" && isSystemInDarkTheme()
            SideEffect {
                val style = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
                enableEdgeToEdge(style, style)
            }
            val colors =
                if (dark)
                    darkColorScheme(
                        primary = Color(0xff86dfca),
                        onPrimary = Color(0xff00382f),
                        background = Color(0xff111414),
                        surface = Color(0xff111414),
                        surfaceContainer = Color(0xff1c2020),
                        secondaryContainer = Color(0xff214b44),
                        onSecondaryContainer = Color(0xffaff4e1),
                        onSurface = Color(0xfff1f4f3),
                        onSurfaceVariant = Color(0xffbac8c4),
                    )
                else
                    lightColorScheme(
                        primary = Color(0xff006b60),
                        onPrimary = Color.White,
                        background = Color(0xfff7f7f4),
                        surface = Color(0xfff7f7f4),
                        surfaceContainer = Color.White,
                        secondaryContainer = Color(0xffcbeee6),
                        onSecondaryContainer = Color(0xff004c43),
                        onSurface = Color(0xff191c1c),
                        onSurfaceVariant = Color(0xff4e5c58),
                    )
            MaterialTheme(colorScheme = colors) {
                ToolkitScreen(app, editor, theme) {
                    theme = it
                    app.prefs.edit { putString("theme", it) }
                }
            }
        }
    }
}

val accent
    @Composable get() = MaterialTheme.colorScheme.primary

@Composable
fun Hint(text: String) =
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

@Composable
fun Section(text: String) =
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = accent,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
    )

@Composable
fun Action(text: String, enabled: Boolean = true, click: () -> Unit) {
    Button(
        click,
        Modifier.fillMaxWidth().heightIn(min = 54.dp),
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
    ) {
        Text(text, fontSize = 16.sp)
    }
}

@Composable
fun Illustration(kind: String) {
    val ink = accent
    Canvas(Modifier.size(48.dp)) {
        val u = size.width / 48f
        fun line(x: Int, y: Int, a: Int, b: Int) =
            drawLine(ink, Offset(x * u, y * u), Offset(a * u, b * u), 2 * u, StrokeCap.Round)
        drawRoundRect(
            ink,
            Offset(2 * u, 7 * u),
            Size(44 * u, 34 * u),
            CornerRadius(6 * u),
            style = Stroke(2 * u),
        )
        when (kind) {
            "Image" -> {
                drawCircle(ink, 3 * u, Offset(33 * u, 17 * u), style = Stroke(2 * u))
                line(3, 34, 15, 21)
                line(15, 21, 26, 32)
                line(26, 32, 32, 26)
                line(32, 26, 44, 37)
            }
            "Audio" ->
                listOf(3, 7, 12, 5, 9, 4, 2).forEachIndexed { i, n ->
                    line(9 + i * 5, 24 - n, 9 + i * 5, 24 + n)
                }
            else -> {
                line(3, 14, 45, 14)
                line(3, 34, 45, 34)
                for (i in 11..39 step 9) {
                    line(i, 7, i, 14)
                    line(i, 34, i, 41)
                }
                line(21, 19, 21, 29)
                line(21, 19, 29, 24)
                line(21, 29, 29, 24)
            }
        }
    }
}

@Composable
fun Link(title: String, desc: String = "", illustration: Boolean = false, action: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = action)
            .heightIn(min = 56.dp)
            .padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (illustration) Illustration(title)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontSize = 18.sp)
            if (desc.isNotBlank()) Hint(desc)
        }
        Text("›", color = accent, fontSize = 28.sp)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
}

@Composable
fun Choices(labels: List<String>, value: String, select: (String) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEach { label ->
            FilterChip(
                value == label,
                { select(label) },
                { Text(label) },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
}

val categories = listOf("Image", "Audio", "Video")
val descriptions =
    listOf(
        "Resize, convert or set a target size",
        "Encode audio or decode to PCM",
        "Compress with H.264 or HEVC",
    )

@Composable
fun ToolkitScreen(app: Toolkit, vm: Editor, theme: String, changeTheme: (String) -> Unit) {
    val d by vm.state.collectAsStateWithLifecycle()
    val jobs by app.entries.collectAsStateWithLifecycle()
    val active = jobs.count { it.active }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(OpenMultipleDocuments()) { vm.load(it) }
    val notifications = rememberLauncherForActivityResult(RequestPermission()) {}
    fun pick(t: Tool? = null) {
        vm.requested = t
        picker.launch(
            if (t == null || t.mime == "image") arrayOf("*/*")
            else arrayOf(t.mime + "/*", "application/ogg", "application/octet-stream")
        )
    }
    val o = d.options
    val reviewing = d.sources.isNotEmpty() || d.message.isNotEmpty() || d.busy
    val root = !settings && !reviewing && category.isEmpty()
    val title =
        when {
            settings -> "Settings"
            o != null -> o.tool.title
            reviewing -> "Selected files"
            category.isNotBlank() -> category
            tab == 1 -> "Jobs"
            else -> "Tools"
        }
    fun back() {
        when {
            settings -> settings = false
            o != null -> vm.reset(Draft(d.sources))
            reviewing -> vm.reset()
            category.isNotBlank() -> category = ""
            else -> tab = 0
        }
    }
    BackHandler(!root || tab == 1) { back() }
    val labels = listOf("Tools", if (active > 0) "Jobs ($active)" else "Jobs")
    val icons = listOf(Icons.Default.Build, Icons.AutoMirrored.Filled.List)
    if (confirm && o != null)
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Save new copies?") },
            text = {
                Text(
                    "Downloads / Media Toolkit\n\n" +
                        if (o.tool == Tool.Repack || o.tool == Tool.Restore)
                            "Preserves the original JPEG bitstream, including any private location metadata."
                        else if (o.image)
                            "Only the primary still is exported. HDR, gain maps, other frames, profiles, auxiliary data and tags may be lost. Output uses standard dynamic range. JPEG and PNG keep supported EXIF by default, including location. Other image outputs can omit those tags."
                        else if (o.copyVideo)
                            "Copies the first H.264 video track. Removes audio, subtitles, tags and additional tracks."
                        else if (o.tool == Tool.Decode)
                            "Decodes the primary audio track to PCM at the original sample rate and channel count. WAV and Wave64 can retain only the tags their containers support. PCM may be larger than the original."
                        else if (!o.video)
                            "The primary audio track is saved. Supported descriptive tags are copied and checked. Artwork and format-specific metadata may be lost. AAC and Vorbis are lossy. PCM precision follows your selection. A lossless container cannot recover discarded detail."
                        else
                            "Re-encoding is lossy. Only the requested primary tracks are saved. Supported container tags are copied and checked. Extra tracks, subtitles and chapters may be removed. Output may be larger."
                )
            },
            confirmButton = {
                TextButton({
                    confirm = false
                    vm.export()
                    category = ""
                    tab = 1
                    if (Build.VERSION.SDK_INT >= 33 && !app.prefs.getBoolean("asked", false)) {
                        app.prefs.edit { putBoolean("asked", true) }
                        notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                }) {
                    Text("Export")
                }
            },
            dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
        )
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val wide = maxWidth >= 760.dp
        Scaffold(
            modifier = Modifier.imePadding(),
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            title,
                            fontSize = 26.sp,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        if (!root)
                            IconButton({ back() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                            }
                    },
                    actions = {
                        if (!settings)
                            IconButton({ settings = true }) {
                                Icon(Icons.Default.Settings, "Settings")
                            }
                    },
                )
            },
            bottomBar = {
                if (root && !wide)
                    NavigationBar {
                        labels.forEachIndexed { i, l ->
                            NavigationBarItem(
                                tab == i,
                                { tab = i },
                                { Icon(icons[i], null) },
                                label = { Text(l) },
                            )
                        }
                    }
                if (!settings && o != null) {
                    Surface(tonalElevation = 1.dp) {
                        Column(
                            Modifier.navigationBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 10.dp)
                        ) {
                            val needs = o.target && d.candidate == null
                            Action(
                                when {
                                    d.busy -> "Preparing preview…"
                                    needs -> "Preview target size"
                                    d.sources.size > 1 -> "Export ${d.sources.size} files"
                                    o.image -> "Export image"
                                    o.video -> "Export video"
                                    else -> "Export audio"
                                },
                                o.valid() && !d.busy && d.sources.all { o.editIssue(it) == null },
                            ) {
                                if (needs) vm.preview() else confirm = true
                            }
                        }
                    }
                }
            },
        ) { padding ->
            Row(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                if (root && wide)
                    NavigationRail {
                        labels.forEachIndexed { i, l ->
                            NavigationRailItem(
                                tab == i,
                                { tab = i },
                                { Icon(icons[i], null) },
                                label = { Text(l) },
                            )
                        }
                    }
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    when {
                        !settings && o != null -> EditorPanel(d, o, vm, wide)
                        root && tab == 1 ->
                            History(app, jobs) { e ->
                                tab = 0
                                vm.reset(Draft(listOf(e.source), e.options))
                            }
                        else ->
                            key(title) {
                                Column(
                                    Modifier.widthIn(max = 640.dp)
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState())
                                        .padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    when {
                                        settings -> {
                                            Section("Appearance")
                                            Choices(
                                                listOf("System", "Light", "Dark"),
                                                theme,
                                                changeTheme,
                                            )
                                            Section("Storage")
                                            Hint(
                                                "Copies are saved in Downloads / Media Toolkit. Clearing history keeps your exports."
                                            )
                                            OutlinedButton({
                                                app.save { items -> items.filter { it.active } }
                                            }) {
                                                Text("Clear history")
                                            }
                                            HardwareSettings(app)
                                            Section("Supported formats")
                                            Hint(
                                                "Still images · JPEG, PNG, JPEG XL, JP2, TIFF and device HEIF. Read WebP and compatible RAW sensor files. HEIC output needs a device encoder. RAW development produces rendered copies."
                                            )
                                            Hint(
                                                "Audio · WAV, Wave64, FLAC, Ogg Vorbis and M4A. Decode to WAV or Wave64 PCM. Video compression uses H.264 or HEVC in MP4 when supported."
                                            )
                                            Section("Privacy")
                                            Hint(
                                                "Processing stays on this device. No account or Internet access. Choose local files for offline use."
                                            )
                                        }
                                        d.busy -> {
                                            LinearProgressIndicator(Modifier.fillMaxWidth())
                                            Text("Reading files…")
                                        }
                                        reviewing || category.isNotEmpty() -> {
                                            if (d.message.isNotEmpty())
                                                Text(
                                                    d.message,
                                                    color = MaterialTheme.colorScheme.error,
                                                )
                                            if (reviewing) {
                                                Files(d, vm)
                                                if (d.sources.isEmpty())
                                                    Action("Choose files") { pick() }
                                            }
                                            val groups =
                                                d.sources
                                                    .map { it.mime.substringBefore('/') }
                                                    .distinct()
                                            if (groups.size > 1)
                                                Text(
                                                    "Mixed selection. Remove files until one media type remains. No files will be skipped."
                                                )
                                            else if (!reviewing || groups.isNotEmpty()) {
                                                Section("Choose an action")
                                                Tool.entries
                                                    .filter { it.availableForNewJobs }
                                                    .filter {
                                                        (it != Tool.Repack ||
                                                            d.sources.all { f ->
                                                                f.mime == "image/jpeg"
                                                            }) &&
                                                            (it != Tool.Restore ||
                                                                d.sources.all { f ->
                                                                    f.mime == "image/jxl"
                                                                }) &&
                                                            it.mime ==
                                                                (groups.firstOrNull()
                                                                    ?: category.lowercase())
                                                    }
                                                    .forEach { tool ->
                                                        Link(
                                                            tool.title,
                                                            when (tool) {
                                                                Tool.Target ->
                                                                    "Exact bytes or an upload limit"
                                                                Tool.Quality ->
                                                                    "Choose image format and quality"
                                                                Tool.Audio ->
                                                                    "AAC, FLAC or Ogg Vorbis"
                                                                Tool.Decode ->
                                                                    "Uncompressed WAV or Wave64"
                                                                Tool.Video -> "MP4 · H.264 or HEVC"
                                                                else -> ""
                                                            },
                                                        ) {
                                                            if (reviewing) vm.choose(tool)
                                                            else pick(tool)
                                                        }
                                                    }
                                            }
                                        }
                                        else -> {
                                            Action("Choose files") { pick() }
                                            Spacer(Modifier.height(8.dp))
                                            categories.forEachIndexed { i, c ->
                                                Link(c, descriptions[i], true) { category = c }
                                            }
                                            jobs
                                                .firstOrNull { it.active }
                                                ?.let {
                                                    Link(
                                                        "Continue",
                                                        it.source.name + " · " + it.status,
                                                    ) {
                                                        tab = 1
                                                    }
                                                }
                                        }
                                    }
                                }
                            }
                    }
                }
            }
        }
    }
}
