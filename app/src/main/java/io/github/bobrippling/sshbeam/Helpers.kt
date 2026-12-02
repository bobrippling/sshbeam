package io.github.bobrippling.sshbeam

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.File

val Throwable.rootCause: Throwable
    get() = cause?.rootCause ?: this

/**
 * Returns the name of the content pointed to by the Uri.
 */
fun Uri.dataName(context: Context): String? = when (scheme) {
    "content" -> {
        context.contentResolver.query(this, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)?.let { File(it).name }
                } else {
                    null
                }
            }
    }

    "file" -> lastPathSegment
    else -> null
}

/**
 * Returns the size of the content pointed to by the Uri.
 */
fun Uri.dataSize(context: Context): Long =
    context.contentResolver.openFileDescriptor(this, "r")?.use { it.statSize } ?: 0L

/**
 * Returns `true` if the Uri content is available.
 */
fun Uri.isAvailable(context: Context): Boolean =
    try {
        context.contentResolver.openFileDescriptor(this, "r")?.close()
        true
    } catch (e: Exception) {
        e.printStackTrace()
        false
    }

/**
 * Opens an input stream for the Uri's content.
 */
fun Uri.openInputStream(context: Context) = context.contentResolver.openInputStream(this)

fun createFilename(mimeType: String?, text: String?, subject: String?): String {
    val ext = when (mimeType) {
        "text/html" -> "html"
        "text/xml", "application/xml" -> "xml"
        "image/png" -> "png"
        "image/jpg" -> "jpg"
        else -> "txt"
    }

    val altTitle = text?.let { t ->
        val trimmed = t.trim()
        trimmed.substring(0, minOf(trimmed.length, 10))
    }

    val title = (subject ?: altTitle ?: "untitled").replace(Regex("[\\W]+|_"), "_")

    return "$title.$ext"
}
