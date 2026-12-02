package io.github.bobrippling.sshbeam

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns

val Throwable.rootCause: Throwable
    get() = cause?.rootCause ?: this

/**
 * Returns the name of the content pointed to by the Uri.
 *
 * Deliberately queries with a `null` projection and looks for the standard
 * [OpenableColumns.DISPLAY_NAME] column, rather than the MediaStore-specific
 * (and long deprecated) `_data` column: arbitrary content providers from
 * other apps aren't guaranteed to support `_data` at all, and some crash
 * (rather than just return null) when asked for a column they don't have,
 * so this also tolerates that defensively instead of letting it take down
 * the whole activity.
 */
fun Uri.dataName(context: Context): String? = when (scheme) {
    "content" -> try {
        context.contentResolver.query(this, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIndex >= 0 && cursor.moveToFirst()) {
                cursor.getString(nameIndex)
            } else {
                null
            }
        }
    } catch (e: Exception) {
        e.printStackTrace()
        null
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
