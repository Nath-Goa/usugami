package io.github.nath_goa.usugami

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.pdmodel.PDDocument
import io.github.nath_goa.usugami.core.image.Compression
import io.github.nath_goa.usugami.data.AppLanguage
import io.github.nath_goa.usugami.data.AppLanguages
import io.github.nath_goa.usugami.data.PictureCompression
import io.github.nath_goa.usugami.data.tools.PdfCompression
import io.github.nath_goa.usugami.ui.MainViewModel
import io.github.nath_goa.usugami.ui.PdfToolsViewModel
import io.github.nath_goa.usugami.ui.SplitMode
import io.github.nath_goa.usugami.ui.UsugamiTheme
import io.github.nath_goa.usugami.ui.settings.SettingsScreen
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Pickers, saves and the state left behind when a tool closes. A late answer must never reach
 * a different result or leave a document empty while its PDF is still being saved.
 */
class MultiClickDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application
    private var scenario: ActivityScenario<MainActivity>? = null
    private var activity: MainActivity? = null
    private val monitors = ArrayList<Instrumentation.ActivityMonitor>()
    private val work = File(app.cacheDir, "output/test-multi")
    private val photos = File(app.cacheDir, "test-multi-photos")

    @Before fun setUp() {
        // The screens are in the phone's language, as [app]'s strings are.
        if (AppLanguages.reset(app)) Thread.sleep(1_000)
    }

    @After fun tearDown() {
        monitors.forEach(instrumentation::removeMonitor)
        compose.mainClock.autoAdvance = true
        scenario?.let { launched ->
            val vm = mainVm()
            val pdfVm = toolsVm()
            onMain { vm.clearAll() }
            // Its screens and their file work are over before the next test makes files of its own.
            launched.close()
            runBlocking {
                vm.awaitFileWork()
                pdfVm.awaitFileWork()
            }
        }
        work.deleteRecursively()
        photos.deleteRecursively()
    }

    private fun launch(): MainActivity {
        AppLanguages.skipChoice(app)
        val launched = ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java))
        scenario = launched
        launched.onActivity { activity = it }
        return activity!!.also {
            compose.waitForIdle()
            // Their cleanup of an earlier session's files would delete what the test makes.
            runBlocking {
                mainVm().awaitFileWork()
                toolsVm().awaitFileWork()
            }
        }
    }

    private fun mainVm(): MainViewModel = onMain { ViewModelProvider(activity!!)[MainViewModel::class.java] }
    private fun toolsVm(): PdfToolsViewModel = onMain { ViewModelProvider(activity!!)[PdfToolsViewModel::class.java] }

    private fun text(res: Int): String = app.getString(res)

    /** The button (or card, or menu item) labelled [label]. */
    private fun button(label: String) = compose.onNode(hasText(label) and hasClickAction())
    private fun button(label: Int) = button(text(label))

    private fun waitFor(what: String, condition: () -> Boolean) {
        try {
            compose.waitUntil(20_000) { condition() }
        } catch (e: Throwable) {
            throw AssertionError("Timed out waiting for $what", e)
        }
    }

    /** Waits for [text] on the screen, as once the screen showing it has opened. */
    private fun waitForText(text: String) = waitFor("\"$text\" on the screen") {
        compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }

    /**
     * Catches the screens of other apps that Usugami starts and [matches] (a picker, the share screen,
     * a PDF viewer), and answers each with the next of [results] (the last one answers any more).
     */
    private class Catch(private val actions: Array<out String>, private val results: List<Instrumentation.ActivityResult>) :
        Instrumentation.ActivityMonitor() {
        val started = CopyOnWriteArrayList<Intent>()

        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
            if (intent.action !in actions) return null
            started += intent
            return results.getOrNull(started.size - 1) ?: results.last()
        }
    }

    private fun catching(vararg actions: String, results: List<Instrumentation.ActivityResult> = listOf(cancelled())): Catch =
        Catch(actions, results).also {
            instrumentation.addMonitor(it)
            monitors += it
        }

    private fun cancelled() = Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)

    private var probes = 0

    /**
     * Returns once the answers [catching] gave the screens Usugami has started so far have reached
     * it: they arrive in order, so a probe started after them, and answered too, gets its answer last.
     */
    private fun awaitAnswers() {
        val answered = CountDownLatch(1)
        val probe = "${app.packageName}.test.PROBE"
        catching(probe)
        val launcher = onMain {
            activity!!.activityResultRegistry
                .register("test-probe-${probes++}", ActivityResultContracts.StartActivityForResult()) { answered.countDown() }
                .also { it.launch(Intent(probe)) }
        }
        try {
            assertTrue("The answers reached Usugami", answered.await(10, TimeUnit.SECONDS))
        } finally {
            onMain { launcher.unregister() }
        }
    }
    private fun picked(vararg uris: Uri) = Instrumentation.ActivityResult(
        Activity.RESULT_OK,
        Intent().apply {
            data = uris[0]
            clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        },
    )

    /** The photo picker, or the file picker where there is none. */
    private val photoPickers = arrayOf(MediaStore.ACTION_PICK_IMAGES, "androidx.activity.result.contract.action.PICK_IMAGES", Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_GET_CONTENT)

    /** An empty document, as the "Save as" screen makes one. */
    private fun newDocument(name: String): Pair<File, Uri> {
        val file = File(work, name).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(0)) }
        return file to providerUri(file)
    }

    /** A test PDF the way a picker gives it. */
    private fun pdf(fixture: String, name: String = fixture) =
        providerUri(copyAsset(fixture, File(work, "picked"), name))

    private fun photo(name: String): Uri {
        val file = File(photos, name).apply { parentFile!!.mkdirs() }
        val bitmap = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        return Uri.fromFile(file)
    }

    /** Opens the editor with [names] as its images. */
    private fun editorWith(vararg names: String): MainViewModel {
        val vm = mainVm()
        val uris = names.map(::photo)
        onMain { vm.addImages(uris) }
        waitFor("the images to be added") { vm.items.value.size == names.size && vm.pendingImports.value == 0 }
        compose.waitForIdle()
        return vm
    }

    /** Images to PDF, with one image made into a PDF named [name]; returns once the result shows. */
    private fun imagesResult(name: String): MainViewModel {
        val vm = editorWith("$name.jpg")
        onMain { vm.convert(merge = true, fileName = name, compression = Compression.RECOMMENDED) }
        waitFor("the PDF") { vm.result.value != null }
        waitForText(text(R.string.result_heading_one))
        compose.waitForIdle()
        // The lazy list may not have composed the buttons yet on a short screen.
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("actions")
        return vm
    }

    /** Opens the tool whose card on Home says [detail]. */
    private fun openTool(detail: Int): PdfToolsViewModel {
        // Tapped through its click action: a message at the bottom of Home may cover the card.
        onMain(button(detail).performScrollTo().tap())
        compose.waitForIdle()
        waitFor("the tool") { compose.onAllNodes(hasText(text(detail))).fetchSemanticsNodes().isEmpty() }
        return toolsVm()
    }

    private fun addPdf(pdfVm: PdfToolsViewModel) {
        val uri = pdf("alpha.pdf")
        onMain { pdfVm.addPdfs(listOf(uri), replace = true) }
        waitFor("the PDF to be added") { pdfVm.inputs.value.size == 1 && !pdfVm.importing.value }
        compose.waitForIdle()
    }

    /** Split PDF, every page of alpha.pdf (three pages) into a PDF of its own. */
    private fun splitResult(): PdfToolsViewModel {
        val pdfVm = openTool(R.string.tool_split_detail)
        addPdf(pdfVm)
        onMain { pdfVm.runSplit(SplitMode.EVERY_PAGE, "", combine = false, fileName = "alpha") }
        waitFor("the PDFs") { pdfVm.result.value?.size == 3 }
        waitForText(text(R.string.result_heading_many))
        compose.waitForIdle()
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("actions")
        return pdfVm
    }

    private fun zipEntries(file: File): List<String> = ZipInputStream(file.inputStream()).use { zip ->
        generateSequence { zip.nextEntry }.map { it.name }.toList()
    }

    @Test fun doubleTappingSaveAsOpensOnceAfterReturningFromThePicker() {
        val shown = launch()
        val vm = imagesResult("Double")
        val saveAs = button(R.string.save_as)
        // Let Android cover Usugami once. Intercept only the retry, so we can check what was saved.
        onMain(saveAs.tap())
        waitFor("the system picker to cover Usugami") { onMain { shown.lifecycle.currentState == Lifecycle.State.CREATED } }
        // The picker's keyboard takes the first Back when it has come up already, as on Android 8.
        val covered = { onMain { shown.lifecycle.currentState == Lifecycle.State.CREATED } }
        repeat(2) {
            if (!covered()) return@repeat
            assertTrue(instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
            val until = SystemClock.uptimeMillis() + 3_000
            while (covered() && SystemClock.uptimeMillis() < until) Thread.sleep(100)
        }
        waitFor("Usugami to resume") { onMain { shown.lifecycle.currentState == Lifecycle.State.RESUMED && shown.hasWindowFocus() } }
        assertFalse(vm.saved.value)

        val (first, firstUri) = newDocument("first.pdf")
        val create = catching(Intent.ACTION_CREATE_DOCUMENT, results = listOf(created(firstUri)))
        clickInOneFrame(saveAs)
        assertEquals("Save as screens opened", 1, create.started.size)
        waitFor("the PDF to be saved") { vm.saved.value && !vm.busySaving.value }
        assertArrayEquals(onMain { vm.result.value!!.single().file.readBytes() }, first.readBytes())
    }

    private fun created(uri: Uri) = Instrumentation.ActivityResult(
        Activity.RESULT_OK,
        Intent().setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION),
    )

    @Test fun doubleTappingSaveToFolderAndShareAllOpensEachOnce() {
        launch()
        val vm = splitResult()
        val chooser = catching(Intent.ACTION_CHOOSER)
        clickInOneFrame(button(R.string.share_all))
        assertEquals("Share screens opened", 1, chooser.started.size)

        // Intercepted screens don't pause the activity themselves.
        scenario!!.moveToState(Lifecycle.State.STARTED).moveToState(Lifecycle.State.RESUMED)
        val tree = catching(Intent.ACTION_OPEN_DOCUMENT_TREE)
        val folder = button(R.string.save_all_to_folder)
        clickInOneFrame(folder)
        awaitAnswers()
        assertEquals("Folder pickers opened", 1, tree.started.size)
        assertFalse(vm.saved.value)

        scenario!!.moveToState(Lifecycle.State.STARTED).moveToState(Lifecycle.State.RESUMED)
        onMain(folder.tap())
        awaitAnswers()
        assertEquals("Reopened after cancellation", 2, tree.started.size)
        assertFalse(vm.saved.value)
    }

    @Test fun quickZipTapsOpenOnlyTheFirstDestination() {
        launch()
        val vm = splitResult()
        val (zip, uri) = newDocument("saved.zip")
        val chooser = catching(Intent.ACTION_CHOOSER)
        val create = catching(Intent.ACTION_CREATE_DOCUMENT, results = listOf(created(uri)))
        val menu = button(R.string.zip_button)
        val save = button(R.string.zip_save)
        menu.performScrollTo().performClick()
        // So small a ZIP can be made before the second click on a busy device. Keep it waiting.
        val release = holdFileWork(vm)
        try {
            clickInOneFrame(button(R.string.zip_share), save) {
                assertNotNull("Share started making the ZIP", vm.zipProgress.value)
            }
        } finally {
            release()
        }
        waitFor("the ZIP to be shared") { chooser.started.isNotEmpty() }
        assertEquals(1, chooser.started.size)
        assertEquals("Save screens while sharing", 0, create.started.size)

        menu.performScrollTo().performClick()
        clickInOneFrame(save)
        assertEquals("Save screens opened", 1, create.started.size)
        waitFor("the ZIP to be saved") { vm.saved.value && !vm.saving.value }
        assertEquals(vm.result.value!!.map { it.name }, zipEntries(zip))
    }

    @Test fun doubleTappingAddPdfsOpensOnePickerAndBackClearsThePdfs() {
        val shown = launch()
        val pdfVm = openTool(R.string.tool_merge_detail)
        val open = catching(
            Intent.ACTION_OPEN_DOCUMENT,
            results = listOf(picked(pdf("alpha.pdf", "A.pdf"), pdf("beta.pdf", "B.pdf"))),
        )
        clickInOneFrame(button(R.string.add_pdfs))
        assertEquals("Pickers opened", 1, open.started.size)
        waitFor("the PDFs to be added") { pdfVm.inputs.value.isNotEmpty() && !pdfVm.importing.value }
        assertEquals(listOf("A.pdf", "B.pdf"), pdfVm.inputs.value.map { it.name })

        onMain { shown.onBackPressedDispatcher.onBackPressed() }
        waitForText(text(R.string.tool_merge_detail))
        waitFor("Home to release the PDFs") { pdfVm.inputs.value.isEmpty() }
    }

    @Test fun doubleTappingAddPhotosOpensOnePickerAndAddsOnce() {
        launch()
        openTool(R.string.tool_images_detail)
        val vm = mainVm()
        val pick = catching(*photoPickers, results = listOf(picked(photo("one.jpg")), picked(photo("two.jpg"))))
        clickInOneFrame(button(R.string.add_from_photos))
        waitFor("the photo to be added") { vm.items.value.isNotEmpty() && vm.pendingImports.value == 0 }
        compose.waitForIdle()
        assertEquals("Photo pickers opened", 1, pick.started.size)
        assertEquals(listOf("one.jpg"), vm.items.value.map { it.name })

        scenario!!.moveToState(Lifecycle.State.STARTED).moveToState(Lifecycle.State.RESUMED)
        onMain(button(R.string.add_images).tap())
        clickInOneFrame(button(R.string.pdf_file_mode), button(R.string.add_from_photos))
        waitFor("the second photo to be added") { vm.items.value.size == 2 && vm.pendingImports.value == 0 }
        compose.waitForIdle()
        assertEquals("Pickers opened", 2, pick.started.size)
        assertEquals(listOf("one.jpg", "two.jpg"), vm.items.value.map { it.name })
    }

    /** Back (or Start over, or images shared) right after "Save" in the ZIP's "Save as" screen doesn't throw away the ZIP file. */
    @Test fun aZipFileBeingSavedIsntCancelledByLeaving() {
        val shown = launch()
        val pdfVm = splitResult()
        val names = pdfVm.result.value!!.map { it.name }
        val (document, uri) = newDocument("kept.zip")
        onMain {
            pdfVm.saveZipTo(uri)
            // Before the ZIP's progress dialog shows.
            shown.onBackPressedDispatcher.onBackPressed()
        }
        waitFor("the ZIP file to be saved") { pdfVm.saved.value && !pdfVm.saving.value }
        assertNotNull("Still on the result screen", pdfVm.result.value)
        assertEquals(names, zipEntries(document))
        assertTrue(pdfVm.saved.value)

        val (second, secondUri) = newDocument("kept2.zip")
        onMain {
            pdfVm.saveZipTo(secondUri)
            pdfVm.startOver()
        }
        waitFor("the second ZIP file") { !pdfVm.saving.value }
        assertNotNull("Start over waits for the save", pdfVm.result.value)
        assertEquals(names, zipEntries(second))
    }

    /** Images shared while a ZIP file of Images to PDF's PDFs is being saved don't cancel it. */
    @Test fun aZipFileBeingSavedIsntCancelledBySharedImages() {
        launch()
        val vm = editorWith("first.jpg", "second.jpg")
        onMain { vm.convert(merge = false, fileName = "Trip", compression = Compression.RECOMMENDED) }
        waitFor("the PDFs") { vm.result.value?.size == 2 }
        compose.waitForIdle()
        val (document, uri) = newDocument("trip.zip")
        val shared = photo("shared.jpg")
        onMain {
            vm.saveZipTo(uri)
            vm.addImages(listOf(shared))
        }
        waitFor("the ZIP file") { vm.zipProgress.value == null && document.length() > 0 }
        assertEquals(listOf("first.pdf", "second.pdf"), zipEntries(document))
    }

    /**
     * A tool's ZIP file being saved goes on when images shared meanwhile open the editor, which frees
     * the tool's files: they are freed once it is saved.
     */
    @Test fun aToolsZipFileBeingSavedIsntCancelledBySharedImages() {
        launch()
        val pdfVm = splitResult()
        val names = pdfVm.result.value!!.map { it.name }
        // The tool reset the moment the save starts, as the editor resets it once it has settled.
        val (early, earlyUri) = newDocument("early.zip")
        onMain {
            pdfVm.saveZipTo(earlyUri)
            pdfVm.reset()
        }
        waitFor("the ZIP file to be saved") { !pdfVm.saving.value }
        runBlocking { pdfVm.awaitFileWork() }
        assertEquals(names, zipEntries(early))
        assertTrue("Said to be saved", pdfVm.saved.value)

        // As it happens: the PDFs saved once, so images shared during a second save open the editor
        // without asking, and the tool is reset once it shows.
        addPdf(pdfVm)
        onMain { pdfVm.runSplit(SplitMode.EVERY_PAGE, "", combine = false, fileName = "alpha") }
        waitFor("the PDFs") { pdfVm.result.value?.size == 3 }
        compose.waitForIdle()
        val (_, firstUri) = newDocument("first.zip")
        onMain { pdfVm.saveZipTo(firstUri) }
        waitFor("the first ZIP file") { pdfVm.saved.value && !pdfVm.saving.value }
        val vm = mainVm()
        val (document, uri) = newDocument("split.zip")
        val shared = photo("shared.jpg")
        onMain {
            pdfVm.saveZipTo(uri)
            vm.addImages(listOf(shared))
        }
        waitFor("the editor, and the tool reset") { vm.items.value.size == 1 && pdfVm.result.value == null }
        waitFor("the ZIP file to be saved") { !pdfVm.saving.value }
        runBlocking { pdfVm.awaitFileWork() }
        assertEquals(names, zipEntries(document))
    }

    /**
     * Images shared while a tool's ZIP file is being saved open the editor, and the ZIP file's
     * progress and Cancel show over it, rather than Create waiting for it with no reason given. Once
     * it is done, it holds the PDFs.
     */
    @Test fun aZipFileSavedBehindTheEditorShowsItsProgress() {
        launch()
        val pdfVm = splitResult()
        val names = pdfVm.result.value!!.map { it.name }
        // Saved once, so the shared images open the editor without asking.
        val (_, firstUri) = newDocument("first.zip")
        onMain { pdfVm.saveZipTo(firstUri) }
        waitFor("the first ZIP file") { pdfVm.saved.value && !pdfVm.saving.value }
        val vm = mainVm()
        val (document, uri) = newDocument("held.zip")
        val shared = photo("shared.jpg")
        // The tool's file work is held up, so the ZIP file waits its turn while the editor opens.
        val release = holdFileWork(pdfVm)
        try {
            onMain {
                pdfVm.saveZipTo(uri)
                vm.addImages(listOf(shared))
            }
            waitFor("the editor") { vm.items.value.size == 1 && vm.pendingImports.value == 0 }
            waitForText(text(R.string.zip_making))
            assertTrue("On the editor", compose.onAllNodes(hasText(text(R.string.convert)) and hasClickAction()).fetchSemanticsNodes().isNotEmpty())
            assertTrue("Cancel shows", compose.onAllNodes(hasText(text(R.string.cancel)) and hasClickAction()).fetchSemanticsNodes().isNotEmpty())
        } finally {
            release()
        }
        waitFor("the ZIP file to be saved") { !pdfVm.saving.value }
        runBlocking { pdfVm.awaitFileWork() }
        waitFor("the progress to go") { compose.onAllNodes(hasText(text(R.string.zip_making))).fetchSemanticsNodes().isEmpty() }
        assertEquals(names, zipEntries(document))
    }

    /** Holds up [vm]'s file work, which goes one task at a time, until the returned function is called. */
    private fun holdFileWork(vm: ViewModel): () -> Unit {
        val fileOps = vm.javaClass.getDeclaredField("fileOps").apply { isAccessible = true }.get(vm) as CoroutineDispatcher
        val held = CountDownLatch(1)
        val release = CountDownLatch(1)
        fileOps.dispatch(EmptyCoroutineContext, Runnable {
            held.countDown()
            release.await(30, TimeUnit.SECONDS)
        })
        assertTrue("File work held", held.await(10, TimeUnit.SECONDS))
        return { release.countDown() }
    }

    /**
     * A document picked in the "Save as" screen after leaving the result (Back before the screen
     * covered Usugami) gets nothing. Usugami says it wasn't saved, not that the PDF was cleared.
     */
    @Test fun aDocumentPickedAfterLeavingTheResultIsntSaved() {
        val shown = launch()
        val vm = imagesResult("Left")
        val (document, uri) = newDocument("left.pdf")
        val (zip, zipUri) = newDocument("left.zip")
        val create = catching(Intent.ACTION_CREATE_DOCUMENT, results = listOf(created(uri), created(zipUri)))
        val saveAs = button(R.string.save_as).tap()
        onMain {
            saveAs()
            shown.onBackPressedDispatcher.onBackPressed()
        }
        awaitAnswers()
        assertEquals("\"Save as\" screens opened", 1, create.started.size)
        val notSaved = text(R.string.msg_not_saved)
        waitForText(notSaved)
        assertNoText(app.resources.getQuantityString(R.plurals.msg_result_cleared, 1))
        assertEquals("Nothing was written into the document", 0, document.length())
        assertFalse(vm.saved.value)
        assertNull(vm.result.value)
        waitFor("the message to go") { compose.onAllNodes(hasText(notSaved)).fetchSemanticsNodes().isEmpty() }

        // A tool's ZIP file, the same.
        onMain { vm.startOver() }
        compose.waitForIdle()
        onMain { shown.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        val pdfVm = splitResult()
        button(R.string.zip_button).performScrollTo().performClick()
        compose.waitForIdle()
        val saveZip = button(R.string.zip_save).tap()
        onMain {
            saveZip()
            shown.onBackPressedDispatcher.onBackPressed()
        }
        awaitAnswers()
        assertEquals("\"Save as\" screens opened", 2, create.started.size)
        waitForText(notSaved)
        assertNoText(app.resources.getQuantityString(R.plurals.msg_result_cleared, 2))
        assertEquals("Nothing was written into the ZIP file", 0, zip.length())
        assertFalse(pdfVm.saved.value)
        assertNull(pdfVm.result.value)
    }

    private fun assertNoText(text: String) =
        assertTrue("\"$text\" on the screen", compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty())

    // ---- Each tap does one thing ----

    /** Two taps on "Save to Downloads" at double-tap speed save one copy, not "Name (1).pdf" as well. */
    @Test fun doubleTappingSaveToDownloadsSavesOneCopy() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        launch()
        val name = "Twice_${System.currentTimeMillis()}"
        try {
            val vm = imagesResult(name)
            val save = button(R.string.save_to_downloads)
            clickInOneFrame(save)
            waitFor("the PDF to be saved") { vm.saved.value && !vm.busySaving.value }
            // Even after saving finishes, another tap keeps the existing copy.
            onMain(save.tap())
            waitFor("the later save") { !vm.busySaving.value }
            assertEquals(listOf("$name.pdf"), downloads(app, name).map { it.second })

            // Saved again once the copy has gone.
            downloads(app, name).forEach { app.contentResolver.delete(it.first, null, null) }
            onMain(save.tap())
            waitFor("the PDF to be saved again") { downloads(app, name).size == 1 && !vm.busySaving.value }

            // And the same for a tool's PDF.
            onMain { vm.startOver() }
            compose.waitForIdle()
            onMain { activity!!.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            val pdfVm = openTool(R.string.tool_compress_detail)
            addPdf(pdfVm)
            onMain { pdfVm.runCompress(PdfCompression.RECOMMENDED, "${name}_tool") }
            waitFor("the compressed PDF") { pdfVm.result.value != null }
            compose.waitForIdle()
            compose.onNode(hasScrollToKeyAction()).performScrollToKey("actions")
            clickInOneFrame(save)
            waitFor("the PDF to be saved") { pdfVm.saved.value && !pdfVm.saving.value }
            onMain(save.tap())
            waitFor("the later save") { !pdfVm.saving.value }
            assertEquals(listOf("${name}_tool.pdf"), downloads(app, "${name}_tool").map { it.second })
        } finally {
            downloads(app, name).forEach { app.contentResolver.delete(it.first, null, null) }
        }
    }

    /**
     * "Save to Downloads" and "Save as" in the same frame: the document picked in the "Save as"
     * screen while the first save is under way gets the PDF too, rather than being left empty.
     */
    @Test fun aDocumentPickedDuringAnotherSaveIsSavedToo() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        launch()
        val name = "During_${System.currentTimeMillis()}"
        try {
            val vm = imagesResult(name)
            val (document, uri) = newDocument("during.pdf")
            onMain {
                vm.saveToDownloads()
                vm.saveTo(uri)
            }
            waitFor("both saves") { !vm.busySaving.value && document.length() > 0 }
            assertArrayEquals(onMain { vm.result.value!!.single().file.readBytes() }, document.readBytes())
            assertEquals(1, downloads(app, name).size)

            onMain { vm.startOver() }
            compose.waitForIdle()
            onMain { activity!!.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            val pdfVm = openTool(R.string.tool_compress_detail)
            addPdf(pdfVm)
            onMain { pdfVm.runCompress(PdfCompression.RECOMMENDED, "${name}_tool") }
            waitFor("the compressed PDF") { pdfVm.result.value != null }
            val (toolDocument, toolUri) = newDocument("during-tool.pdf")
            onMain {
                pdfVm.saveToDownloads()
                pdfVm.saveTo(toolUri)
            }
            waitFor("both saves") { !pdfVm.saving.value && toolDocument.length() > 0 }
            assertArrayEquals(onMain { pdfVm.result.value!!.single().file.readBytes() }, toolDocument.readBytes())
        } finally {
            downloads(app, name).forEach { app.contentResolver.delete(it.first, null, null) }
        }
    }

    @Test fun doubleTappingReverseOrderReversesOnce() {
        launch()
        val vm = editorWith("a.jpg", "b.jpg", "c.jpg")
        val sort = compose.onNode(hasContentDescription(text(R.string.sort)) and hasClickAction())
        sort.performClick()
        clickInOneFrame(button(R.string.sort_reverse))
        assertEquals(listOf("c.jpg", "b.jpg", "a.jpg"), vm.items.value.map { it.name })

        sort.performClick()
        onMain(button(R.string.sort_reverse).tap())
        assertEquals(listOf("a.jpg", "b.jpg", "c.jpg"), vm.items.value.map { it.name })
    }

    /** The second tap goes on from the first, which the screen doesn't show yet, rather than undoing it. */
    @Test fun aPictureLevelAndTheSwitchTappedBeforeTheScreenRedrawsBothHold() {
        launch()
        val vm = editorWith("a.jpg", "b.jpg")
        val before = vm.pictureCompression.value
        try {
            onMain { vm.changePictureCompression { PictureCompression(enabled = true, level = Compression.RECOMMENDED) } }
            button(R.string.convert).performClick()
            waitForText(text(R.string.compression_less))
            clickInOneFrame(button(R.string.compression_less), button(R.string.compress_pictures))
            assertEquals(PictureCompression(enabled = false, level = Compression.LESS), vm.pictureCompression.value)
        } finally {
            onMain { vm.changePictureCompression { before } }
        }
    }

    /** A workbook of one sheet with a number in each of its first [columns] columns, picked for Excel to PDF. */
    private fun pickWorkbook(columns: Int) {
        val rels = "http://schemas.openxmlformats.org/package/2006/relationships"
        val office = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        val workbook = zipOf(
            work.apply { mkdirs() },
            "Budget.xlsx",
            mapOf(
                "_rels/.rels" to """<Relationships xmlns="$rels"><Relationship Id="rId1" Type="$office/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
                "xl/workbook.xml" to """<workbook xmlns="$main" xmlns:r="$office"><sheets><sheet name="Budget" sheetId="1" r:id="rId1"/></sheets></workbook>""",
                "xl/_rels/workbook.xml.rels" to """<Relationships xmlns="$rels"><Relationship Id="rId1" Type="$office/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""",
                "xl/worksheets/sheet1.xml" to """<worksheet xmlns="$main"><sheetData><row r="1">${('A' until 'A' + columns).joinToString("") { """<c r="${it}1"><v>1234</v></c>""" }}</row></sheetData></worksheet>""",
            ),
        )
        val vm = mainVm()
        onMain { vm.pickDocuments(listOf(providerUri(workbook))) }
    }

    /** As above, for the two switches of Excel to PDF: neither undoes the other. */
    @Test fun twoSheetSwitchesTappedBeforeTheScreenRedrawsBothHold() {
        launch()
        pickWorkbook(columns = 1)
        val fitWidth = button(R.string.sheet_fit_width)
        val gridlines = button(R.string.sheet_gridlines)
        waitForText(text(R.string.sheet_gridlines))
        fitWidth.assertIsOn()
        gridlines.assertIsOff()
        clickInOneFrame(fitWidth, gridlines)
        compose.waitForIdle()
        fitWidth.assertIsOff()
        gridlines.assertIsOn()
    }

    /** As above, for a switch tapped right before Convert: the PDF is made with it. */
    @Test fun aSheetSwitchTappedRightBeforeConvertIsInThePdf() {
        launch()
        // Shrunk, they fit across one page; as they are, they don't.
        pickWorkbook(columns = 15)
        waitForText(text(R.string.sheet_fit_width))
        val fitWidth = button(R.string.sheet_fit_width)
        fitWidth.assertIsOn()
        clickInOneFrame(fitWidth, button(R.string.convert))
        val pdfVm = toolsVm()
        waitFor("the PDF") { pdfVm.result.value != null }
        val pages = PDDocument.load(pdfVm.result.value!!.single().file).use { it.numberOfPages }
        assertTrue("$pages page", pages > 1)
    }

    @Test fun pdfPasswordsStayOutOfAutofillEvenWhenShown() {
        launch()
        addPdf(openTool(R.string.tool_protect_detail))
        waitForText(text(R.string.protect_again))
        fun dataType(label: Int) = compose.onNode(hasSetTextAction() and hasText(text(label)))
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDataType)
        fun checkFields() {
            assertEquals(ContentDataType.None, dataType(R.string.pdf_password_hint))
            assertEquals(ContentDataType.None, dataType(R.string.protect_again))
            assertEquals(ContentDataType.Text, dataType(R.string.file_name))
        }
        checkFields()
        compose.onAllNodes(hasContentDescription(text(R.string.protect_show)))[0].performScrollTo().performClick()
        assertEquals(2, compose.onAllNodes(hasContentDescription(text(R.string.protect_hide))).fetchSemanticsNodes().size)
        checkFields()
    }

    /** Opening a tool again while it is still sliding away starts it afresh, and its choices are kept after that. */
    @Test fun reopeningAToolWhileItSlidesAwayStartsAfresh() {
        launch()
        val watermark = text(R.string.tool_watermark)
        compose.onNode(hasSetTextAction()).performTextInput(watermark)
        compose.waitForIdle()
        val pdfVm = openTool(R.string.tool_watermark_detail)
        addPdf(pdfVm)
        val field = compose.onNode(hasSetTextAction() and hasText(text(R.string.watermark_text)))
        field.performTextInput("DRAFT")
        compose.waitForIdle()

        compose.mainClock.autoAdvance = false
        onMain { activity!!.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(100)
        onMain(button(R.string.tool_watermark_detail).tap())
        compose.mainClock.advanceTimeBy(500)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        addPdf(pdfVm)
        fun typed() = compose.onNode(hasSetTextAction() and hasText(text(R.string.watermark_text)))
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
        assertEquals("The tool starts afresh", "", typed())

        // What is typed now is kept when the activity is recreated, as on rotation.
        compose.onNode(hasSetTextAction() and hasText(text(R.string.watermark_text))).performTextInput("FRESH")
        compose.waitForIdle()
        val old = activity!!
        scenario!!.recreate().onActivity { activity = it }
        assertTrue("Recreated", activity !== old)
        compose.waitForIdle()
        assertEquals("FRESH", typed())
    }

    /** Back in the frames between "Create PDF" and its progress showing doesn't offer to throw the images away. */
    @Test fun backRightAfterCreateDoesntAskToDiscard() {
        val shown = launch()
        val vm = editorWith("page.jpg")
        button(R.string.convert).performClick()
        compose.waitForIdle()
        val create = button(R.string.create_pdf).tap()
        onMain {
            create()
            shown.onBackPressedDispatcher.onBackPressed()
        }
        compose.waitForIdle()
        assertTrue("Asked to discard the images", compose.onAllNodes(hasText(text(R.string.discard_title))).fetchSemanticsNodes().isEmpty())
        waitFor("the PDF") { vm.result.value != null }
        assertEquals(1, vm.items.value.size)
    }

    @Test fun convertDuringAConversionDoesntReopenTheSheet() {
        launch()
        val vm = editorWith("page.jpg")
        val convert = button(R.string.convert)
        convert.performClick()
        // Conversion checks the input on fileOps before exporting. Keep it there through redraw.
        val release = holdFileWork(vm)
        try {
            clickInOneFrame(button(R.string.create_pdf), convert) {
                assertNotNull("Converting before the second click", vm.progress.value)
            }
            assertNoText(text(R.string.convert_title))
            assertNotNull("Still converting", vm.progress.value)
        } finally {
            release()
        }
        waitFor("the PDF") { vm.result.value != null }
    }

    /** A PDF picked after its tool has gone (Back before the picker covered Usugami) isn't loaded behind Home. */
    @Test fun aPdfPickedAfterLeavingTheToolIsIgnored() {
        val shown = launch()
        val pdfVm = openTool(R.string.tool_split_detail)
        val open = catching(Intent.ACTION_OPEN_DOCUMENT, results = listOf(picked(pdf("alpha.pdf"))))
        val pick = button(R.string.pick_pdf).tap()
        // Home doesn't settle (and free the tool's files) while the clock is stopped.
        compose.mainClock.autoAdvance = false
        onMain {
            pick()
            shown.onBackPressedDispatcher.onBackPressed()
        }
        awaitAnswers()
        val inputs = pdfVm.inputs.value.size
        val importing = pdfVm.importing.value
        compose.mainClock.autoAdvance = true
        assertEquals("Pickers opened", 1, open.started.size)
        assertEquals("PDFs loaded behind Home", 0, inputs)
        assertFalse(importing)
    }

    @Test fun doubleTappingShareOpenOrSourceCodeOpensOnce() {
        val shown = launch()
        val vm = imagesResult("Shared")
        val chooser = catching(Intent.ACTION_CHOOSER)
        clickInOneFrame(button(R.string.share))
        assertEquals("Share screens opened", 1, chooser.started.size)
        scenario!!.moveToState(Lifecycle.State.STARTED).moveToState(Lifecycle.State.RESUMED)

        val view = catching(Intent.ACTION_VIEW)
        val reader = toolsVm().reader
        // A restarted preview would still show just one page. The first job must survive both taps.
        val job = reader.javaClass.getDeclaredField("previewJob").apply { isAccessible = true }
        lateinit var first: Any
        clickInOneFrame(button(R.string.open)) { first = checkNotNull(job.get(reader)) }
        val page = app.getString(R.string.reader_page_of, 1, 1)
        waitForText(page)
        assertSame("Preview restarted", first, onMain { job.get(reader) })
        assertEquals("PDF viewers opened", 0, view.started.size)
        assertEquals("Previews shown", 1, compose.onAllNodes(hasText(page)).fetchSemanticsNodes().size)
        assertEquals(vm.result.value!!.single().name, reader.preview.value!!.shown.name)
        // Back closes it, over the result as it was.
        onMain { shown.onBackPressedDispatcher.onBackPressed() }
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("heading")
        waitForText(text(R.string.result_heading_one))
        assertNull(reader.preview.value)

        onMain { vm.startOver() }
        compose.waitForIdle()
        onMain { shown.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNode(hasContentDescription(text(R.string.settings)) and hasClickAction()).performClick()
        compose.waitForIdle()
        clickInOneFrame(button(R.string.settings_github))
        assertEquals("Browser pages opened", 1, view.started.size)
    }

    /** Changing your mind in the language dialog before Usugami has switched applies the last choice. */
    @Test fun aSecondLanguageChoiceBeforeTheSwitchIsApplied() {
        val shown = launch()
        val chosen = CopyOnWriteArrayList<AppLanguage>()
        // As if the switch hadn't landed yet: the choices are only noted.
        onMain {
            shown.setContent {
                UsugamiTheme {
                    SettingsScreen(SnackbarHostState(), onBack = {}, onChooseLanguage = { chosen += it }, onChooseAppearance = {}, onSourceCode = {}, onFeedback = {}, onDonate = {}, onAbout = {})
                }
            }
        }
        compose.waitForIdle()
        val shownLanguage = AppLanguage.shownIn(shown)
        val other = AppLanguage.entries.first { it != shownLanguage }
        button(R.string.settings_language).performClick()
        onMain(compose.onNode(hasText(other.nativeName) and isSelectable()).tap())
        compose.waitForIdle()
        assertEquals(listOf(other), chosen.toList())

        button(R.string.settings_language).performClick()
        compose.onNode(hasText(other.nativeName) and isSelectable()).assertIsSelected()
        onMain(compose.onNode(hasText(shownLanguage.nativeName) and isSelectable()).tap())
        compose.waitForIdle()
        assertEquals(listOf(other, shownLanguage), chosen.toList())
    }
}
