package io.github.nath_goa.usugami

import android.app.Application
import android.content.Intent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.pdmodel.PDDocument
import io.github.nath_goa.usugami.core.ReadFrom
import io.github.nath_goa.usugami.core.page.RedactBox
import io.github.nath_goa.usugami.core.page.Redaction
import io.github.nath_goa.usugami.core.page.ShapeItem
import io.github.nath_goa.usugami.core.page.ShapeKind
import io.github.nath_goa.usugami.core.page.TextItem
import io.github.nath_goa.usugami.data.AppLanguages
import io.github.nath_goa.usugami.ui.MainViewModel
import io.github.nath_goa.usugami.ui.PdfToolsViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Editing while a drag or stroke is in progress, controls are fading, or saving and adding pages
 * are waiting for file work. Page choices must also survive changes to the selection.
 */
class EditorsMultiClickDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application
    private var activity: MainActivity? = null

    @Before fun setUp() {
        // A language picked by another test: the screens are in the phone's language, as app's strings are.
        if (AppLanguages.reset(app)) Thread.sleep(1_000)
    }

    @After fun tearDown() {
        rule.mainClock.autoAdvance = true
        activity?.let { onMain { it.finish() } }
        File(app.cacheDir, "output/test-picked").deleteRecursively()
    }

    private fun string(id: Int, vararg args: Any): String = app.getString(id, *args)

    private fun exists(matcher: SemanticsMatcher) = rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(matcher: SemanticsMatcher) = rule.waitUntil(15_000) { exists(matcher) }

    /** A test PDF the way a picker gives it. */
    private fun pdf(fixture: String) =
        providerUri(copyAsset(fixture, File(app.cacheDir, "output/test-picked")))

    /** Starts Usugami, opens the one-PDF tool [title] from Home and puts alpha.pdf (three pages) in it. */
    private fun openWithAlpha(title: Int): PdfToolsViewModel {
        AppLanguages.skipChoice(app)
        val intent = Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val main = (instrumentation.startActivitySync(intent) as MainActivity).also { activity = it }
        val tool = hasText(string(title)) and hasClickAction()
        waitFor(tool)
        rule.onNode(tool).performScrollTo().performClick()
        // Home's settings button is always on its screen.
        rule.waitUntil(10_000) { !exists(hasContentDescription(string(R.string.settings))) }
        val vm = onMain { ViewModelProvider(main)[PdfToolsViewModel::class.java] }
        onMain { vm.addPdfs(listOf(pdf("alpha.pdf")), replace = true) }
        rule.waitUntil(10_000) { vm.inputs.value.size == 1 }
        return vm
    }

    /** The one thread [vm]'s file work (reading a page's size, saving) is done on, in turn. */
    private fun fileOps(vm: PdfToolsViewModel) =
        PdfToolsViewModel::class.java.getDeclaredField("fileOps").apply { isAccessible = true }.get(vm) as CoroutineDispatcher

    /** Stops file work until the latch it returns is counted down. */
    private fun holdFileOps(vm: PdfToolsViewModel): CountDownLatch {
        val busy = CountDownLatch(1)
        fileOps(vm).dispatch(EmptyCoroutineContext, Runnable { busy.await(30, TimeUnit.SECONDS) })
        return busy
    }

    /** Waits for the file work asked for so far to be done, and the screen to catch up with it. */
    private fun awaitFileOps(vm: PdfToolsViewModel) {
        val done = CountDownLatch(1)
        fileOps(vm).dispatch(EmptyCoroutineContext, Runnable { done.countDown() })
        assertTrue("File work done", done.await(30, TimeUnit.SECONDS))
        instrumentation.waitForIdleSync()
        rule.waitForIdle()
    }

    // Redact PDF

    /**
     * Redact PDF with box A (page 1), B (page 2) and C (page 1), A chosen, its controls in view.
     * The box's buttons pressed together are in [RedactQuickTapsDeviceTest].
     */
    private fun redactWithThreeBoxes(): Pair<PdfToolsViewModel, List<RedactBox>> {
        val vm = openWithAlpha(R.string.tool_redact)
        // Boxes can be added once the page is drawn.
        waitFor(hasText(string(R.string.redact_add_box)) and isEnabled())
        onMain {
            // A sits low on the page, close to the controls under it, so both show at once.
            vm.addRedactBox(RedactBox(0, 0.15f, 0.84f, 0.55f, 0.92f))
            vm.addRedactBox(RedactBox(1, 0.1f, 0.1f, 0.5f, 0.2f))
            vm.addRedactBox(RedactBox(0, 0.5f, 0.1f, 0.9f, 0.2f))
            vm.showRedactPage(0)
            vm.selectRedactBox(0)
        }
        val boxes = vm.redactBoxes.value
        assertEquals(3, boxes.size)
        rule.onNode(hasText(string(R.string.redact_delete_box)) and hasClickAction()).performScrollTo()
        return vm to boxes
    }

    @Test fun redactBoxDeletedWhileDraggedStaysDeletedAndTheOthersStay() {
        val (vm, boxes) = redactWithThreeBoxes()
        val (a, b, c) = boxes
        val preview = rule.onNode(hasContentDescription(app.resources.getQuantityString(R.plurals.redact_preview_description, 2, 1, 2)))
        val size = preview.fetchSemanticsNode().size
        val start = Offset((a.left + a.right) / 2 * size.width, (a.top + a.bottom) / 2 * size.height)
        // One finger drags A; another deletes it before the first lifts.
        preview.performTouchInput {
            down(0, start)
            moveBy(0, Offset(viewConfiguration.touchSlop + 8f, 0f))
            moveBy(0, Offset(24f, 0f))
        }
        rule.onNode(hasText(string(R.string.redact_delete_box)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNode(hasContentDescription(app.resources.getQuantityString(R.plurals.redact_preview_description, 1, 1, 1))).performTouchInput { up(0) }
        rule.waitForIdle()
        assertEquals(listOf(b, c), vm.redactBoxes.value)
    }

    @Test fun redactBoxDraggedIsFoundWhereItIsNowAndGivesWayToItsButtons() {
        val (vm, boxes) = redactWithThreeBoxes()
        val (_, b, c) = boxes
        fun preview(count: Int) = rule.onNode(hasContentDescription(app.resources.getQuantityString(R.plurals.redact_preview_description, count, 1, count)))
        preview(2).performScrollTo()
        val size = preview(2).fetchSemanticsNode().size
        fun startDrag(box: RedactBox, count: Int) {
            preview(count).performTouchInput {
                down(0, Offset((box.left + box.right) / 2 * size.width, (box.top + box.bottom) / 2 * size.height))
                moveBy(0, Offset(viewConfiguration.touchSlop + 8f, 0f))
                moveBy(0, Offset(24f, 0f))
            }
            rule.waitForIdle()
        }

        // One finger drags C; meanwhile A, before it in the list, is chosen and deleted (with a
        // screen reader's "next box", say). C still moves, and B stays as it is.
        startDrag(c, 2)
        assertEquals("Dragging C chooses it", 2, vm.redactSelected.value)
        onMain {
            vm.selectRedactBox(0)
            vm.deleteChosenRedactBox()
        }
        rule.waitForIdle()
        preview(1).performTouchInput { up(0) }
        rule.waitForIdle()
        val (left, moved) = vm.redactBoxes.value
        assertEquals(b, left)
        assertTrue("C moved right", moved.left > c.left + 0.01f)
        assertEquals(c.top, moved.top, 1e-4f)
        assertEquals(c.width, moved.width, 1e-4f)

        // A button pressed with another finger mid-drag wins, as in Annotate: the drag is over.
        startDrag(moved, 1)
        rule.onNode(hasContentDescription(string(R.string.redact_wider)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        preview(1).performTouchInput {
            moveBy(0, Offset(24f, 0f))
            up(0)
        }
        rule.waitForIdle()
        assertEquals(listOf(b, Redaction.clamp(Redaction.resized(moved, Redaction.STEP, 0f))), vm.redactBoxes.value)
    }

    // Annotate, in the reader

    /** Starts Usugami, opens alpha.pdf (three pages) in the reader, as a file picked on Home is, and taps Annotate. */
    private fun annotateAlpha(): PdfToolsViewModel {
        AppLanguages.skipChoice(app)
        val intent = Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val main = (instrumentation.startActivitySync(intent) as MainActivity).also { activity = it }
        val mainVm = onMain { ViewModelProvider(main)[MainViewModel::class.java] }
        onMain { mainVm.open(pdf("alpha.pdf"), null, ReadFrom.HOME) }
        val annotate = hasContentDescription(string(R.string.reader_annotate)) and hasClickAction()
        waitFor(annotate)
        rule.onNode(annotate).performClick()
        return onMain { ViewModelProvider(main)[PdfToolsViewModel::class.java] }
    }

    private fun editWithAlpha(): PdfToolsViewModel {
        val vm = annotateAlpha()
        // The tools work once the page's size is known.
        waitFor(hasText(string(R.string.edit_shape)) and hasClickAction() and isEnabled())
        return vm
    }

    private fun openShapeMenu() {
        rule.onNode(hasText(string(R.string.edit_shape)) and hasClickAction()).performScrollTo().performClick()
        waitFor(hasText(string(R.string.edit_item_rectangle)) and hasClickAction())
        rule.waitForIdle()
    }

    @Test fun editQuickTapsAddTextOnceAndOnlyTheFirstShape() {
        val vm = editWithAlpha()
        fun button(label: Int) = rule.onNode(hasText(string(label)) and hasClickAction())
        button(R.string.export_kind_text).performSemanticsAction(SemanticsActions.OnClick)
        val field = hasSetTextAction() and hasAnyAncestor(isDialog())
        waitFor(field)
        rule.onNode(field).performTextInput("Hello")
        clickInOneFrame(button(R.string.crop_done))
        assertEquals(listOf("Hello"), vm.editItems.value.map { (it as TextItem).text })
        assertFalse(exists(isDialog()))

        openShapeMenu()
        clickInOneFrame(button(R.string.edit_item_rectangle), button(R.string.edit_item_ellipse))
        assertEquals(listOf(ShapeKind.RECTANGLE), vm.editItems.value.filterIsInstance<ShapeItem>().map { it.kind })
    }

    @Test fun editTapWithAJitterOnlyChoosesAndKeepsRedo() {
        val vm = editWithAlpha()
        openShapeMenu()
        rule.onNode(hasText(string(R.string.edit_item_filled_rectangle)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(5_000) { vm.editItems.value.size == 1 }
        // A move, then Undo: Redo can bring the move back.
        rule.onNode(hasContentDescription(string(R.string.edit_move_right))).performScrollTo().performClick()
        rule.waitUntil(5_000) { vm.canUndoEdit.value }
        rule.onNode(hasContentDescription(string(R.string.undo))).performScrollTo().performClick()
        rule.waitUntil(5_000) { vm.canRedoEdit.value }
        val placed = vm.editItems.value.single()
        // It is let go of, so the tap has something to do: choose it.
        onMain { vm.selectEditItem(null) }
        rule.waitForIdle()
        assertNull(vm.editSelected.value)
        // A real finger's tap on the box, in the middle of the page, moves a pixel or two.
        rule.onNode(hasContentDescription(string(R.string.edit_preview_description, 1))).performScrollTo().performTouchInput {
            down(center)
            moveBy(Offset(1.5f, 0f))
            moveBy(Offset(0f, -1f))
            up()
        }
        rule.waitForIdle()
        assertEquals("The tap chooses it", placed.id, vm.editSelected.value)
        assertEquals("and doesn't move it", placed, vm.editItems.value.single())
        assertTrue("A tap leaves Redo as it was", vm.canRedoEdit.value)

        // A drag still moves it all the way the finger went, as one change for Undo.
        val preview = rule.onNode(hasContentDescription(string(R.string.edit_preview_description, 1)))
        val width = preview.fetchSemanticsNode().size.width
        preview.performTouchInput { swipe(center, center + Offset(width / 5f, 0f), durationMillis = 300) }
        rule.waitForIdle()
        val moved = vm.editItems.value.single() as ShapeItem
        val pageWidth = (placed as ShapeItem).x1 + placed.x2
        assertEquals(pageWidth / 5f, moved.x1 - placed.x1, pageWidth / 50f)
        assertEquals(placed.y1, moved.y1, 0.5f)
        assertFalse(vm.canRedoEdit.value)
        rule.onNode(hasContentDescription(string(R.string.undo))).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(placed, vm.editItems.value.single())
    }

    @Test fun editSaveShowsAtOnceThatItIsWorkingEvenWhileFilesAreBusy() {
        val vm = editWithAlpha()
        openShapeMenu()
        rule.onNode(hasText(string(R.string.edit_item_rectangle)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(5_000) { vm.editItems.value.size == 1 }
        // Other file work, such as a large PDF's preview being prepared, holds up the save.
        val busy = holdFileOps(vm)
        val save = hasText(string(R.string.pdf_edit_action)) and hasClickAction()
        try {
            rule.onNode(save).performClick()
            rule.waitForIdle()
            assertTrue("Saving shows at once", vm.processing.value)
            rule.onNode(save).assertIsNotEnabled()
            // Nothing more can be added meanwhile: it would be left out of the PDF.
            rule.onNode(hasText(string(R.string.edit_shape)) and hasClickAction()).performScrollTo().performClick()
            rule.waitForIdle()
            assertFalse(exists(hasText(string(R.string.edit_item_ellipse)) and hasClickAction()))
        } finally {
            busy.countDown()
        }
        rule.waitUntil(20_000) { vm.result.value != null }
        assertEquals(1, vm.editItems.value.size)
    }

    @Test fun editTextOrShapeTappedWithSaveDoesNotOpenOverTheSaving() {
        val vm = editWithAlpha()
        openShapeMenu()
        rule.onNode(hasText(string(R.string.edit_item_rectangle)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(5_000) { vm.editItems.value.size == 1 }
        val placed = vm.editItems.value
        assertEquals(ShapeKind.RECTANGLE, (placed.single() as ShapeItem).kind)
        val save = hasText(string(R.string.pdf_edit_action)) and hasClickAction()
        val text = hasText(string(R.string.export_kind_text)) and hasClickAction()
        val shape = hasText(string(R.string.edit_shape)) and hasClickAction()
        rule.onNode(text).performScrollTo()
        for (tool in listOf(text, shape)) {
            // The PDF is made from the pages as they are at Save: the text dialog or Shape menu,
            // opened in the same moment, would add what it leaves out. They stay closed.
            val busy = holdFileOps(vm)
            try {
                clickInOneFrame(rule.onNode(tool), rule.onNode(save))
                assertTrue("Saving", vm.processing.value)
                assertFalse("No text dialog", exists(hasSetTextAction() and hasAnyAncestor(isDialog())))
                assertFalse("No Shape menu", exists(hasText(string(R.string.edit_item_ellipse)) and hasClickAction()))
                onMain { vm.cancel() }
            } finally {
                busy.countDown()
            }
            rule.waitUntil(10_000) { !vm.processing.value }
            rule.waitForIdle()
            assertFalse("Nor once the saving stops", exists(hasSetTextAction() and hasAnyAncestor(isDialog())))
            assertFalse(exists(hasText(string(R.string.edit_item_ellipse)) and hasClickAction()))
        }
        // Whatever the order of the taps, nothing more is added while saving.
        val busy = holdFileOps(vm)
        try {
            onMain {
                vm.runEdit("edited")
                assertFalse(vm.addEditItem((placed.single() as ShapeItem).copy(id = vm.newEditItemId())))
            }
        } finally {
            busy.countDown()
        }
        rule.waitUntil(20_000) { vm.result.value != null }
        assertEquals(placed, vm.editItems.value)
    }

    // Page tools

    @Test fun reorganizeQuickTurnsAndDoubleResetUndoOneStepAtATime() {
        val vm = openWithAlpha(R.string.tool_reorganize)
        val first = hasContentDescription(string(R.string.pdf_page_number, 1)) and hasClickAction()
        waitFor(first)
        rule.onNode(first).performScrollTo().performClick()
        val turn = hasContentDescription(string(R.string.rotate_page_right, 1))
        waitFor(turn)
        clickInOneFrame(rule.onNode(turn))
        assertEquals(180, vm.pages.value.first().rotation)
        val undo = rule.onNode(hasContentDescription(string(R.string.undo)))
        undo.performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(90, vm.pages.value.first().rotation)

        // Remove still finds the page before its new rotation has been drawn.
        val remaining = vm.pages.value.drop(1)
        clickInOneFrame(rule.onNode(turn), rule.onNode(hasContentDescription(string(R.string.remove_page, 1))))
        assertEquals(remaining, vm.pages.value)

        clickInOneFrame(rule.onNode(hasText(string(R.string.pdf_reset_pages)) and hasClickAction()))
        assertEquals(vm.originalPages(), vm.pages.value)
        undo.performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(remaining, vm.pages.value)
    }

    @Test fun reorganizeBlankPageAskedForWhileFilesAreBusyIsAddedOnceAndSaved() {
        val vm = openWithAlpha(R.string.tool_reorganize)
        val first = hasContentDescription(string(R.string.pdf_page_number, 1)) and hasClickAction()
        waitFor(first)
        rule.onNode(first).performScrollTo().performClick()
        // A change first, so the PDF can be saved.
        rule.onNode(hasContentDescription(string(R.string.rotate_page_right, 1))).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(5_000) { vm.pages.value.first().rotation == 90 }
        val add = hasText(string(R.string.reorganize_add)) and hasClickAction()
        val blank = hasText(string(R.string.reorganize_add_blank)) and hasClickAction()
        val save = hasText(string(R.string.pdf_edit_action)) and hasClickAction()
        rule.onNode(save).assertIsEnabled()
        // The page's size is read with the other file work, which is busy (a large PDF's preview, say).
        val busy = holdFileOps(vm)
        try {
            rule.onNode(add).performScrollTo().performClick()
            waitFor(blank)
            clickInOneFrame(rule.onNode(blank))
            assertTrue("Adding shows at once", vm.importing.value)
            // Until the page is there, it can't be asked for again, and the PDF can't be saved without it.
            rule.onNode(add).assertIsNotEnabled()
            rule.onNode(save).assertIsNotEnabled()
            // Asked for again some other way meanwhile, at the end, it adds no other page.
            onMain {
                vm.addBlankPage(null)
                vm.addBlankPage(vm.pages.value.last())
            }
        } finally {
            busy.countDown()
        }
        awaitFileOps(vm)
        rule.waitUntil(10_000) { !vm.importing.value }
        rule.waitForIdle()
        // The one blank page asked for first, after the chosen page.
        assertEquals(listOf(false, true, false, false), vm.pages.value.map { it.isBlank })
        rule.onNode(save).assertIsEnabled().performClick()
        rule.waitUntil(20_000) { vm.result.value != null }
        assertEquals(4, PDDocument.load(vm.result.value!!.single().file).use { it.numberOfPages })
    }

    // Reorganize PDF and Split PDF's page pickers

    @Test fun reorganizeTwoPagesTappedTogetherAreBothSelected() {
        openWithAlpha(R.string.tool_reorganize)
        val page = { n: Int -> hasContentDescription(string(R.string.pdf_page_number, n)) and hasClickAction() }
        waitFor(page(3))
        clickInOneFrame(rule.onNode(page(2)), rule.onNode(page(3)))
        val field = rule.onNode(hasSetTextAction() and hasText(string(R.string.reorganize_pages_field)))
        field.assert(hasText("2-3"))
        assertTrue(exists(hasText(string(R.string.reorganize_selected_count, 2, 3))))
        // Each tap goes on from the one before: page 2 unselected, page 1 selected.
        clickInOneFrame(rule.onNode(page(2)), rule.onNode(page(1)))
        field.assert(hasText("1,3"))
    }

    @Test fun splitKeepsPagesTappedTogetherInSelectionOrder() {
        openWithAlpha(R.string.tool_split)
        val page = { n: Int -> hasContentDescription(string(R.string.pdf_page_number, n)) and hasClickAction() }
        waitFor(page(3))
        clickInOneFrame(rule.onNode(page(2)), rule.onNode(page(3)))
        val field = rule.onNode(hasSetTextAction() and hasText(string(R.string.pdf_selected)))
        field.assert(hasText("2-3"))
        // In the order tapped: page 3 goes, and page 1 comes after page 2.
        clickInOneFrame(rule.onNode(page(3)), rule.onNode(page(1)))
        field.assert(hasText("2,1"))
    }

    @Test fun splitWithWrongPagesTappedRepeatedlySaysSoOnce() {
        openWithAlpha(R.string.tool_split)
        val field = hasSetTextAction() and hasText(string(R.string.pdf_selected))
        waitFor(field)
        rule.onNode(field).performScrollTo().performTextInput("abc")
        val split = rule.onNode(hasText(string(R.string.pdf_split_action)) and hasClickAction())
        val message = hasText(string(R.string.pdf_pages_format))
        clickInOneFrame(split)
        waitFor(message)
        clickInOneFrame(split)
        // One short snackbar lasts four seconds. A queued copy would still be showing.
        rule.mainClock.advanceTimeBy(5_000)
        assertFalse("The error was repeated", exists(message))
        split.performSemanticsAction(SemanticsActions.OnClick)
        waitFor(message)
    }

    @Test fun aMessageLostAsTheScreenGoesShowsTheNextTime() {
        val vm = onMain { PdfToolsViewModel(app, SavedStateHandle()) }
        val screen = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        try {
            val shown = Collections.synchronizedList(mutableListOf<String>())
            fun showMessages() = onMain { screen.launch { vm.messages.collect { shown += it } } }
            val first = showMessages()
            instrumentation.waitForIdleSync()
            // A message is handed to the screen just as it goes (the phone turned, say), before it
            // could show it.
            onMain {
                vm.editFull()
                first.cancel()
            }
            instrumentation.waitForIdleSync()
            assertTrue(shown.isEmpty())
            // The next screen shows the next one like it.
            showMessages()
            instrumentation.waitForIdleSync()
            onMain { vm.editFull() }
            instrumentation.waitForIdleSync()
            assertEquals(listOf(string(R.string.edit_full)), shown.toList())
        } finally {
            screen.cancel()
            runBlocking { vm.awaitFileWork() }
        }
    }

    // Annotate, continued

    private fun editWithFilledRectangle(): Pair<PdfToolsViewModel, ShapeItem> {
        val vm = editWithAlpha()
        openShapeMenu()
        rule.onNode(hasText(string(R.string.edit_item_filled_rectangle)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(5_000) { vm.editItems.value.size == 1 }
        rule.waitForIdle()
        return vm to vm.editItems.value.single() as ShapeItem
    }

    @Test fun editControlsFadingAwayChangeNothing() {
        val (vm, placed) = editWithFilledRectangle()
        // A new shape is red.
        val blue = hasContentDescription(string(R.string.color_blue)) and hasClickAction()
        val fill = hasContentDescription(string(R.string.edit_fill)) and hasClickAction()
        rule.onNode(blue).performScrollTo()
        rule.mainClock.autoAdvance = false
        // Page 2 is chosen in the strip: the shape on page 1 is let go, and its controls fade away…
        rule.onNode(hasContentDescription(string(R.string.pdf_page_number, 2)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeByFrame()
        // …and are used while they still show.
        rule.onNode(blue).performSemanticsAction(SemanticsActions.OnClick)
        rule.onNode(fill).performSemanticsAction(SemanticsActions.OnClick)
        rule.onNode(hasContentDescription(string(R.string.page_numbers_size)) and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            .performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(placed, vm.editItems.value.single())
        // Undo takes back adding it, not a change made out of sight.
        rule.onNode(hasContentDescription(string(R.string.undo))).performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(vm.editItems.value.isEmpty())
    }

    /** Where [item] is on the preview [node] of a page the shape [placed] was put in the middle of. */
    private fun centerOf(item: ShapeItem, placed: ShapeItem, node: SemanticsNodeInteraction): Offset {
        val size = node.fetchSemanticsNode().size
        return Offset((item.x1 + item.x2) / 2 / (placed.x1 + placed.x2) * size.width, (item.y1 + item.y2) / 2 / (placed.y1 + placed.y2) * size.height)
    }

    @Test fun editDragGivesWayToWhatAnotherFingerDoes() {
        val (vm, placed) = editWithFilledRectangle()
        val preview = rule.onNode(hasContentDescription(string(R.string.edit_preview_description, 1)))
        preview.performScrollTo()
        fun startDrag() {
            val at = centerOf(vm.editItems.value.single() as ShapeItem, placed, preview)
            preview.performTouchInput {
                down(0, at)
                moveBy(0, Offset(viewConfiguration.touchSlop + 8f, 0f))
                moveBy(0, Offset(24f, 0f))
            }
            rule.waitForIdle()
        }
        fun endDrag(on: SemanticsNodeInteraction = preview) {
            on.performTouchInput {
                moveBy(0, Offset(24f, 0f))
                moveBy(0, Offset(24f, 0f))
                up(0)
            }
            rule.waitForIdle()
        }

        // A colour picked with another finger mid-drag stays, and the drag stops there.
        startDrag()
        assertNotEquals(placed, vm.editItems.value.single())
        rule.onNode(hasContentDescription(string(R.string.color_blue)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        val blue = vm.editItems.value.single() as ShapeItem
        assertNotEquals(placed.color, blue.color)
        endDrag()
        assertEquals(blue, vm.editItems.value.single())

        // Undo mid-drag stays undone, and Redo can bring the drag back.
        startDrag()
        val dragged = vm.editItems.value.single()
        rule.onNode(hasContentDescription(string(R.string.undo))).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(blue, vm.editItems.value.single())
        endDrag()
        assertEquals(blue, vm.editItems.value.single())
        assertTrue("Redo is kept", vm.canRedoEdit.value)
        rule.onNode(hasContentDescription(string(R.string.redo))).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(dragged, vm.editItems.value.single())

        // Another page chosen mid-drag: the item no longer moves out of sight.
        startDrag()
        rule.onNode(hasContentDescription(string(R.string.pdf_page_number, 2)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        val left = vm.editItems.value.single()
        endDrag(rule.onNode(hasContentDescription(string(R.string.edit_preview_description, 2))))
        assertEquals(left, vm.editItems.value.single())
    }

    // Sign PDF's pad

    private fun openSignaturePad(): Pair<PdfToolsViewModel, SemanticsNodeInteraction> {
        val vm = openWithAlpha(R.string.tool_sign)
        val draw = hasText(string(R.string.sign_draw)) and hasClickAction()
        waitFor(draw)
        rule.onNode(draw).performScrollTo().performClick()
        val pad = hasContentDescription(string(R.string.sign_pad))
        waitFor(pad)
        rule.waitForIdle()
        val node = rule.onNode(pad)
        // A first stroke.
        node.performTouchInput { swipe(Offset(width * 0.2f, height * 0.5f), Offset(width * 0.5f, height * 0.4f), 200) }
        rule.waitForIdle()
        return vm to node
    }

    private fun startStroke(pad: SemanticsNodeInteraction) {
        pad.performTouchInput {
            down(0, Offset(width * 0.55f, height * 0.5f))
            moveBy(0, Offset(30f, 10f))
            moveBy(0, Offset(30f, -10f))
            moveBy(0, Offset(30f, 10f))
        }
        rule.waitForIdle()
    }

    @Test fun signaturePadClearedMidStrokeStaysEmpty() {
        val (_, pad) = openSignaturePad()
        val clear = hasText(string(R.string.sign_clear)) and hasClickAction()
        val done = hasText(string(R.string.crop_done)) and hasClickAction()
        rule.onNode(done).assertIsEnabled()
        // One finger signs on; another taps Clear.
        startStroke(pad)
        rule.onNode(clear).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        pad.performTouchInput {
            moveBy(0, Offset(30f, 0f))
            up(0)
        }
        rule.waitForIdle()
        rule.onNode(done).assertIsNotEnabled()
        rule.onNode(clear).assertIsNotEnabled()
    }

    @Test fun signatureDoneMidStrokeKeepsTheStrokeDrawn() {
        val (vm, pad) = openSignaturePad()
        startStroke(pad)
        rule.onNode(hasText(string(R.string.crop_done)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(2, vm.signature.value!!.strokes.size)
    }
}
