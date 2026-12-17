package io.github.nath_goa.usugami.data.files

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import io.github.nath_goa.usugami.core.image.ImageFileType
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Fills [buffer] up to EOF and returns the count. A stream may give fewer bytes than asked for at a time. */
internal fun readFully(input: InputStream, buffer: ByteArray): Int {
    var total = 0
    while (total < buffer.size) {
        val n = input.read(buffer, total, buffer.size - total)
        if (n < 0) break
        total += n
    }
    return total
}

/** Reads at most [limit] bytes of [input] into a fixed buffer. */
internal fun readAtMost(input: InputStream, limit: Int): ByteArray {
    val buffer = ByteArray(limit.coerceAtLeast(0))
    return buffer.copyOf(readFully(input, buffer))
}

/** Reads up to [limit] bytes in chunks of [bufferSize] (InputStream.readNBytes needs Android 13). */
internal fun InputStream.readAtMost(limit: Int, bufferSize: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(bufferSize)
    while (out.size() < limit) {
        val read = read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (read < 0) break
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

/** The type of image [input] starts with, or null if its first bytes match no supported type. */
internal fun imageTypeOf(input: InputStream): ImageFileType? = ImageFileType.of(readAtMost(input, ImageFileType.HEADER_BYTES))

/** Copies this stream to [target], calling [check] before every read so even the first can be cancelled. */
internal fun InputStream.copy(target: File, check: () -> Unit) {
    target.outputStream().use { output ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            check()
            val read = read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
        }
    }
}

/** A stream that keeps the [failure] of a write, which Bitmap.compress swallows. */
internal class FailureKeeping(out: OutputStream) : FilterOutputStream(out) {
    var failure: IOException? = null
        private set

    override fun write(b: Int) = kept { out.write(b) }

    override fun write(b: ByteArray, off: Int, len: Int) = kept { out.write(b, off, len) }

    private inline fun kept(write: () -> Unit) {
        try {
            write()
        } catch (e: IOException) {
            failure = e
            throw e
        }
    }
}

/** The name the file at [uri] is shown under, if its provider gives one. */
internal fun ContentResolver.queryDisplayName(uri: Uri): String? =
    query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst() && !c.isNull(0)) c.getString(0).substringAfterLast('/').takeIf { it.isNotBlank() } else null
    }
