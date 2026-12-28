@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.local.toolkit

import android.graphics.Bitmap
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

@Composable
fun Compare(original: Bitmap?, candidate: Bitmap?, source: Source) {
    var zoom by remember(source) { mutableFloatStateOf(1f) }
    var offset by remember(source) { mutableStateOf(Offset.Zero) }
    var split by rememberSaveable(source.uri) { mutableFloatStateOf(.5f) }
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    val transform = rememberTransformableState { centroid, scale, pan, _ ->
        val oldZoom = zoom
        zoom = (zoom * scale).coerceIn(1f, 6f)
        val x = bounds.width * (zoom - 1) / 2
        val y = bounds.height * (zoom - 1) / 2
        val focus =
            if (centroid.isSpecified) centroid - Offset(bounds.width / 2f, bounds.height / 2f)
            else Offset.Zero
        val moved = offset + pan + (offset - focus) * (zoom / oldZoom - 1)
        offset = Offset(moved.x.coerceIn(-x, x), moved.y.coerceIn(-y, y))
    }
    val showBoth = original != null && candidate != null
    val color = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(
        Modifier.fillMaxWidth()
            .heightIn(min = 188.dp, max = 340.dp)
            .aspectRatio(1.54f)
            .clip(panel)
            .background(color)
            .onSizeChanged { bounds = it }
            .pointerInput(source) {
                detectTapGestures(
                    onDoubleTap = {
                        zoom = if (zoom > 1f) 1f else 2.5f
                        offset = Offset.Zero
                    }
                )
            }
            .transformable(state = transform, canPan = { zoom > 1f })
    ) {
        fun Modifier.photo() = graphicsLayer {
            scaleX = zoom
            scaleY = zoom
            translationX = offset.x
            translationY = offset.y
        }
        @Composable
        fun Layer(bitmap: Bitmap?, label: String, after: Boolean) {
            if (bitmap == null) return
            Box(
                Modifier.matchParentSize().drawWithContent {
                    clipRect(left = if (after && showBoth) size.width * split else 0f) {
                        drawRect(color)
                        if (bitmap.hasAlpha()) {
                            val cell = 13.dp.toPx()
                            for (i in 0..(size.width / cell).toInt()) for (j in
                                0..(size.height / cell).toInt()) if ((i + j) % 2 == 0)
                                drawRect(
                                    Color.Black.copy(alpha = .09f),
                                    Offset(i * cell, j * cell),
                                    Size(cell, cell),
                                )
                        }
                        this@drawWithContent.drawContent()
                    }
                }
            ) {
                Image(bitmap.asImageBitmap(), label, Modifier.fillMaxSize().photo())
            }
        }
        Layer(original, "Original", false)
        Layer(candidate, "Output preview", true)
        if (showBoth)
            Canvas(Modifier.matchParentSize()) {
                drawLine(
                    Color.White,
                    Offset(size.width * split, 0f),
                    Offset(size.width * split, size.height),
                    2.dp.toPx(),
                )
            }
        if (original == null && candidate == null)
            Text("Waiting for preview", Modifier.align(Alignment.Center))
    }
    if (showBoth) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Original", style = MaterialTheme.typography.labelMedium)
            Text("Preview", style = MaterialTheme.typography.labelMedium)
        }
        val state = remember { SliderState(split) }
        state.value = split
        Slider(
            state,
            { split = it },
            modifier = Modifier.semantics { contentDescription = "Compare original and output" },
        )
    }
    if (zoom > 1f)
        TextButton({
            zoom = 1f
            offset = Offset.Zero
        }) {
            Text("Reset zoom")
        }
    else Hint("Double-tap or pinch to zoom")
}

@Composable
fun SizeMeter(original: Long, output: Long, measured: Boolean) {
    if (original <= 0 || output <= 0) return
    val ratio = output.toFloat() / original
    val progress by
        animateFloatAsState(ratio.coerceIn(0f, 1f), tween(if (LocalMotion.current) 260 else 0))
    val percent = ((1.0 - output.toDouble() / original) * 100).roundToInt()
    val change =
        when {
            percent > 0 -> "$percent% smaller"
            percent < 0 -> "${-percent}% larger"
            else -> "Similar size"
        }
    Text(
        (if (measured) "Measured" else "Target") + " · " + size(output) + " · " + change,
        style = MaterialTheme.typography.titleSmall,
        color = if (measured) success else accent,
    )
    LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.fillMaxWidth().height(7.dp),
    )
}

@Composable
fun TargetCard(s: Source, o: Options, vm: Editor, c: Candidate?) {
    Column(
        Modifier.fillMaxWidth()
            .clip(panel)
            .background(MaterialTheme.colorScheme.surface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedTextField(
            o.amount,
            { v ->
                if (
                    v.length <= 10 &&
                        v.all { it in '0'..'9' || it == '.' } &&
                        v.count { it == '.' } <= 1
                )
                    vm.edit(o.copy(amount = v))
            },
            Modifier.fillMaxWidth(),
            label = { Text("Target size") },
            suffix = { Text(o.unit) },
            textStyle = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            isError = o.bytes == null,
        )
        Segments(listOf("KB", "MB", "B"), o.unit) { vm.edit(o.copy(unit = it)) }
        if (o.bytes == null) Hint("Enter 1 to 50,000,000 whole bytes.")
        else Hint("${o.bytes} bytes · Original ${size(s.size)}")
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (kb in listOf(25, 10, 20, 30, 50, 100, 200, 500, 1000)) {
                FilterChip(
                    o.bytes == kb * 1000L,
                    {
                        vm.edit(
                            if (kb == 25) o.fit25Kb()
                            else o.copy(amount = kb.toString(), unit = "KB")
                        )
                    },
                    {
                        Text(
                            when {
                                kb == 1000 -> "1 MB"
                                kb == 25 && o.format !in listOf("JPEG", "PNG") -> "25 KB · PNG"
                                else -> "$kb KB"
                            }
                        )
                    },
                )
            }
        }
        Segments(listOf("Exact", "At most"), if (o.exact) "Exact" else "At most") {
            vm.edit(o.copy(exact = it == "Exact"))
        }
        Hint(
            if (o.exact) "JPEG and PNG can use padding to reach the exact byte count."
            else "An eligible original below the limit can be copied unchanged."
        )
        SizeMeter(s.size, c?.file?.length() ?: o.bytes ?: 0, c != null)
    }
}
