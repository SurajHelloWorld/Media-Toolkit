package dev.local.toolkit

import kotlin.math.roundToInt

data class Dimensions(val width: Int, val height: Int)

fun Options.imageWidth(s: Source): Int =
    if (tool != Tool.Resize) s.w
    else if (resizePercent) (s.w.toDouble() * width.toInt() / 100).roundToInt().coerceAtLeast(1)
    else width.toInt()

val Options.effectiveCrop
    get() = cropPercent.takeIf { it in 25..100 } ?: 100

fun cropSize(size: Int, percent: Int): Int =
    (size.toDouble() * percent / 100).roundToInt().coerceAtLeast(1)

fun Options.imageDimensions(source: Source, width: Int = imageWidth(source)): Dimensions {
    val height = (width.toDouble() * source.h / source.w).roundToInt().coerceAtLeast(1)
    val w = cropSize(width, effectiveCrop)
    val h = cropSize(height, effectiveCrop)
    return if (rotation % 180 != 0) Dimensions(h, w) else Dimensions(w, h)
}

fun Options.editIssue(s: Source): String? =
    if (image && tool == Tool.Resize && valid() && imageWidth(s) !in 1..12000)
        "The resulting width must be between 1 and 12,000 pixels."
    else null
