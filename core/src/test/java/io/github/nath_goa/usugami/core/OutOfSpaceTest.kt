package io.github.nath_goa.usugami.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException
import java.io.IOException

class OutOfSpaceTest {

    @Test
    fun androidGivesTheReasonOnItsOwnOrInParentheses() {
        assertTrue(IOException("No space left on device").isOutOfSpace())
        assertTrue(IOException("write failed: ENOSPC (No space left on device)").isOutOfSpace())
        assertTrue(FileNotFoundException("/data/a.pdf: open failed: ENOSPC (No space left on device)").isOutOfSpace())
        assertTrue(FileNotFoundException("/data/a.pdf (No space left on device)").isOutOfSpace())
    }

    @Test
    fun aProviderCanGiveTheReasonAtTheEndWithoutItsCause() {
        val failure = IllegalStateException("Failed to touch /storage/emulated/0/Download/a.pdf: java.io.IOException: No space left on device")
        assertTrue(failure.isOutOfSpace())
    }

    @Test
    fun aProvidersDatabaseGivesTheErrorNumberBeforeTheReason() {
        assertTrue(IllegalStateException("unable to open database file (OS error - 28:No space left on device)").isOutOfSpace())
        assertFalse(IllegalStateException("unable to open database file (OS error - 13:Permission denied)").isOutOfSpace())
    }

    @Test
    fun theReasonCanBeSeveralCausesDown() {
        assertTrue(IOException("copy failed", IOException("No space left on device")).isOutOfSpace())
        val copy = IOException("copy failed", IOException("write failed: ENOSPC (No space left on device)"))
        val save = IOException("save failed", copy)
        assertTrue(save.isOutOfSpace())
        assertTrue(IOException("export failed", save).isOutOfSpace())
    }

    @Test
    fun eachMessageIsReadOnItsOwn() {
        assertTrue(IOException("No space left on device", IOException("write failed")).isOutOfSpace())
        assertFalse(IOException("No space", IOException("left on device")).isOutOfSpace())
        assertFalse(IOException("copy failed", IOException("Invalid filter: COSName{ENOSPC}")).isOutOfSpace())
    }

    @Test
    fun onlyTheWholeSentenceAboutTheScratchFileCounts() {
        assertTrue(IOException("Maximum allowed scratch file memory exceeded.").isOutOfSpace())
        assertFalse(IOException("Maximum allowed scratch file memory exceeded").isOutOfSpace())
        assertFalse(IOException("Invalid name: Maximum allowed scratch file memory exceeded.").isOutOfSpace())
    }

    @Test
    fun otherFailuresAndSuppressedExceptionsDontCount() {
        assertFalse(IOException("read failed: EIO (I/O error)").isOutOfSpace())
        assertFalse(SecurityException().isOutOfSpace())
        assertFalse(IOException().isOutOfSpace())
        val failure = IOException("read failed")
        failure.addSuppressed(IOException("No space left on device"))
        assertFalse(failure.isOutOfSpace())
    }

    @Test
    fun theWordsCanBeThePdfsOwn() {
        assertFalse(IOException("Invalid filter: COSName{ENOSPC}").isOutOfSpace())
        assertFalse(IOException("Object (9:0) at offset 123 does not end with 'endobj' but with 'ENOSPC'").isOutOfSpace())
        assertFalse(IOException("ENOSPC").isOutOfSpace())
        assertFalse(IOException("No space left").isOutOfSpace())
        assertFalse(IOException("Found No space left on device").isOutOfSpace())
        assertFalse(IOException("Found: No space left on device in the stream").isOutOfSpace())
        assertFalse(IOException("write failed: ENOSPC (No space left on device) at offset 123").isOutOfSpace())
    }

    @Test
    fun theWordsCanBeTheNameOfAMissingFile() {
        assertFalse(FileNotFoundException("/data/No space left on device.pdf: open failed: ENOENT (No such file or directory)").isOutOfSpace())
        assertFalse(FileNotFoundException("/data/No space left on device.pdf (No such file or directory)").isOutOfSpace())
    }
}
