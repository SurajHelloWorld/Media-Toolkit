package dev.local.toolkit

import android.content.Context
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException
import java.util.Locale
import org.json.JSONObject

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

private val generatedTags =
    setOf(
        "major_brand",
        "minor_version",
        "compatible_brands",
        "encoder",
        "encoder_settings",
        "handler_name",
        "vendor_id",
        "duration",
        "rotate",
        "language",
    )

fun mediaTags(probe: JSONObject): Map<String, String> = buildMap {
    fun read(tags: JSONObject?) {
        if (tags == null) return
        for (key in tags.keys()) {
            val name = key.lowercase(Locale.ROOT)
            val value = tags.optString(key)
            if (
                name !in generatedTags &&
                    name.matches(Regex("[a-z0-9_. -]{1,80}")) &&
                    value.isNotBlank() &&
                    value.length <= 8192 &&
                    '\u0000' !in value
            ) {
                put(name, value)
            }
        }
    }
    val streams = probe.optJSONArray("streams")
    for (index in 0 until (streams?.length() ?: 0)) {
        val stream = streams?.optJSONObject(index)
        if (stream?.optString("codec_type") == "audio") {
            read(stream.optJSONObject("tags"))
            break
        }
    }
    read(probe.optJSONObject("format")?.optJSONObject("tags"))
}

fun metadataArguments(tags: Map<String, String>) =
    tags.flatMap { (key, value) -> listOf("-metadata", "$key=$value") }

fun metadataReport(original: Map<String, String>, output: Map<String, String>): String {
    if (original.isEmpty()) return "No supported descriptive tags found"
    val different = original.keys.filter { original[it] != output[it] }
    val matched = original.size - different.size
    return if (different.isEmpty()) "$matched metadata tags verified"
    else
        "$matched of ${original.size} tags verified · Missing or changed: ${different.take(6).joinToString()}" +
            if (different.size > 6) " and ${different.size - 6} more" else ""
}
