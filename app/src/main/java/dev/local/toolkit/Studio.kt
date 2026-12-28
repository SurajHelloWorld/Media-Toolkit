package dev.local.toolkit

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.content.edit

val LocalMotion = staticCompositionLocalOf { true }
val LocalTactile = staticCompositionLocalOf { true }
val panel = RoundedCornerShape(24.dp)
val ink
    get() = Color(0xff34317e)
val success
    @Composable
    get() =
        if (MaterialTheme.colorScheme.surface.luminance() < .5) Color(0xff86e5b4)
        else Color(0xff116642)

@Composable
fun feedback(): () -> Unit {
    val h = LocalHapticFeedback.current
    val enabled = LocalTactile.current
    return { if (enabled) h.performHapticFeedback(HapticFeedbackType.LongPress) }
}

@Composable
fun studioColors(dark: Boolean, black: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    @Composable
    fun shade(a: Long, b: Long): Color =
        animateColorAsState(Color(if (dark) b else a), tween(if (LocalMotion.current) 300 else 0))
            .value
    val bg = shade(0xfff4f5fa, if (black) 0xff000000 else 0xff101116)
    val surface = shade(0xffffffff, 0xff1c1d25)
    val primary = shade(0xff5047be, 0xffbab6ff)
    val text = shade(0xff191a2c, 0xfff4f3ff)
    val tint = shade(0xffeae9ff, 0xff343152)
    val muted = shade(0xff5c6073, 0xffbabccd)
    return base.copy(
        primary = primary,
        onPrimary = shade(0xffffffff, 0xff201e52),
        primaryContainer = tint,
        onPrimaryContainer = primary,
        secondary = primary,
        secondaryContainer = tint,
        onSecondaryContainer = primary,
        background = bg,
        onBackground = text,
        surface = surface,
        onSurface = text,
        surfaceContainer = surface,
        surfaceContainerLow = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = shade(0xffe6e7f0, 0xff2c2d39),
        surfaceVariant = bg,
        onSurfaceVariant = muted,
        outlineVariant = shade(0xffe4e5ee, 0xff353644),
        outline = muted,
    )
}

@Composable
fun Mark() {
    Canvas(Modifier.size(32.dp)) {
        val r = size.minDimension / 2
        repeat(6) { i ->
            rotate(i * 60f) {
                drawRoundRect(
                    Color(0xff7064ea),
                    Offset(r * .9f, 0f),
                    Size(.45f * r, .94f * r),
                    CornerRadius(.23f * r),
                )
            }
        }
    }
}

@Composable
fun Landscape(modifier: Modifier, press: Float = 0f) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val r = minOf(w, h)
        fun hill(color: Long, vararg pts: Float) {
            val p =
                Path().apply {
                    moveTo(0f, h)
                    for (i in pts.indices step 2) lineTo(pts[i] * w, pts[i + 1] * h)
                    lineTo(w, h)
                    close()
                }
            drawPath(p, Color(color))
        }
        drawRect(
            Brush.verticalGradient(listOf(Color(0xff989bfa), Color(0xffffc6a0), Color(0xffffecce)))
        )
        val sun = Offset(.72f * w, h * (.37f - .05f * press))
        drawCircle(Color(0x26fff4cb), r * .31f, sun)
        drawCircle(Color(0xffffedbf), r * .212f, sun)
        hill(
            0xff9486d6,
            0f,
            .55f,
            .25f,
            .36f,
            .42f,
            .6f,
            .58f,
            .43f,
            .63f,
            .46f,
            .72f,
            .35f,
            .81f,
            .45f,
            1f,
            .28f,
        )
        hill(
            0xff665dd0,
            0f,
            .65f,
            .25f,
            .5f,
            .48f,
            .69f,
            .66f,
            .55f,
            .76f,
            .62f,
            .94f,
            .45f,
            1f,
            .49f,
        )
        hill(0xff4441ae, 0f, .43f, .12f, .35f, .36f, .57f, .49f, .61f, .7f, .8f, 1f, .56f)
        hill(0xff26286d, 0f, .6f, .22f, .66f, .44f, .82f, .63f, .86f, .81f, .75f, 1f, .62f)
        for (i in 0..42) {
            val x = i / 42f
            val y = if (x < .52f) .61f + x * .57f else 1.29f - .64f * x
            val a = (.035f + ((i * 17) % 9) * .009f) * h
            val p =
                Path().apply {
                    moveTo(x * w - a * .26f, y * h + a * .3f)
                    lineTo(x * w, y * h - a)
                    lineTo(x * w + a * .26f, y * h + a * .3f)
                    close()
                }
            drawPath(p, Color(0xff26286d))
        }
        for (i in 0..2) {
            val x = w * (.32f + i * .078f)
            val y = h * (if (i == 1) .19f else .24f)
            drawLine(ink, Offset(x - r * .04f, y), Offset(x, y + r * .022f), r * .012f)
            drawLine(ink, Offset(x, y + r * .022f), Offset(x + r * .035f, y - r * .01f), r * .012f)
        }
    }
}

@Composable
fun PhotoHero(pick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val down by touch.collectIsPressedAsState()
    val pulse by animateFloatAsState(if (down && LocalMotion.current) 1f else 0f, tween(110))
    val tick = feedback()
    val large = LocalDensity.current.fontScale > 1.3f
    Surface(
        onClick = {
            tick()
            pick()
        },
        modifier =
            Modifier.fillMaxWidth().graphicsLayer {
                scaleX = 1 - pulse * .025f
                scaleY = scaleX
            },
        shape = panel,
        color = ink,
        interactionSource = touch,
    ) {
        Row(
            Modifier.background(Brush.linearGradient(listOf(Color(0xff393590), Color(0xff635ad7))))
                .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Choose photos",
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    fontSize = 21.sp,
                    letterSpacing = (-.5).sp,
                    lineHeight = 26.sp,
                )
                Text(
                    "One image or a batch",
                    color = Color(0xffe1e0ff),
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.background(Color.White, CircleShape)
                        .padding(horizontal = 15.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp), tint = ink)
                    Text("Select", color = ink, style = MaterialTheme.typography.labelLarge)
                }
            }
            if (!large)
                Box(
                    Modifier.widthIn(max = 380.dp).fillMaxWidth(.36f).aspectRatio(1.12f),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.fillMaxSize(.94f)
                            .rotate(-13f - pulse * 4)
                            .background(Color(0xffb5affd), RoundedCornerShape(12.dp))
                    )
                    Landscape(
                        Modifier.fillMaxSize(.95f)
                            .rotate(9f + pulse * 3)
                            .shadow(5.dp, RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(9.dp)),
                        pulse,
                    )
                }
        }
    }
}

@Composable
fun ToolIcon(tool: Tool) {
    val color = accent
    Canvas(
        Modifier.size(44.dp)
            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(14.dp))
            .padding(9.dp)
    ) {
        val u = size.width / 24f
        fun line(a: Int, b: Int, c: Int, d: Int) =
            drawLine(color, Offset(a * u, b * u), Offset(c * u, d * u), 1.75f * u, StrokeCap.Round)
        val stroke = Stroke(1.7f * u, cap = StrokeCap.Round)
        when (tool) {
            Tool.Target -> {
                drawCircle(color, 10 * u, style = stroke)
                drawCircle(color, 5.5f * u, style = stroke)
                drawCircle(color, 1.7f * u)
            }
            Tool.Resize -> {
                repeat(2) {
                    rotate(it * 180f) {
                        line(4, 10, 4, 4)
                        line(4, 4, 10, 4)
                        line(4, 4, 10, 10)
                    }
                }
            }
            Tool.Quality -> {
                for (i in 0..2) {
                    val y = 5 + i * 7
                    val x = if (i == 1) 16 else 8
                    line(3, y, x - 3, y)
                    line(x + 3, y, 21, y)
                    drawCircle(color, 2.5f * u, Offset(x * u, y * u), style = stroke)
                }
            }
            Tool.Repack -> {
                line(2, 8, 12, 3)
                line(12, 3, 22, 8)
                line(22, 8, 12, 13)
                line(12, 13, 2, 8)
                for (y in listOf(12, 16)) {
                    line(2, y, 12, y + 5)
                    line(12, y + 5, 22, y)
                }
            }
            Tool.Restore -> {
                drawArc(
                    color,
                    -145f,
                    287f,
                    false,
                    Offset(3 * u, 3 * u),
                    Size(18 * u, 18 * u),
                    style = stroke,
                )
                line(4, 2, 4, 8)
                line(4, 8, 10, 8)
                line(12, 8, 12, 13)
                line(12, 13, 16, 15)
            }
        }
    }
}

@Composable
fun ToolList(files: List<Source>, choose: (Tool) -> Unit) {
    val tools =
        listOf(Tool.Quality, Tool.Target, Tool.Resize, Tool.Repack, Tool.Restore).filter { t ->
            files.all(t::acceptsSource)
        }
    Column(Modifier.fillMaxWidth().clip(panel).background(MaterialTheme.colorScheme.surface)) {
        tools.forEachIndexed { i, t ->
            Row(
                Modifier.fillMaxWidth()
                    .clickable { choose(t) }
                    .padding(horizontal = 15.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ToolIcon(t)
                Column(Modifier.weight(1f)) {
                    Text(
                        t.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        t.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text("›", fontSize = 25.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (i < tools.lastIndex) HorizontalDivider(Modifier.padding(start = 71.dp))
        }
    }
}

@Composable
fun Segments(labels: List<String>, value: String, choose: (String) -> Unit) {
    val tick = feedback()
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(4.dp)
    ) {
        val step = maxWidth / labels.size
        val x by
            animateDpAsState(
                step * labels.indexOf(value).coerceAtLeast(0),
                if (LocalMotion.current) spring(dampingRatio = .89f, stiffness = 480f) else snap(),
            )
        Box(Modifier.matchParentSize().offset { x.roundToPx().let { IntOffset(it, 0) } }) {
            Box(
                Modifier.width(step)
                    .fillMaxHeight()
                    .shadow(1.dp, RoundedCornerShape(15.dp))
                    .background(MaterialTheme.colorScheme.surface)
            )
        }
        Row(Modifier.selectableGroup()) {
            labels.forEach { name ->
                Box(
                    Modifier.weight(1f)
                        .heightIn(min = 48.dp)
                        .selectable(value == name, role = Role.Tab) {
                            if (value != name) {
                                tick()
                                choose(name)
                            }
                        }
                        .padding(4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        name,
                        style = MaterialTheme.typography.labelLarge,
                        color =
                            if (value == name) accent
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
fun Dock(tab: Int, labels: List<String>, select: (Int) -> Unit) {
    Surface(
        Modifier.navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 10.dp)
            .fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        shadowElevation = 5.dp,
        color = MaterialTheme.colorScheme.surface.copy(alpha = .96f),
    ) {
        Row(Modifier.padding(6.dp).selectableGroup()) {
            labels.forEachIndexed { i, label ->
                val bg by
                    animateColorAsState(
                        if (i == tab) MaterialTheme.colorScheme.primaryContainer
                        else Color.Transparent,
                        tween(if (LocalMotion.current) 210 else 0),
                    )
                Row(
                    Modifier.weight(1f)
                        .clip(CircleShape)
                        .background(bg)
                        .heightIn(min = 48.dp)
                        .selectable(tab == i, role = Role.Tab) { select(i) }
                        .padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    if (i == 0) Illustration(24.dp) else Icon(Icons.AutoMirrored.Filled.List, null)
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (i == tab) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun StartTransition(route: String, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val enabled = LocalMotion.current
    val progress = remember(route) { Animatable(if (enabled) 0f else 1f) }
    LaunchedEffect(route, enabled) {
        if (enabled) progress.animateTo(1f, tween(270)) else progress.snapTo(1f)
    }
    Box(
        modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1 - progress.value) * 12.dp.toPx()
        },
        contentAlignment = Alignment.TopCenter,
        content = content,
    )
}

@Composable
fun Preference(app: Toolkit, key: String, label: String, default: Boolean) {
    var value by remember { mutableStateOf(app.prefs.getBoolean(key, default)) }
    Row(
        Modifier.fillMaxWidth()
            .toggleable(value, role = Role.Switch) {
                value = it
                app.prefs.edit { putBoolean(key, it) }
            }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Switch(value, null)
    }
}

private val formats =
    listOf(
        "JPEG · .jpg .jpeg" to
            "Read and write · Quality, target size, supported EXIF and reversible JPEG XL",
        "PNG · .png" to
            "Read and write · Transparency, supported EXIF on standard PNG and 16-bit output from compatible originals",
        "JPEG XL · .jxl" to
            "Read and write · Lossy, lossless and original JPEG reconstruction when available",
        "HEIF · .heic .heif" to "Read on compatible devices · HEIC output needs an Android encoder",
        "TIFF · .tif .tiff" to "Read and write · 16-bit output from compatible originals",
        "JPEG 2000 · .jp2 .j2k" to "Read and write · JP2 output for compatible opaque images",
        "WebP · .webp" to "Read still images",
        "AVIF · .avif" to "Read still images on compatible devices",
        "RAW · " + rawTypes.joinToString(" ") { ".$it" } to
            "Read compatible sensor files · White balance, exposure, demosaicing and highlight blending",
    )

@Composable
fun Preferences(app: Toolkit, theme: String, changeTheme: (String) -> Unit) {
    Section("Appearance")
    Choices(listOf("System", "Light", "Dark", "Black"), theme, changeTheme)
    Column(Modifier.clip(panel).background(MaterialTheme.colorScheme.surface).padding(16.dp)) {
        Preference(app, "motion", "Interface animations", true)
        Preference(app, "touch", "Haptic feedback", true)
    }
    Section("New exports")
    Preference(app, "removeExif", "Remove EXIF by default", false)
    Hint(
        "Applies to standard JPEG and PNG. Reversible JPEG keeps all original data, including location."
    )
    Section("Storage")
    Hint(
        "Copies are saved to Downloads / Media Toolkit. Clearing history keeps your exports and active jobs."
    )
    var confirm by remember { mutableStateOf(false) }
    OutlinedButton({ confirm = true }) { Text("Clear history") }
    if (confirm)
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Clear finished jobs?") },
            text = { Text("Your exported photos will stay in Downloads.") },
            confirmButton = {
                TextButton({
                    app.save { items -> items.filter { it.active } }
                    confirm = false
                }) {
                    Text("Clear history")
                }
            },
            dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
        )
    Section("Supported formats")
    var query by remember { mutableStateOf("") }
    OutlinedTextField(
        query,
        { query = it },
        Modifier.fillMaxWidth(),
        label = { Text("Search formats or extensions") },
        singleLine = true,
        leadingIcon = { Icon(Icons.Default.Search, null) },
    )
    val matches = formats.filter { it.first.contains(query.trim(), true) }
    if (matches.isEmpty()) Hint("No matching formats. Try an extension such as JPG.")
    for ((title, desc) in matches) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Hint(desc)
        HorizontalDivider()
    }
    var show by remember { mutableStateOf(false) }
    TextButton({ show = !show }) {
        Text(if (show) "Hide device encoders" else "Check HEIC encoders")
    }
    if (show) {
        val details by
            produceState("Checking device…") {
                value =
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        runCatching {
                                android.media
                                    .MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS)
                                    .codecInfos
                                    .filter { it.isEncoder }
                                    .flatMap { codec ->
                                        codec.supportedTypes
                                            .filter {
                                                it == "image/vnd.android.heic" || it == "video/hevc"
                                            }
                                            .map { type ->
                                                val caps =
                                                    codec
                                                        .getCapabilitiesForType(type)
                                                        .videoCapabilities
                                                val kind =
                                                    if (codec.isHardwareAccelerated) "Hardware"
                                                    else if (codec.isSoftwareOnly) "Software"
                                                    else "System"
                                                "$kind · $type\n${codec.name}\nWidth ${caps?.supportedWidths ?: "unknown"} · Height ${caps?.supportedHeights ?: "unknown"}"
                                            }
                                    }
                                    .joinToString("\n\n")
                                    .ifBlank { "No HEIC or HEVC encoder reported." }
                            }
                            .getOrDefault("Could not read this device’s encoder list.")
                    }
            }
        Hint(
            "Android may use HEVC for HEIC tiles. Reported ranges do not guarantee a specific image size."
        )
        Hint(details)
    }
    Section("Media Toolkit 1.0")
    Hint(
        "Photo processing stays on your device. Cloud providers may need a connection to open files."
    )
}

@Composable
fun Processing(label: String) {
    val color = accent
    Row(
        Modifier.fillMaxWidth()
            .clip(panel)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(58.dp)) {
            Landscape(Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)))
            if (LocalMotion.current) {
                val phase =
                    rememberInfiniteTransition()
                        .animateFloat(
                            .05f,
                            .95f,
                            infiniteRepeatable(tween(1200), RepeatMode.Reverse),
                        )
                Canvas(Modifier.matchParentSize()) {
                    val y = size.height * phase.value
                    drawLine(Color.White, Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, color = color, style = MaterialTheme.typography.titleSmall)
            if (LocalMotion.current) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}
