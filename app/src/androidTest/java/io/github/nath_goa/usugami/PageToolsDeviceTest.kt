package io.github.nath_goa.usugami

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Parcel
import androidx.lifecycle.SavedStateHandle
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSInputStream
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNull
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureElement
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationSquareCircle
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDNamedDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDComboBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDListBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDXFAResource
import com.tom_roush.pdfbox.text.PDFTextStripper
import io.github.nath_goa.usugami.data.redact.XObjectCleanup
import io.github.nath_goa.usugami.data.tools.Flattening
import io.github.nath_goa.usugami.data.tools.NothingToFlatten
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.data.tools.PdfPageRef
import io.github.nath_goa.usugami.data.tools.PdfToolsEngine
import io.github.nath_goa.usugami.data.tools.ToolJob
import io.github.nath_goa.usugami.ui.PdfTool
import io.github.nath_goa.usugami.ui.PdfToolsViewModel
import io.github.nath_goa.usugami.ui.SplitMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap

/** Reorganize PDF and Flatten PDF, checked by reading the result back and by rendering it. */
class PageToolsDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application
    private val engine = PdfToolsEngine(app)
    private val results = File(app.getExternalFilesDir(null), "test-results").apply { mkdirs() }
    private var nextId = 3001L
    private var vm: PdfToolsViewModel? = null

    @After fun tearDown() = cleanUp(listOfNotNull(vm), File(app.cacheDir, "output/test-picked"))

    private fun import(file: File): PdfInput = engine.import(Uri.fromFile(file), nextId++)

    private fun made(name: String) = File(app.cacheDir, name)

    private fun asset(name: String): File = made(name).also { target ->
        instrumentation.context.assets.open(name).use { input -> target.outputStream().use(input::copyTo) }
    }

    private fun save(file: File, name: String): File = file.copyTo(File(results, name), overwrite = true)

    private fun text(file: File): String = PDDocument.load(file).use { PDFTextStripper().getText(it) }

    /** Each page's text, without its line breaks. */
    private fun pageTexts(file: File): List<String> = PDDocument.load(file).use { doc ->
        (1..doc.numberOfPages).map { number ->
            PDFTextStripper().apply {
                startPage = number
                endPage = number
            }.getText(doc).trim()
        }
    }

    private fun waitUntil(what: String, timeout: Long = 15_000, condition: () -> Boolean) =
        pollUntil(what, timeout, 50, true, condition = condition)

    /** A test PDF the way a picker gives it: a content:// URI with a display name. */
    private fun picked(file: File): Uri {
        val copy = File(app.cacheDir, "output/test-picked/${file.name}").apply { parentFile!!.mkdirs() }
        file.copyTo(copy, overwrite = true)
        return providerUri(copy)
    }

    @Test fun deletedPagesAreGoneFromTheFile() {
        val source = import(chapters(made("chapters.pdf")))
        assertTrue("The fixture holds the words checked below", everythingIn(source.file).contains("SECRET VALUE"))
        val result = engine.reorganize(source, emptyList(), pagesOf(source, 0, 2, 4), "chapters_reorganized")
        assertEquals("chapters_reorganized.pdf", result.file.name)
        val deleted = save(result.file, "pages_deleted.pdf")
        assertEquals(listOf("PAGE ONE", "PAGE THREE", "PAGE FIVE"), pageTexts(deleted))

        // Nothing of pages 2 and 4 is left anywhere in the file: not their text, not page 4's form field.
        val everything = everythingIn(deleted)
        for (gone in listOf("PAGE TWO", "PAGE FOUR", "SECRET VALUE", "Chapter TWO", "Chapter FOUR")) {
            assertFalse("\"$gone\" is still in the file", everything.contains(gone))
        }
        PDDocument.load(deleted).use { doc ->
            // Their bookmarks went; the others still lead to their pages.
            val outline = doc.documentCatalog.documentOutline
            val items = outline.children().toList()
            assertEquals(listOf("Chapter ONE", "Chapter THREE", "Chapter FIVE"), items.map { it.title })
            assertEquals(3, outline.cosObject.getInt(COSName.COUNT))
            for ((index, item) in items.withIndex()) assertSame(doc.getPage(index).cosObject, item.findDestinationPage(doc).cosObject)
            // The link to page 3 still works; the one to page 4 leads nowhere now.
            val links = doc.getPage(0).annotations.filterIsInstance<PDAnnotationLink>()
            assertEquals(2, links.size)
            assertSame(doc.getPage(1).cosObject, (links[0].destination as PDPageDestination).page.cosObject)
            assertNull((links[1].destination as PDPageDestination).page)
            // Page 4's field went with it; page 1's stays, filled in.
            val form = doc.documentCatalog.acroForm
            assertEquals(listOf("keep"), form.fields.map { it.fullyQualifiedName })
            assertEquals("KEEP VALUE", form.getField("keep").valueAsString)
        }
    }

    @Test fun mergePagesLeftOutAreGoneFromTheFile() {
        val chapters = import(chapters(made("merge_chapters.pdf")))
        val alpha = import(asset("alpha.pdf"))
        val pages = listOf(PdfPageRef(chapters.id, 0), PdfPageRef(alpha.id, 0), PdfPageRef(chapters.id, 2))
        val merged = save(engine.merge(listOf(chapters, alpha), pages, "merged").file, "merged_pages.pdf")
        assertEquals(3, pageTexts(merged).size)
        // The pages left out of the merge took their bookmarks and form fields with them.
        val everything = everythingIn(merged)
        for (gone in listOf("PAGE TWO", "PAGE FOUR", "PAGE FIVE", "SECRET VALUE", "Chapter FOUR", "ALPHA TWO")) {
            assertFalse("\"$gone\" is still in the file", everything.contains(gone))
        }
        assertTrue(everything.contains("KEEP VALUE"))
    }

    /**
     * Merge's page mode shares its page list and moves with Reorganize PDF (which inserts pages
     * and keeps Undo): pages of PDFs added to a merge still go at the end, the moves still land,
     * and no copy or scratch file is left once the merge is done and the tool is left.
     */
    @Test fun mergePageModeStillWorksAndLeavesNoWorkingFiles() {
        val inputDir = File(app.cacheDir, "pdf-inputs")
        val outputDir = File(app.cacheDir, "output/tools")
        val scratchDir = File(app.cacheDir, "pdfbox")
        val vm = onMain { PdfToolsViewModel(app, SavedStateHandle()) }.also { vm = it }
        onMain { vm.reset() }
        waitUntil("earlier copies to be cleared") { inputDir.list().isNullOrEmpty() }

        onMain { vm.addPdfs(listOf(picked(asset("alpha.pdf")), picked(asset("beta.pdf"))), replace = false) }
        waitUntil("both PDFs to be added") { vm.inputs.value.size == 2 && !vm.importing.value }
        val (alpha, beta) = onMain { vm.inputs.value }
        val a = (0..2).map { PdfPageRef(alpha.id, it) }
        val b = (0..1).map { PdfPageRef(beta.id, it) }
        assertEquals("Merge adds pages at the end", a + b, onMain { vm.pages.value })
        assertEquals(setOf("${alpha.id}.pdf", "${beta.id}.pdf"), inputDir.list()!!.toSet())

        // The buttons, a drag, a turn and a page left out.
        onMain {
            vm.movePageBy(b[0], -3)
            vm.removePage(a[1])
            vm.rotatePage(a[2], 90)
            vm.beginPageDrag()
            vm.movePage(b[1], a[0])
            vm.endPageDrag()
        }
        val order = listOf(b[0], b[1], a[0], a[2].copy(rotation = 90))
        assertEquals(order, onMain { vm.pages.value })

        onMain { vm.runMerge(pageMode = true, fileName = "merged_pages") }
        waitUntil("the merge") { vm.result.value != null && !vm.processing.value }
        val result = onMain { vm.result.value!!.single() }
        assertEquals("merged_pages.pdf", result.file.name)
        val merged = save(result.file, "merge_page_mode.pdf")
        val texts = pageTexts(merged).map { page -> page.filterNot(Char::isWhitespace) }
        assertEquals(4, texts.size)
        for ((index, expected) in listOf("BETAONE", "BETATWO", "ALPHAONE", "ALPHATHREE").withIndex()) {
            assertTrue("Page ${index + 1} says ${texts[index]}", texts[index].contains(expected))
        }
        val everything = everythingIn(merged)
        assertTrue("The words are findable in the file", everything.contains("ALPHA THREE"))
        assertFalse("The page left out is gone", everything.contains("ALPHA TWO"))
        PDDocument.load(merged).use { doc -> assertEquals(listOf(0, 0, 0, 90), doc.pages.map { it.rotation }) }

        // Only the result is in the output folder, and PDFBox left no scratch files.
        assertEquals(listOf("merged_pages.pdf"), outputDir.list()!!.toList())
        assertTrue("Scratch files: ${scratchDir.list()?.toList()}", scratchDir.list().isNullOrEmpty())

        // Back to editing, a PDF removed: its copy goes with its pages.
        onMain {
            vm.backToEditing()
            vm.removeInput(beta.id)
        }
        assertEquals(listOf(a[0], a[2].copy(rotation = 90)), onMain { vm.pages.value })
        waitUntil("beta's copy to be deleted") { inputDir.list()?.toSet() == setOf("${alpha.id}.pdf") }

        // Leaving the tool frees everything else.
        onMain { vm.reset() }
        waitUntil("the copies and the result to be deleted") { inputDir.list().isNullOrEmpty() && outputDir.list().isNullOrEmpty() }
        assertFalse(onMain { vm.canUndo.value })
        assertTrue(onMain { vm.pages.value.isEmpty() })
    }

    /**
     * A part of a split holds only its own pages, though their links, comments and form fields
     * point at the others: nothing of those (their text, a form field's value) comes along.
     */
    @Test fun splitPartsHoldOnlyTheirOwnPages() {
        val source = import(chapters(made("split_chapters.pdf")))
        val part = save(engine.split(source, listOf(listOf(0)), "part").single().file, "split_page_one.pdf")
        assertEquals(listOf("PAGE ONE"), pageTexts(part))
        val everything = everythingIn(part)
        for (gone in listOf("PAGE TWO", "PAGE THREE", "PAGE FOUR", "PAGE FIVE", "SECRET VALUE")) {
            assertFalse("\"$gone\" is in the part", everything.contains(gone))
        }
        assertTrue("Page 1's own field stays", everything.contains("KEEP VALUE"))

        val parts = engine.split(source, PAGE_WORDS.indices.map { listOf(it) }, "each")
        for ((index, file) in parts.withIndex()) {
            val all = everythingIn(file.file)
            for ((other, word) in PAGE_WORDS.withIndex()) {
                assertEquals("Part ${index + 1} has \"PAGE $word\"", index == other, all.contains("PAGE $word"))
            }
            assertEquals("Only page 4's part has its field", index == 3, all.contains("SECRET VALUE"))
        }

        // Fields that nest by page share their parents: each part still has only its page's values.
        val nested = import(nestedFormPdf(made("split_nested.pdf")))
        for ((index, half) in engine.split(nested, listOf(listOf(0), listOf(1)), "nested").withIndex()) {
            val all = everythingIn(half.file)
            assertEquals("Part ${index + 1} has page 1's value", index == 0, all.contains("NEAR VALUE"))
            assertEquals("Part ${index + 1} has page 2's value", index == 1, all.contains("FAR VALUE"))
        }
    }

    /**
     * Split's PDFs are named by their pages after the name typed. A single one is named as typed,
     * unless that is the PDF's own name, which it would take. Their ZIP file is named as typed, or
     * after the PDF's own name with "_split".
     */
    @Test fun splitPdfsAreNamedByTheirPages() {
        val vm = onMain { PdfToolsViewModel(app, SavedStateHandle()) }.also { vm = it }
        onMain { vm.addPdfs(listOf(picked(asset("alpha.pdf"))), replace = true) }
        waitUntil("the PDF to be added") { vm.inputs.value.size == 1 && !vm.importing.value }
        fun split(mode: SplitMode, text: String, combine: Boolean, name: String): List<String> {
            onMain { vm.runSplit(mode, text, combine, name) }
            waitUntil("the PDFs") { vm.result.value != null && !vm.processing.value }
            return onMain { vm.result.value!!.map { it.name } }
        }
        val own = onMain { vm.defaultName(PdfTool.SPLIT) }
        assertEquals("alpha", own)
        assertEquals(listOf("alpha_p1-2.pdf", "alpha_p3.pdf"), split(SplitMode.CUSTOM, "1-2;3", combine = false, own))
        assertEquals(listOf("alpha_p3,1.pdf"), split(SplitMode.SELECTED, "3,1", combine = true, own))
        assertEquals(listOf("Chosen.pdf"), split(SplitMode.SELECTED, "3,1", combine = true, "Chosen"))
        assertEquals("A ZIP file named as typed", "Chosen.zip", onMain { vm.zipFileName() })
        // Typed with ".pdf", the PDF's own name is still its own.
        assertEquals(listOf("alpha_p1.pdf", "alpha_p2.pdf", "alpha_p3.pdf"), split(SplitMode.EVERY_PAGE, "", combine = false, "alpha.pdf"))
        assertEquals("Their ZIP file", "alpha_split.zip", onMain { vm.zipFileName() })
    }

    /**
     * Page 1's links to page 3, itself and by name, still work in a part that has both, also after
     * an earlier part left page 3 out; its link to page 4, left out, leads nowhere. A link to a
     * damaged name doesn't stop the split.
     */
    @Test fun linksBetweenPagesOfAPartStillWork() {
        val file = made("split_links.pdf")
        PDDocument.load(chapters(made("split_chapters_links.pdf"))).use { doc ->
            fun leaf(name: String, value: COSBase) = COSDictionary().apply {
                setItem(COSName.NAMES, COSArray().apply { add(COSString(name)); add(value) })
                setItem(COSName.LIMITS, COSArray().apply { add(COSString(name)); add(COSString(name)) })
            }
            val names = COSArray().apply {
                add(leaf("bad", COSString("not a place")))
                add(leaf("three", PDPageFitDestination().apply { setPage(doc.getPage(2)) }.cosObject))
            }
            doc.documentCatalog.cosObject.setItem(COSName.NAMES, COSDictionary().apply { setItem(COSName.DESTS, COSDictionary().apply { setItem(COSName.KIDS, names) }) })
            val first = doc.getPage(0)
            first.annotations = first.annotations + listOf("three", "bad").map { name ->
                PDAnnotationLink().apply {
                    rectangle = PDRectangle(72f, 520f, 200f, 20f)
                    destination = PDNamedDestination(name)
                }
            }
            doc.save(file)
        }
        val source = import(file)
        val part = save(engine.split(source, listOf(listOf(0, 1), listOf(0, 2)), "links")[1].file, "split_links.pdf")
        PDDocument.load(part).use { doc ->
            val (toThree, toFour, byName) = doc.getPage(0).annotations.filterIsInstance<PDAnnotationLink>().take(3).map { it.destination as PDPageDestination }
            assertSame("The link leads to page 2 of the part", doc.getPage(1).cosObject, toThree.page?.cosObject)
            assertNull(toFour.page)
            assertSame("The link by name leads to page 2 of the part", doc.getPage(1).cosObject, byName.page?.cosObject)
        }
        assertFalse(everythingIn(part).contains("PAGE FOUR"))
    }

    /**
     * Pages that share one list of resources (also inherited from the page tree) each draw their own
     * image: a page deleted, left out or split off takes its image with it, and the pages that stay
     * still show theirs.
     */
    @Test fun picturesOfRemovedPagesGoThoughPagesShareResources() {
        val alpha = import(asset("alpha.pdf"))
        for (inherited in listOf(false, true)) {
            val source = import(sharedResources(made("shared_$inherited.pdf"), inherited))
            assertTrue("The fixture holds every image", IMAGE_MARKERS.all { everythingIn(source.file).contains(it) })
            fun assertImages(file: File, kept: List<Int>, what: String) {
                val everything = everythingIn(file)
                for ((index, marker) in IMAGE_MARKERS.withIndex()) {
                    assertEquals("$what (inherited: $inherited) has image ${index + 1}", index in kept, everything.contains(marker))
                }
            }
            fun assertDrawn(file: File, pages: Int) {
                for (index in 0 until pages) {
                    val bitmap = render(file, index)
                    assertTrue("Page ${index + 1} shows its image", count(bitmap, 110, 310, 490, 490) { Color.red(it) < 120 } > 30_000)
                }
            }

            val deleted = engine.reorganize(source, emptyList(), pagesOf(source, 0, 2), "deleted").file
            assertEquals(listOf("PAGE ONE", "PAGE THREE"), pageTexts(deleted))
            assertImages(deleted, listOf(0, 2), "Pages removed")
            assertDrawn(deleted, 2)

            val reorganized = engine.reorganize(source, emptyList(), listOf(PdfPageRef(source.id, 2), PdfPageRef(source.id, 0)), "reorganized").file
            assertImages(reorganized, listOf(2, 0), "Reorganize")
            assertDrawn(reorganized, 2)

            val pages = listOf(PdfPageRef(source.id, 0), PdfPageRef(alpha.id, 0), PdfPageRef(source.id, 2))
            val merged = engine.merge(listOf(source, alpha), pages, "merged").file
            assertImages(merged, listOf(0, 2), "Merge")

            val parts = engine.split(source, listOf(listOf(0), listOf(1, 2)), "split")
            assertImages(parts[0].file, listOf(0), "Split's first part")
            assertImages(parts[1].file, listOf(1, 2), "Split's second part")
            assertDrawn(parts[1].file, 2)
        }
    }

    /** Page [index] of [result] (of [source], at [was]) looks pixel for pixel and copies out as before. */
    private fun assertSamePage(source: File, was: Int, result: File, index: Int) {
        val before = pixels(render(source, was))
        assertTrue("Page ${was + 1} shows something to begin with", before.any { it != Color.WHITE })
        assertTrue("Page ${index + 1} of ${result.name} looks as before", before.contentEquals(pixels(render(result, index))))
        assertEquals("Page ${index + 1} of ${result.name} copies out as before", pageTexts(source)[was], pageTexts(result)[index])
    }

    /** Which of LibreOffice's letter's letters [file]'s font maps hold, as UTF-16 in hex, in every stream decoded. */
    private fun lettersIn(file: File): List<String> = everythingIn(file).let { all -> LETTER_CODES.filter { all.contains(it, ignoreCase = true) } }

    /**
     * LibreOffice's letter: page 1 says 山田太郎 様, page 2 太郎, in one font whose /ToUnicode map
     * lists each letter once. With page 1 left out of Reorganize (in place, and laid out again) and
     * of Merge, the font no longer spells 山, 田 or 様 anywhere in the file; page 2 looks and copies
     * out as before.
     */
    @Test fun fontsForgetTheLettersOnlyPagesLeftOutShowed() {
        val file = asset("libreoffice-letter.pdf")
        assertEquals("The map spells the name to begin with", LETTER_CODES, lettersIn(file))
        val letter = import(file)
        val alpha = import(asset("alpha.pdf"))
        // Page 2 is at [index] of [result], which the next tool run deletes.
        fun assertForgotten(result: File, index: Int) {
            val kept = save(result, result.name)
            assertEquals("${kept.name}'s font maps 太 and 郎 only", LETTER_CODES.filter { it in TARO }, lettersIn(kept))
            assertSamePage(file, 1, kept, index)
        }
        assertForgotten(engine.reorganize(letter, emptyList(), pagesOf(letter, 1), "letter_removed").file, 0)
        assertForgotten(engine.reorganize(letter, emptyList(), listOf(PdfPageRef.blank(0, 595f, 842f), PdfPageRef(letter.id, 1)), "letter_laid_out").file, 1)
        assertForgotten(engine.merge(listOf(letter, alpha), listOf(PdfPageRef(letter.id, 1), PdfPageRef(alpha.id, 0)), "letter_merged").file, 0)
    }

    /**
     * Each part of a split of LibreOffice's letter (see above) keeps in its font only the letters its
     * own pages show. The parts made after the first, of page 1 and of both pages, keep every letter:
     * that is what shows the first part's cut left the source's fonts as they were (the input file,
     * which Split never writes, is checked as well).
     */
    @Test fun eachPartOfASplitSpellsOnlyItsOwnPages() {
        val file = asset("libreoffice-letter.pdf")
        val source = import(file)
        val bytes = source.file.readBytes()
        val parts = engine.split(source, listOf(listOf(1), listOf(0), listOf(0, 1)), "letter").map { save(it.file, "split_${it.file.name}") }
        assertEquals("Page 2's part maps 太 and 郎 only", LETTER_CODES.filter { it in TARO }, lettersIn(parts[0]))
        assertSamePage(file, 1, parts[0], 0)
        assertEquals("Page 1's part, made after it, keeps every letter", LETTER_CODES, lettersIn(parts[1]))
        assertSamePage(file, 0, parts[1], 0)
        assertEquals("So does the part of both pages", LETTER_CODES, lettersIn(parts[2]))
        for (index in 0..1) assertSamePage(file, index, parts[2], index)
        assertArrayEquals("The input file is as it was", bytes, source.file.readBytes())
    }

    /**
     * A JPEG 2000 image, which Usugami can't decode, still counts as drawn by its page: the page's
     * part of a split keeps it, though the pages share their resources, and the other part doesn't.
     */
    @Test fun splitKeepsJpeg2000Images() {
        val file = made("split_jpx.pdf")
        PDDocument().use { doc ->
            // Not a real JPEG 2000 image: nothing reads it, as nothing in Usugami reads a real one.
            val image = doc.document.createCOSStream().apply {
                createRawOutputStream().use { it.write("NOT REALLY JPEG 2000".toByteArray()) }
                setItem(COSName.TYPE, COSName.XOBJECT)
                setItem(COSName.SUBTYPE, COSName.IMAGE)
                setItem(COSName.FILTER, COSName.JPX_DECODE)
                setInt(COSName.WIDTH, 16)
                setInt(COSName.HEIGHT, 16)
                // No /ColorSpace: a JPEG 2000 image may leave it to the image data.
            }
            val shared = PDResources().apply { cosObject.setItem(COSName.XOBJECT, COSDictionary().apply { setItem(COSName.getPDFName("Im0"), image) }) }
            for (content in listOf("q 400 0 0 400 100 300 cm /Im0 Do Q", "")) {
                val page = PDPage(PDRectangle.A4).also(doc::addPage)
                page.resources = shared
                page.setContents(PDStream(doc, content.byteInputStream()))
            }
            doc.save(file)
        }
        val parts = engine.split(import(file), listOf(listOf(0), listOf(1)), "jpx")
        fun filterOfImage(part: File) = PDDocument.load(part).use { doc ->
            (doc.getPage(0).resources.cosObject.getCOSDictionary(COSName.XOBJECT)?.getDictionaryObject(COSName.getPDFName("Im0")) as? COSStream)?.getCOSName(COSName.FILTER)
        }
        assertEquals("The page that draws it keeps it", COSName.JPX_DECODE, filterOfImage(parts[0].file))
        assertNull("The other page leaves it out", filterOfImage(parts[1].file))
    }

    /**
     * A damaged outline whose bookmarks hold the first bookmark again, a loop, is read once
     * through: deleting a page doesn't walk it without end.
     */
    @Test(timeout = 60_000) fun aLoopingOutlineDoesntHoldUpDeletingPages() {
        val file = made("looping_outline.pdf")
        PDDocument().use { doc ->
            val pages = (0..1).map { PDPage(PDRectangle.A4).also(doc::addPage) }
            val outline = PDDocumentOutline()
            doc.documentCatalog.documentOutline = outline
            val items = (0..3).map { index ->
                PDOutlineItem().apply {
                    title = "Chapter $index"
                    destination = PDPageFitDestination().apply { page = pages[index % 2] }
                    outline.addLast(this)
                }
            }
            for (item in items) item.cosObject.setItem(COSName.FIRST, items[0].cosObject)
            doc.save(file)
        }
        val input = import(file)
        val deleted = engine.reorganize(input, emptyList(), pagesOf(input, 0), "loop_deleted")
        assertEquals(1, deleted.pageCount)
    }

    /** The tags of a deleted page's content go, with their alternate text; the others stay. */
    @Test fun tagsOfDeletedPagesGo() {
        val source = import(taggedPages(made("tagged.pdf")))
        assertTrue(everythingIn(source.file).contains("SECRET ALT 2"))
        for ((what, result) in listOf(
            "Pages removed" to { engine.reorganize(source, emptyList(), pagesOf(source, 0, 2), "tagged_deleted").file },
            "Pages moved" to { engine.reorganize(source, emptyList(), listOf(PdfPageRef(source.id, 2), PdfPageRef(source.id, 0)), "tagged_reorganized").file },
        )) {
            val file = save(result(), "tagged_${what.replace(' ', '_')}.pdf")
            val everything = everythingIn(file)
            assertFalse("$what: page 2's alternate text is gone", everything.contains("SECRET ALT 2"))
            for (kept in listOf("SECRET ALT 1", "SECRET ALT 3", "SPANS PAGES")) assertTrue("$what keeps \"$kept\"", everything.contains(kept))
            PDDocument.load(file).use { doc ->
                val root = doc.documentCatalog.structureTreeRoot
                val elements = root.kids.filterIsInstance<PDStructureElement>().single().kids.filterIsInstance<PDStructureElement>()
                assertEquals("$what: the figures left and the paragraph", listOf("Figure", "Figure", "P"), elements.map { it.structureType })
                // The index of IDs keeps the figures left, each with its element, and says so in its limits.
                val leaves = root.idTree.kids
                assertEquals("$what: the IDs left", listOf("fig1", "fig3"), leaves.flatMap { it.names.keys })
                assertTrue(leaves.flatMap { it.names.values }.all { it.cosObject != null })
                assertEquals("fig1", leaves.first().upperLimit)
            }
        }
    }

    /** Pages keep the numbers viewers show for them (a book's i, ii, iii, then 1, 2, 3) wherever they go. */
    @Test fun pagesKeepTheirLabels() {
        val book = import(labelledPages(made("book.pdf")))
        assertEquals(listOf("i", "ii", "iii", "1", "2", "3"), pageLabels(book.file))
        assertEquals(listOf("ii", "iii", "1", "2", "3"), pageLabels(engine.reorganize(book, emptyList(), pagesOf(book, 1, 2, 3, 4, 5), "no_cover").file))
        assertEquals(listOf("i", "iii", "2", "3"), pageLabels(engine.reorganize(book, emptyList(), pagesOf(book, 0, 2, 4, 5), "fewer").file))
        // Reversed, with a blank page at the end, which goes on from the page before it.
        val reversed = (5 downTo 0).map { PdfPageRef(book.id, it) } + PdfPageRef.blank(0, 300f, 400f)
        assertEquals(listOf("3", "2", "1", "iii", "ii", "i", "ii"), pageLabels(engine.reorganize(book, emptyList(), reversed, "reversed").file))
        // A PDF without labels has none to keep, even once joined to one with labels: its pages go
        // on from the page before them, wherever they go.
        val alpha = import(asset("alpha.pdf"))
        val mixed = listOf(PdfPageRef(alpha.id, 2), PdfPageRef(alpha.id, 0), PdfPageRef(book.id, 4), PdfPageRef(alpha.id, 1), PdfPageRef(book.id, 1))
        assertEquals(listOf("1", "2", "2", "3", "ii"), pageLabels(engine.merge(listOf(alpha, book), mixed, "merged").file))
        val added = listOf(PdfPageRef(book.id, 3), PdfPageRef(alpha.id, 1), PdfPageRef(alpha.id, 0), PdfPageRef(book.id, 0))
        assertEquals(listOf("1", "2", "3", "i"), pageLabels(engine.reorganize(book, listOf(alpha), added, "added").file))
        // Joined whole, the one without labels first: its pages are 1, 2, 3, in labels from the first page on.
        val joined = engine.merge(listOf(alpha, book), null, "joined").file
        assertEquals(List(alpha.pageCount) { "${it + 1}" } + listOf("i", "ii", "iii", "1", "2", "3"), pageLabels(joined))
        PDDocument.load(joined).use { doc ->
            val nums = (doc.documentCatalog.cosObject.getDictionaryObject(COSName.PAGE_LABELS) as COSDictionary).getCOSArray(COSName.NUMS)
            assertEquals(0, nums.getInt(0))
        }

        // Labels that are just the pages' places follow the new places, as if there were none.
        val plain = import(labelledPages(made("plain.pdf"), plain = true))
        assertEquals(listOf("1", "2", "3", "4", "5"), pageLabels(engine.reorganize(plain, emptyList(), pagesOf(plain, 0, 1, 3, 4, 5), "plain_deleted").file))
    }

    @Test fun aPdfWithNoPagesLeftIsRefused() {
        val source = import(asset("alpha.pdf"))
        try {
            engine.reorganize(source, emptyList(), emptyList(), "none")
            fail("A PDF must keep a page")
        } catch (_: IllegalArgumentException) {
        }
        assertTrue(File(app.cacheDir, "output/tools").listFiles().isNullOrEmpty())
    }

    /**
     * Pages only turned, or turned and removed, are saved in place. The page tree stays nested,
     * and the pages keep what they inherit from it.
     */
    @Test fun pagesOnlyTurnedOrRemovedLeaveTheRestOfTheFileAsItWas() {
        val main = import(nestedPages(made("nested_in_place.pdf")))
        fun kids(doc: PDDocument) = (doc.pages.cosObject.getDictionaryObject(COSName.KIDS) as COSArray).size()
        PDDocument.load(main.file).use { doc ->
            assertEquals("The fixture's root holds the node and page 3", 2, kids(doc))
            for (page in doc.pages.take(2)) assertFalse(page.cosObject.containsKey(COSName.MEDIA_BOX) || page.cosObject.containsKey(COSName.ROTATE))
        }

        // Page 3 turned, nothing else.
        val turned = save(engine.reorganize(main, emptyList(), pagesOf(main, 0, 1) + PdfPageRef(main.id, 2, 90), "nested_turned").file, "nested_turned.pdf")
        PDDocument.load(turned).use { doc ->
            assertEquals("The page tree is still nested", 2, kids(doc))
            val pages = doc.pages.toList()
            for ((index, page) in pages.take(2).withIndex()) {
                assertFalse("Page ${index + 1} has no size of its own", page.cosObject.containsKey(COSName.MEDIA_BOX))
                assertFalse("Page ${index + 1} has no turn of its own", page.cosObject.containsKey(COSName.ROTATE))
                // Still shown as it inherits it: US Letter, a quarter turn.
                assertEquals(90, page.rotation)
                assertEquals(PDRectangle.LETTER.width, page.mediaBox.width, 0.01f)
                assertEquals(PDRectangle.LETTER.height, page.mediaBox.height, 0.01f)
            }
            assertEquals(90, pages[2].rotation)
            val link = pages[0].annotations.filterIsInstance<PDAnnotationLink>().single()
            assertSame(pages[2].cosObject, (link.destination as PDPageDestination).page.cosObject)
        }

        // Page 2 left out and page 1 turned, in one save.
        val fewer = save(engine.reorganize(main, emptyList(), listOf(PdfPageRef(main.id, 0, 90), PdfPageRef(main.id, 2)), "nested_fewer").file, "nested_fewer.pdf")
        PDDocument.load(fewer).use { doc ->
            assertEquals(2, doc.numberOfPages)
            val first = doc.getPage(0)
            assertEquals("The quarter turn it inherited, and one more", 180, first.rotation)
            assertFalse(first.cosObject.containsKey(COSName.MEDIA_BOX))
            assertEquals(PDRectangle.LETTER.width, first.mediaBox.width, 0.01f)
        }
        assertFalse("The page left out is gone", everythingIn(fewer).contains("MAIN TWO"))
    }

    /**
     * A damaged PDF whose page tree lists one page twice shows it twice. Taking out the second one
     * keeps the pages in their order: PDFBox would take out the first.
     */
    @Test fun aPageListedTwiceIsRemovedWhereChosen() {
        val twice = made("listed_twice.pdf")
        PDDocument().use { doc ->
            val pages = listOf("ONE", "TWO").map { word -> PDPage(PDRectangle.A4).also { doc.addPage(it); writeText(doc, it, "PAGE $word") } }
            doc.pages.cosObject.setItem(COSName.KIDS, COSArray().apply { add(pages[0].cosObject); add(pages[1].cosObject); add(pages[0].cosObject) })
            doc.pages.cosObject.setInt(COSName.COUNT, 3)
            doc.save(twice)
        }
        val main = import(twice)
        assertEquals(3, main.pageCount)
        val left = engine.reorganize(main, emptyList(), pagesOf(main, 0, 1), "listed_twice").file
        assertEquals(listOf("PAGE ONE", "PAGE TWO"), pageTexts(left))
    }

    @Test fun reorganizeKeepsOrderTurnsAddedAndBlankPages() {
        val main = import(nestedPages(made("nested.pdf")))
        val extra = import(asset("beta.pdf"))
        val pages = listOf(
            PdfPageRef(main.id, 2, 90),
            PdfPageRef(extra.id, 0),
            PdfPageRef(main.id, 0),
            PdfPageRef.blank(0, 300f, 400f),
            PdfPageRef(extra.id, 1, 180),
        )
        val reorganized = save(engine.reorganize(main, listOf(extra), pages, "nested_reorganized").file, "reorganized.pdf")
        // Without spaces and line breaks: text on a page turned sideways comes out a letter a line.
        val texts = pageTexts(reorganized).map { page -> page.filterNot(Char::isWhitespace) }
        assertEquals(5, texts.size)
        for ((index, expected) in listOf("MAINTHREE", "BETAONE", "MAINONE", "", "BETATWO").withIndex()) {
            if (expected.isEmpty()) assertEquals("Page ${index + 1} is blank", "", texts[index])
            else assertTrue("Page ${index + 1} says ${texts[index]}", texts[index].contains(expected))
        }
        assertFalse("The page left out is gone", everythingIn(reorganized).contains("MAIN TWO"))
        PDDocument.load(reorganized).use { doc ->
            val result = doc.pages.toList()
            // Turned on top of the turn they had: MAIN ONE keeps the quarter turn it inherited.
            assertEquals(listOf(90, 0, 90, 0, 180), result.map { it.rotation })
            // MAIN ONE keeps the US Letter size it inherited too.
            assertEquals(PDRectangle.LETTER.width, result[2].mediaBox.width, 0.01f)
            assertEquals(PDRectangle.LETTER.height, result[2].mediaBox.height, 0.01f)
            assertEquals(300f, result[3].mediaBox.width, 0.01f)
            assertEquals(400f, result[3].mediaBox.height, 0.01f)
            // MAIN ONE's link to MAIN THREE still leads there, now page 1.
            val link = result[2].annotations.filterIsInstance<PDAnnotationLink>().single()
            assertSame(result[0].cosObject, (link.destination as PDPageDestination).page.cosObject)
        }
        // Shown as a viewer shows them.
        val first = render(reorganized, 0)
        assertTrue("A page turned a quarter is shown sideways", first.width > first.height)
    }

    @Test fun reorganizeAddsPdfPagesWhereChosenAndUndoes() {
        val vm = onMain { PdfToolsViewModel(app, SavedStateHandle()) }.also { vm = it }
        onMain { vm.addPdfs(listOf(picked(asset("alpha.pdf"))), replace = true) }
        waitUntil("alpha to be added") { vm.inputs.value.size == 1 && !vm.importing.value }
        val alpha = onMain { vm.pages.value }
        assertFalse("Nothing to undo yet", onMain { vm.canUndo.value })

        // Pages of another PDF go after the chosen page.
        onMain {
            vm.prepareInsert(alpha[0])
            vm.addPdfs(listOf(picked(asset("beta.pdf"))), replace = false)
        }
        waitUntil("beta to be added") { vm.inputs.value.size == 2 && !vm.importing.value }
        val beta = onMain { vm.inputs.value[1] }
        assertEquals(listOf(alpha[0], PdfPageRef(beta.id, 0), PdfPageRef(beta.id, 1), alpha[1], alpha[2]), onMain { vm.pages.value })
        assertTrue(onMain { vm.canUndo.value })
        onMain { vm.undo() }
        assertEquals(alpha, onMain { vm.pages.value })
        assertFalse(onMain { vm.canUndo.value })

        // A PDF with a password goes through the password dialog, then in after the chosen page.
        onMain {
            vm.prepareInsert(alpha[1])
            vm.addPdfs(listOf(picked(asset("protected.pdf"))), replace = false)
        }
        waitUntil("the password to be asked") { vm.locked.value.size == 1 && !vm.importing.value }
        onMain { vm.unlock(vm.locked.value.single(), "test123") }
        waitUntil("the protected PDF to be added") { vm.inputs.value.size == 3 }
        val locked = onMain { vm.inputs.value[2] }
        assertEquals(listOf(alpha[0], alpha[1]) + (0..2).map { PdfPageRef(locked.id, it) } + alpha[2], onMain { vm.pages.value })

        // A blank page takes the size its neighbour shows: an A4 page, then the same turned sideways.
        onMain { vm.addBlankPage(alpha[0]) }
        waitUntil("the blank page") { vm.pages.value.getOrNull(1)?.isBlank == true }
        val blank = onMain { vm.pages.value[1] }
        val a4 = PDDocument.load(asset("alpha.pdf")).use { it.getPage(0).cropBox }
        assertEquals(a4.width, blank.width, 0.5f)
        assertEquals(a4.height, blank.height, 0.5f)
        onMain { vm.rotatePage(vm.pages.value.last(), 90) }
        onMain { vm.addBlankPage(null) }
        waitUntil("the blank page at the end") { vm.pages.value.last().isBlank }
        val sideways = onMain { vm.pages.value.last() }
        assertEquals(a4.height, sideways.width, 0.5f)
        assertEquals(a4.width, sideways.height, 0.5f)

        // A page dropped, then the lot saved.
        onMain { vm.removePage(vm.pages.value.first { it == alpha[1] }) }
        onMain { vm.runReorganize("together") }
        waitUntil("the result") { vm.result.value != null }
        assertTrue("Made from a PDF with a password", onMain { vm.passwordRemoved.value })
        val saved = save(onMain { vm.result.value!!.single().file }, "reorganized_added.pdf")
        // alpha 1, blank, the protected copy of alpha (1, 2, 3), alpha 3 turned, blank; alpha 2 removed.
        val texts = pageTexts(saved).map { page -> page.filterNot(Char::isWhitespace) }
        assertEquals(7, texts.size)
        for ((index, expected) in listOf("ALPHAONE", "", "ALPHAONE", "ALPHATWO", "ALPHATHREE", "ALPHATHREE", "").withIndex()) {
            if (expected.isEmpty()) assertEquals("Page ${index + 1} is blank", "", texts[index])
            else assertTrue("Page ${index + 1} says ${texts[index]}", texts[index].contains(expected))
        }
        PDDocument.load(saved).use { doc ->
            assertFalse(doc.isEncrypted)
            assertEquals(90, doc.getPage(5).rotation)
            assertEquals(a4.height, doc.getPage(6).mediaBox.width, 0.5f)
        }
    }

    /**
     * Reorganize PDF's selection: the pages selected are turned or removed together, each time as one
     * change for Undo, but never every page; it follows a page moved and comes back with the saved state.
     */
    @Test fun theSelectedPagesAreTurnedAndRemovedTogetherAndOneIsKept() {
        val handle = SavedStateHandle()
        val vm = onMain { PdfToolsViewModel(app, handle) }.also { vm = it }
        onMain { vm.addPdfs(listOf(picked(asset("alpha.pdf"))), replace = true) }
        waitUntil("alpha to be added") { vm.inputs.value.size == 1 && !vm.importing.value }
        val alpha = onMain { vm.pages.value }
        assertEquals(3, alpha.size)

        onMain { vm.choosePages(alpha.mapTo(HashSet()) { it.key }) }
        onMain { vm.rotateChosen(-90) }
        assertEquals(listOf(270, 270, 270), onMain { vm.pages.value.map { it.rotation } })
        onMain { vm.undo() }
        assertEquals(listOf(0, 0, 0), onMain { vm.pages.value.map { it.rotation } })
        assertFalse("Every page selected: none is removed", onMain { vm.removeChosen() })
        assertEquals(alpha, onMain { vm.pages.value })

        // Two pages tapped before the screen redraws are both selected.
        onMain {
            vm.choosePages(emptySet())
            vm.toggleChosenPage(alpha[1])
            vm.toggleChosenPage(alpha[2])
        }
        assertEquals(setOf(alpha[1].key, alpha[2].key), onMain { vm.chosenPages.value })
        assertTrue(onMain { vm.removeChosen() })
        assertEquals(listOf(alpha[0]), onMain { vm.pages.value })
        assertTrue("The pages removed leave the selection", onMain { vm.chosenPages.value.isEmpty() })
        onMain { vm.undo() }
        assertEquals(alpha, onMain { vm.pages.value })

        onMain { vm.choosePages(setOf(alpha[2].key)) }
        onMain { vm.movePageBy(alpha[2], -1) }
        assertEquals(listOf(alpha[0], alpha[2], alpha[1]), onMain { vm.pages.value })
        assertEquals("The page moved stays selected", setOf(alpha[2].key), onMain { vm.chosenPages.value })

        // Android brings Usugami back with the same saved state.
        val again = onMain { PdfToolsViewModel(app, handle) }
        assertEquals(setOf(alpha[2].key), onMain { again.chosenPages.value })
        // The cleanup it started with would delete what the next test makes; tearDown waits for vm's only.
        runBlocking { again.awaitFileWork() }
    }

    /**
     * Merge's pages follow the files' order when it changes, each page keeping its turn, until pages
     * of different files are mixed. Nothing done to the pages, there is nothing to lose by leaving.
     */
    @Test fun mergePagesFollowTheFilesOrder() {
        val vm = onMain { PdfToolsViewModel(app, SavedStateHandle()) }.also { vm = it }
        onMain { vm.addPdfs(listOf(picked(asset("alpha.pdf")), picked(asset("beta.pdf"))), replace = false) }
        waitUntil("both PDFs to be added") { vm.inputs.value.size == 2 && !vm.importing.value }
        val (alpha, beta) = onMain { vm.inputs.value }
        assertFalse("Nothing to lose yet", onMain { vm.hasUnsavedWork(PdfTool.MERGE) })
        assertTrue("Reorganize counts the PDF added", onMain { vm.hasUnsavedWork(PdfTool.REORGANIZE) })

        onMain { vm.moveInput(beta.id, -1) }
        val a = (0..2).map { PdfPageRef(alpha.id, it) }
        val b = (0..1).map { PdfPageRef(beta.id, it) }
        assertEquals(b + a, onMain { vm.pages.value })
        assertFalse("Moving files loses nothing", onMain { vm.hasUnsavedWork(PdfTool.MERGE) })

        onMain { vm.rotatePage(a[0], 90) }
        assertTrue(onMain { vm.hasUnsavedWork(PdfTool.MERGE) })
        val turned = listOf(a[0].copy(rotation = 90)) + a.drop(1)
        onMain { vm.sortInputs() }
        assertEquals("A to Z: alpha first", turned + b, onMain { vm.pages.value })
        onMain { vm.sortInputs(reverse = true) }
        assertEquals("Z to A: beta first", b + turned, onMain { vm.pages.value })

        onMain { vm.runMerge(pageMode = true, fileName = "ordered") }
        waitUntil("the merge") { vm.result.value != null && !vm.processing.value }
        val texts = pageTexts(onMain { vm.result.value!!.single().file }).map { page -> page.filterNot(Char::isWhitespace) }
        assertEquals(5, texts.size)
        for ((index, expected) in listOf("BETAONE", "BETATWO", "ALPHAONE", "ALPHATWO", "ALPHATHREE").withIndex()) {
            assertTrue("Page ${index + 1} says ${texts[index]}", texts[index].contains(expected))
        }

        // Once pages of both files are mixed, that order stays.
        onMain { vm.backToEditing() }
        onMain { vm.movePageBy(turned[0], -1) }
        val mixed = onMain { vm.pages.value }
        assertEquals(listOf(b[0], turned[0], b[1]) + turned.drop(1), mixed)
        onMain { vm.moveInput(alpha.id, -1) }
        assertEquals(listOf(alpha.id, beta.id), onMain { vm.inputs.value.map { it.id } })
        assertEquals(mixed, onMain { vm.pages.value })
    }

    /** Removing the PDF while another PDF, or a picture, is still being added abandons that too. */
    @Test fun startingOverAbandonsWhatIsBeingAdded() {
        val inputDir = File(app.cacheDir, "pdf-inputs")
        val vm = onMain { PdfToolsViewModel(app, SavedStateHandle()) }.also { vm = it }
        onMain { vm.addPdfs(listOf(picked(asset("alpha.pdf"))), replace = true) }
        waitUntil("alpha to be added") { vm.inputs.value.size == 1 && !vm.importing.value }
        // The import has started, and waits for its copy, when the PDF is removed.
        onMain {
            vm.addPdfs(listOf(picked(asset("beta.pdf"))), replace = false)
            vm.startOver()
        }
        Thread.sleep(1500)
        assertTrue("Beta didn't become the tool's PDF: ${onMain { vm.inputs.value }}", onMain { vm.inputs.value.isEmpty() })
        assertTrue(onMain { vm.pages.value.isEmpty() && vm.locked.value.isEmpty() && !vm.importing.value })
        waitUntil("the copies to be deleted") { inputDir.list().isNullOrEmpty() }

        // Annotate's picture.
        onMain { vm.addPdfs(listOf(picked(asset("alpha.pdf"))), replace = true) }
        waitUntil("alpha to be added again") { vm.inputs.value.size == 1 && !vm.importing.value }
        val picture = File(app.cacheDir, "output/test-picked/picture.png").apply {
            parentFile!!.mkdirs()
            outputStream().use { Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        onMain {
            vm.addPicture(providerUri(picture))
            vm.startOver()
        }
        Thread.sleep(1500)
        assertTrue("No picture on a PDF that has gone", onMain { vm.editItems.value.isEmpty() })
        assertFalse(onMain { vm.importing.value })
    }

    /**
     * The page list goes in the saved state, which Android keeps small: a long PDF's untouched pages
     * take no room, and changed ones a few bytes each. They come back as they were.
     */
    @Test fun aLongPdfsPagesFitTheSavedState() {
        val long = made("long.pdf").also { file ->
            PDDocument().use { doc ->
                repeat(LONG_PAGES) { doc.addPage(PDPage(PDRectangle.A4)) }
                doc.save(file)
            }
        }
        val handle = SavedStateHandle()
        val vm = onMain { PdfToolsViewModel(app, handle) }.also { vm = it }
        onMain { vm.addPdfs(listOf(picked(long)), replace = true) }
        waitUntil("the long PDF to be added", 60_000) { vm.inputs.value.size == 1 && !vm.importing.value }
        assertEquals(LONG_PAGES, onMain { vm.pages.value.size })
        // As SavedStateHandle writes its values into the activity's saved state.
        fun savedBytes(): Int = onMain {
            val parcel = Parcel.obtain()
            try {
                parcel.writeValue(ArrayList(handle.keys().map { handle.get<Any?>(it) }))
                parcel.dataSize()
            } finally {
                parcel.recycle()
            }
        }
        assertTrue("Untouched pages: ${savedBytes()} bytes", savedBytes() < 10_000)

        val pages = onMain { vm.pages.value }
        onMain { vm.rotatePage(pages[5], 90) }
        onMain { vm.removePage(pages[9]) }
        onMain { vm.addBlankPage(pages[0]) }
        waitUntil("the blank page") { vm.pages.value[1].isBlank }
        assertTrue("Changed pages: ${savedBytes()} bytes", savedBytes() < 100_000)
        // Reorganize PDF's Select all: every page selected is kept as its places.
        onMain { vm.choosePages(vm.pages.value.mapTo(HashSet()) { it.key }) }
        assertTrue("Every page selected: ${savedBytes()} bytes", savedBytes() < 100_000)

        // Android brings Usugami back with the same saved state.
        val changed = onMain { vm.pages.value }
        val again = onMain { PdfToolsViewModel(app, handle) }
        assertEquals(changed, onMain { again.pages.value })
        assertEquals(90, onMain { again.pages.value[6].rotation })
        assertTrue(onMain { again.pages.value[1].let { it.isBlank && it.width > 0f && it.height > 0f } })
        assertEquals(changed.size, onMain { again.chosenPages.value.size })
        // The cleanup it started with would delete what the next test makes; tearDown waits for vm's only.
        runBlocking { again.awaitFileWork() }
    }

    /** Page [index] of [file] as shown, one pixel per point, on white. */
    private fun render(file: File, index: Int) = renderPage(file, index, 1f)

    /** How many pixels of [bitmap] in the page's own rectangle ([left], [bottom], [right], [top], y up) [match]. */
    private fun count(bitmap: Bitmap, left: Int, bottom: Int, right: Int, top: Int, match: (Int) -> Boolean): Int {
        var found = 0
        for (y in bitmap.height - top until bitmap.height - bottom) for (x in left until right) if (match(bitmap.getPixel(x, y))) found++
        return found
    }

    private companion object {
        /** A PDF long enough that its pages as objects would crowd the saved state. */
        const val LONG_PAGES = 5000

        /** The letters of libreoffice-letter.pdf's font map, as UTF-16 in hex: 山, 田, 太, 郎 and 様. */
        val LETTER_CODES = listOf("<5C71>", "<7530>", "<592A>", "<90CE>", "<69D8>")

        /** 太 and 郎, which page 2 shows. */
        val TARO = setOf("<592A>", "<90CE>")
    }

    private fun red(pixel: Int) = Color.red(pixel) > 200 && Color.green(pixel) < 80 && Color.blue(pixel) < 80
    private fun blue(pixel: Int) = Color.blue(pixel) > 200 && Color.red(pixel) < 80 && Color.green(pixel) < 80

    @Test fun flattenBakesFieldsAndCommentsIntoThePage() {
        val source = import(formPdf(made("form.pdf")))
        save(source.file, "form.pdf")
        // Field values aren't part of the page's own text until flattened.
        assertFalse(text(source.file).contains("Jane Doe"))
        val result = engine.flatten(source, "form_flattened")
        assertFalse(result.droppedDynamicXfa)
        val flat = save(result.file.file, "flattened.pdf")
        val content = text(flat)
        assertTrue("The filled-in name is part of the page: $content", content.contains("Jane Doe"))
        assertTrue("The field that had no appearance was drawn: $content", content.contains("Lisbon"))
        assertTrue(content.contains("FORM PAGE"))
        PDDocument.load(flat).use { doc ->
            val form = doc.documentCatalog.acroForm
            assertTrue("No fields left", form == null || form.fields.isEmpty())
            val annotations = doc.getPage(0).annotations
            assertTrue("No widgets left", annotations.none { it is PDAnnotationWidget })
            // Only the link stays, still going where it went.
            val link = annotations.single() as PDAnnotationLink
            assertEquals("https://example.org/form", (link.action as PDActionURI).uri)
        }
        // The comment and the ticked box are drawn on the page now.
        val bitmap = render(flat, 0)
        assertTrue("The red square", count(bitmap, 360, 410, 490, 490, ::red) > 5000)
        assertTrue("The ticked box", count(bitmap, 72, 520, 86, 534, ::blue) > 50)
    }

    /**
     * A PDF whose page lists a number and a name among its annotations (viewers pass over them;
     * PDFBox's own list of the page's annotations fails on them) flattens like any other, with a
     * form and without one: fields and comments are baked into the page, links stay, and the two
     * entries are gone.
     */
    @Test fun flattenIsNotStoppedByEntriesOfTheListOfAnnotationsThatAreNoAnnotations() {
        val withForm = import(withEntriesThatAreNoAnnotations(formPdf(made("damaged_form.pdf"))))
        val flat = save(engine.flatten(withForm, "damaged_form_flattened").file.file, "damaged_form_flattened.pdf")
        val content = text(flat)
        assertTrue("The filled-in name and the field that had no look are part of the page: $content", content.contains("Jane Doe") && content.contains("Lisbon"))
        // PDFBox's own list of the annotations would fail here if an entry that is none was left.
        PDDocument.load(flat).use { doc -> assertTrue("Only the link stays", doc.getPage(0).annotations.single() is PDAnnotationLink) }
        val bitmap = render(flat, 0)
        assertTrue("The red square", count(bitmap, 360, 410, 490, 490, ::red) > 5000)
        assertTrue("The ticked box", count(bitmap, 72, 520, 86, 534, ::blue) > 50)

        val commentFile = made("damaged_comment.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            writeText(doc, page, "COMMENT PAGE", y = 760f)
            page.annotations = listOf(PDAnnotationSquareCircle(PDAnnotationSquareCircle.SUB_TYPE_SQUARE).apply {
                rectangle = PDRectangle(350f, 400f, 150f, 100f)
                color = PDColor(floatArrayOf(1f, 0f, 0f), PDDeviceRGB.INSTANCE)
                interiorColor = PDColor(floatArrayOf(1f, 0f, 0f), PDDeviceRGB.INSTANCE)
                isPrinted = true
            })
            doc.save(commentFile)
        }
        val flatComment = save(engine.flatten(import(withEntriesThatAreNoAnnotations(commentFile)), "damaged_comment_flattened").file.file, "damaged_comment_flattened.pdf")
        PDDocument.load(flatComment).use { doc -> assertTrue("No annotation is left", doc.getPage(0).annotations.isEmpty()) }
        assertTrue("The red square", count(render(flatComment, 0), 360, 410, 490, 490, ::red) > 5000)
    }

    /**
     * Fields PDFBox can't draw stay fields for viewers to draw, rather than come out blank or with
     * the look they had before their value was set, which their form says is out of date.
     */
    @Test fun fieldsPdfBoxCantDrawStayFields() {
        val source = import(unencodableFormPdf(made("unencodable_form.pdf")))
        // The preview shows the amount as viewers do, not the out-of-date look.
        val view = text(engine.previewView(source).file)
        assertTrue(view, view.contains("5,000") && !view.contains("OLD AMOUNT"))
        val result = engine.flatten(source, "unencodable_flattened")
        assertEquals("Both stay fields", 2, result.keptFields)
        val flat = save(result.file.file, "unencodable_flattened.pdf")
        assertFalse("The out-of-date look isn't part of the page", text(flat).contains("OLD AMOUNT"))
        PDDocument.load(flat).use { doc ->
            val form = doc.documentCatalog.acroForm
            assertEquals(mapOf("amount" to "₹ 5,000", "name" to "नाम"), form.fields.associate { it.partialName to it.valueAsString })
            assertTrue(form.needAppearances)
            assertEquals(2, doc.getPage(0).annotations.size)
        }
    }

    /** A drop-down list whose choices pair a code with a name shows the name, as viewers do, not the code it keeps or another choice's name. */
    @Test fun aDropDownShowsTheNameOfItsChoice() {
        val file = made("country_form.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            val form = PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }
            form.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }
            form.needAppearances = true
            val country = PDComboBox(form).apply {
                partialName = "country"
                defaultAppearance = "/Helv 12 Tf 0 g"
                cosObject.setItem(COSName.OPT, COSArray().apply {
                    // A name kept elsewhere in the file, and a choice with no name, before the one chosen.
                    add(COSArray().apply {
                        add(COSString("code-at"))
                        add(COSObject(COSString("Austria")))
                    })
                    add(COSArray().apply { add(COSString("code-be")) })
                    for ((code, name) in listOf("code-pt" to "Portugal", "code-es" to "Spain")) add(COSArray().apply {
                        add(COSString(code))
                        add(COSString(name))
                    })
                })
                cosObject.setString(COSName.V, "code-pt")
            }
            // Saving writes the name kept elsewhere into the list itself, so that one is checked here.
            assertEquals("Austria", Flattening.shownChoice(country, "code-at"))
            assertEquals("code-be", Flattening.shownChoice(country, "code-be"))
            val widget = country.widgets.single().apply {
                rectangle = PDRectangle(72f, 600f, 200f, 24f)
                this.page = page
                isPrinted = true
            }
            form.fields.add(country)
            page.annotations = listOf(widget)
            doc.save(file)
        }
        val flat = save(engine.flatten(import(file), "country_flattened").file.file, "country_flattened.pdf")
        val content = text(flat)
        assertTrue("The choice's name is part of the page: $content", content.contains("Portugal") && !content.contains("code-pt") && !content.contains("Spain"))
    }

    /**
     * A ticked box and a chosen radio button with no look of their own, in a form that asks viewers
     * to draw it, are drawn into the page; a box that is off stays empty.
     */
    @Test fun flattenDrawsATickThatHasNoLook() {
        val file = made("unlooked_ticks.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            fun widget(x: Float, state: String) = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.ANNOT)
                setItem(COSName.SUBTYPE, COSName.WIDGET)
                setItem(COSName.RECT, PDRectangle(x, 700f, 20f, 20f).cosArray)
                setInt(COSName.F, 4)
                setName(COSName.AS, state)
            }
            fun COSDictionary.button(name: String, value: String) = apply {
                setItem(COSName.FT, COSName.BTN)
                setString(COSName.T, name)
                setName(COSName.V, value)
            }
            val box = widget(72f, "Yes").button("agree", "Yes")
            val radio = COSDictionary().button("plan", "b").apply { setInt(COSName.FF, 1 shl 15) }
            val chosen = widget(144f, "b").apply { setItem(COSName.PARENT, radio) }
            val other = widget(192f, "Off").apply { setItem(COSName.PARENT, radio) }
            radio.setItem(COSName.KIDS, COSArray().apply { add(chosen); add(other) })
            val control = widget(264f, "Off").button("news", "Off")
            page.cosObject.setItem(COSName.ANNOTS, COSArray().apply { listOf(box, chosen, other, control).forEach { add(it) } })
            val form = PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }
            form.cosObject.setItem(COSName.FIELDS, COSArray().apply { listOf(box, radio, control).forEach { add(it) } })
            form.needAppearances = true
            doc.save(file)
        }
        val result = engine.flatten(import(file), "unlooked_ticks_flattened")
        assertEquals(0, result.keptFields)
        val flat = save(result.file.file, "unlooked_ticks_flattened.pdf")
        PDDocument.load(flat).use { doc ->
            assertTrue(doc.documentCatalog.getAcroForm(null)?.fields.orEmpty().isEmpty())
            assertTrue(doc.getPage(0).annotations.isEmpty())
        }
        val bitmap = render(flat, 0)
        fun ink(x: Int) = count(bitmap, x, 700, x + 20, 720) { Color.red(it) < 128 }
        assertTrue("The box is ticked", ink(72) > 20)
        assertTrue("The radio button is chosen", ink(144) > 20)
        assertEquals("The other radio button stays empty", 0, ink(192))
        assertEquals("The box that is off stays empty", 0, ink(264))
    }

    /**
     * A radio group whose export texts are numbers shows the button its value names, not the one at
     * that number, when the form asks viewers to draw it.
     */
    @Test fun flattenKeepsARadioWhoseTextsAreNumbers() {
        val file = made("numbered_radios.pdf")
        PDDocument.load(choiceFormPdf(made("numbered_radios_start.pdf"), needAppearances = true)).use { doc ->
            // The first button, whose export text is "1"; none is lit yet.
            doc.documentCatalog.getAcroForm(null).getField("plan").cosObject.setName(COSName.V, "0")
            doc.save(file)
        }
        val flat = save(engine.flatten(import(file), "numbered_radios_flattened").file.file, "numbered_radios_flattened.pdf")
        val bitmap = render(flat, 0)
        fun ink(i: Int) = count(bitmap, 72 + 48 * i, 700, 92 + 48 * i, 720) { Color.red(it) < 100 }
        assertTrue("The first button is marked", ink(0) > 50)
        assertEquals(0, ink(1))
        assertEquals(0, ink(2))
    }

    /**
     * Fields kept stay fields, widgets and all, though a field flattened has a widget that doesn't
     * say which page it is on: PDFBox then looks for widgets on every page.
     */
    @Test fun fieldsKeptStayThoughAWidgetFlattenedNamesNoPage() {
        val source = import(unencodableFormPdf(made("unplaced_form.pdf"), unplacedField = true))
        val result = engine.flatten(source, "unplaced_flattened")
        assertEquals(2, result.keptFields)
        val flat = save(result.file.file, "unplaced_flattened.pdf")
        assertTrue("The field PDFBox can draw is part of the page", text(flat).contains("Lisbon"))
        PDDocument.load(flat).use { doc ->
            assertEquals(setOf("amount", "name"), doc.documentCatalog.acroForm.fields.map { it.partialName }.toSet())
            val widgets = doc.getPage(0).annotations.filterIsInstance<PDAnnotationWidget>()
            assertEquals("The kept fields' widgets stay on the page", 2, widgets.size)
            assertTrue("The amount keeps its look", widgets.single { it.cosObject.getString(COSName.T) == "amount" }.normalAppearanceStream != null)
        }
    }

    @Test fun nothingToFlattenIsSaid() {
        val plain = import(asset("alpha.pdf"))
        try {
            engine.flatten(plain, "plain")
            fail("A PDF without fields or comments has nothing to flatten")
        } catch (e: NothingToFlatten) {
            assertFalse(e.dynamicXfa)
        }
        val xfaOnly = import(xfaOnlyPdf(made("xfa_only.pdf")))
        try {
            engine.flatten(xfaOnly, "xfa")
            fail("A dynamic XFA form alone can't be flattened")
        } catch (e: NothingToFlatten) {
            assertTrue(e.dynamicXfa)
        }
        assertTrue(File(app.cacheDir, "output/tools").listFiles().isNullOrEmpty())
    }

    @Test fun dynamicXfaIsDroppedAndTheRestFlattened() {
        val source = import(formPdf(made("xfa_form.pdf"), name = "Ana Lima", xfa = true))
        val result = engine.flatten(source, "xfa_flattened")
        assertTrue(result.droppedDynamicXfa)
        val flat = save(result.file.file, "flattened_xfa.pdf")
        assertTrue(text(flat).contains("Ana Lima"))
        PDDocument.load(flat).use { doc ->
            assertFalse(doc.documentCatalog.cosObject.containsKey(COSName.getPDFName("NeedsRendering")))
            val form = doc.documentCatalog.acroForm
            assertTrue(form == null || (!form.hasXFA() && form.fields.isEmpty()))
        }
    }

    /**
     * Several PDFs at once: each flattened into a PDF of its own, named as asked (told apart), with
     * what flattening it says (fields kept, a dynamic XFA form dropped); one with nothing to flatten
     * fails on its own, saying so, and cancelling leaves nothing behind.
     */
    @Test fun flattenEachFlattensEveryPdfOnItsOwn() {
        val form = import(formPdf(made("each_form.pdf")))
        val plain = import(asset("alpha.pdf"))
        val xfa = import(formPdf(made("each_xfa.pdf"), name = "Ana Lima", xfa = true))
        val amounts = import(unencodableFormPdf(made("each_amounts.pdf")))
        val output = File(app.cacheDir, "output/tools")
        val started = ArrayList<Int>()
        val outcomes = engine.flattenEach(
            listOf(ToolJob(form, "Form"), ToolJob(plain, "Plain"), ToolJob(xfa, "form"), ToolJob(amounts, "Amounts")),
            onNext = { started += it },
        )
        assertEquals("Each PDF in turn", listOf(0, 1, 2, 3), started)
        val nothing = outcomes[1].exceptionOrNull()
        assertTrue("Nothing to flatten: $nothing", nothing is NothingToFlatten && !nothing.dynamicXfa)
        val (flatForm, flatXfa, flatAmounts) = listOf(0, 2, 3).map { outcomes[it].getOrThrow() }
        assertEquals(listOf("Form.pdf", "form (2).pdf", "Amounts.pdf"), listOf(flatForm, flatXfa, flatAmounts).map { it.file.name })
        assertEquals("Only those made", setOf("Form.pdf", "form (2).pdf", "Amounts.pdf"), output.list()!!.toSet())
        assertTrue(text(flatForm.file.file).contains("Jane Doe"))
        assertFalse(flatForm.droppedDynamicXfa)
        assertTrue(flatXfa.droppedDynamicXfa)
        assertTrue(text(flatXfa.file.file).contains("Ana Lima"))
        assertEquals(2, flatAmounts.keptFields)

        // Cancelled during the second PDF: none is left, the first's neither.
        try {
            engine.flattenEach(listOf(ToolJob(form, "one"), ToolJob(xfa, "two")), check = { if (started.size > 5) throw CancellationException() }, onNext = { started += it })
            fail("Flattening should have been stopped")
        } catch (_: CancellationException) {
        }
        assertEquals(listOf(0, 1, 2, 3, 0, 1), started)
        assertTrue("Nothing left behind", output.listFiles().isNullOrEmpty())
        listOf(form, plain, xfa, amounts).forEach(engine::delete)
    }

    @Test fun cancellingFlattenLeavesNoOutput() {
        class Stop : RuntimeException()
        val source = import(formPdf(made("form_cancel.pdf")))
        try {
            engine.flatten(source, "cancelled") { throw Stop() }
            fail("Flattening should have been stopped")
        } catch (_: Stop) {
        }
        assertTrue(File(app.cacheDir, "output/tools").listFiles().isNullOrEmpty())
    }

    // Made-up PDFs written object by object, for what the page tools must leave out or keep.

    private fun name(text: String): COSName = COSName.getPDFName(text)

    private fun dict(vararg entries: Pair<String, COSBase>) = COSDictionary().apply { for ((key, value) in entries) setItem(name(key), value) }

    private fun array(vararg items: COSBase) = COSArray().apply { items.forEach(::add) }

    private fun numbers(vararg values: Number) = COSArray().apply { values.forEach { add(if (it is Int) COSInteger.get(it.toLong()) else COSFloat(it.toFloat())) } }

    /** A stream of [doc] holding [content], compressed, so its words are found only once it is read. */
    private fun stream(doc: PDDocument, content: String, vararg entries: Pair<String, COSBase>): COSStream =
        doc.document.createCOSStream().apply {
            createOutputStream(COSName.FLATE_DECODE).use { it.write(content.toByteArray(Charsets.ISO_8859_1)) }
            for ((key, value) in entries) setItem(name(key), value)
        }

    /** A 16 by 2 gray picture whose bytes are [marker]. */
    private fun picture(doc: PDDocument, marker: String): COSStream = stream(
        doc, marker.padEnd(32, '.'),
        "Type" to COSName.XOBJECT, "Subtype" to COSName.IMAGE, "Width" to COSInteger.get(16), "Height" to COSInteger.get(2),
        "BitsPerComponent" to COSInteger.get(8), "ColorSpace" to COSName.DEVICEGRAY,
    )

    /** A form of [doc] drawing [content] in [box]. */
    private fun form(doc: PDDocument, content: String, box: COSArray, vararg entries: Pair<String, COSBase>): COSStream =
        stream(doc, content, "Type" to COSName.XOBJECT, "Subtype" to COSName.FORM, "BBox" to box, *entries)

    /** An A4 page of [doc] saying [words] and drawing [content] with [resources] (which name Helvetica /F1), or with those it inherits. */
    private fun page(doc: PDDocument, words: String, content: String = "", resources: COSBase? = dict("Font" to dict("F1" to PDType1Font.HELVETICA.cosObject))): PDPage =
        PDPage(PDRectangle.A4).also { page ->
            doc.addPage(page)
            page.cosObject.setItem(COSName.CONTENTS, stream(doc, "BT /F1 14 Tf 72 760 Td ($words) Tj ET $content"))
            resources?.let { page.cosObject.setItem(COSName.RESOURCES, it) }
        }

    /** A widget on [page] at height [y], with [entries]. */
    private fun widget(page: PDPage, y: Int, vararg entries: Pair<String, COSBase>) = dict(
        "Type" to COSName.ANNOT, "Subtype" to COSName.WIDGET, "Rect" to numbers(72, y, 300, y + 20), "P" to page.cosObject, "F" to COSInteger.get(4), *entries,
    )

    /**
     * A static XFA form (ordinary fields, and the XFA part holding every value again) goes when
     * pages are removed, also when every field went with them: a cover sheet kept, the filled pages
     * left out. Static XFA stayed then, values and all.
     */
    @Test fun aStaticXfaFormGoesWithItsLastField() {
        val file = made("xfa_cover.pdf")
        PDDocument().use { doc ->
            val pages = listOf("COVER SHEET", "FORM ONE", "FORM TWO").map { page(doc, it) }
            val form = PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }
            for ((index, value) in listOf("SECRET SURNAME", "SECRET PASSPORT").withIndex()) {
                val field = widget(pages[index + 1], 400, "FT" to COSName.TX, "T" to COSString("field$index"), "V" to COSString(value))
                pages[index + 1].cosObject.setItem(COSName.ANNOTS, array(field))
                form.cosObject.getCOSArray(COSName.FIELDS).add(field)
            }
            form.xfa = PDXFAResource(stream(doc, "<xdp:xdp><surname>XFA SURNAME</surname><passport>XFA PASSPORT</passport></xdp:xdp>"))
            doc.save(file)
        }
        val source = import(file)
        assertTrue("The fixture holds the words checked below", everythingIn(source.file).contains("XFA SURNAME"))
        fun assertGone(result: File, what: String) {
            val everything = everythingIn(result)
            for (gone in listOf("XFA SURNAME", "XFA PASSPORT", "SECRET SURNAME", "SECRET PASSPORT")) assertFalse("$what: \"$gone\" is still in the file", everything.contains(gone))
            PDDocument.load(result).use { doc -> assertFalse("$what: an XFA form is left", doc.documentCatalog.acroForm?.hasXFA() == true) }
        }
        assertGone(engine.reorganize(source, emptyList(), pagesOf(source, 0), "xfa_cover").file, "The form's pages removed")
        val alpha = import(asset("alpha.pdf"))
        assertGone(engine.merge(listOf(source, alpha), listOf(PdfPageRef(source.id, 0), PdfPageRef(alpha.id, 0)), "xfa_merged").file, "Merged without them")
    }

    /**
     * A field shown in two places went from the form with its page, but stayed in the file, value
     * and all, through a button on a kept page that lists the fields it clears; a part of a split
     * took it along too. Nothing more is cut: a part with both pages keeps it, and the button its list.
     */
    @Test fun fieldsThatWentAreNotKeptByAButton() {
        val file = made("button.pdf")
        PDDocument().use { doc ->
            val pages = listOf("PAGE ONE", "PAGE TWO").map { page(doc, it) }
            val account = dict("FT" to COSName.TX, "T" to COSString("account"), "V" to COSString("SECRET ACCOUNT"))
            val places = listOf(300, 260).map { widget(pages[1], it, "Parent" to account) }
            account.setItem(COSName.KIDS, array(*places.toTypedArray()))
            pages[1].cosObject.setItem(COSName.ANNOTS, array(*places.toTypedArray()))
            val button = widget(pages[0], 200, "FT" to COSName.BTN, "Ff" to COSInteger.get(65536), "T" to COSString("button"), "A" to dict("S" to name("ResetForm"), "Fields" to array(account)))
            pages[0].cosObject.setItem(COSName.ANNOTS, array(button))
            PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }.cosObject.setItem(COSName.FIELDS, array(account, button))
            doc.save(file)
        }
        val source = import(file)
        /** The names of the fields the button on page 1 of [result] clears: null for one cut from it. */
        fun listed(result: File) = PDDocument.load(result).use { doc ->
            val fields = (doc.getPage(0).cosObject.getCOSArray(COSName.ANNOTS).getObject(0) as COSDictionary).getCOSDictionary(COSName.A).getCOSArray(COSName.FIELDS)
            (0 until fields.size()).map { (fields.getObject(it) as? COSDictionary)?.getString(COSName.T) }
        }
        val removed = engine.reorganize(source, emptyList(), pagesOf(source, 0), "button_removed").file
        assertFalse("Page 2 removed: its field's value is still in the file", everythingIn(removed).contains("SECRET ACCOUNT"))
        assertEquals("The button no longer leads to the field that went", listOf<String?>(null), listed(removed))
        val parts = engine.split(source, listOf(listOf(0), listOf(0, 1)), "button")
        assertFalse("The part of page 1 has page 2's field", everythingIn(parts[0].file).contains("SECRET ACCOUNT"))
        assertEquals("A part of both pages keeps the field, and the button its list", listOf<String?>("account"), listed(parts[1].file))
    }

    /**
     * Merge, page mode: a PDF none of whose pages is in the list isn't joined. Removing its pages
     * from the list leaves it among the PDFs to merge, and its title and script came along with no
     * page of it.
     */
    @Test fun mergeLeavesOutAPdfWithNoPageInTheList() {
        val file = made("second.pdf")
        PDDocument().use { doc ->
            page(doc, "SECOND ONE")
            doc.documentInformation.title = "SECOND TITLE"
            val script = dict("S" to COSName.JAVA_SCRIPT, "JS" to COSString("app.alert('SECOND SCRIPT');"))
            doc.documentCatalog.cosObject.setItem(COSName.NAMES, dict("JavaScript" to dict("Names" to array(COSString("init"), script))))
            doc.save(file)
        }
        val second = import(file)
        val alpha = import(asset("alpha.pdf"))
        val merged = engine.merge(listOf(second, alpha), listOf(PdfPageRef(alpha.id, 2), PdfPageRef(alpha.id, 0)), "without_second").file
        assertEquals(2, pageTexts(merged).size)
        val everything = everythingIn(merged)
        for (gone in listOf("SECOND ONE", "SECOND TITLE", "SECOND SCRIPT")) assertFalse("\"$gone\" is in the result", everything.contains(gone))
    }

    /**
     * /P and /Parent lead up to a page from an annotation or a field. As the name of a picture in a
     * list of resources, or of a check box's state, they are names like any other: a kept page lost
     * a picture it draws under such a name when a removed page drew it too.
     */
    @Test fun aPictureNamedPIsStillDrawn() {
        for (named in listOf("P", "Parent")) {
            val file = made("named_$named.pdf")
            PDDocument().use { doc ->
                val logo = picture(doc, "LOGO OF BOTH")
                val tick = picture(doc, "TICK OF BOTH")
                val font = dict("F1" to PDType1Font.HELVETICA.cosObject)
                val first = page(doc, "PAGE ONE", "q 100 0 0 20 100 300 cm /$named Do Q", dict("Font" to font, "XObject" to dict(named to logo)))
                // A check box whose "on" look is the state named the same, drawing the other picture.
                val on = form(doc, "q 10 0 0 10 0 0 cm /T Do Q", numbers(0, 0, 10, 10), "Resources" to dict("XObject" to dict("T" to tick)))
                val box = widget(first, 400, "FT" to COSName.BTN, "T" to COSString("box"), "V" to name(named), "AS" to name(named), "AP" to dict("N" to dict(named to on)))
                first.cosObject.setItem(COSName.ANNOTS, array(box))
                page(doc, "PAGE TWO", "q 100 0 0 20 100 300 cm /Logo Do Q q 10 0 0 10 100 400 cm /Tick Do Q", dict("Font" to font, "XObject" to dict("Logo" to logo, "Tick" to tick)))
                doc.save(file)
            }
            val source = import(file)
            val everything = everythingIn(engine.reorganize(source, emptyList(), pagesOf(source, 0), "named_$named").file)
            assertTrue("A picture page 1 draws as /$named stays when page 2, which drew it too, goes", everything.contains("LOGO OF BOTH"))
            assertTrue("and so does the picture of its check box's state /$named", everything.contains("TICK OF BOTH"))
        }
    }

    /**
     * Four pages drawn with one list of resources (with [inherited], from the page tree), as
     * LibreOffice writes every PDF:
     * 1. draws a form (a logo) whose own resources are that same list, and which draws a picture from it;
     * 2. draws a photo, paints with a tiling pattern and sets a soft mask, each with text and a picture of its own;
     * 3. draws through content without resources of its own, which takes the page's: a form (a
     *    picture, a pattern, a soft mask), a glyph of a Type 3 font, the look of a stamp;
     * 4. has an inline image without its end: what it draws can't be told.
     */
    private fun sharedLists(file: File, inherited: Boolean): File = file.also {
        PDDocument().use { doc ->
            val font = dict("F1" to PDType1Font.HELVETICA.cosObject)
            fun says(text: String) = "BT /F1 8 Tf 2 2 Td ($text) Tj ET"
            val whole = numbers(0, 0, 600, 850)
            fun cell(text: String, resources: COSDictionary = dict("Font" to font)) = stream(
                doc, "${says(text)} 0 0 6 6 re f",
                "Type" to COSName.PATTERN, "PatternType" to COSInteger.ONE, "PaintType" to COSInteger.ONE, "TilingType" to COSInteger.ONE,
                "BBox" to numbers(0, 0, 12, 12), "XStep" to COSInteger.get(12), "YStep" to COSInteger.get(12), "Resources" to resources,
            )
            fun mask(text: String, resources: COSDictionary = dict("Font" to font)) = dict(
                "Type" to COSName.EXT_G_STATE,
                "SMask" to dict(
                    "Type" to COSName.MASK, "S" to COSName.LUMINOSITY,
                    "G" to form(doc, "1 g 0 0 600 850 re f 0 g ${says(text)}", whole, "Group" to dict("S" to COSName.TRANSPARENCY, "CS" to COSName.DEVICEGRAY), "Resources" to resources),
                ),
            )
            val shared = COSDictionary()
            // Referred to, not written again inside each form that names it.
            val list = COSObject(shared)
            val glyph = stream(doc, "100 0 d0 q 100 0 0 100 0 0 cm /GlyphImg Do Q")
            val type3 = dict(
                "Type" to COSName.FONT, "Subtype" to COSName.TYPE3, "FontBBox" to numbers(0, 0, 100, 100), "FontMatrix" to numbers(0.01f, 0, 0, 0.01f, 0, 0),
                "CharProcs" to dict("a" to glyph), "Encoding" to dict("Type" to COSName.ENCODING, "Differences" to array(COSInteger.get(97), name("a"))),
                "FirstChar" to COSInteger.get(97), "LastChar" to COSInteger.get(97), "Widths" to numbers(100),
            )
            shared.setItem(COSName.FONT, dict("F1" to PDType1Font.HELVETICA.cosObject, "T3" to type3))
            shared.setItem(COSName.XOBJECT, dict(
                "Logo" to form(doc, "q 100 0 0 50 400 700 cm /LogoImg Do Q", whole, "Resources" to list),
                "LogoImg" to picture(doc, "PAGE1 LOGO IMAGE"),
                "Photo" to picture(doc, "PAGE2 PHOTO"),
                "Bare" to form(doc, "q 100 0 0 50 300 600 cm /DeepImg Do Q /Pattern cs /P3 scn 300 500 100 50 re f q /GS3 gs 0 g 450 500 50 50 re f Q", whole),
                "DeepImg" to picture(doc, "PAGE3 DEEP IMAGE"),
                "GlyphImg" to picture(doc, "PAGE3 GLYPH IMAGE"),
                "NoteImg" to picture(doc, "PAGE3 NOTE IMAGE"),
            ))
            shared.setItem(COSName.PATTERN, dict(
                "P2" to cell("PAGE2 PATTERN TEXT", dict("Font" to font, "XObject" to dict("In" to picture(doc, "PAGE2 PATTERN IMAGE")))),
                "P3" to cell("PAGE3 PATTERN TEXT"),
            ))
            shared.setItem(COSName.EXT_G_STATE, dict(
                "GS2" to mask("PAGE2 MASK TEXT", dict("Font" to font, "XObject" to dict("In" to picture(doc, "PAGE2 MASK IMAGE")))),
                "GS3" to mask("PAGE3 MASK TEXT"),
            ))
            val resources = if (inherited) null else list
            page(doc, "PAGE ONE", "/Logo Do", resources)
            page(doc, "PAGE TWO", "q 200 0 0 100 100 300 cm /Photo Do Q /Pattern cs /P2 scn 100 450 200 100 re f q /GS2 gs 0 g 350 300 100 100 re f Q", resources)
            val third = page(doc, "PAGE THREE", "/Bare Do BT /T3 40 Tf 100 300 Td (a) Tj ET", resources)
            val look = form(doc, "q 50 0 0 50 0 0 cm /NoteImg Do Q", numbers(0, 0, 50, 50))
            third.cosObject.setItem(COSName.ANNOTS, array(dict("Type" to COSName.ANNOT, "Subtype" to name("Stamp"), "Rect" to numbers(100, 100, 150, 150), "F" to COSInteger.get(4), "P" to third.cosObject, "AP" to dict("N" to look))))
            page(doc, "PAGE FOUR", "BT /F1 14 Tf 72 600 Td (BEFORE THE IMAGE) Tj ET BI /W 1 /H 1 /BPC 8 /CS /G ID x", resources)
            if (inherited) doc.pages.cosObject.setItem(COSName.RESOURCES, list)
            doc.save(file)
        }
    }

    /**
     * Split: a part took, with the list of resources its pages share with the others, every page's
     * patterns and soft masks (only the pictures and forms were sorted out), and the whole list
     * again through a form that names it as its own. And nothing a page draws may go missing for
     * that: what it draws through content without resources of its own (which went missing), and
     * all of the list when its content can't be read to the end.
     */
    @Test fun splitPartsKeepOnlyWhatTheirPagesName() {
        val of = listOf(
            listOf("PAGE1 LOGO IMAGE"),
            listOf("PAGE2 PHOTO", "PAGE2 PATTERN TEXT", "PAGE2 PATTERN IMAGE", "PAGE2 MASK TEXT", "PAGE2 MASK IMAGE"),
            listOf("PAGE3 DEEP IMAGE", "PAGE3 PATTERN TEXT", "PAGE3 MASK TEXT", "PAGE3 GLYPH IMAGE", "PAGE3 NOTE IMAGE"),
        )
        for (inherited in listOf(false, true)) {
            val how = if (inherited) "inherited" else "shared"
            val source = import(sharedLists(made("lists_$how.pdf"), inherited))
            val all = everythingIn(source.file)
            assertTrue("$how: the fixture holds what is looked for below", of.flatten().all { all.contains(it) })
            val originals = (0..2).map { render(source.file, it) }
            val parts = engine.split(source, listOf(listOf(0), listOf(1), listOf(2), listOf(3), listOf(1, 2), listOf(0, 3)), "lists_$how")
            val everything = parts.map { everythingIn(it.file) }
            // Each part of one page holds what its page draws, and nothing another page draws, and looks as it did.
            for (index in 0..2) {
                for ((owner, texts) in of.withIndex()) {
                    for (text in texts) assertEquals("$how: the part of page ${index + 1} has \"$text\"", index == owner, everything[index].contains(text))
                }
                assertTrue("$how: page ${index + 1} looks in its part as it did", render(parts[index].file, 0).sameAs(originals[index]))
            }
            // A page that can't be read to its end may draw anything: its part keeps the whole list.
            assertTrue("$how: the part of a page that can't be read keeps everything it lists", of.flatten().all { everything[3].contains(it) })
            // Two pages in a part: what either draws, and not what page 1 does.
            assertTrue("$how: a part of pages 2 and 3 has what both draw", (of[1] + of[2]).all { everything[4].contains(it) } && !everything[4].contains(of[0][0]))
            for (index in 0..1) assertTrue("$how: page ${index + 2} looks in that part as it did", render(parts[4].file, index).sameAs(originals[index + 1]))
            // A page that can be read with one that can't: what page 1 names doesn't narrow the list page 4 keeps whole.
            assertTrue("$how: a part of pages 1 and 4 keeps everything page 4 lists", of.flatten().all { everything[5].contains(it) })
            assertTrue("$how: page 1 looks in that part as it did", render(parts[5].file, 0).sameAs(originals[0]))
        }
    }

    /**
     * Split: a link whose action also gives a structure destination (/SD, PDF 2.0) leads into the
     * tags, and brought the whole tree into the part, with the alternate text of every page.
     */
    @Test fun aPartHasNothingOfTheTags() {
        val file = made("tagged_link.pdf")
        PDDocument().use { doc ->
            val pages = listOf("PAGE ONE", "PAGE TWO").map { page(doc, it) }
            val root = dict("Type" to name("StructTreeRoot"))
            val document = dict("Type" to COSName.STRUCT_ELEM, "S" to name("Document"), "P" to root)
            val figures = pages.mapIndexed { index, page ->
                page.cosObject.setInt(COSName.STRUCT_PARENTS, index)
                dict("Type" to COSName.STRUCT_ELEM, "S" to name("Figure"), "P" to document, "Pg" to page.cosObject, "Alt" to COSString("ALT OF PAGE ${index + 1}"), "K" to COSInteger.ZERO)
            }
            document.setItem(COSName.K, array(*figures.toTypedArray()))
            root.setItem(COSName.K, document)
            root.setItem(COSName.PARENT_TREE, dict("Nums" to array(COSInteger.ZERO, array(figures[0]), COSInteger.ONE, array(figures[1]))))
            doc.documentCatalog.cosObject.setItem(COSName.STRUCT_TREE_ROOT, root)
            // A link to page 2, and to its figure.
            val action = dict("S" to name("GoTo"), "D" to array(pages[1].cosObject, name("Fit")), "SD" to array(figures[1], name("Fit")))
            pages[0].cosObject.setItem(COSName.ANNOTS, array(dict("Type" to COSName.ANNOT, "Subtype" to name("Link"), "Rect" to numbers(72, 600, 272, 620), "A" to action)))
            doc.save(file)
        }
        val part = engine.split(import(file), listOf(listOf(0)), "tagged_link").single().file
        val everything = everythingIn(part)
        for (gone in listOf("ALT OF PAGE 2", "ALT OF PAGE 1", "StructElem")) assertFalse("The part of page 1 has no tags: \"$gone\" is in it", everything.contains(gone))
    }

    /** An article thread whose beads were all on removed pages stayed, with the article's title and author. */
    @Test fun anArticleGoesWithItsLastBead() {
        val file = made("articles.pdf")
        PDDocument().use { doc ->
            val pages = listOf("PAGE ONE", "PAGE TWO", "PAGE THREE").map { page(doc, it) }
            // An article over the pages [on]: its beads in a ring, each on its page.
            fun article(title: String, vararg on: Int): COSDictionary {
                val thread = dict("Type" to name("Thread"), "I" to dict("Title" to COSString(title), "Author" to COSString("$title AUTHOR")))
                val beads = on.map { dict("Type" to name("Bead"), "T" to thread, "P" to pages[it].cosObject, "R" to numbers(72, 600, 300, 700)) }
                for ((i, bead) in beads.withIndex()) {
                    bead.setItem(COSName.N, beads[(i + 1) % beads.size])
                    bead.setItem(COSName.V, beads[(i + beads.size - 1) % beads.size])
                    val page = pages[on[i]].cosObject
                    page.setItem(COSName.B, (page.getCOSArray(COSName.B) ?: COSArray()).apply { add(bead) })
                }
                thread.setItem(COSName.F, beads[0])
                return thread
            }
            val gone = article("ARTICLE ON TWO AND THREE", 1, 2)
            doc.documentCatalog.cosObject.setItem(COSName.THREADS, array(gone, article("ARTICLE ON ONE AND TWO", 0, 1)))
            // A link on page 1 that opens the article that goes.
            pages[0].cosObject.setItem(COSName.ANNOTS, array(dict("Type" to COSName.ANNOT, "Subtype" to name("Link"), "Rect" to numbers(72, 500, 272, 520), "A" to dict("S" to name("Thread"), "D" to gone))))
            doc.save(file)
        }
        val source = import(file)
        val result = engine.reorganize(source, emptyList(), pagesOf(source, 0), "articles").file
        val everything = everythingIn(result)
        assertFalse("The article that was all on pages 2 and 3 is still in the file", everything.contains("ARTICLE ON TWO AND THREE"))
        assertTrue("The article with a bead on page 1 stays", everything.contains("ARTICLE ON ONE AND TWO AUTHOR"))
        PDDocument.load(result).use { doc -> assertEquals(1, doc.documentCatalog.cosObject.getCOSArray(COSName.THREADS).size()) }
    }

    /**
     * A bookmark that leads nowhere itself and only holds others (a heading) stayed, with its title,
     * when every bookmark under it went with a removed page. One that does something itself stays.
     */
    @Test fun aHeadingLeftWithoutBookmarksGoes() {
        val file = made("headings.pdf")
        PDDocument().use { doc ->
            val pages = listOf("PAGE ONE", "PAGE TWO").map { page(doc, it) }
            fun to(page: PDPage) = array(page.cosObject, name("Fit"))
            val root = dict("Type" to name("Outlines"))
            val intro = dict("Title" to COSString("Introduction"), "Parent" to root, "Dest" to to(pages[0]))
            // A heading over a heading over a bookmark to page 2: both headings are left with nothing.
            val heading = dict("Title" to COSString("SALARIES"), "Parent" to root, "Prev" to intro, "Count" to COSInteger.get(2))
            val inner = dict("Title" to COSString("BOARD"), "Parent" to heading, "Count" to COSInteger.ONE)
            val chair = dict("Title" to COSString("CHAIR"), "Parent" to inner, "Dest" to to(pages[1]))
            // A heading that does something itself stays, though what it held went.
            val links = dict("Title" to COSString("Links"), "Parent" to root, "Prev" to heading, "Count" to COSInteger.ONE, "A" to dict("S" to COSName.URI, "URI" to COSString("https://example.org/")))
            val web = dict("Title" to COSString("TO PAGE TWO"), "Parent" to links, "Dest" to to(pages[1]))
            intro.setItem(COSName.NEXT, heading)
            heading.setItem(COSName.NEXT, links)
            for ((parent, kid) in listOf(heading to inner, inner to chair, links to web)) {
                parent.setItem(COSName.FIRST, kid)
                parent.setItem(COSName.LAST, kid)
            }
            root.setItem(COSName.FIRST, intro)
            root.setItem(COSName.LAST, links)
            root.setInt(COSName.COUNT, 6)
            doc.documentCatalog.cosObject.setItem(COSName.OUTLINES, root)
            doc.save(file)
        }
        val source = import(file)
        val result = engine.reorganize(source, emptyList(), pagesOf(source, 0), "headings").file
        PDDocument.load(result).use { doc ->
            val outline = doc.documentCatalog.documentOutline
            val items = outline.children().toList()
            assertEquals("The headings that held only page 2's bookmarks go", listOf("Introduction", "Links"), items.map { it.title })
            assertTrue(items[1].children().none())
            assertEquals(2, outline.cosObject.getInt(COSName.COUNT))
        }
        val everything = everythingIn(result)
        for (gone in listOf("SALARIES", "BOARD", "CHAIR", "TO PAGE TWO")) assertFalse("\"$gone\" is still in the file", everything.contains(gone))
    }

    /**
     * How a merged PDF opens is its first PDF's to say: a PDF that opens at its own first page
     * (LibreOffice writes that into every PDF), merged after one that says nothing, made the whole
     * open there, in the middle; so did a PDF whose page was added in Reorganize.
     */
    @Test fun aMergedPdfOpensAsItsFirstPdfSays() {
        fun pdf(words: String, opens: Boolean) = import(made("${words.lowercase()}.pdf").also { file ->
            PDDocument().use { doc ->
                val first = page(doc, "$words ONE")
                page(doc, "$words TWO")
                if (opens) doc.documentCatalog.cosObject.setItem(COSName.OPEN_ACTION, array(first.cosObject, name("XYZ"), COSNull.NULL, COSNull.NULL, COSInteger.ZERO))
                doc.save(file)
            }
        })
        val opens = pdf("OPENS", opens = true)
        val plain = pdf("PLAIN", opens = false)
        fun openAction(file: File) = PDDocument.load(file).use { doc -> doc.documentCatalog.cosObject.getDictionaryObject(COSName.OPEN_ACTION) }
        assertNull("Merged after a PDF that says nothing", openAction(engine.merge(listOf(plain, opens), null, "plain_first").file))
        assertNull("Added in Reorganize", openAction(engine.reorganize(plain, listOf(opens), listOf(PdfPageRef(plain.id, 0), PdfPageRef(opens.id, 0)), "added").file))
        val first = engine.merge(listOf(opens, plain), null, "opens_first").file
        PDDocument.load(first).use { doc ->
            assertSame("The first PDF says how the whole opens", doc.getPage(0).cosObject, (doc.documentCatalog.cosObject.getDictionaryObject(COSName.OPEN_ACTION) as COSArray).getObject(0))
        }
    }

    /**
     * One PDF's layers are all on but those it lists as off, another's all off but those it lists
     * as on (/BaseState /OFF). Merged entry by entry, one rule hid the other PDF's layers.
     */
    @Test fun layersShowAsTheyDidOnceMerged() {
        /** One page whose square is in a layer; with [startsOff], every layer is off but those listed on, and a second layer is left off. */
        fun layered(title: String, startsOff: Boolean) = import(made("$title.pdf").also { file ->
            PDDocument().use { doc ->
                val shown = dict("Type" to COSName.OCG, "Name" to COSString(title))
                val hidden = dict("Type" to COSName.OCG, "Name" to COSString("$title drafts"))
                page(doc, title, "/OC /L BDC 0 g 100 300 200 200 re f EMC /OC /H BDC 0 g 100 600 200 100 re f EMC", dict("Properties" to dict("L" to shown, "H" to hidden)))
                val config = if (startsOff) dict("BaseState" to COSName.OFF, "ON" to array(shown)) else dict("OFF" to array(hidden))
                config.setItem(name("Order"), array(shown, hidden))
                doc.documentCatalog.cosObject.setItem(COSName.OCPROPERTIES, dict("OCGs" to array(shown, hidden), "D" to config))
                doc.save(file)
            }
        })
        /** Which layers of [file] show when it opens, by name. */
        fun shown(file: File) = PDDocument.load(file).use { doc ->
            val layers = doc.documentCatalog.cosObject.getCOSDictionary(COSName.OCPROPERTIES)
            val config = layers.getCOSDictionary(COSName.D)
            fun listed(key: COSName) = config.getCOSArray(key)?.let { list -> (0 until list.size()).map { list.getObject(it) } }.orEmpty()
            val off = config.getCOSName(COSName.BASE_STATE) == COSName.OFF
            val groups = layers.getCOSArray(COSName.OCGS)
            (0 until groups.size()).associate { index ->
                val group = groups.getObject(index) as COSDictionary
                group.getString(COSName.NAME) to if (off) group in listed(COSName.ON) else group !in listed(COSName.OFF)
            }
        }
        val usual = layered("Drawing", startsOff = false)
        val other = layered("Notes", startsOff = true)
        val each = mapOf("Drawing" to true, "Drawing drafts" to false, "Notes" to true, "Notes drafts" to false)
        assertEquals("The usual way first", each, shown(engine.merge(listOf(usual, other), null, "usual_first").file))
        assertEquals("The usual way second", each, shown(engine.merge(listOf(other, usual), null, "usual_second").file))
    }

    /** Split: a part had none of the source's layers, and drew what a layer the source hides holds. */
    @Test fun aPartHidesWhatTheLayersHide() {
        val file = made("layers.pdf")
        PDDocument().use { doc ->
            val shown = dict("Type" to COSName.OCG, "Name" to COSString("Drawing"))
            val hidden = dict("Type" to COSName.OCG, "Name" to COSString("Drawing drafts"))
            val resources = dict("Font" to dict("F1" to PDType1Font.HELVETICA.cosObject), "Properties" to dict("L" to shown, "H" to hidden))
            page(doc, "PAGE ONE", "/OC /L BDC 0 g 100 300 200 200 re f EMC /OC /H BDC 0 g 100 600 200 100 re f EMC", resources)
            page(doc, "PAGE TWO")
            doc.documentCatalog.cosObject.setItem(COSName.OCPROPERTIES, dict("OCGs" to array(shown, hidden), "D" to dict("OFF" to array(hidden), "Order" to array(shown, hidden))))
            doc.save(file)
        }
        val source = import(file)
        fun dark(pixel: Int) = Color.red(pixel) < 80 && Color.green(pixel) < 80 && Color.blue(pixel) < 80
        /** Whether page 1 of [pdf] draws its layer's square, and its drafts' square. */
        fun squares(pdf: File) = render(pdf, 0).let { listOf(count(it, 100, 300, 300, 500, ::dark) > 0, count(it, 100, 600, 300, 700, ::dark) > 0) }
        assertEquals("The source draws its layer and not its drafts", listOf(true, false), squares(source.file))
        assertEquals("So does its part", listOf(true, false), squares(engine.split(source, listOf(listOf(0)), "layers").single().file))
    }

    /**
     * Content without resources of its own takes the page's: the glyph of a Type 3 font, the look
     * of an annotation, and (for some viewers) a form that asks for a name its own list lacks. A
     * picture a kept page shows only that way was emptied when a removed page drew it too.
     */
    @Test fun whatAGlyphOrALookTakesFromThePagesListStays() {
        val file = made("glyph.pdf")
        val pictures = listOf("GLYPH IMAGE OF BOTH", "NOTE IMAGE OF BOTH", "FORM IMAGE OF BOTH")
        PDDocument().use { doc ->
            val glyph = stream(doc, "100 0 d0 q 100 0 0 100 0 0 cm /GlyphImg Do Q")
            val type3 = dict(
                "Type" to COSName.FONT, "Subtype" to COSName.TYPE3, "FontBBox" to numbers(0, 0, 100, 100), "FontMatrix" to numbers(0.01f, 0, 0, 0.01f, 0, 0),
                "CharProcs" to dict("a" to glyph), "Encoding" to dict("Type" to COSName.ENCODING, "Differences" to array(COSInteger.get(97), name("a"))),
                "FirstChar" to COSInteger.get(97), "LastChar" to COSInteger.get(97), "Widths" to numbers(100),
            )
            val font = dict("F1" to PDType1Font.HELVETICA.cosObject)
            val lenient = form(doc, "q 100 0 0 50 300 600 cm /FormImg Do Q", numbers(0, 0, 600, 850), "Resources" to dict("Font" to font))
            val (glyphImage, noteImage, formImage) = pictures.map { picture(doc, it) }
            val shared = COSObject(dict(
                "Font" to dict("F1" to PDType1Font.HELVETICA.cosObject, "T3" to type3),
                "XObject" to dict("GlyphImg" to glyphImage, "NoteImg" to noteImage, "FormImg" to formImage, "Lenient" to lenient),
            ))
            val first = page(doc, "PAGE ONE", "BT /T3 40 Tf 100 300 Td (a) Tj ET /Lenient Do", shared)
            val look = form(doc, "q 50 0 0 50 0 0 cm /NoteImg Do Q", numbers(0, 0, 50, 50))
            first.cosObject.setItem(COSName.ANNOTS, array(dict("Type" to COSName.ANNOT, "Subtype" to name("Stamp"), "Rect" to numbers(100, 100, 150, 150), "F" to COSInteger.get(4), "P" to first.cosObject, "AP" to dict("N" to look))))
            page(doc, "PAGE TWO", "q 100 0 0 20 100 300 cm /GlyphImg Do Q q 100 0 0 20 100 400 cm /NoteImg Do Q q 100 0 0 20 100 500 cm /FormImg Do Q", shared)
            doc.save(file)
        }
        val source = import(file)
        val result = engine.reorganize(source, emptyList(), pagesOf(source, 0), "glyph").file
        val everything = everythingIn(result)
        for (kept in pictures) assertTrue("Page 2 removed: \"$kept\", which page 1 still shows, is in the file", everything.contains(kept))
        assertTrue("Page 1 looks as it did", render(result, 0).sameAs(render(source.file, 0)))
    }

    /**
     * A pattern, a soft mask, a Type 3 font and a comment's look whose resources are the list the
     * pages share (as LibreOffice writes them) made a kept page that uses them count every picture
     * of that list as its own: a removed page's photo stayed in the file.
     */
    @Test fun aRemovedPagesPhotoGoesThoughWhatAKeptPageUsesNamesTheSharedList() {
        val file = made("named_list.pdf")
        PDDocument().use { doc ->
            val shared = COSDictionary()
            // Referred to, not written again inside each that names it.
            val list = COSObject(shared)
            val whole = numbers(0, 0, 600, 850)
            val cell = stream(
                doc, "q 12 0 0 12 0 0 cm /Kept Do Q",
                "Type" to COSName.PATTERN, "PatternType" to COSInteger.ONE, "PaintType" to COSInteger.ONE, "TilingType" to COSInteger.ONE,
                "BBox" to numbers(0, 0, 12, 12), "XStep" to COSInteger.get(12), "YStep" to COSInteger.get(12), "Resources" to list,
            )
            val mask = dict(
                "Type" to COSName.EXT_G_STATE,
                "SMask" to dict(
                    "Type" to COSName.MASK, "S" to COSName.LUMINOSITY,
                    "G" to form(doc, "1 g 0 0 600 850 re f q 200 0 0 100 350 300 cm /Kept Do Q", whole, "Group" to dict("S" to COSName.TRANSPARENCY, "CS" to COSName.DEVICEGRAY), "Resources" to list),
                ),
            )
            val type3 = dict(
                "Type" to COSName.FONT, "Subtype" to COSName.TYPE3, "FontBBox" to numbers(0, 0, 100, 100), "FontMatrix" to numbers(0.01f, 0, 0, 0.01f, 0, 0),
                "CharProcs" to dict("a" to stream(doc, "100 0 d0 q 100 0 0 100 0 0 cm /Kept Do Q")), "Encoding" to dict("Type" to COSName.ENCODING, "Differences" to array(COSInteger.get(97), name("a"))),
                "FirstChar" to COSInteger.get(97), "LastChar" to COSInteger.get(97), "Widths" to numbers(100), "Resources" to list,
            )
            shared.setItem(COSName.FONT, dict("F1" to PDType1Font.HELVETICA.cosObject, "T3" to type3))
            shared.setItem(COSName.XOBJECT, dict("Kept" to picture(doc, "KEPT IMAGE"), "Gone" to picture(doc, "GONE PHOTO")))
            shared.setItem(COSName.PATTERN, dict("P1" to cell))
            shared.setItem(COSName.EXT_G_STATE, dict("GS1" to mask))
            val first = page(doc, "PAGE ONE", "/Pattern cs /P1 scn 100 450 200 100 re f q /GS1 gs 0 g 350 300 100 100 re f Q BT /T3 40 Tf 100 200 Td (a) Tj ET", list)
            val look = form(doc, "q 50 0 0 50 0 0 cm /Kept Do Q", numbers(0, 0, 50, 50), "Resources" to list)
            first.cosObject.setItem(COSName.ANNOTS, array(dict("Type" to COSName.ANNOT, "Subtype" to name("Stamp"), "Rect" to numbers(100, 100, 150, 150), "F" to COSInteger.get(4), "P" to first.cosObject, "AP" to dict("N" to look))))
            page(doc, "PAGE TWO", "q 200 0 0 100 100 300 cm /Gone Do Q", list)
            doc.save(file)
        }
        val source = import(file)
        assertTrue("The fixture holds the photo", everythingIn(source.file).contains("GONE PHOTO"))
        val result = engine.reorganize(source, emptyList(), pagesOf(source, 0), "named_list").file
        val everything = everythingIn(result)
        assertFalse("Page 2 removed: its photo is still in the file", everything.contains("GONE PHOTO"))
        assertTrue("The picture page 1 paints with stays", everything.contains("KEPT IMAGE"))
        assertTrue("Page 1 looks as it did", render(result, 0).sameAs(render(source.file, 0)))
    }

    /**
     * Pages that share one list of resources (as LibreOffice writes them) whose Type 3 font, pattern
     * and soft mask name that list as their own: what those draw was read again for each page that
     * stays, so Reorganize and Redact of a long PDF took seconds (7 s for 2000 pages on an emulator).
     * It is read once for all of them, and the removed page's photo still goes.
     */
    @Test fun whatThePagesThatStayShareIsReadOnceForAllOfThem() {
        PDDocument().use { doc ->
            var reads = 0
            val shared = COSDictionary()
            val list = COSObject(shared)
            // A glyph that counts how often it is read.
            val glyph = object : COSStream() {
                override fun createInputStream(): COSInputStream = super.createInputStream().also { reads++ }
            }.apply { createOutputStream().use { it.write("500 0 d0 0 0 300 600 re f".toByteArray()) } }
            val type3 = dict(
                "Type" to COSName.FONT, "Subtype" to COSName.TYPE3, "FontBBox" to numbers(0, 0, 1000, 1000), "FontMatrix" to numbers(0.001f, 0, 0, 0.001f, 0, 0),
                "CharProcs" to dict("g" to glyph), "Encoding" to dict("Type" to COSName.ENCODING, "Differences" to array(COSInteger.get(33), name("g"))),
                "FirstChar" to COSInteger.get(33), "LastChar" to COSInteger.get(33), "Widths" to numbers(500), "Resources" to list,
            )
            val cell = stream(
                doc, "0 0 6 6 re f",
                "Type" to COSName.PATTERN, "PatternType" to COSInteger.ONE, "PaintType" to COSInteger.ONE, "TilingType" to COSInteger.ONE,
                "BBox" to numbers(0, 0, 12, 12), "XStep" to COSInteger.get(12), "YStep" to COSInteger.get(12), "Resources" to list,
            )
            val mask = dict(
                "Type" to COSName.EXT_G_STATE,
                "SMask" to dict(
                    "Type" to COSName.MASK, "S" to COSName.LUMINOSITY,
                    "G" to form(doc, "1 g 0 0 600 850 re f", numbers(0, 0, 600, 850), "Group" to dict("S" to COSName.TRANSPARENCY, "CS" to COSName.DEVICEGRAY), "Resources" to list),
                ),
            )
            val photo = picture(doc, "GONE PHOTO")
            shared.setItem(COSName.FONT, dict("F1" to PDType1Font.HELVETICA.cosObject, "T3" to type3))
            shared.setItem(COSName.XOBJECT, dict("Gone" to photo))
            shared.setItem(COSName.PATTERN, dict("P1" to cell))
            shared.setItem(COSName.EXT_G_STATE, dict("GS1" to mask))
            val first = page(doc, "PAGE ONE", "q 200 0 0 100 100 300 cm /Gone Do Q", list)
            repeat(200) { page(doc, "PAGE ${it + 2}", "BT /T3 12 Tf 72 700 Td (!) Tj ET /Pattern cs /P1 scn 72 600 100 50 re f q /GS1 gs 0 g 72 500 100 50 re f Q", list) }
            val drawn = Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>())
            XObjectCleanup.drawnBy(first, drawn)
            reads = 0
            XObjectCleanup.emptyUnused(doc, drawn, doc.pages.drop(1)) {}
            assertEquals("The glyph is read once for the 200 pages that stay", 1, reads)
            assertEquals("Page 1's photo is emptied", 1, photo.getInt(COSName.WIDTH))
        }
    }

    /**
     * A push button of a page that stays writes its caption in a Type 3 font of its look's list,
     * the list every page shares, whose glyph draws a picture the removed page drew too. A viewer
     * draws the caption again with that font (as the button is pressed, or the form asks it to),
     * which FontCleanup keeps whole for it: the glyph's picture was emptied all the same. It stays,
     * and the removed page's photo still goes.
     */
    @Test fun aButtonsType3FontKeepsWhatItsGlyphsDraw() {
        val file = made("button_type3.pdf")
        PDDocument().use { doc ->
            val shared = COSDictionary()
            val list = COSObject(shared)
            val type3 = dict(
                "Type" to COSName.FONT, "Subtype" to COSName.TYPE3, "FontBBox" to numbers(0, 0, 100, 100), "FontMatrix" to numbers(0.01f, 0, 0, 0.01f, 0, 0),
                "CharProcs" to dict("a" to stream(doc, "100 0 d0 q 100 0 0 100 0 0 cm /Kept Do Q")), "Encoding" to dict("Type" to COSName.ENCODING, "Differences" to array(COSInteger.get(97), name("a"))),
                "FirstChar" to COSInteger.get(97), "LastChar" to COSInteger.get(97), "Widths" to numbers(100), "Resources" to list,
            )
            shared.setItem(COSName.FONT, dict("F1" to PDType1Font.HELVETICA.cosObject, "T3" to type3))
            shared.setItem(COSName.XOBJECT, dict("Kept" to picture(doc, "KEPT IMAGE"), "Icon" to picture(doc, "ICON IMAGE"), "Gone" to picture(doc, "GONE PHOTO")))
            val first = page(doc, "PAGE ONE", "", list)
            val icon = form(doc, "q 50 0 0 50 0 0 cm /Icon Do Q", numbers(0, 0, 50, 50), "Resources" to list)
            val button = widget(
                first, 600, "FT" to COSName.BTN, "Ff" to COSInteger.get(65536), "T" to COSString("button"), "DA" to COSString("/T3 12 Tf 0 g"),
                "MK" to dict("I" to icon, "CA" to COSString("a")), "AP" to dict("N" to icon),
            )
            first.cosObject.setItem(COSName.ANNOTS, array(button))
            PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }.cosObject.setItem(COSName.FIELDS, array(button))
            page(doc, "PAGE TWO", "q 200 0 0 100 100 300 cm /Gone Do Q q 100 0 0 50 100 500 cm /Kept Do Q", list)
            doc.save(file)
        }
        val source = import(file)
        val result = engine.reorganize(source, emptyList(), pagesOf(source, 0), "button_type3").file
        val everything = everythingIn(result)
        assertFalse("Page 2 removed: its photo is still in the file", everything.contains("GONE PHOTO"))
        assertTrue("The button's icon stays", everything.contains("ICON IMAGE"))
        assertTrue("The picture the glyph of the button's font draws stays", everything.contains("KEPT IMAGE"))
        assertTrue("Page 1 looks as it did", render(result, 0).sameAs(render(source.file, 0)))
    }

    /** A picture written into the content itself (an inline image), ended by an EI that no Q follows. */
    private val inlineImage = "BI /W 1 /H 1 /BPC 8 /CS /G ID x EI"

    /**
     * PDFBox ends an inline image only at an EI that Q, EMC or S follows, and took what a page
     * draws after any other for the image's data, up to the next one; other viewers draw it. A part
     * of a split lost the graphics state and the pattern the page sets there, and Reorganize emptied
     * the picture that pattern draws when a removed page drew it too.
     */
    @Test fun whatAPageDrawsAfterAnInlineImageStays() {
        val file = made("inline_image.pdf")
        PDDocument().use { doc ->
            val shared = picture(doc, "SHARED PICTURE")
            val cell = stream(
                doc, "q 12 0 0 12 0 0 cm /Shared Do Q",
                "Type" to COSName.PATTERN, "PatternType" to COSInteger.ONE, "PaintType" to COSInteger.ONE, "TilingType" to COSInteger.ONE,
                "BBox" to numbers(0, 0, 12, 12), "XStep" to COSInteger.get(12), "YStep" to COSInteger.get(12), "Resources" to dict("XObject" to dict("Shared" to shared)),
            )
            val list = COSObject(dict(
                "Font" to dict("F1" to PDType1Font.HELVETICA.cosObject),
                "ExtGState" to dict("GS1" to dict("Type" to COSName.EXT_G_STATE, "ca" to COSFloat(0.25f))),
                "Pattern" to dict("P1" to cell),
                "XObject" to dict("Shared" to shared),
            ))
            page(doc, "PAGE ONE", "$inlineImage\n/GS1 gs 1 0 0 rg 100 300 200 200 re f /Pattern cs /P1 scn 100 550 200 100 re f\n$inlineImage", list)
            page(doc, "PAGE TWO", "q 100 0 0 20 100 300 cm /Shared Do Q", list)
            doc.save(file)
        }
        val source = import(file)
        val original = render(source.file, 0)
        val part = engine.split(source, listOf(listOf(0), listOf(1)), "inline_image").first().file
        assertTrue("Page 1 looks in its part as it did", render(part, 0).sameAs(original))
        val result = engine.reorganize(source, emptyList(), pagesOf(source, 0), "inline_image").file
        assertTrue("Page 2 removed: the picture page 1's pattern draws is in the file", everythingIn(result).contains("SHARED PICTURE"))
        assertTrue("Page 1 looks as it did", render(result, 0).sameAs(original))
    }

    /**
     * A photo a removed page draws after an inline image whose EI no Q follows (see
     * [whatAPageDrawsAfterAnInlineImageStays]), on the page itself or inside a form, stayed in the
     * file: PDFBox never saw it drawn.
     */
    @Test fun aRemovedPagesPhotoDrawnAfterAnInlineImageGoes() {
        val file = made("inline_photo.pdf")
        PDDocument().use { doc ->
            val shared = COSDictionary()
            val list = COSObject(shared)
            shared.setItem(COSName.FONT, dict("F1" to PDType1Font.HELVETICA.cosObject))
            shared.setItem(COSName.XOBJECT, dict(
                "Photo2" to picture(doc, "PAGE2 PHOTO"),
                "Photo3" to picture(doc, "PAGE3 PHOTO"),
                "Wrap" to form(doc, "$inlineImage\nq 200 0 0 100 0 0 cm /Photo3 Do Q\n$inlineImage", numbers(0, 0, 600, 850), "Resources" to list),
            ))
            page(doc, "PAGE ONE", "", list)
            page(doc, "PAGE TWO", "$inlineImage\nq 200 0 0 100 100 300 cm /Photo2 Do Q\n$inlineImage", list)
            page(doc, "PAGE THREE", "q 1 0 0 1 100 300 cm /Wrap Do Q", list)
            doc.save(file)
        }
        val source = import(file)
        val everything = everythingIn(engine.reorganize(source, emptyList(), pagesOf(source, 0), "inline_photo").file)
        for (gone in listOf("PAGE2 PHOTO", "PAGE3 PHOTO")) assertFalse("Pages 2 and 3 removed: \"$gone\" is still in the file", everything.contains(gone))
    }

    /**
     * A structure tree that lists a link itself among its tags, rather than through an object
     * reference, made Split cut the link from its own page in the part, as it cuts the tags.
     */
    @Test fun aLinkListedAmongTheTagsStaysOnItsPage() {
        val file = made("tagged_annotation.pdf")
        PDDocument().use { doc ->
            val first = page(doc, "PAGE ONE")
            page(doc, "PAGE TWO")
            val link = dict("Type" to COSName.ANNOT, "Subtype" to name("Link"), "Rect" to numbers(72, 600, 272, 620), "A" to dict("S" to COSName.URI, "URI" to COSString("https://example.org/")))
            first.cosObject.setItem(COSName.ANNOTS, array(link))
            val root = dict("Type" to name("StructTreeRoot"))
            root.setItem(COSName.K, dict("Type" to COSName.STRUCT_ELEM, "S" to name("Link"), "P" to root, "Pg" to first.cosObject, "K" to array(link)))
            doc.documentCatalog.cosObject.setItem(COSName.STRUCT_TREE_ROOT, root)
            doc.save(file)
        }
        val part = engine.split(import(file), listOf(listOf(0)), "tagged_annotation").single().file
        PDDocument.load(part).use { doc -> assertEquals("The link stays on page 1", 1, doc.getPage(0).annotations.size) }
    }

    /**
     * Pages with lists of resources of their own that share one list of pictures, and a form whose
     * own resources name that list of pictures: a part of a split took every page's pictures
     * through the form.
     */
    @Test fun aPartTakesNoOtherPagesPictureThroughASharedListOfPictures() {
        val file = made("shared_pictures.pdf")
        PDDocument().use { doc ->
            val pictures = COSDictionary()
            // Referred to, not written again in each list that names it.
            val list = COSObject(pictures)
            pictures.setItem(name("Logo"), form(doc, "q 100 0 0 50 0 0 cm /LogoImg Do Q", numbers(0, 0, 100, 50), "Resources" to dict("XObject" to list)))
            pictures.setItem(name("LogoImg"), picture(doc, "PAGE1 LOGO IMAGE"))
            pictures.setItem(name("Photo"), picture(doc, "PAGE2 PHOTO"))
            page(doc, "PAGE ONE", "q 1 0 0 1 100 600 cm /Logo Do Q", dict("Font" to dict("F1" to PDType1Font.HELVETICA.cosObject), "XObject" to list))
            page(doc, "PAGE TWO", "q 200 0 0 100 100 300 cm /Photo Do Q", dict("Font" to dict("F1" to PDType1Font.HELVETICA.cosObject), "XObject" to list))
            doc.save(file)
        }
        val source = import(file)
        val parts = engine.split(source, listOf(listOf(0), listOf(1)), "shared_pictures")
        val first = everythingIn(parts[0].file)
        assertFalse("The part of page 1 has page 2's photo", first.contains("PAGE2 PHOTO"))
        assertTrue("The part of page 1 has its logo", first.contains("PAGE1 LOGO IMAGE"))
        assertTrue("Page 1 looks in its part as it did", render(parts[0].file, 0).sameAs(render(source.file, 0)))
        assertTrue("The part of page 2 has its photo", everythingIn(parts[1].file).contains("PAGE2 PHOTO"))
    }

    /**
     * Split: each page has a list of pictures of its own, holding a form whose own resources name
     * the list of pictures every page's form draws from. Only the lists the pages' lists hold were
     * cut down to a part's pages: a part took every page's picture through its form.
     */
    @Test fun aPartTakesNoOtherPagesPictureThroughItsFormsOwnList() {
        val file = made("forms_pictures.pdf")
        PDDocument().use { doc ->
            val pictures = COSObject(dict("Logo" to picture(doc, "PAGE1 LOGO IMAGE"), "Photo" to picture(doc, "PAGE2 PHOTO")))
            fun drawing(name: String) = form(doc, "q 100 0 0 50 0 0 cm /$name Do Q", numbers(0, 0, 100, 50), "Resources" to dict("XObject" to pictures))
            val font = dict("F1" to PDType1Font.HELVETICA.cosObject)
            page(doc, "PAGE ONE", "q 1 0 0 1 100 600 cm /Fm Do Q", dict("Font" to font, "XObject" to dict("Fm" to drawing("Logo"))))
            page(doc, "PAGE TWO", "q 1 0 0 1 100 300 cm /Fm Do Q", dict("Font" to font, "XObject" to dict("Fm" to drawing("Photo"))))
            doc.save(file)
        }
        val source = import(file)
        val parts = engine.split(source, listOf(listOf(0), listOf(1)), "forms_pictures")
        val (first, second) = parts.map { everythingIn(it.file) }
        assertTrue("The part of page 1 has its logo, and not page 2's photo", first.contains("PAGE1 LOGO IMAGE") && !first.contains("PAGE2 PHOTO"))
        assertTrue("The part of page 2 has its photo, and not page 1's logo", second.contains("PAGE2 PHOTO") && !second.contains("PAGE1 LOGO IMAGE"))
        for (index in 0..1) assertTrue("Page ${index + 1} looks in its part as it did", render(parts[index].file, 0).sameAs(render(source.file, index)))
    }

    /**
     * Split: a text field's look holds, in fonts of its own, a Type 3 font it doesn't write in, and
     * the page outside the part does write in it. The font stays whole for the field, but the list
     * of pictures of its own resources was cut to what the part's pages draw of it, which is
     * nothing: the picture its glyph draws went. A list the part's pages never read with stays whole.
     */
    @Test fun aFieldsType3FontKeepsWhatItsGlyphDrawsInAPart() {
        val file = made("field_type3.pdf")
        PDDocument().use { doc ->
            val pictures = COSObject(dict("Pic" to picture(doc, "FIELD GLYPH IMAGE")))
            val type3 = dict(
                "Type" to COSName.FONT, "Subtype" to COSName.TYPE3, "FontBBox" to numbers(0, 0, 100, 100), "FontMatrix" to numbers(0.01f, 0, 0, 0.01f, 0, 0),
                "CharProcs" to dict("a" to stream(doc, "100 0 d0 q 100 0 0 100 0 0 cm /Pic Do Q")), "Encoding" to dict("Type" to COSName.ENCODING, "Differences" to array(COSInteger.get(97), name("a"))),
                "FirstChar" to COSInteger.get(97), "LastChar" to COSInteger.get(97), "Widths" to numbers(100), "Resources" to COSObject(dict("XObject" to pictures)),
            )
            val first = page(doc, "PAGE ONE")
            page(doc, "PAGE TWO", "BT /T3 60 Tf 100 500 Td (a) Tj ET", dict("Font" to dict("F1" to PDType1Font.HELVETICA.cosObject, "T3" to type3)))
            val look = form(doc, "/Tx BMC EMC", numbers(0, 0, 228, 20), "Resources" to dict("Font" to dict("T3" to type3)))
            val field = widget(first, 600, "FT" to COSName.TX, "T" to COSString("glyphs"), "DA" to COSString("/T3 12 Tf 0 g"), "AP" to dict("N" to look))
            first.cosObject.setItem(COSName.ANNOTS, array(field))
            PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }.cosObject.setItem(COSName.FIELDS, array(field))
            doc.save(file)
        }
        val source = import(file)
        val parts = engine.split(source, listOf(listOf(0), listOf(1)), "field_type3")
        assertTrue("The part of page 1 keeps the picture the glyph of its field's font draws", everythingIn(parts[0].file).contains("FIELD GLYPH IMAGE"))
        assertTrue("Page 1 looks in its part as it did", render(parts[0].file, 0).sameAs(render(source.file, 0)))
    }

    /**
     * Split: to find whether pages outside a part draw with a list of pictures a form of the part
     * holds as its own, every page of the PDF was read, also where the form holds that list in
     * itself or is all that holds it, so that no other can draw with it: the part of one page of a
     * long PDF of figures took two to twelve times as long. Each page read lets the split stop
     * there if it is cancelled, which counts them: the part's own page is the only one read now,
     * and its figure keeps its list whole, the picture it doesn't draw too.
     */
    @Test fun aPartOfOnePageReadsNoOtherPage() {
        val file = made("one_of_many.pdf")
        PDDocument().use { doc ->
            val shared = COSDictionary()
            val pictures = COSDictionary()
            shared.setItem(COSName.FONT, dict("F1" to PDType1Font.HELVETICA.cosObject))
            shared.setItem(COSName.XOBJECT, pictures)
            val list = COSObject(shared)
            repeat(80) { index ->
                pictures.setItem(name("Photo$index"), picture(doc, "PHOTO $index"))
                // A form's own resources, in itself on even pages, by a reference on odd ones.
                val own = dict("ExtGState" to dict("Half" to dict("ca" to COSFloat(0.5f))), "XObject" to dict("Im" to picture(doc, "FIGURE $index"), "Spare" to picture(doc, "SPARE $index")))
                pictures.setItem(name("Figure$index"), form(doc, "q /Half gs 100 0 0 50 0 0 cm /Im Do Q", numbers(0, 0, 100, 50), "Resources" to if (index % 2 == 0) own else COSObject(own)))
                page(doc, "PAGE ${index + 1}", "q 200 0 0 100 100 300 cm /Photo$index Do Q q 1 0 0 1 100 500 cm /Figure$index Do Q", list)
            }
            doc.save(file)
        }
        val source = import(file)
        for (index in listOf(40, 41)) {
            var checks = 0
            val part = engine.split(source, listOf(listOf(index)), "one_of_many", false) { checks++ }.single().file
            assertTrue("The part of page ${index + 1} was ready to stop $checks times, as if it read the other pages", checks < 20)
            val everything = everythingIn(part)
            assertTrue("The part of page ${index + 1} has its photo and all its figure holds", listOf("PHOTO", "FIGURE", "SPARE").all { everything.contains("$it $index") })
            assertFalse("The part of page ${index + 1} has the next page's figure", everything.contains("FIGURE ${index + 1}"))
            assertTrue("Page ${index + 1} looks in its part as it did", render(part, 0).sameAs(render(source.file, index)))
        }
    }

    /**
     * Split: one dictionary can be a list's fonts, colour spaces and pictures at once, or one page's
     * fonts and another page's pictures. Cut down to a part's pictures wherever it was met, it took
     * from a page of the part its font and its colour space, with the other page's picture.
     */
    @Test fun aListOfPicturesThatIsAlsoTheFontsKeepsTheFonts() {
        val ttf = listOf("NotoSerif-Regular.ttf", "CutiveMono.ttf", "ComingSoon.ttf").map { File("/system/fonts", it) }.firstOrNull { it.isFile }
        assumeTrue("No plain TrueType font on this phone", ttf != null)
        val file = made("fonts_and_pictures.pdf")
        PDDocument().use { doc ->
            // Embedded, cut down to the letters used: no viewer has a stand-in for it.
            val font = PDType0Font.load(doc, ttf!!).also { font -> PDPageContentStream(doc, PDPage()).use { it.setFont(font, 10f) } }
            fun says(text: String): String {
                text.codePoints().forEach(font::addToSubset)
                return "BT /T 24 Tf 150 200 Td <${font.encode(text).joinToString("") { "%02X".format(it) }}> Tj ET"
            }
            val redOrBlue = array(COSName.INDEXED, COSName.DEVICERGB, COSInteger.ONE, COSString(byteArrayOf(-1, 0, 0, 0, 0, -1)))
            // Each page has a list of its own, whose fonts, colour spaces and pictures are one dictionary.
            val all = COSObject(dict("F1" to PDType1Font.HELVETICA.cosObject, "T" to font.cosObject, "CS0" to redOrBlue, "Logo" to picture(doc, "PAGE1 LOGO IMAGE"), "Photo" to picture(doc, "PAGE2 PHOTO")))
            page(doc, "PAGE ONE", "${says("Page one")} /CS0 cs 1 sc 200 400 150 150 re f q 100 0 0 50 100 600 cm /Logo Do Q", dict("Font" to all, "ColorSpace" to all, "XObject" to all))
            page(doc, "PAGE TWO", "${says("Page two")} q 200 0 0 100 100 300 cm /Photo Do Q", dict("Font" to all, "ColorSpace" to all, "XObject" to all))
            // One dictionary that is page 3's fonts and page 4's pictures.
            val both = COSObject(dict("F1" to PDType1Font.HELVETICA.cosObject, "T" to font.cosObject, "Photo" to picture(doc, "PAGE4 PHOTO")))
            page(doc, "PAGE THREE", says("Page three"), dict("Font" to both))
            page(doc, "PAGE FOUR", "q 200 0 0 100 100 300 cm /Photo Do Q", dict("Font" to dict("F1" to PDType1Font.HELVETICA.cosObject), "XObject" to both))
            doc.save(file)
        }
        val source = import(file)
        val parts = engine.split(source, listOf(listOf(0), listOf(1), listOf(2), listOf(3)), "fonts_and_pictures")
        /** The names in the list of [kind] that page 1 of [part] is drawn with. */
        fun names(part: File, kind: COSName) = PDDocument.load(part).use { doc -> (doc.getPage(0).resources.cosObject.getDictionaryObject(kind) as? COSDictionary)?.keySet()?.map { it.name }.orEmpty() }
        val texts = pageTexts(source.file)
        for (index in listOf(0, 2)) {
            assertTrue("Page ${index + 1} looks in its part as it did", render(parts[index].file, 0).sameAs(render(source.file, index)))
            assertEquals("Page ${index + 1} copies out of its part as it did", texts[index], pageTexts(parts[index].file).single())
        }
        assertTrue("Page 1 keeps its fonts", names(parts[0].file, COSName.FONT).containsAll(listOf("F1", "T")))
        assertTrue("and its colour space", names(parts[0].file, COSName.COLORSPACE).contains("CS0"))
        assertEquals("and of the pictures its logo", listOf("Logo"), names(parts[0].file, COSName.XOBJECT))
        assertTrue("Page 3 keeps its fonts", names(parts[2].file, COSName.FONT).containsAll(listOf("F1", "T")))
    }

    /**
     * Merge's page mode leaves out a PDF none of whose pages is in the list (see
     * [mergeLeavesOutAPdfWithNoPageInTheList]); the note under the result still said the new PDF
     * had no password when only that PDF had one.
     */
    @Test fun aPdfLeftOutOfAMergeSaysNothingOfItsPassword() {
        val vm = onMain { PdfToolsViewModel(app, SavedStateHandle()) }.also { vm = it }
        onMain { vm.reset() }
        onMain { vm.addPdfs(listOf(picked(asset("alpha.pdf")), picked(asset("protected.pdf"))), replace = false) }
        waitUntil("the password to be asked") { vm.locked.value.size == 1 && !vm.importing.value }
        onMain { vm.unlock(vm.locked.value.single(), "test123") }
        waitUntil("both PDFs to be added") { vm.inputs.value.size == 2 }
        val locked = onMain { vm.inputs.value.single { it.password.isNotEmpty() } }
        onMain { for (page in vm.pages.value.filter { it.inputId == locked.id }) vm.removePage(page) }
        onMain { vm.runMerge(pageMode = true, fileName = "without_protected") }
        waitUntil("the merge") { vm.result.value != null && !vm.processing.value }
        assertFalse("Only the PDF left out had a password", onMain { vm.passwordRemoved.value })
    }

    /** PDFBox wouldn't join a page whose list of annotations holds a number, which viewers pass over: the merge failed. */
    @Test fun aPageWhoseAnnotationsHoldANumberIsMerged() {
        val file = made("odd_annotations.pdf")
        PDDocument().use { doc ->
            val first = page(doc, "ODD ONE")
            val link = dict("Type" to COSName.ANNOT, "Subtype" to name("Link"), "Rect" to numbers(72, 600, 272, 620), "A" to dict("S" to COSName.URI, "URI" to COSString("https://example.org/")))
            first.cosObject.setItem(COSName.ANNOTS, array(COSInteger.get(5), link))
            doc.save(file)
        }
        val odd = import(file)
        val alpha = import(asset("alpha.pdf"))
        PDDocument.load(engine.merge(listOf(alpha, odd), null, "odd_annotations").file).use { doc ->
            assertEquals(4, doc.numberOfPages)
            assertEquals("The link stays", 1, doc.getPage(3).annotations.size)
        }
    }

    /**
     * The same for the main PDF in Reorganize when a PDF added to it is tagged and it isn't: PDFBox
     * then reads the annotations of the main PDF's own pages too, and failed on the number.
     */
    @Test fun aMainPdfWhosePageHoldsANumberAmongItsAnnotationsIsReorganizedWithATaggedPdf() {
        val file = made("odd_main.pdf")
        PDDocument().use { doc ->
            val first = page(doc, "ODD MAIN")
            val link = dict("Type" to COSName.ANNOT, "Subtype" to name("Link"), "Rect" to numbers(72, 600, 272, 620), "A" to dict("S" to COSName.URI, "URI" to COSString("https://example.org/")))
            first.cosObject.setItem(COSName.ANNOTS, array(COSInteger.get(5), link))
            doc.save(file)
        }
        val main = import(file)
        val tagged = import(taggedPages(made("tagged_extra.pdf")))
        val pages = listOf(PdfPageRef(tagged.id, 1), PdfPageRef(main.id, 0))
        val result = save(engine.reorganize(main, listOf(tagged), pages, "odd_main_reorganized").file, "odd_main_reorganized.pdf")
        assertEquals(listOf("PAGE TWO", "ODD MAIN"), pageTexts(result))
        PDDocument.load(result).use { doc ->
            assertEquals("The link stays", 1, doc.getPage(1).annotations.size)
            assertTrue("The tags came along", doc.documentCatalog.structureTreeRoot != null)
        }
    }

    /**
     * Damaged annotations (see [withDamagedAnnotations]) cost Flatten PDF only themselves, where PDFBox
     * failed for the whole PDF: the field whose rectangle is a number, the ticked box whose look has no
     * box and the comment whose rectangle is a name have nothing to bake and go, while the field with
     * no look of its own and the field whose list of kids is a number (it has a look) are part of the
     * page, and only the link stays.
     */
    @Test fun flattenPassesOverTheDamagedAnnotationsAndBakesTheOthers() {
        val source = import(withDamagedAnnotations(formPdf(made("damaged_parts.pdf"), name = "FIELDSECRET")))
        val flat = save(engine.flatten(source, "damaged_parts_flattened").file.file, "damaged_parts_flattened.pdf")
        val content = text(flat)
        assertTrue("The field with no look and the field whose kids are a number are part of the page: $content", content.contains("Lisbon") && content.contains("KIDSSECRET"))
        assertFalse("The field with no rectangle is passed over: $content", content.contains("FIELDSECRET"))
        PDDocument.load(flat).use { doc ->
            assertTrue("Only the link stays", doc.getPage(0).annotations.single() is PDAnnotationLink)
            val form = doc.documentCatalog.acroForm
            assertTrue("No fields left", form == null || form.fields.isEmpty())
        }
        val bitmap = render(flat, 0)
        assertTrue("The comment with no rectangle isn't drawn", count(bitmap, 360, 410, 490, 490, ::red) < 50)
        assertTrue("The ticked box with no look box isn't drawn", count(bitmap, 72, 520, 86, 534, ::blue) < 5)
    }

    /**
     * A drop-down list and a list box whose value is a list of names, not of text, cost Flatten PDF only
     * themselves, where PDFBox failed for the whole PDF as it read the value: the text field and the
     * ticked box of the same form are baked as before.
     */
    @Test fun aChoiceFieldWhoseValueIsAListOfNamesCostsFlattenOnlyItself() {
        val file = formPdf(made("odd_choices.pdf"))
        PDDocument.load(file).use { doc ->
            val form = doc.documentCatalog.acroForm
            val page = doc.getPage(0)
            for ((index, field) in listOf<PDChoice>(PDComboBox(form), PDListBox(form)).withIndex()) {
                field.partialName = "choice$index"
                field.options = listOf("a", "b")
                val widget = field.widgets.single()
                widget.rectangle = PDRectangle(72f, 440f - 40f * index, 150f, 20f)
                widget.page = page
                page.annotations = page.annotations + widget
                form.fields.add(field)
                field.cosObject.setItem(COSName.V, array(name("x")))
            }
            doc.save(file)
        }
        val flat = save(engine.flatten(import(file), "odd_choices_flattened").file.file, "odd_choices_flattened.pdf")
        assertTrue("The text field is baked: ${text(flat)}", text(flat).contains("Jane Doe") && text(flat).contains("Lisbon"))
        PDDocument.load(flat).use { doc ->
            val form = doc.documentCatalog.acroForm
            assertTrue("No fields left", form == null || form.fields.isEmpty())
        }
    }

    /** The dictionaries of the form's own list of fields, read as they are: PDFBox's own readers fail on a field it can't read. */
    private fun listedFields(doc: PDDocument): List<COSDictionary> {
        val fields = (doc.documentCatalog.cosObject.getDictionaryObject(COSName.ACRO_FORM) as? COSDictionary)?.getDictionaryObject(COSName.FIELDS) as? COSArray ?: return emptyList()
        return (0 until fields.size()).mapNotNull { fields.getObject(it) as? COSDictionary }
    }

    /**
     * A damaged field costs Merge PDF and Reorganize PDF nothing of the other PDFs or pages: a PDF
     * whose form asks viewers to draw its fields (NeedAppearances) and holds a field whose rectangle
     * is a number and one whose list of kids is a number joins a PDF with a form of its own, whichever
     * comes first, where PDFBox failed for the whole PDF, and, as the main PDF in Reorganize, keeps
     * the field it can't read in its form.
     */
    @Test fun aDamagedFieldCostsMergeAndReorganizeNothingOfTheOtherPdfs() {
        val damagedFile = withDamagedAnnotations(formPdf(made("damaged_join.pdf"), name = "FIELDSECRET"))
        PDDocument.load(damagedFile).use { doc ->
            (doc.documentCatalog.cosObject.getDictionaryObject(COSName.ACRO_FORM) as COSDictionary).setBoolean(COSName.NEED_APPEARANCES, true)
            doc.save(damagedFile)
        }
        val damaged = import(damagedFile)
        val clean = import(formPdf(made("clean_join.pdf")))
        for (damagedFirst in listOf(true, false)) {
            val joined = save(engine.merge(if (damagedFirst) listOf(damaged, clean) else listOf(clean, damaged), null, "joined").file, "damaged_joined_$damagedFirst.pdf")
            PDDocument.load(joined).use { doc ->
                assertEquals(2, doc.numberOfPages)
                assertTrue("The other PDF's form is in the joined one", listedFields(doc).any { (it.getDictionaryObject(COSName.V) as? COSString)?.string == "Jane Doe" })
            }
        }
        val reorganized = save(engine.reorganize(damaged, listOf(clean), listOf(PdfPageRef(clean.id, 0), PdfPageRef(damaged.id, 0)), "damaged_reorganized").file, "damaged_reorganized.pdf")
        PDDocument.load(reorganized).use { doc ->
            assertEquals(2, doc.numberOfPages)
            val names = listedFields(doc).mapNotNull { it.getString(COSName.T) }
            assertTrue("The main PDF keeps the field PDFBox can't read: $names", "extra" in names && "name" in names)
        }
    }

    /** Changes the field [field] of [file]'s form, and has the form ask viewers to draw its fields where [needAppearances]. */
    private fun withFieldChanged(file: File, field: String, needAppearances: Boolean = false, change: (COSDictionary) -> Unit): File = file.also {
        PDDocument.load(file).use { doc ->
            val form = doc.documentCatalog.cosObject.getDictionaryObject(COSName.ACRO_FORM) as COSDictionary
            if (needAppearances) form.setBoolean(COSName.NEED_APPEARANCES, true)
            val fields = form.getDictionaryObject(COSName.FIELDS) as COSArray
            change((0 until fields.size()).map { fields.getObject(it) as COSDictionary }.first { it.getString(COSName.T) == field })
            doc.save(file)
        }
    }

    /**
     * A form that asks viewers to draw its fields and holds a text field whose alignment is a name and a
     * check box whose look entry is empty (PDFBox fails for the whole PDF as it draws them, when it joins the
     * PDF) costs Merge PDF nothing of the other PDF: the fields of both are in the joined PDF, whichever comes first.
     */
    @Test fun aFieldPdfBoxCannotDrawCostsMergeNothingOfTheOtherPdf() {
        val clean = import(formPdf(made("clean_other.pdf")))
        val undrawable = import(
            withFieldChanged(withFieldChanged(formPdf(made("undrawable.pdf"), name = "Ann"), "name", needAppearances = true) { it.setItem(COSName.Q, name("x")) }, "agree") { it.setItem(COSName.AP, COSDictionary()) },
        )
        for (undrawableFirst in listOf(true, false)) {
            val joined = save(engine.merge(if (undrawableFirst) listOf(undrawable, clean) else listOf(clean, undrawable), null, "undrawable_joined").file, "undrawable_joined_$undrawableFirst.pdf")
            PDDocument.load(joined).use { doc ->
                assertEquals(2, doc.numberOfPages)
                val values = listedFields(doc).mapNotNull { (it.getDictionaryObject(COSName.V) as? COSString)?.string }
                assertTrue("The fields of both PDFs are there: $values", "Jane Doe" in values && "Ann" in values)
            }
        }
    }

    /**
     * A field with no name (PDFBox fails on it as it joins a PDF to a form that has it: the first PDF of a
     * merge, the main PDF of a reorganize) costs Merge PDF and Reorganize PDF nothing of the other PDF, and
     * stays in its form.
     */
    @Test fun aFieldWithNoNameCostsMergeAndReorganizeNothingOfTheOtherPdf() {
        val clean = import(formPdf(made("clean_named.pdf")))
        val unnamed = import(withFieldChanged(formPdf(made("unnamed.pdf"), name = "Bob"), "name") { it.removeItem(COSName.T) })
        for (unnamedFirst in listOf(true, false)) {
            val joined = save(engine.merge(if (unnamedFirst) listOf(unnamed, clean) else listOf(clean, unnamed), null, "unnamed_joined").file, "unnamed_joined_$unnamedFirst.pdf")
            PDDocument.load(joined).use { doc ->
                assertEquals(2, doc.numberOfPages)
                val fields = listedFields(doc)
                assertEquals("The six fields of the two PDFs are there", 6, fields.size)
                assertEquals("The field with no name keeps none", 1, fields.count { it.getString(COSName.T) == null })
            }
        }
        val reorganized = save(engine.reorganize(unnamed, listOf(clean), listOf(PdfPageRef(clean.id, 0), PdfPageRef(unnamed.id, 0)), "unnamed_reorganized").file, "unnamed_reorganized.pdf")
        PDDocument.load(reorganized).use { doc ->
            assertEquals(2, doc.numberOfPages)
            assertEquals("The main PDF keeps its field with no name", 1, listedFields(doc).count { it.getString(COSName.T) == null })
        }
    }
}
