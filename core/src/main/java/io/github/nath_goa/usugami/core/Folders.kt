package io.github.nath_goa.usugami.core

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * Make this folder and the folders above it. When mkdirs returns false it doesn't say
 * why, and opening a file in a missing folder says only that it isn't there. Ask the
 * system again so a full storage is reported. Leave other failures to the caller.
 */
fun File.made(): File = made { Files.createDirectories(it) }

/** [ask] tells the reason. Tests give their own. */
internal fun File.made(ask: (Path) -> Unit): File {
    if (isDirectory || mkdirs() || isDirectory) return this
    try {
        ask(toPath())
    } catch (e: IOException) {
        if (e.isOutOfSpace()) throw e
    }
    return this
}
