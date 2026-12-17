package io.github.nath_goa.usugami

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.lifecycle.SavedStateHandle
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.text.PDFTextStripper
import io.github.nath_goa.usugami.data.tools.PageMark
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.data.tools.PdfToolsEngine
import io.github.nath_goa.usugami.data.tools.fillForm
import io.github.nath_goa.usugami.data.tools.formDetails
import io.github.nath_goa.usugami.ui.tools.FormState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FormFillingDeviceTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val engine = PdfToolsEngine(app)
    private val marks = PageMark(app)
    private val dir = File(app.cacheDir, "test-filling").apply { mkdirs() }
    private val inputs = ArrayList<PdfInput>()

    @After fun tearDown() {
        inputs.forEach(engine::delete)
        engine.clearOutput()
        dir.deleteRecursively()
    }

    private fun picked(file: File) = engine.import(Uri.fromFile(file), 8301L + inputs.size).also { inputs += it }

    private fun withForm(change: (PDDocument) -> Unit): PdfInput {
        val file = File(dir, "test.pdf")
        PDDocument.load(formPdf(File(dir, "start.pdf"))).use { doc ->
            change(doc)
            doc.save(file)
        }
        return picked(file)
    }

    @Test fun aTurnedCroppedPageAndAFieldWithNoPagePointer() {
        val input = withForm { doc ->
            val page = doc.getPage(0)
            page.cropBox = PDRectangle(50f, 100f, 400f, 600f)
            page.rotation = 90
            val field = doc.documentCatalog.getAcroForm(null).getField("name") as PDTextField
            field.cosObject.removeItem(COSName.P)
            field.alternateFieldName = "Full name"
            field.maxLen = 16
            field.isMultiline = true
        }
        val fields = engine.formDetails(input, marks).fields
        val field = fields.single { it.label == "Full name" }
        assertEquals("Jane Doe", field.original)
        assertEquals(16, field.limit)
        assertTrue(field.multiline)
        val box = field.boxes.single()
        assertEquals(0, box.page)
        assertEquals(500f / 600, box.left, 0.001f)
        assertEquals(22f / 400, box.top, 0.001f)
        assertEquals(524f / 600, box.right, 0.001f)
        assertEquals(272f / 400, box.bottom, 0.001f)
    }

    @Test fun savesActualValuesIncludingClearingAndCustomCheckStates() {
        val input = withForm { doc ->
            val box = doc.documentCatalog.getAcroForm(null).getField("agree") as PDCheckBox
            val widget = box.widgets.single()
            val states = widget.appearance.normalAppearance.cosObject as COSDictionary
            states.setItem("Accepted", states.getItem("Yes"))
            states.removeItem(COSName.getPDFName("Yes"))
            widget.setAppearanceState("Off")
            box.cosObject.setName(COSName.V, "Off")
        }
        val fields = engine.formDetails(input, marks).fields.associateBy { it.label }
        val agree = fields.getValue("agree")
        assertEquals("Accepted", agree.on)
        assertEquals("", agree.original)
        val saved = engine.fillForm(input, mapOf(
            fields.getValue("name").id to "", fields.getValue("city").id to "Porto", agree.id to agree.on!!,
        ), "complete")
        PDDocument.load(saved.file).use { doc ->
            val form = doc.documentCatalog.getAcroForm(null)
            assertEquals("", form.getField("name").valueAsString)
            assertEquals("Porto", form.getField("city").valueAsString)
            val box = form.getField("agree")
            assertEquals("Accepted", box.valueAsString)
            assertEquals("Accepted", box.widgets.single().appearanceState.name)
            assertTrue(PDFTextStripper().getText(doc).contains("FORM PAGE"))
            assertTrue(doc.getPage(0).annotations.any { it.subtype == "Link" })
        }
        val again = picked(saved.file)
        val off = engine.fillForm(again, mapOf(agree.id to ""), "unchecked")
        PDDocument.load(off.file).use { doc ->
            val box = doc.documentCatalog.getAcroForm(null).getField("agree")
            assertEquals("Off", box.valueAsString)
            assertEquals("Off", box.widgets.single().appearanceState.name)
        }
        assertEquals("Jane Doe", engine.formDetails(input, marks).fields.single { it.label == "name" }.original)
    }

    @Test fun aCheckBoxWithExportTextStillUsesTheStateInItsAppearance() {
        val input = withForm { doc ->
            val field = doc.documentCatalog.getAcroForm(null).getField("agree")
            field.cosObject.setItem(COSName.OPT, COSArray().apply { add(COSString("Agreed")) })
            field.cosObject.setName(COSName.V, "Off")
            field.widgets.single().setAppearanceState("Off")
        }
        val field = engine.formDetails(input, marks).fields.single { it.label == "agree" }
        val saved = engine.fillForm(input, mapOf(field.id to field.on!!), "agreed")
        PDDocument.load(saved.file).use { doc ->
            val box = doc.documentCatalog.getAcroForm(null).getField("agree")
            assertEquals("Yes", box.cosObject.getNameAsString(COSName.V))
            assertEquals("Yes", box.widgets.single().appearanceState.name)
            assertEquals("Agreed", (box.cosObject.getDictionaryObject(COSName.OPT) as COSArray).getString(0))
        }
    }

    @Test fun inheritedReadOnlyAndPasswordFlagsAreRespected() {
        val file = File(dir, "protected.pdf")
        PDDocument.load(nestedFormPdf(File(dir, "nested.pdf"))).use { doc ->
            val kids = doc.documentCatalog.getAcroForm(null).fields.single().cosObject.getDictionaryObject(COSName.KIDS) as COSArray
            (kids.getObject(0) as COSDictionary).setInt(COSName.FF, 1)
            (kids.getObject(1) as COSDictionary).setInt(COSName.FF, 1 shl 13)
            doc.save(file)
        }
        assertTrue(engine.formDetails(picked(file), marks).fields.isEmpty())
    }

    @Test fun hindiInALatinFormStillShowsAfterFlattening() {
        val input = picked(unencodableFormPdf(File(dir, "latin.pdf"), unplacedField = true))
        val fields = engine.formDetails(input, marks).fields
        val saved = engine.fillForm(input, mapOf(fields.single { it.label == "name" }.id to "कविता"), "hindi")
        PDDocument.load(saved.file).use { doc ->
            val form = doc.documentCatalog.getAcroForm(null)
            assertFalse(form.needAppearances)
            assertEquals("कविता", form.getField("name").valueAsString)
            assertEquals("₹ 5,000", form.getField("amount").valueAsString)
        }
        val flat = engine.flatten(picked(saved.file), "flat")
        assertEquals(0, flat.keptFields)
        PDDocument.load(flat.file.file).use { doc ->
            val text = PDFTextStripper().getText(doc)
            assertFalse(text.contains("OLD AMOUNT"))
            assertTrue(text.contains("Lisbon"))
        }
        ParcelFileDescriptor.open(flat.file.file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                renderer.openPage(0).use { page ->
                    val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    for (y in listOf(600, 560)) {
                        val ink = (y until y + 24).sumOf { row ->
                            (72..321).count { x -> Color.red(bitmap.getPixel(x, page.height - row)) < 150 }
                        }
                        assertTrue("Empty field at $y", ink > 20)
                    }
                    bitmap.recycle()
                }
            }
        }
    }

    @Test fun editingTheSecondPageOfANestedFormLeavesTheFirstAlone() {
        val input = picked(nestedFormPdf(File(dir, "nested.pdf")))
        val second = engine.formDetails(input, marks).fields.single { it.boxes.single().page == 1 }
        val saved = engine.fillForm(input, mapOf(second.id to "Second"), "nested")
        val again = engine.formDetails(picked(saved.file), marks)
        assertEquals(listOf("NEAR VALUE", "Second"), again.fields.sortedBy { it.boxes.single().page }.map { it.original })
    }

    @Test fun aDraftSurvivesRecreationButNeverMovesToAnotherForm() {
        val first = picked(formPdf(File(dir, "first.pdf")))
        val second = picked(formPdf(File(dir, "second.pdf"), "John"))
        val one = engine.formDetails(first, marks)
        val two = engine.formDetails(second, marks)
        val name = one.fields.single { it.label == "name" }
        val handle = SavedStateHandle()
        val draft = FormState(handle)
        draft.begin(first.id)
        draft.loaded(one)
        draft.edit(name, "Asha")
        val restored = FormState(handle)
        assertTrue(restored.hasUnsavedWork)
        restored.begin(first.id)
        restored.loaded(one)
        assertEquals("Asha", restored.changes.value[name.id])
        restored.edit(name, name.original)
        assertFalse(restored.hasUnsavedWork)
        restored.edit(name, "Asha")
        restored.begin(second.id)
        restored.loaded(two)
        restored.loaded(one)
        restored.edit(name, "late edit")
        assertEquals(second.id, restored.details.value?.inputId)
        assertFalse(restored.hasUnsavedWork)
        assertFalse(FormState(handle).hasUnsavedWork)
    }

    @Test fun maxLengthCountsCharactersWithoutSplittingASurrogatePair() {
        val input = withForm { doc ->
            val field = doc.documentCatalog.getAcroForm(null).getField("name") as PDTextField
            field.maxLen = 3
        }
        val field = engine.formDetails(input, marks).fields.single { it.label == "name" }
        assertEquals("A😀B", field.typed("A😀BC"))
        assertEquals("A B", field.typed("A\r\nBC"))
    }


    @Test fun xfaAndPrivateOrLockedFieldsCannotBeChanged() {
        val mixed = picked(formPdf(File(dir, "mixed.pdf"), xfa = true))
        val xfa = engine.formDetails(mixed, marks)
        assertTrue(xfa.xfa)
        assertTrue(xfa.fields.isEmpty())
        val input = withForm { doc ->
            val form = doc.documentCatalog.getAcroForm(null)
            (form.getField("name") as PDTextField).isPassword = true
            form.getField("city").isReadOnly = true
            form.getField("agree").widgets.single().isHidden = true
        }
        assertTrue(engine.formDetails(input, marks).fields.isEmpty())
        for (pdf in listOf(input, mixed)) {
            val result = runCatching { engine.fillForm(pdf, mapOf(0 to "changed"), "invalid") }
            assertTrue(result.exceptionOrNull() is IllegalArgumentException)
            assertFalse(engine.outputFile("invalid").exists())
        }
    }
}
