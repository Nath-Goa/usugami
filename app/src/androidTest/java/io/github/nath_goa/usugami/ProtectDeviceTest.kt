package io.github.nath_goa.usugami

import android.app.Application
import android.net.Uri
import android.os.Build
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature
import com.tom_roush.pdfbox.text.PDFTextStripper
import io.github.nath_goa.usugami.data.MarkSetting
import io.github.nath_goa.usugami.data.SettingsStore
import io.github.nath_goa.usugami.data.files.RecentFiles
import io.github.nath_goa.usugami.data.files.ResultZip
import io.github.nath_goa.usugami.data.files.PdfFile
import io.github.nath_goa.usugami.data.tools.NoPasswordToRemove
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.data.tools.PdfToolsEngine
import io.github.nath_goa.usugami.data.tools.PdfWrongPassword
import io.github.nath_goa.usugami.data.tools.ToolJob
import io.github.nath_goa.usugami.data.tools.protect
import io.github.nath_goa.usugami.data.tools.protectEach
import io.github.nath_goa.usugami.data.tools.removePassword
import io.github.nath_goa.usugami.ui.KeptResult
import io.github.nath_goa.usugami.ui.PdfToolsViewModel
import io.github.nath_goa.usugami.ui.tools.findSigned
import io.github.nath_goa.usugami.ui.tools.runProtectAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Calendar
import java.util.Random
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Protect PDF's engine, view model and result: copies that need a password (AES-256, revision 6),
 * copies without one, a password that stays out of the saved state, a protected result left unread
 * by the result screen's work, and its preview, which shows only with the password and keeps nothing
 * of it.
 */
class ProtectDeviceTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val engine = PdfToolsEngine(app)
    private val dir = File(app.cacheDir, "test-protect").apply { mkdirs() }
    private val picked = File(app.cacheDir, "output/test-picked")
    private val imported = ArrayList<PdfInput>()
    private val viewModels = ArrayList<PdfToolsViewModel>()
    private var nextId = 9301L

    @After fun tearDown() {
        // Starting over doesn't close a preview by itself: its renderer would stay open.
        for (vm in viewModels) onMain { vm.reader.closePreview() }
        cleanUp(viewModels, dir, picked)
        imported.forEach(engine::delete)
        engine.clearOutput()
        SettingsStore(app).setMark(MarkSetting())
    }

    private fun waitUntil(what: String, condition: () -> Boolean) =
        pollUntil(what, 20_000, 50, true, condition = condition)

    /** A view model, its own start-up clean-up done: it deletes copies it doesn't know of. */
    private fun newViewModel(handle: SavedStateHandle = SavedStateHandle()): PdfToolsViewModel = onMain { PdfToolsViewModel(app, handle) }.also {
        viewModels += it
        runBlocking { it.awaitFileWork() }
    }

    private fun import(file: File, password: String = ""): PdfInput =
        engine.import(providerUri(file), nextId++, password).also { imported += it }

    /** Five pages saying "PAGE ONE" to "PAGE FIVE", without a password. */
    private fun plain(): PdfInput = import(chapters(File(picked.apply { mkdirs() }, "plain.pdf")))

    /** The three pages of protected.pdf, opened with its password. */
    private fun locked(): PdfInput = import(copyAsset("protected.pdf", picked), OLD_PASSWORD)

    /** The PDFs in the folder the results are made in. */
    private fun made(): List<String> = engine.outputFile("any").parentFile!!.listFiles().orEmpty().filter { it.isFile }.map { it.name }

    private fun text(file: File, password: String = ""): String =
        PDDocument.load(file, password).use { PDFTextStripper().getText(it) }

    private fun raw(file: File): String = String(file.readBytes(), Charsets.ISO_8859_1)

    private fun assertNeedsPassword(file: File, vararg wrong: String) {
        for (password in arrayOf("", *wrong)) {
            assertThrows(InvalidPasswordException::class.java) { PDDocument.load(file, password).close() }
        }
    }

    @Test fun theCopyOpensOnlyWithItsPassword() {
        val input = plain()
        val result = engine.protect(input, PASSWORD, "copy")
        assertEquals("copy.pdf", result.name)
        assertTrue(result.hasPassword)
        assertFalse(result.isPlainPdf)
        assertEquals(5, result.pageCount)
        assertNeedsPassword(result.file, "wrong", "$PASSWORD ", PASSWORD.uppercase())
        PDDocument.load(result.file, PASSWORD).use { assertEquals(5, it.numberOfPages) }
        assertEquals(text(input.file), text(result.file, PASSWORD))
    }

    @Test fun itIsAes256Revision6() {
        val result = engine.protect(plain(), PASSWORD, "copy")
        PDDocument.load(result.file, PASSWORD).use { doc ->
            val encryption = doc.encryption
            assertEquals(5, encryption.version)
            assertEquals(6, encryption.revision)
            assertEquals(256, encryption.length)
            assertEquals(COSName.STD_CF, encryption.streamFilterName)
            assertEquals(COSName.STD_CF, encryption.stringFilterName)
            assertEquals(COSName.AESV3, encryption.stdCryptFilterDictionary.cryptFilterMethod)
            assertTrue(encryption.isEncryptMetaData)
            val granted = AccessPermission(encryption.permissions)
            assertTrue(granted.canPrint() && granted.canPrintFaithful() && granted.canModify() && granted.canExtractContent())
            assertTrue(granted.canModifyAnnotations() && granted.canFillInForm() && granted.canAssembleDocument())
            assertTrue(granted.canExtractForAccessibility())
            assertTrue("The password is the owner's too", doc.currentAccessPermission.isOwnerPermission)
        }
    }

    @Test fun passwordsInOtherScriptsOpenIt() {
        val input = plain()
        val passwords = listOf(
            "open sesame", " leading and trailing ", "   ", "caf\u00e9",
            "\u092a\u093e\u0938\u0935\u0930\u094d\u0921",
            "\u0643\u0644\u0645\u0629\u0627\u0644\u0633\u0631",
            "\uD83D\uDE00",
        )
        for (password in passwords) {
            val result = engine.protect(input, password, "copy")
            val copy = result.file.copyTo(File(dir, "script.pdf"), overwrite = true)
            val opened = engine.unlock(PdfInput(nextId++, copy.path, "script.pdf", 0).also { imported += it }, password)
            assertEquals(password, 5, opened.pageCount)
        }
    }

    @Test fun metadataIsEncryptedToo() {
        val source = chapters(File(picked.apply { mkdirs() }, "metadata.pdf"))
        val marked = File(picked, "marked.pdf")
        PDDocument.load(source).use { doc ->
            doc.documentInformation.title = "SecretTitle"
            val xmp = doc.document.createCOSStream()
            xmp.setItem(COSName.TYPE, COSName.METADATA)
            xmp.setItem(COSName.SUBTYPE, COSName.getPDFName("XML"))
            xmp.createOutputStream().use { it.write("<x:xmpmeta xmlns:x='adobe:ns:meta/'>SecretXmp</x:xmpmeta>".toByteArray()) }
            doc.documentCatalog.cosObject.setItem(COSName.METADATA, xmp)
            doc.save(marked)
        }
        // The control: both are there to be found before.
        assertTrue("SecretTitle" in raw(marked) && "SecretXmp" in raw(marked))
        val copy = engine.protect(import(marked), PASSWORD, "copy").file
        assertFalse("SecretTitle" in raw(copy))
        assertFalse("SecretXmp" in raw(copy))

        // A source that says to leave its metadata in clear, and does (made by qpdf, password
        // "old128"): the copy doesn't take that over.
        val inClear = copyAsset("metadata_in_clear.pdf", picked)
        assertTrue("XmpMarker-91bc" in raw(inClear))
        PDDocument.load(inClear, "old128").use { assertFalse(it.encryption.isEncryptMetaData) }
        val again = engine.protect(import(inClear, "old128"), PASSWORD, "again").file
        assertFalse("XmpMarker-91bc" in raw(again))
        assertFalse("ZebraTitle-7f3a" in raw(again))
        PDDocument.load(again, PASSWORD).use { doc ->
            assertTrue(doc.encryption.isEncryptMetaData)
            assertEquals("ZebraTitle-7f3a", doc.documentInformation.title)
            val xmp = doc.documentCatalog.metadata.createInputStream().use { String(it.readBytes(), Charsets.ISO_8859_1) }
            assertTrue(xmp, "XmpMarker-91bc" in xmp)
        }
    }

    @Test fun aProtectedPdfGetsTheNewPassword() {
        val result = engine.protect(locked(), PASSWORD, "copy")
        assertNeedsPassword(result.file, OLD_PASSWORD)
        PDDocument.load(result.file, PASSWORD).use { doc ->
            assertEquals(3, doc.numberOfPages)
            assertEquals(6, doc.encryption.revision)
        }
    }

    @Test fun removingGivesAPlainPdf() {
        val result = engine.removePassword(locked(), "open")
        assertEquals("open.pdf", result.name)
        assertFalse(result.hasPassword)
        assertTrue(result.isPlainPdf)
        PDDocument.load(result.file).use { doc ->
            assertFalse(doc.isEncrypted)
            assertEquals(3, doc.numberOfPages)
        }
    }

    @Test fun aPdfWithoutOneIsRefused() {
        val input = plain()
        assertThrows(NoPasswordToRemove::class.java) { engine.removePassword(input, "open") }
        assertEquals(emptyList<String>(), made())
    }

    @Test fun cancellingLeavesNothing() {
        val input = plain()
        val cancel = { throw CancellationException() }
        assertThrows(CancellationException::class.java) { engine.protect(input, PASSWORD, "copy", cancel) }
        assertEquals(emptyList<String>(), made())
        assertThrows(CancellationException::class.java) { engine.removePassword(locked(), "open", cancel) }
        assertEquals(emptyList<String>(), made())
        // Between two of several: the first, already made, goes too.
        var calls = 0
        assertThrows(CancellationException::class.java) {
            engine.protectEach(listOf(ToolJob(input, "one"), ToolJob(input, "two")), PASSWORD, { if (++calls == 3) cancel() })
        }
        assertEquals(emptyList<String>(), made())
    }

    @Test fun anEmptyOrRefusedPasswordMakesNoFile() {
        val input = plain()
        for (password in listOf("", "tab\there", "a".repeat(128))) {
            val one = assertThrows(IllegalArgumentException::class.java) { engine.protect(input, password, "copy") }
            val several = assertThrows(IllegalArgumentException::class.java) {
                engine.protectEach(listOf(ToolJob(input, "one"), ToolJob(input, "two")), password)
            }
            for (e in listOf(one, several)) assertEquals("Password not accepted", e.message)
            assertEquals(emptyList<String>(), made())
        }
    }

    /**
     * PDFBox encrypts every string as it saves a protected copy, a signature's /Contents too (see
     * COSWriter.visitFromString), so the signer's certificate, which lies in there, can't be read
     * from the copy without the password.
     */
    @Test fun aProtectedCopyOfASignedPdfHidesTheSignature() {
        // Where a real signature holds the certificate: known bytes, from a fixed seed.
        val contents = ByteArray(2_000).also { Random(7).nextBytes(it) }
        val signed = plainFile("certificate.pdf")
        PDDocument.load(signed.readBytes()).use { doc ->
            val signature = PDSignature().apply {
                setFilter(PDSignature.FILTER_ADOBE_PPKLITE)
                setSubFilter(PDSignature.SUBFILTER_ADBE_PKCS7_DETACHED)
                name = "Test"
                signDate = Calendar.getInstance()
            }
            doc.addSignature(signature) { contents }
            signed.outputStream().use { doc.saveIncremental(it) }
        }
        val runs = listOf(0, contents.size / 2, contents.size - 16).map { contents.copyOfRange(it, it + 16) }

        /** How many of [runs] are in [file], as they are or written in hexadecimal. */
        fun found(file: File): Int {
            val bytes = raw(file)
            return runs.count { run ->
                val hex = run.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
                String(run, Charsets.ISO_8859_1) in bytes || hex in bytes || hex.uppercase() in bytes
            }
        }
        // The control: all of them are there to be found before.
        assertEquals(runs.size, found(signed))
        val input = import(signed)
        val copy = engine.protect(input, PASSWORD, "copy").file
        assertEquals(0, found(copy))
        PDDocument.load(copy, PASSWORD).use { assertEquals(input.pageCount, it.numberOfPages) }
    }

    /** Puts [files] into [vm] under their own names; a locked one is opened with [OLD_PASSWORD]. */
    private fun add(vm: PdfToolsViewModel, vararg files: File) {
        val count = onMain { vm.inputs.value.size } + files.size
        onMain { vm.addPdfs(files.map(::providerUri), replace = false) }
        waitUntil("the PDFs to be added") { !vm.importing.value && vm.inputs.value.size + vm.locked.value.size == count }
        onMain { vm.locked.value.firstOrNull() }?.let { locked ->
            onMain { vm.unlock(locked, OLD_PASSWORD) }
            waitUntil("the PDF to be opened") { vm.inputs.value.size == count }
        }
    }

    private fun plainFile(name: String = "plain.pdf"): File = chapters(File(picked.apply { mkdirs() }, name))

    private fun lockedFile(): File = copyAsset("protected.pdf", picked, "locked.pdf")

    private fun type(vm: PdfToolsViewModel, password: String = PASSWORD) = onMain {
        vm.protect.password = password
        vm.protect.again = password
    }

    private fun assertFieldsEmpty(vm: PdfToolsViewModel) = onMain {
        assertEquals("", vm.protect.password)
        assertEquals("", vm.protect.again)
    }

    private fun message(vm: PdfToolsViewModel): String = runBlocking { withTimeout(20_000) { vm.messages.first() } }

    /** Whether [text] is anywhere in what Android would write out of [handle], in either encoding. */
    @Suppress("RestrictedApi")
    private fun savedStateHolds(handle: SavedStateHandle, text: String): Boolean =
        onMain { handle.savedStateProvider().saveState().written() }.holdsText(text)

    @Test fun whatIsTypedIsNeverInTheSavedState() {
        val handle = SavedStateHandle()
        val vm = onMain { PdfToolsViewModel(app, handle) }.also { viewModels += it }
        runBlocking { vm.awaitFileWork() }
        add(vm, plainFile())
        onMain { vm.protect.removing = true }
        onMain { vm.protect.removing = false }
        onMain {
            vm.protect.password = "Secret-first-4471"
            vm.protect.again = "Secret-again-9052"
        }
        // The control: the mode is there to be found this way.
        assertTrue(savedStateHolds(handle, "protect_removing"))
        assertFalse(savedStateHolds(handle, "Secret-first-4471"))
        assertFalse(savedStateHolds(handle, "Secret-again-9052"))

        type(vm, "Secret-first-4471")
        onMain { vm.runProtectAll() }
        waitUntil("the copy to be made") { !vm.processing.value && vm.result.value != null }
        assertFalse(savedStateHolds(handle, "Secret-first-4471"))

        // As after Android closed Usugami: the mode comes back, what was typed doesn't.
        onMain { vm.protect.removing = true }
        onMain { vm.protect.password = "Secret-first-4471" }
        val again = onMain { PdfToolsViewModel(app, handle) }.also { viewModels += it }
        runBlocking { again.awaitFileWork() }
        assertFieldsEmpty(again)
        assertTrue(onMain { again.protect.removing })
    }

    @Test fun theFieldsEmptyWhenARunStarts() {
        val vm = newViewModel()
        add(vm, plainFile())
        // Nothing runs while the two fields differ, and what is typed stays.
        onMain {
            vm.protect.password = PASSWORD
            vm.protect.again = "another"
            vm.runProtectAll()
            assertFalse(vm.processing.value)
            assertEquals(PASSWORD, vm.protect.password)
        }
        type(vm)
        onMain {
            vm.runProtectAll()
            assertEquals("", vm.protect.password)
            assertEquals("", vm.protect.again)
            vm.cancel()
        }
        waitUntil("the run to be cancelled") { !vm.processing.value }
        assertNull(onMain { vm.result.value })
        assertFieldsEmpty(vm)

        // A file damaged since it was added: the run fails, saying only that it did.
        onMain { vm.inputs.value.single() }.file.writeText("%PDF-1.7 damaged")
        type(vm)
        onMain { vm.runProtectAll() }
        assertEquals(onMain { vm.strings.getString(R.string.pdf_process_failed) }, message(vm))
        waitUntil("the run to end") { !vm.processing.value }
        assertNull(onMain { vm.result.value })
        assertFieldsEmpty(vm)
        assertEquals(emptyList<String>(), made())
    }

    @Test fun severalGetOnePassword() {
        val vm = newViewModel()
        add(vm, plainFile("one.pdf"), lockedFile())
        type(vm)
        onMain { vm.runProtectAll() }
        waitUntil("the copies to be made") { !vm.processing.value && vm.result.value != null }
        val files = onMain { vm.result.value!! }
        assertEquals(listOf("one_protected.pdf", "locked_protected.pdf"), files.map { it.name })
        for (file in files) {
            assertTrue(file.hasPassword)
            assertNeedsPassword(file.file, OLD_PASSWORD)
            PDDocument.load(file.file, PASSWORD).close()
        }
        assertEquals(ResultZip.fileName("Protected_PDFs"), onMain { vm.zipFileName() })
        assertFalse("The new copies have a password", onMain { vm.passwordRemoved.value })
    }

    @Test fun thoseWithoutAPasswordAreNamed() {
        val vm = newViewModel()
        add(vm, plainFile(), lockedFile())
        onMain { vm.protect.removing = true }
        onMain { vm.runProtectAll() }
        assertEquals(
            onMain { vm.strings.getString(R.string.file_problem, "plain.pdf", vm.strings.getString(R.string.protect_none)) },
            message(vm),
        )
        waitUntil("the copy to be made") { !vm.processing.value && vm.result.value != null }
        val file = onMain { vm.result.value!!.single() }
        assertEquals("locked_unlocked.pdf", file.name)
        assertFalse(file.hasPassword)
        assertEquals(ResultZip.fileName("Unlocked_PDFs"), onMain { vm.zipFileName() })

        // Alone, it says so and there is no result.
        onMain { vm.reset() }
        runBlocking { vm.awaitFileWork() }
        add(vm, plainFile())
        onMain { vm.protect.removing = true }
        onMain { vm.runProtectAll() }
        assertEquals(onMain { vm.strings.getString(R.string.protect_none) }, message(vm))
        waitUntil("the run to end") { !vm.processing.value }
        assertNull(onMain { vm.result.value })
    }

    @Test fun signedPdfsAreSaidToBe() {
        val signed = plainFile("signed.pdf")
        PDDocument.load(signed.readBytes()).use { doc ->
            val signature = PDSignature().apply {
                setFilter(PDSignature.FILTER_ADOBE_PPKLITE)
                setSubFilter(PDSignature.SUBFILTER_ADBE_PKCS7_DETACHED)
                name = "Test"
                signDate = Calendar.getInstance()
            }
            // Bytes a real signature has too, which keep it written in hex when the PDF is saved anew.
            doc.addSignature(signature) { ByteArray(64) { 0xA7.toByte() } }
            signed.outputStream().use { doc.saveIncremental(it) }
        }
        val vm = newViewModel()
        add(vm, plainFile(), signed)
        onMain { vm.findSigned(vm.inputs.value) }
        waitUntil("the signature to be found") { vm.protect.signed.isNotEmpty() }
        onMain { assertEquals(setOf(vm.inputs.value[1].id), vm.protect.signed) }
    }

    @Test fun aSavedProtectedCopyIsListedAsNeedingAPassword() {
        assumeTrue("Android 10 and newer save into Downloads", Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val recent = RecentFiles.of(app)
        recent.clear()
        runBlocking { recent.awaitWrites() }
        val vm = newViewModel()
        add(vm, plainFile())
        type(vm)
        onMain { vm.runProtectAll() }
        waitUntil("the copy to be made") { !vm.processing.value && vm.result.value != null }
        onMain { vm.saveToDownloads() }
        message(vm)
        val saved = recent.files.value.single()
        try {
            assertTrue(saved.hasPassword)
            runBlocking { recent.awaitWrites() }
            assertTrue("Still so for the list read back", RecentFiles(app).files.value.single().hasPassword)
        } finally {
            app.contentResolver.delete(Uri.parse(saved.uri), null, null)
            recent.clear()
        }
    }

    @Test fun theMarkSettingLeavesItAlone() {
        SettingsStore(app).setMark(MarkSetting(on = true))
        val vm = newViewModel()
        val input = locked()
        var bytes = ByteArray(0)
        onMain {
            vm.process("copy", listOf(input)) { check ->
                listOf(engine.protect(input, PASSWORD, "copy", check).also { bytes = it.file.readBytes() })
            }
        }
        waitUntil("the copy to be made") { !vm.processing.value && vm.result.value != null }
        fun untouched(): PdfFile {
            val result = onMain { vm.result.value!!.single() }
            assertArrayEquals(bytes, result.file.readBytes())
            assertTrue(result.hasPassword)
            assertNull(result.mark)
            assertNull(onMain { vm.markPreview.value })
            assertFalse(onMain { vm.marking.value })
            return result
        }
        assertTrue(onMain { vm.mark.value.on })
        untouched()
        assertFalse("The new copy has a password", onMain { vm.passwordRemoved.value })
        // Changing the setting changes nothing on it either.
        onMain { vm.setMark(false) }
        onMain { vm.setMark(true) }
        Thread.sleep(1_000)
        untouched()
        assertNull("Nothing said", runBlocking { withTimeoutOrNull(1_000) { vm.messages.first() } })
    }

    @Test fun theResultComesBackProtected() {
        fun restored(file: PdfFile) =
            KeptResult(SavedStateHandle(mapOf(KeptResult.KEY to KeptResult.pack(listOf(file))))).restore()!!.single()
        val protected = engine.protect(plain(), PASSWORD, "copy")
        assertTrue(restored(protected).hasPassword)
        assertFalse(restored(protected).isPlainPdf)
        val open = protected.copy(hasPassword = false)
        assertFalse(KeptResult.pack(listOf(open)).containsKey("passwords"))
        assertFalse(restored(open).hasPassword)
    }

    @Test fun aPasswordNoPdfCanHaveIsJustWrong() {
        val file = engine.protect(plain(), PASSWORD, "copy").file.copyTo(File(picked, "locked.pdf"), overwrite = true)
        val vm = newViewModel()
        onMain { vm.addPdfs(listOf(providerUri(file)), replace = false) }
        waitUntil("the password to be asked") { vm.locked.value.size == 1 && !vm.importing.value }
        val pending = onMain { vm.locked.value.single() }
        assertThrows(PdfWrongPassword::class.java) { engine.unlock(pending, "tab\there") }

        onMain { vm.unlock(pending, "tab\there") }
        waitUntil("the password to be tried") { !vm.unlocking.value }
        assertTrue(onMain { vm.wrongPassword.value })
        assertEquals("The PDF still waits", 1, onMain { vm.locked.value.size })
        assertTrue(pending.file.isFile)

        onMain { vm.unlock(pending, PASSWORD) }
        waitUntil("the PDF to be opened") { vm.inputs.value.size == 1 }
    }

    /** A view model showing one protected copy of plain.pdf's five pages, not saved, and that copy. */
    private fun protectedResult(handle: SavedStateHandle = SavedStateHandle(), password: String = PASSWORD): Pair<PdfToolsViewModel, PdfFile> {
        val vm = newViewModel(handle)
        add(vm, plainFile())
        type(vm, password)
        onMain { vm.runProtectAll() }
        waitUntil("the copy to be made") { !vm.processing.value && vm.result.value != null }
        return vm to onMain { vm.result.value!!.single() }
    }

    /** The copy without the password that a preview draws from. */
    private val previewView = File(app.cacheDir, "pdf-inputs/-2-read.pdf")

    /** Types [password] into the preview's question and waits for the try to end. */
    private fun tryPassword(vm: PdfToolsViewModel, password: String) {
        onMain {
            vm.reader.asking.value!!.password = password
            vm.reader.unlockPreview()
        }
        waitUntil("the password to be tried") { vm.reader.asking.value?.trying != true }
    }

    /** Runs [block] with [vm]'s file work held, as behind a long save: a try begun in it is still under way as it ends. */
    private fun whileFileWorkWaits(vm: PdfToolsViewModel, block: () -> Unit) {
        val held = CountDownLatch(1)
        CoroutineScope(vm.fileOps).launch { held.await(30, TimeUnit.SECONDS) }
        try {
            block()
        } finally {
            held.countDown()
        }
    }

    @Test fun aProtectedResultShowsInAPreviewOnlyWithItsPassword() {
        val (vm, file) = protectedResult()
        val reader = vm.reader
        val result = onMain { vm.result.value }
        val bytes = file.file.readBytes()
        fun assertResultUntouched() {
            assertSame(result, onMain { vm.result.value })
            assertFalse("Not saved", onMain { vm.saved.value })
            assertArrayEquals(bytes, file.file.readBytes())
        }

        var failed = 0
        onMain { reader.openPreview(file) { failed++ } }
        val asked = onMain { reader.asking.value }!!
        assertEquals(file.name, asked.name)
        assertNull(onMain { reader.preview.value })
        assertFalse(previewView.exists())

        for (wrong in listOf("wrong", "$PASSWORD ", "tab\there")) {
            tryPassword(vm, wrong)
            onMain {
                assertSame("The question stays", asked, reader.asking.value)
                assertTrue(asked.wrong)
                assertEquals(wrong, asked.password)
                assertNull(reader.preview.value)
            }
            runBlocking { vm.awaitFileWork() }
            assertFalse(previewView.exists())
            assertResultUntouched()
        }
        // Were the copy itself handed to Android's renderer, or the refusal taken for a damaged PDF,
        // that would be said, and the preview closed.
        assertNull("Nothing said", runBlocking { withTimeoutOrNull(500) { vm.messages.first() } })
        assertEquals(0, failed)

        // Asked for again, as the screen does when it is made again: still the same question.
        onMain { reader.openPreview(file) { failed++ } }
        assertSame(asked, onMain { reader.asking.value })

        val job = reader.javaClass.getDeclaredField("previewJob").apply { isAccessible = true }
        onMain {
            asked.password = PASSWORD
            reader.unlockPreview()
            val first = checkNotNull(job.get(reader))
            reader.unlockPreview()
            assertSame("One try for a double tap", first, job.get(reader))
        }
        waitUntil("the pages to show") { reader.preview.value != null && reader.asking.value == null }
        assertEquals("What was typed went", "", onMain { asked.password })
        val session = onMain { reader.preview.value }!!
        assertEquals(5, session.document.pageCount)
        assertEquals("", session.shown.password)
        assertEquals("Drawn from the copy without the password", previewView, session.document.file)
        // Opens without one. It also has the comments and form fields drawn in, which the copy's text lacks.
        val shown = text(previewView)
        assertTrue(shown, text(file.file, PASSWORD).lines().all { it in shown })
        assertNotNull(runBlocking { session.document.page(0, 100, 140) })
        assertNeedsPassword(file.file)
        assertResultUntouched()

        onMain { reader.closePreview() }
        runBlocking { vm.awaitFileWork() }
        assertFalse("The copy without the password went", previewView.exists())
        assertNull(onMain { reader.preview.value })
        assertResultUntouched()

        // Each preview asks, and what the last one showed doesn't let a wrong password in.
        onMain { reader.openPreview(file) { failed++ } }
        assertEquals("", onMain { reader.asking.value!!.password })
        tryPassword(vm, "wrong")
        assertTrue(onMain { reader.asking.value!!.wrong })
        onMain { reader.closePreview() }
        assertNull(onMain { reader.asking.value })
        assertEquals(0, failed)
        assertResultUntouched()
    }

    @Test fun thePreviewsPasswordIsNeverInTheSavedState() {
        val handle = SavedStateHandle()
        val right = "Secret-preview-7731"
        val wrong = "Secret-wrong-2096"
        val (vm, file) = protectedResult(handle, right)
        // The control: what is kept of the result is there to be found this way.
        assertTrue(savedStateHolds(handle, "passwords"))
        onMain { vm.reader.openPreview(file) {} }
        onMain { vm.reader.asking.value!!.password = wrong }
        assertFalse("Typed", savedStateHolds(handle, wrong))
        tryPassword(vm, wrong)
        assertTrue(onMain { vm.reader.asking.value!!.wrong })
        assertFalse("Refused", savedStateHolds(handle, wrong))

        whileFileWorkWaits(vm) {
            onMain {
                vm.reader.asking.value!!.password = right
                vm.reader.unlockPreview()
            }
            assertFalse("Being tried", savedStateHolds(handle, right))
            assertTrue(onMain { vm.reader.asking.value!!.trying })
        }
        waitUntil("the pages to show") { vm.reader.preview.value != null && vm.reader.asking.value == null }
        assertFalse("Showing", savedStateHolds(handle, right))
        onMain { vm.reader.closePreview() }
        runBlocking { vm.awaitFileWork() }

        // As after Android closed Usugami with the preview open, or its copy half written: the copies
        // without the password go as it starts, and the preview asks again, with nothing typed.
        val half = File(previewView.path.replace(".pdf", ".tmp"))
        for (left in listOf(previewView, half)) left.writeText("left behind")
        val again = newViewModel(handle)
        val restored = onMain { again.result.value!!.single() }
        assertTrue(restored.hasPassword)
        assertFalse(previewView.exists())
        assertFalse(half.exists())
        onMain {
            assertNull(again.reader.preview.value)
            assertNull(again.reader.asking.value)
            again.reader.openPreview(restored) {}
            assertEquals("", again.reader.asking.value!!.password)
            assertFalse(again.reader.asking.value!!.wrong)
        }
    }

    @Test fun whatIsTypedWhileAnotherPasswordIsTriedIsNotCalledWrong() {
        val (vm, file) = protectedResult()
        onMain { vm.reader.openPreview(file) {} }
        val asked = onMain { vm.reader.asking.value }!!
        whileFileWorkWaits(vm) {
            onMain {
                asked.password = "correct hrose"
                vm.reader.unlockPreview()
            }
            // The slip is put right before the try ends.
            onMain {
                assertTrue(asked.trying)
                asked.password = PASSWORD
            }
        }
        waitUntil("the password to be tried") { !asked.trying }
        onMain {
            assertSame("The first one was refused", asked, vm.reader.asking.value)
            assertNull(vm.reader.preview.value)
            assertFalse("This one wasn't tried yet", asked.wrong)
            assertEquals(PASSWORD, asked.password)
            vm.reader.unlockPreview()
        }
        waitUntil("the pages to show") { vm.reader.preview.value != null && vm.reader.asking.value == null }
    }

    @Test fun aPreviewsCopyWithoutThePasswordGoesWithTheViewModel() {
        val (vm, file) = protectedResult()
        val store = ViewModelStore()
        onMain {
            // Put in a store as the activity's is, so that clearing the store clears it.
            ViewModelProvider(store, object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <V : ViewModel> create(modelClass: Class<V>): V = vm as V
            })[PdfToolsViewModel::class.java]
            vm.reader.openPreview(file) {}
        }
        tryPassword(vm, PASSWORD)
        waitUntil("the pages to show") { vm.reader.preview.value != null }
        assertTrue(previewView.exists())

        // Not finishing, as when Android only takes the activity away: no preview needs the copy then either.
        onMain { store.clear() }
        waitUntil("the copy without the password to be deleted") { !previewView.exists() }
        assertNull(onMain { vm.reader.preview.value })
    }

    @Test fun aProtectedCopyThatCannotBeReadClosesItsPreviewAndSaysSo() {
        val (vm, file) = protectedResult()
        var first = 0
        var newest = 0
        // The second time as the screen does when it is made again: only what it asks for then runs.
        onMain { vm.reader.openPreview(file) { first++ } }
        onMain { vm.reader.openPreview(file) { newest++ } }
        file.file.writeText("%PDF-1.7 damaged")
        tryPassword(vm, PASSWORD)
        assertEquals(onMain { vm.strings.getString(R.string.pdf_import_failed) }, message(vm))
        onMain {
            assertNull(vm.reader.asking.value)
            assertNull(vm.reader.preview.value)
            assertEquals(0, first)
            assertEquals(1, newest)
            assertNotNull(vm.result.value)
        }
    }

    private companion object {
        const val PASSWORD = "correct horse"

        /** protected.pdf's password. */
        const val OLD_PASSWORD = "test123"
    }
}
