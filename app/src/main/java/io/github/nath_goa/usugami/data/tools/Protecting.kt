package io.github.nath_goa.usugami.data.tools

import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import io.github.nath_goa.usugami.core.FileNames
import io.github.nath_goa.usugami.core.PdfPassword
import io.github.nath_goa.usugami.data.files.PdfFile
import java.io.File
import java.io.IOException

/*
 * Protect PDF: copies that need a password to open (AES-256, PDF 2.0's revision 6), and copies
 * without one. Nothing here logs, and no exception made here holds the password.
 */

/** Remove password was asked for a PDF that has none. */
internal class NoPasswordToRemove : IOException("No password")

/**
 * Saves [input] as [fileName], needing [password] to open, in place of any password it had. Throws
 * [IllegalArgumentException] for an empty password or one `PdfPassword.problem` refuses.
 */
internal fun PdfToolsEngine.protect(input: PdfInput, password: String, fileName: String, check: () -> Unit = {}): PdfFile {
    requireUsable(password)
    return newOutput { protectInto(input, outputFile(FileNames.sanitize(fileName, "Protected")), password, check) }
}

/** [protect] for each of [jobs], with the one [password] (see [PdfToolsEngine.each]). */
internal fun PdfToolsEngine.protectEach(
    jobs: List<ToolJob>,
    password: String,
    check: () -> Unit = {},
    onNext: (Int) -> Unit = {},
): List<Result<PdfFile>> {
    requireUsable(password)
    val names = FileNames.uniqueNames(jobs.map { it.fileName }, "Protected")
    return each(jobs.size, check, onNext) { i -> protectInto(jobs[i].input, outputFile(names[i]), password, check) }
}

/**
 * An empty password would make a file that anyone opens, and a refused one a file that not every
 * reader opens: neither is ever written, whatever the caller does. The message never holds it.
 */
private fun requireUsable(password: String) =
    require(password.isNotEmpty() && PdfPassword.problem(password) == null) { "Password not accepted" }

/** Saves [input], opened with its password, as [fileName] without one. Throws [NoPasswordToRemove] when it has none. */
internal fun PdfToolsEngine.removePassword(input: PdfInput, fileName: String, check: () -> Unit = {}): PdfFile =
    edit(input, fileName, "Unlocked", check) { doc -> requirePassword(input, doc) }

/** [removePassword] for each of [jobs]; one without a password fails alone (see [PdfToolsEngine.each]). */
internal fun PdfToolsEngine.removePasswordEach(
    jobs: List<ToolJob>,
    check: () -> Unit = {},
    onNext: (Int) -> Unit = {},
): List<Result<PdfFile>> {
    val names = FileNames.uniqueNames(jobs.map { it.fileName }, "Unlocked")
    return each(jobs.size, check, onNext) { i ->
        editInto(jobs[i].input, outputFile(names[i]), check) { doc -> requirePassword(jobs[i].input, doc) }
    }
}

/** Whether [input] has a digital signature that still holds; a protected copy of it would break it. */
internal fun PdfToolsEngine.isSigned(input: PdfInput, marks: PageMark): Boolean =
    load(input.file, input.password).use { doc -> marks.isSigned(doc, input.file) }

/**
 * A PDF opened with a password counts as having one, also when the copy read has lost its
 * encryption, as one [PdfToolsEngine.inspect] mended has.
 */
private fun requirePassword(input: PdfInput, doc: PDDocument) {
    if (input.password.isEmpty() && !doc.isEncrypted) throw NoPasswordToRemove()
}

/**
 * Saves [input] into [target] needing [password] to open, with every permission; nothing is left at
 * [target] if it fails or is cancelled. Nothing else of the PDF is changed.
 */
private fun PdfToolsEngine.protectInto(input: PdfInput, target: File, password: String, check: () -> Unit): PdfFile {
    try {
        load(input.file, input.password).use { doc ->
            check()
            // Else PDFBox reuses the old dictionary, with what it says of metadata.
            doc.document.trailer.removeItem(COSName.ENCRYPT)
            // A key of 256 bits is what makes it AES, revision 6.
            doc.protect(StandardProtectionPolicy(password, password, AccessPermission()).apply { encryptionKeyLength = 256 })
            val pages = doc.numberOfPages
            // A full rewrite. It encrypts the document in place: don't read it after this.
            doc.save(target)
            return PdfFile(target, pages, 0, hasPassword = true)
        }
    } catch (t: Throwable) {
        target.delete()
        throw t
    }
}
