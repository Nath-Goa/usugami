package io.github.nath_goa.usugami

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import io.github.nath_goa.usugami.core.page.RedactBox
import io.github.nath_goa.usugami.core.page.Redaction
import io.github.nath_goa.usugami.ui.PdfToolsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Find ID numbers through the view model: which numbers get a box and are looked for by Redact, and
 * which don't. Every number here is made up.
 */
class IdNumbersDeviceTest : SharedFilesTest() {
    /** A PDF with a page for each of [pages], whose lines are well apart, and a form field on no page for each of [fields]. */
    private fun pdf(name: String, vararg pages: List<String>, fields: List<String> = emptyList()): Uri {
        PDFBoxResourceLoader.init(app)
        val file = File(picked.apply { mkdirs() }, name)
        PDDocument().use { doc ->
            for (lines in pages) {
                val page = PDPage(PDRectangle.A4).also(doc::addPage)
                lines.forEachIndexed { i, line -> writeText(doc, page, line, y = 700f - 40f * i) }
            }
            if (fields.isNotEmpty()) {
                val form = PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }
                fields.forEachIndexed { i, value ->
                    form.fields.add(PDTextField(form).apply {
                        partialName = "field$i"
                        cosObject.setString(COSName.V, value)
                    })
                }
            }
            doc.save(file)
        }
        return providerUri(file)
    }

    private fun add(vm: PdfToolsViewModel, uri: Uri) {
        onMain { vm.addPdfs(listOf(uri), replace = true) }
        waitUntil("the PDF to be added") { !vm.importing.value && vm.inputs.value.isNotEmpty() }
    }

    private fun search(vm: PdfToolsViewModel) {
        onMain { vm.findIdNumbers() }
        waitUntil("the list") { !vm.finding.value && vm.idSearch.value != null }
    }

    /** The numbers in the list, a ticked one with a + before it. */
    private fun list(vm: PdfToolsViewModel): List<String> = onMain {
        vm.idSearch.value!!.finds.mapIndexed { i, find -> (if (i in vm.idTicked.value) "+" else "") + find.value }
    }

    private fun tick(vm: PdfToolsViewModel, value: String) = onMain { vm.tickIdNumber(vm.idSearch.value!!.finds.indexOfFirst { it.value == value }) }

    /** The boxes of [value] in the open list. */
    private fun boxesOf(vm: PdfToolsViewModel, value: String): List<RedactBox> = onMain { vm.idSearch.value!!.finds.single { it.value == value }.places.flatten() }

    /** What Redact is told to look for, as the saved state keeps it. */
    private fun lookedFor(handle: SavedStateHandle): List<String> = onMain { handle.get<ArrayList<String>>("redact_searched").orEmpty() }

    @Test fun onlyTheTickedNumbersAreBoxedAndLookedFor() {
        val handle = SavedStateHandle()
        val vm = tools(handle)
        add(vm, pdf(
            "numbers.pdf",
            listOf("Aadhaar: 2345 6789 0124", "Order 9123456780"), listOf("PAN: ZZZPZ1234Z"),
            fields = listOf("2345-6789-0124", "ZZZPZ1234Z", "9123456780"),
        ))
        search(vm)
        assertEquals("The sure ones ticked", listOf("+234567890124", "+ZZZPZ1234Z", "9123456780"), list(vm))
        assertTrue("Nothing boxed before the user says so", onMain { vm.redactBoxes.value }.isEmpty())
        tick(vm, "ZZZPZ1234Z")
        tick(vm, "9123456780")
        val expected = boxesOf(vm, "234567890124") + boxesOf(vm, "9123456780")
        onMain { vm.boxIdNumbers() }

        assertNull("The list closes", onMain { vm.idSearch.value })
        assertEquals(expected.toSet(), onMain { vm.redactBoxes.value }.toSet())
        assertEquals("None on the page of the PAN", setOf(0), onMain { vm.redactBoxes.value }.map { it.page }.toSet())
        assertEquals(setOf("2345 6789 0124", "2345-6789-0124", "234567890124", "9123456780"), lookedFor(handle).toSet())

        // The PDF saved: the fields on no page that hold the ticked numbers go. The one with the PAN
        // stays, emptied as every field on no page is.
        onMain { vm.runRedact("redacted") }
        waitUntil("the PDF to be redacted") { !vm.processing.value && vm.result.value != null }
        PDDocument.load(onMain { vm.result.value!!.single().file }).use { doc ->
            assertEquals(listOf("field1"), doc.documentCatalog.acroForm?.fields.orEmpty().map { it.partialName })
        }
    }

    @Test fun aClosedListAddsNothingAndTheNextOneHasItsOwnTicks() {
        val handle = SavedStateHandle()
        val vm = tools(handle)
        add(vm, pdf("first.pdf", listOf("Aadhaar: 2345 6789 0124", "PAN: ZZZPZ1234Z", "Order 9123456780")))
        search(vm)
        tick(vm, "234567890124")
        tick(vm, "9123456780")
        assertEquals(listOf("234567890124", "+ZZZPZ1234Z", "+9123456780"), list(vm))
        onMain {
            vm.closeIdNumbers()
            // A late press of Add boxes finds no list.
            vm.boxIdNumbers()
        }
        assertTrue(onMain { vm.redactBoxes.value }.isEmpty())
        assertTrue(lookedFor(handle).isEmpty())

        search(vm)
        assertEquals("The same PDF again", listOf("+234567890124", "+ZZZPZ1234Z", "9123456780"), list(vm))
        tick(vm, "234567890124")

        // Android stops Usugami with the list open, and another PDF is searched after it.
        val again = tools(handle)
        assertNull(onMain { again.idSearch.value })
        add(again, pdf("second.pdf", listOf("Mobile: +91 98765 43210", "Order 9123456780")))
        search(again)
        assertEquals("Another PDF", listOf("+9876543210", "9123456780"), list(again))
        assertTrue(onMain { again.redactBoxes.value }.isEmpty())
    }

    @Test fun tooManyBoxesAddNoneAndSaySo() {
        val handle = SavedStateHandle()
        add(tools(handle), pdf("full.pdf", listOf("Aadhaar: 2345 6789 0124", "PAN: ZZZPZ1234Z")))
        // Room for one more box, and two numbers.
        val drawn = List(Redaction.MAX_BOXES - 1) { i -> RedactBox(0, (i % 100) / 200f, 0.5f + i / 100 / 100f, (i % 100) / 200f + 0.004f, 0.505f + i / 100 / 100f) }
        onMain { handle["redact_boxes"] = Redaction.pack(drawn) }
        val vm = tools(handle)
        assertEquals(drawn.size, onMain { vm.redactBoxes.value.size })
        search(vm)
        onMain { vm.boxIdNumbers() }
        assertEquals(strings.getString(R.string.id_too_many, Redaction.MAX_BOXES), next(vm.messages))
        assertEquals("Neither number, not even in part", drawn, onMain { vm.redactBoxes.value })
        assertTrue("Nor is it looked for", lookedFor(handle).isEmpty())

        search(vm)
        tick(vm, "ZZZPZ1234Z")
        val fits = boxesOf(vm, "234567890124")
        onMain { vm.boxIdNumbers() }
        assertEquals("One fewer ticked fits", drawn + fits, onMain { vm.redactBoxes.value })
        assertEquals(setOf("2345 6789 0124", "234567890124"), lookedFor(handle).toSet())
    }
}
