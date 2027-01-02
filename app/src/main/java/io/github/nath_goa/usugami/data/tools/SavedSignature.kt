package io.github.nath_goa.usugami.data.tools

import android.content.Context
import io.github.nath_goa.usugami.core.isOutOfSpace
import io.github.nath_goa.usugami.core.page.SignatureFile
import io.github.nath_goa.usugami.core.page.SignatureStrokes
import io.github.nath_goa.usugami.data.SettingsStore
import io.github.nath_goa.usugami.data.files.movedTo
import io.github.nath_goa.usugami.data.files.readAtMost
import io.github.nath_goa.usugami.data.files.synced
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The signature kept on the phone, only while the user asks for that: one file in the app's private
 * storage that Android never backs up (see [SignatureFile] for its bytes). It owns both the choice
 * and the file, so nothing can write one while the choice is off.
 *
 * Nothing read from the file, and nothing of a signature, is ever logged or put in a message.
 */
internal class SavedSignature(context: Context) {
    private val settings = SettingsStore(context)
    private val file = File(context.noBackupFilesDir, "signature")
    private val temp = File(context.noBackupFilesDir, "signature.tmp")

    private val _keep = MutableStateFlow(settings.keepSignature)
    /** Whether the user asked to keep the signature. */
    val keep: StateFlow<Boolean> = _keep.asStateFlow()
    private val _exists = MutableStateFlow(false)
    /** Whether there is a saved signature's file. */
    val exists: StateFlow<Boolean> = _exists.asStateFlow()

    init {
        synchronized(LOCK) {
            // What was left when Usugami was stopped midway.
            temp.delete()
            if (!settings.keepSignature) file.delete()
            _exists.value = file.isFile
        }
    }

    /** Sets the choice, on disk when this returns. Off deletes the saved signature too. */
    fun setKeep(on: Boolean) = synchronized(LOCK) {
        // The choice first: stopped before the file has gone, the next start deletes it.
        settings.setKeepSignature(on)
        _keep.value = on
        if (!on) delete()
    }

    enum class WriteResult { OK, NO_SPACE, FAILED }

    /**
     * Saves [signature] in place of the one saved before, unless the choice is off, when it does
     * nothing. A failure leaves no signature saved, as one the user has replaced must not come
     * back next time.
     */
    fun write(signature: Signature): WriteResult = synchronized(LOCK) {
        // Read from the settings here, inside the lock: another instance may have turned it off.
        if (!settings.keepSignature) return WriteResult.OK
        val result = try {
            val bytes = SignatureFile.encode(SignatureStrokes(signature.ink.ordinal, signature.strokes))
            FileOutputStream(temp).use { out ->
                out.write(bytes)
                out.flush()
                out.synced()
            }
            temp.movedTo(file)
            WriteResult.OK
        } catch (e: Exception) {
            if (e.isOutOfSpace()) WriteResult.NO_SPACE else WriteResult.FAILED
        }
        if (result == WriteResult.OK) _exists.value = true else delete()
        result
    }

    /**
     * The saved signature, or null when the choice is off or there is none. A file that can't be
     * read, or isn't a signature, is deleted.
     */
    fun read(): Signature? = synchronized(LOCK) {
        if (!settings.keepSignature) return null
        val signature = try {
            decode()
        } catch (_: Exception) {
            null
        }
        if (signature == null) delete() else _exists.value = true
        signature
    }

    fun delete() = synchronized(LOCK) {
        temp.delete()
        file.delete()
        _exists.value = file.isFile
    }

    private fun decode(): Signature? {
        // One byte more than the largest file, to tell a longer one without reading it all.
        val max = SignatureFile.maxBytes(Signature.MAX_POINTS) + 1
        val bytes = file.inputStream().use { readAtMost(it, max) }
        if (bytes.size == max) return null
        val saved = SignatureFile.decode(bytes, SignatureInk.entries.size, Signature.MAX_POINTS) ?: return null
        return Signature(saved.strokes, SignatureInk.entries[saved.ink]).takeUnless { it.isEmpty }
    }

    private companion object {
        /** One for every instance: they share the file and the choice. */
        val LOCK = Any()
    }
}
