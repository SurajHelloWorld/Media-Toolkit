package dev.local.toolkit

import android.content.Context
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException

// Copy descriptive and capture tags. The encoder owns layout and color fields.
private val exifTags =
    listOf(
        "Make",
        "Model",
        "LensMake",
        "LensModel",
        "LensSpecification",
        "Artist",
        "Copyright",
        "ImageDescription",
        "UserComment",
        "DateTime",
        "DateTimeOriginal",
        "DateTimeDigitized",
        "OffsetTime",
        "OffsetTimeOriginal",
        "OffsetTimeDigitized",
        "SubSecTime",
        "SubSecTimeOriginal",
        "SubSecTimeDigitized",
        "ExposureTime",
        "FNumber",
        "PhotographicSensitivity",
        "ExposureBiasValue",
        "FocalLength",
        "FocalLengthIn35mmFilm",
        "Flash",
        "WhiteBalance",
        "GPSLatitude",
        "GPSLatitudeRef",
        "GPSLongitude",
        "GPSLongitudeRef",
        "GPSAltitude",
        "GPSAltitudeRef",
        "GPSDateStamp",
        "GPSTimeStamp",
        "GPSImgDirection",
        "GPSImgDirectionRef",
        "GPSProcessingMethod",
    )

fun Context.readImageTags(source: Source): Map<String, String> =
    try {
        contentResolver
            .openInputStream(source.uri.toUri())
            ?.use {
                val exif = ExifInterface(it)
                exifTags
                    .mapNotNull { name ->
                        exif.getAttribute(name)?.takeIf(String::isNotBlank)?.let { value ->
                            name to value
                        }
                    }
                    .toMap()
            }
            .orEmpty()
    } catch (_: IOException) {
        emptyMap()
    } catch (_: IllegalArgumentException) {
        emptyMap()
    }

fun writeImageTags(file: File, tags: Map<String, String>, width: Int, height: Int) {
    if (tags.isEmpty()) return
    val exif = ExifInterface(file)
    tags.forEach { (name, value) -> exif.setAttribute(name, value) }
    exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
    exif.setAttribute(ExifInterface.TAG_IMAGE_WIDTH, width.toString())
    exif.setAttribute(ExifInterface.TAG_IMAGE_LENGTH, height.toString())
    exif.setAttribute(ExifInterface.TAG_PIXEL_X_DIMENSION, width.toString())
    exif.setAttribute(ExifInterface.TAG_PIXEL_Y_DIMENSION, height.toString())
    exif.saveAttributes()
}

fun imageTagReport(file: File, tags: Map<String, String>): String {
    if (tags.isEmpty()) return "No supported source EXIF tags found"
    val result = ExifInterface(file)
    return metadataReport(
        tags,
        tags.keys.mapNotNull { key -> result.getAttribute(key)?.let { key to it } }.toMap(),
    )
}

fun metadataReport(original: Map<String, String>, output: Map<String, String>): String {
    if (original.isEmpty()) return "No supported descriptive tags found"
    val different = original.keys.filter { original[it] != output[it] }
    val matched = original.size - different.size
    return if (different.isEmpty()) "$matched metadata tags verified"
    else
        "$matched of ${original.size} tags verified · Missing or changed: ${different.take(6).joinToString()}" +
            if (different.size > 6) " and ${different.size - 6} more" else ""
}
