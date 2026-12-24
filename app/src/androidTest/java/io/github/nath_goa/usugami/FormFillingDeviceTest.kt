package io.github.nath_goa.usugami

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Point
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.lifecycle.SavedStateHandle
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTerminalField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.text.PDFTextStripper
import io.github.nath_goa.usugami.core.form.ChoiceKind
import io.github.nath_goa.usugami.core.form.FormAnswer
import io.github.nath_goa.usugami.core.form.FormEntry
import io.github.nath_goa.usugami.data.tools.PageMark
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.data.tools.PdfToolsEngine
import io.github.nath_goa.usugami.data.tools.fillForm
import io.github.nath_goa.usugami.data.tools.formDetails
import io.github.nath_goa.usugami.ui.tools.FormState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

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

    private val ticked = FormAnswer.Picked(listOf(0))

    private fun words(text: String) = FormAnswer.Words(text)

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
        assertEquals(words("Jane Doe"), field.original)
        val entry = field.entry as FormEntry.Words
        assertEquals(16, entry.limit)
        assertTrue(entry.multiline)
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
        assertEquals("Accepted", (agree.entry as FormEntry.Choice).options.single().label)
        assertEquals(FormAnswer.NONE, agree.original)
        val saved = engine.fillForm(input, mapOf(
            fields.getValue("name").id to words(""), fields.getValue("city").id to words("Porto"), agree.id to ticked,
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
        val off = engine.fillForm(again, mapOf(agree.id to FormAnswer.NONE), "unchecked")
        PDDocument.load(off.file).use { doc ->
            val box = doc.documentCatalog.getAcroForm(null).getField("agree")
            assertEquals("Off", box.valueAsString)
            assertEquals("Off", box.widgets.single().appearanceState.name)
        }
        assertEquals(words("Jane Doe"), engine.formDetails(input, marks).fields.single { it.label == "name" }.original)
    }

    /** A form that asks viewers to draw it may hold a ticked box with no look: saving must keep the tick. */
    @Test fun aTickedBoxWithNoLookStaysTickedWhenAnotherFieldIsFilled() {
        val input = withForm { doc ->
            val form = doc.documentCatalog.getAcroForm(null)
            form.needAppearances = true
            val box = form.getField("agree") as PDCheckBox
            box.cosObject.setName(COSName.V, "Yes")
            box.widgets.single().cosObject.setName(COSName.AS, "Yes")
            box.widgets.single().cosObject.removeItem(COSName.AP)
        }
        val name = engine.formDetails(input, marks).fields.single { it.label == "name" }
        val saved = engine.fillForm(input, mapOf(name.id to words("Ann")), "ticked")
        PDDocument.load(saved.file).use { doc ->
            val widget = (doc.documentCatalog.getAcroForm(null).getField("agree") as PDCheckBox).widgets.single()
            assertEquals("Yes", widget.appearanceState.name)
            assertTrue(widget.appearance.normalAppearance.subDictionary.containsKey(COSName.getPDFName("Yes")))
        }
    }

    @Test fun aCheckBoxWithExportTextStillUsesTheStateInItsAppearance() {
        val input = withForm { doc ->
            val field = doc.documentCatalog.getAcroForm(null).getField("agree")
            field.cosObject.setItem(COSName.OPT, COSArray().apply { add(COSString("Agreed")) })
            field.cosObject.setName(COSName.V, "Off")
            field.widgets.single().setAppearanceState("Off")
        }
        val field = engine.formDetails(input, marks).fields.single { it.label == "agree" }
        val saved = engine.fillForm(input, mapOf(field.id to ticked), "agreed")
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
        val saved = engine.fillForm(input, mapOf(fields.single { it.label == "name" }.id to words("कविता")), "hindi")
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
        val saved = engine.fillForm(input, mapOf(second.id to words("Second")), "nested")
        val again = engine.formDetails(picked(saved.file), marks)
        assertEquals(listOf(words("NEAR VALUE"), words("Second")), again.fields.sortedBy { it.boxes.single().page }.map { it.original })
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
        draft.edit(name, words("Asha"))
        val restored = FormState(handle)
        assertTrue(restored.hasUnsavedWork)
        restored.begin(first.id)
        restored.loaded(one)
        assertEquals(words("Asha"), restored.changes.value[name.id])
        restored.edit(name, name.original)
        assertFalse(restored.hasUnsavedWork)
        restored.edit(name, words("Asha"))
        restored.begin(second.id)
        restored.loaded(two)
        restored.loaded(one)
        restored.edit(name, words("late edit"))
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
        val entry = field.entry as FormEntry.Words
        assertEquals("A😀B", entry.typed("A😀BC"))
        assertEquals("A B", entry.typed("A\r\nBC"))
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
            val result = runCatching { engine.fillForm(pdf, mapOf(0 to words("changed")), "invalid") }
            assertTrue(result.exceptionOrNull() is IllegalArgumentException)
            assertFalse(engine.outputFile("invalid").exists())
        }
    }

    private fun choices(change: (PDDocument) -> Unit = {}): PdfInput {
        val file = File(dir, "choices.pdf")
        PDDocument.load(choiceFormPdf(File(dir, "choices-start.pdf"))).use { doc ->
            change(doc)
            doc.save(file)
        }
        return picked(file)
    }

    private fun fieldsOf(input: PdfInput) = engine.formDetails(input, marks).fields.associateBy { it.label }

    /** Fills the fields of [input] named in [answers] and saves a copy. */
    private fun fill(input: PdfInput, name: String, vararg answers: Pair<String, FormAnswer>): File {
        val fields = fieldsOf(input)
        return engine.fillForm(input, answers.associate { fields.getValue(it.first).id to it.second }, name).file
    }

    private fun <T> read(file: File, look: (PDAcroForm) -> T): T =
        PDDocument.load(file).use { look(it.documentCatalog.getAcroForm(null)) }

    private fun PDAcroForm.cos(name: String) = getField(name).cosObject

    private fun PDAcroForm.states(name: String) = (getField(name) as PDTerminalField).widgets.map { it.appearanceState.name }

    private fun COSDictionary.strings(key: COSName): List<String>? =
        (getDictionaryObject(key) as? COSArray)?.let { array -> (0 until array.size()).map { (array.getObject(it) as COSString).string } }

    private fun COSDictionary.places(): List<Int>? =
        (getDictionaryObject(COSName.I) as? COSArray)?.let { array -> (0 until array.size()).map { (array.getObject(it) as COSNumber).intValue() } }

    /** [file] flattened, and its page at one pixel a point. */
    private fun flattened(file: File, name: String): Pair<File, Bitmap> {
        val result = engine.flatten(picked(file), name)
        assertEquals(0, result.keptFields)
        val bitmap = ParcelFileDescriptor.open(result.file.file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                renderer.openPage(0).use { page ->
                    Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888).also {
                        it.eraseColor(Color.WHITE)
                        page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        }
        return result.file.file to bitmap
    }

    private fun text(file: File): String = PDDocument.load(file).use { PDFTextStripper().getText(it) }

    /** Where the pixels that [match] are, inside the rectangle of the PDF's points. */
    private fun Bitmap.places(x: Int, y: Int, width: Int, height: Int, match: (Int) -> Boolean): List<Point> =
        (x until x + width).flatMap { column ->
            (this.height - y - height until this.height - y).mapNotNull { row ->
                if (match(getPixel(column, row))) Point(column, row) else null
            }
        }

    private fun dark(pixel: Int) = Color.red(pixel) < 100 && Color.green(pixel) < 100 && Color.blue(pixel) < 100

    /** The colour behind a picked row, 153 193 215. */
    private fun highlight(pixel: Int) =
        abs(Color.red(pixel) - 153) < 8 && abs(Color.green(pixel) - 193) < 8 && abs(Color.blue(pixel) - 215) < 8

    private fun Bitmap.buttonInk(i: Int) = places(72 + 48 * i, 700, 20, 20, ::dark).size

    @Test fun radioAnswersSurviveSavingAndFlattening() {
        for (option in 0..2) {
            val input = choices()
            val plan = fieldsOf(input).getValue("plan")
            assertEquals(listOf("1", "2", "3"), (plan.entry as FormEntry.Choice).options.map { it.label })
            val saved = fill(input, "radio$option", "plan" to FormAnswer.Picked(listOf(option)))
            read(saved) { form ->
                assertEquals("$option", form.cos("plan").getNameAsString(COSName.V))
                assertEquals((0..2).map { if (it == option) "$it" else "Off" }, form.states("plan"))
            }
            assertEquals(FormAnswer.Picked(listOf(option)), fieldsOf(picked(saved)).getValue("plan").original)
            val (_, bitmap) = flattened(saved, "radio-flat$option")
            for (i in 0..2) {
                if (i == option) assertTrue("Button $i is marked", bitmap.buttonInk(i) > 50)
                else assertEquals("Button $i is empty", 0, bitmap.buttonInk(i))
            }
            bitmap.recycle()
        }
    }

    @Test fun aCheckBoxWithSeveralStatesPicksOne() {
        val input = choices()
        val size = fieldsOf(input).getValue("size")
        val entry = size.entry as FormEntry.Choice
        assertEquals(ChoiceKind.CHECK, entry.kind)
        assertEquals(listOf("S", "L"), entry.options.map { it.label })
        assertTrue(entry.optional)
        assertEquals(FormAnswer.NONE, size.original)
        val saved = fill(input, "large", "size" to FormAnswer.Picked(listOf(1)))
        read(saved) {
            assertEquals("L", it.cos("size").getNameAsString(COSName.V))
            assertEquals(listOf("Off", "L"), it.states("size"))
        }
        val cleared = fill(picked(saved), "no-size", "size" to FormAnswer.NONE)
        read(cleared) {
            assertEquals("Off", it.cos("size").getNameAsString(COSName.V))
            assertEquals(listOf("Off", "Off"), it.states("size"))
        }
    }

    @Test fun noLookIsAddedForOff() {
        val saved = fill(choices(), "looks", "plan" to FormAnswer.Picked(listOf(1)), "size" to FormAnswer.Picked(listOf(0)))
        read(saved) { form ->
            for ((name, states) in listOf("plan" to listOf("0", "1", "2"), "size" to listOf("S", "L"))) {
                val looks = (form.getField(name) as PDTerminalField).widgets.map {
                    (it.appearance.normalAppearance.cosObject as COSDictionary).keySet().map(COSName::getName)
                }
                assertEquals(states.map(::listOf), looks)
            }
        }
    }

    @Test fun aDropDownKeepsTheCodeAndShowsTheName() {
        val input = choices()
        val country = fieldsOf(input).getValue("country")
        assertEquals(listOf("Portugal", "Spain", "Switzerland", "Schweiz"), (country.entry as FormEntry.Choice).options.map { it.label })
        assertEquals(FormAnswer.Picked(listOf(0)), country.original)
        // The second of the two names that share a code.
        val saved = fill(input, "country", "country" to FormAnswer.Picked(listOf(3)))
        read(saved) {
            assertEquals("ch", it.cos("country").getString(COSName.V))
            assertEquals(listOf(3), it.cos("country").places())
        }
        assertEquals(FormAnswer.Picked(listOf(3)), fieldsOf(picked(saved)).getValue("country").original)
        val (flat, bitmap) = flattened(saved, "country-flat")
        bitmap.recycle()
        val content = text(flat)
        assertTrue(content, content.contains("Schweiz") && !content.contains("Switzerland") && !content.contains("Portugal"))
    }

    @Test fun typedAndHindiWordsInAnEditableDropDown() {
        val input = choices()
        val entry = fieldsOf(input).getValue("city").entry as FormEntry.Choice
        assertEquals(FormAnswer.Picked(listOf(1)), entry.typed("Porto"))
        assertEquals(words("Madrid"), entry.typed("Madrid"))
        for ((i, typed) in listOf("Madrid", "दिल्ली").withIndex()) {
            val saved = fill(choices(), "typed$i", "city" to words(typed))
            read(saved) {
                assertEquals(typed, it.cos("city").getString(COSName.V))
                assertNull(it.cos("city").places())
            }
            assertEquals(words(typed), fieldsOf(picked(saved)).getValue("city").original)
            val (flat, bitmap) = flattened(saved, "typed-flat$i")
            assertTrue("$typed is drawn", bitmap.places(75, 573, 194, 18, ::dark).size > 20)
            bitmap.recycle()
            if (i == 0) assertTrue(text(flat).contains(typed))
        }
    }

    @Test fun aListKeepsSeveralAnswers() {
        val input = choices()
        val days = fieldsOf(input).getValue("days")
        assertTrue((days.entry as FormEntry.Choice).many)
        assertEquals(FormAnswer.NONE, days.original)
        val saved = fill(input, "days", "days" to FormAnswer.Picked(listOf(1, 5)))
        read(saved) {
            assertEquals(listOf("Tuesday", "Saturday"), it.cos("days").strings(COSName.V))
            assertEquals(listOf(1, 5), it.cos("days").places())
        }
        // Flattening clears the folder the copy was saved in, so it is taken in first.
        val again = picked(saved)
        val (flat, bitmap) = flattened(saved, "days-flat")
        assertTrue("Tuesday's row is highlighted", bitmap.places(72, 490, 200, 64, ::highlight).size > 1000)
        bitmap.recycle()
        val content = text(flat)
        assertTrue(content, content.contains("Monday") && content.contains("Tuesday") && content.contains("Wednesday"))

        // Picks further down scroll the list to them.
        val last = fill(again, "last", "days" to FormAnswer.Picked(listOf(8, 9)))
        read(last) {
            assertEquals(listOf("Weekend", "Never"), it.cos("days").strings(COSName.V))
            assertEquals(listOf(8, 9), it.cos("days").places())
            assertTrue(it.cos("days").getInt(COSName.TI) in 1..8)
        }
        val kept = picked(last)
        val (scrolled, shown) = flattened(last, "last-flat")
        assertTrue(shown.places(72, 490, 200, 64, ::highlight).size > 2000)
        shown.recycle()
        assertTrue(text(scrolled), text(scrolled).contains("Weekend"))

        val cleared = fill(kept, "none", "days" to FormAnswer.NONE)
        read(cleared) {
            assertFalse(it.cos("days").containsKey(COSName.V))
            assertFalse(it.cos("days").containsKey(COSName.I))
        }
    }

    @Test fun aListOnATurnedWidgetIsUpright() {
        val input = choices { doc ->
            val widget = (doc.documentCatalog.getAcroForm(null).getField("days") as PDTerminalField).widgets.single()
            widget.rectangle = PDRectangle(350f, 300f, 64f, 200f)
            (widget.cosObject.getDictionaryObject(COSName.MK) as COSDictionary).setInt(COSName.R, 90)
        }
        val saved = fill(input, "turned", "days" to FormAnswer.Picked(listOf(0)))
        read(saved) {
            val box = (it.getField("days") as PDTerminalField).widgets.single().appearance.normalAppearance.appearanceStream.bBox
            assertEquals(200f, box.width, 0.01f)
            assertEquals(64f, box.height, 0.01f)
        }
        val (_, bitmap) = flattened(saved, "turned-flat")
        // A quarter turn anticlockwise: the first row runs up the left side.
        val row = bitmap.places(350, 300, 64, 200, ::highlight)
        bitmap.recycle()
        assertTrue("The first row is highlighted", row.size > 1000)
        assertTrue(row.maxOf { it.y } - row.minOf { it.y } > 150)
        assertTrue(row.maxOf { it.x } < 382)
    }

    @Test fun countsTheFieldsItCantFill() {
        val details = engine.formDetails(choices(), marks)
        assertEquals(listOf("plan", "size", "country", "city", "days"), details.fields.map { it.label })
        // The read-only field, the push button and the signature; the hidden field isn't shown at all.
        assertEquals(3, details.leftOut)
    }

    @Test fun anInheritedRadioFlagIsHonoured() {
        val input = choices { doc ->
            val form = doc.documentCatalog.getAcroForm(null)
            val fields = form.cosObject.getDictionaryObject(COSName.FIELDS) as COSArray
            val plan = fields.getObject(0) as COSDictionary
            val parent = COSDictionary().apply {
                setString(COSName.T, "group")
                setInt(COSName.FF, plan.getInt(COSName.FF))
                setItem(COSName.KIDS, COSArray().apply { add(plan) })
            }
            plan.removeItem(COSName.FF)
            plan.setItem(COSName.PARENT, parent)
            fields.set(0, parent)
        }
        val entry = fieldsOf(input).getValue("plan").entry as FormEntry.Choice
        assertEquals(ChoiceKind.RADIO, entry.kind)
        assertEquals(3, entry.options.size)
        val saved = fill(input, "inherited", "plan" to FormAnswer.Picked(listOf(2)))
        PDDocument.load(saved).use { doc ->
            val parent = (doc.documentCatalog.getAcroForm(null).cosObject.getDictionaryObject(COSName.FIELDS) as COSArray)
                .getObject(0) as COSDictionary
            val plan = (parent.getDictionaryObject(COSName.KIDS) as COSArray).getObject(0) as COSDictionary
            assertEquals("2", plan.getNameAsString(COSName.V))
            val kids = plan.getDictionaryObject(COSName.KIDS) as COSArray
            assertEquals(listOf("Off", "Off", "2"), (0..2).map { (kids.getObject(it) as COSDictionary).getNameAsString(COSName.AS) })
        }
    }

    @Test fun aBlankedFieldKeepsItsBorder() {
        val saved = fill(choices(), "blank", "city" to FormAnswer.NONE)
        read(saved) { assertFalse(it.cos("city").containsKey(COSName.V)) }
        val (_, bitmap) = flattened(saved, "blank-flat")
        // The point-wide line falls across two rows of pixels, neither of them quite black: the page is
        // 841.89 points high and the bitmap 841 pixels. The background behind it is nowhere near.
        assertTrue("The border", bitmap.places(72, 569, 200, 3) { Color.red(it) < 128 && Color.green(it) < 128 }.size > 150)
        assertEquals("Nothing is written", 0, bitmap.places(75, 573, 194, 18, ::dark).size)
        val inside = bitmap.getPixel(172, bitmap.height - 582)
        assertTrue("The pale yellow background", Color.red(inside) > 240 && Color.blue(inside) in 180..230)
        bitmap.recycle()
    }
}
