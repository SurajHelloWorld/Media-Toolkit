package dev.local.toolkit

import android.content.*
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.File

// Exercise the publication code without writing a real user's Downloads collection.
class Destination(private val file: File, private val type: String = "image/jpeg") : ContentProvider() {
    var published = false
    var removed = false
    var corrupt = false

    override fun onCreate() = true

    override fun getType(uri: Uri) = type

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri {
        check(values?.getAsInteger(MediaStore.MediaColumns.IS_PENDING) == 1)
        return Uri.withAppendedPath(uri, "42")
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode == "r" && corrupt) file.appendBytes(byteArrayOf(1))
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
    }

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int {
        published = values?.getAsInteger(MediaStore.MediaColumns.IS_PENDING) == 0
        return 1
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        removed = file.delete()
        return 1
    }
}
