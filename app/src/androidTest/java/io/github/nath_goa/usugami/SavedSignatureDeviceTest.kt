package io.github.nath_goa.usugami

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.test.platform.app.InstrumentationRegistry
import io.github.nath_goa.usugami.core.page.SignatureFile
import io.github.nath_goa.usugami.core.page.SignatureStrokes
import io.github.nath_goa.usugami.data.AppLanguages
import io.github.nath_goa.usugami.data.tools.SavedSignature
import io.github.nath_goa.usugami.data.tools.Signature
import io.github.nath_goa.usugami.data.tools.SignatureInk
import io.github.nath_goa.usugami.ui.PdfToolsViewModel
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The signature kept on the phone: only while asked for, and gone from everywhere once deleted. */
class SavedSignatureDeviceTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val file = File(app.noBackupFilesDir, "signature")
    private val temp = File(app.noBackupFilesDir, "signature.tmp")
    private val models = ArrayList<PdfToolsViewModel>()

    private val first = Signature(listOf(floatArrayOf(100f, 100f, 300f, 160f, 500f, 100f), floatArrayOf(600f, 200f)), SignatureInk.BLUE)
    private val second = Signature(listOf(floatArrayOf(10f, 20f, 900f, 480f)), SignatureInk.BLACK)

    private fun newViewModel() = onMain { PdfToolsViewModel(app, SavedStateHandle()) }.also { models += it }

    /** Off, and no file. */
    private fun forget() {
        SavedSignature(app).setKeep(false)
        temp.delete()
    }

    @Before fun setUp() = forget()

    @After fun tearDown() {
        cleanUp(models)
        for (vm in models) settle(vm)
        forget()
    }

    private fun settle(vm: PdfToolsViewModel) = runBlocking { vm.awaitSignatureWork() }

    private fun keepAndDraw(vm: PdfToolsViewModel, signature: Signature) {
        onMain {
            vm.setKeepSignature(true)
            vm.setSignature(signature)
        }
        settle(vm)
    }

    private fun assertSame(expected: Signature, actual: Signature?) {
        assertEquals(expected.ink, actual!!.ink)
        assertEquals(expected.strokes.size, actual.strokes.size)
        for (i in expected.strokes.indices) assertArrayEquals(expected.strokes[i], actual.strokes[i], 0f)
    }

    private fun opened(vm: PdfToolsViewModel): Signature? {
        onMain { vm.openSavedSignature() }
        pollUntil("the saved signature", 10_000, 50, true) { vm.signature.value != null }
        return onMain { vm.signature.value }
    }

    @Test fun nothingIsKeptUnlessAskedFor() {
        val vm = newViewModel()
        assertFalse(onMain { vm.keepSignature.value })
        onMain { vm.setSignature(first) }
        settle(vm)
        assertFalse(file.exists())
        assertFalse(temp.exists())
        assertFalse(onMain { vm.signatureSaved.value })
    }

    @Test fun aWriteWhileTheSwitchIsOffWritesNothing() {
        val store = SavedSignature(app)
        assertEquals(SavedSignature.WriteResult.OK, store.write(first))
        assertFalse(file.exists())
        assertFalse(temp.exists())
        assertNull(store.read())
    }

    @Test fun aKeptSignatureIsThereNextTime() {
        keepAndDraw(newViewModel(), first)
        val next = newViewModel()
        assertTrue(onMain { next.keepSignature.value && next.signatureSaved.value })
        assertNull("Not read before Sign PDF opens", onMain { next.signature.value })
        assertSame(first, opened(next))
    }

    @Test fun turningItOnKeepsTheOneInUse() {
        val vm = newViewModel()
        onMain { vm.setSignature(first) }
        onMain { vm.setKeepSignature(true) }
        settle(vm)
        assertTrue(onMain { vm.signatureSaved.value })
        assertSame(first, SavedSignature(app).read())
    }

    @Test fun drawingAnotherReplacesIt() {
        val vm = newViewModel()
        keepAndDraw(vm, first)
        onMain { vm.setSignature(second) }
        settle(vm)
        assertSame(second, SavedSignature(app).read())
        assertFalse(temp.exists())
    }

    @Test fun aWriteThatFailsLeavesNoSignatureSaved() {
        val store = SavedSignature(app)
        store.setKeep(true)
        assertEquals(SavedSignature.WriteResult.OK, store.write(first))
        assertTrue(file.isFile)
        // A folder in the temporary file's place can't be written to.
        assertTrue(temp.mkdir())
        assertEquals(SavedSignature.WriteResult.FAILED, store.write(second))
        assertFalse("The replaced one must not come back", file.exists())
        assertFalse(temp.exists())
        assertFalse(store.exists.value)
        assertNull(store.read())
    }

    @Test fun aFailedSaveIsSaidAndTheSwitchStaysOn() {
        val vm = newViewModel()
        keepAndDraw(vm, first)
        assertTrue(temp.mkdir())
        onMain { vm.setSignature(second) }
        val said = runBlocking { withTimeout(30_000) { vm.messages.first() } }
        settle(vm)
        assertEquals(AppLanguages.localized(app).resources.getString(R.string.sign_keep_failed), said)
        assertFalse(file.exists())
        assertFalse(onMain { vm.signatureSaved.value })
        assertTrue(onMain { vm.keepSignature.value })
        assertSame(second, onMain { vm.signature.value })
    }

    @Test fun turningItOffDeletesTheFileAtOnce() {
        val vm = newViewModel()
        keepAndDraw(vm, first)
        assertTrue(file.isFile)
        onMain {
            vm.setKeepSignature(false)
            assertFalse(file.exists())
            assertFalse(vm.signatureSaved.value)
        }
        assertSame(first, onMain { vm.signature.value })
        val next = SavedSignature(app)
        assertFalse(next.keep.value)
        assertFalse(next.exists.value)
        assertNull(next.read())
    }

    @Test fun aSaveStillWaitingDoesNotBringTheFileBack() {
        val vm = newViewModel()
        onMain {
            vm.setKeepSignature(true)
            vm.setSignature(first)
            vm.setKeepSignature(false)
        }
        settle(vm)
        assertFalse(file.exists())
        assertFalse(temp.exists())
    }

    @Test fun deletingInSettingsForgetsItEverywhere() {
        val vm = newViewModel()
        keepAndDraw(vm, first)
        onMain {
            vm.deleteSavedSignature()
            assertNull(vm.signature.value)
        }
        settle(vm)
        assertFalse(file.exists())
        assertFalse(onMain { vm.keepSignature.value })
        assertFalse(onMain { vm.signatureSaved.value })
        // The flow still follows what is drawn next, which is not kept.
        onMain { vm.setSignature(second) }
        settle(vm)
        assertSame(second, onMain { vm.signature.value })
        assertFalse(file.exists())
    }

    private fun assertIgnoredAndDeleted(bytes: ByteArray) {
        SavedSignature(app).setKeep(true)
        file.writeBytes(bytes)
        val vm = newViewModel()
        onMain { vm.openSavedSignature() }
        pollUntil("the damaged file to be deleted", 10_000, 50, false) { !file.exists() }
        settle(vm)
        assertNull(onMain { vm.signature.value })
        assertFalse(onMain { vm.signatureSaved.value })
        assertTrue("The choice stays", onMain { vm.keepSignature.value })
    }

    @Test fun aDamagedFileIsDeletedAndIgnored() {
        val whole = SignatureFile.encode(SignatureStrokes(first.ink.ordinal, first.strokes))
        assertIgnoredAndDeleted(Random(4500).nextBytes(64))
        assertIgnoredAndDeleted(whole.copyOf(whole.size - 1))
        assertIgnoredAndDeleted(ByteArray(SignatureFile.maxBytes(Signature.MAX_POINTS) + 100).also { whole.copyInto(it) })
    }

    @Test fun oneInUseIsNotReplacedByTheSavedOne() {
        keepAndDraw(newViewModel(), first)
        val vm = newViewModel()
        // Drawn while the saved one is being read: its answer, whenever it comes, leaves theirs.
        onMain {
            vm.openSavedSignature()
            vm.setSignature(second)
        }
        settle(vm)
        onMain { vm.openSavedSignature() }
        settle(vm)
        assertSame(second, onMain { vm.signature.value })
    }

    @Test fun aFileLeftWithTheSwitchOffIsDeleted() {
        file.writeBytes(SignatureFile.encode(SignatureStrokes(0, first.strokes)))
        val vm = newViewModel()
        assertFalse(file.exists())
        assertFalse(onMain { vm.signatureSaved.value })
    }

    @Test fun aLeftOverTemporaryFileIsRemoved() {
        SavedSignature(app).setKeep(true)
        temp.writeText("half written")
        SavedSignature(app)
        assertFalse(temp.exists())
    }

    @Test fun itIsInTheFolderAndroidNeverBacksUp() {
        keepAndDraw(newViewModel(), first)
        assertTrue(file.isFile)
        for (dir in listOfNotNull(app.cacheDir, app.filesDir, app.externalCacheDir, app.getExternalFilesDir(null))) {
            assertTrue(dir.walk().none { it.name.startsWith("signature") })
        }
    }
}
