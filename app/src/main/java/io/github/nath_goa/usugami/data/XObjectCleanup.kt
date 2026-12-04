package io.github.nath_goa.usugami.data

import com.tom_roush.pdfbox.contentstream.PDFStreamEngine
import com.tom_roush.pdfbox.contentstream.operator.DrawObject
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.state.Concatenate
import com.tom_roush.pdfbox.contentstream.operator.state.Restore
import com.tom_roush.pdfbox.contentstream.operator.state.Save
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDTransparencyGroup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.util.Matrix
import io.github.nath_goa.usugami.core.Areas
import io.github.nath_goa.usugami.core.ContentTokens
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.BitSet
import java.util.Collections
import java.util.IdentityHashMap
import java.util.zip.CRC32
import kotlin.math.max
import kotlin.math.min

/**
 * Images and forms (XObjects), patterns and soft masks that only pages which have gone drew. Pages
 * often share one list of resources (many PDF makers put every image in it), so such an image would
 * otherwise stay in the file through the pages that are left. Used when pages are redacted, deleted
 * or left out, and for what a part of a split keeps of the lists its pages share (see [namedBy]).
 */
internal object XObjectCleanup {
    /**
     * Finds the images and forms a page's content draws, those inside forms included, and the
     * patterns it paints with and the soft masks of the graphics states it sets, with all they hold:
     * those draw content of their own, text too. For what pages that go drew: all a pattern or soft
     * mask holds counts, the more to empty if no page that stays names it (see [usedBy]).
     */
    private class DrawnXObjects(private val drawn: MutableSet<COSBase>) : PDFStreamEngine() {
        /** The patterns and graphics states already followed: a page may set the same one thousands of times. */
        private val followed = identitySet<COSBase>()

        init {
            addOperator(DrawObject())
        }

        override fun processOperator(operator: Operator, operands: List<COSBase>) {
            when (operator.name) {
                "Do" -> drawnXObject(operands)?.let { drawn += it }
                // A pattern is named last, after any colour it is painted in.
                // By sc or SC too, as viewers take a name there the same way.
                "scn", "SCN", "sc", "SC" -> follow(resource(COSName.PATTERN, operands.lastOrNull()))
                "gs" -> follow(resource(COSName.EXT_G_STATE, operands.firstOrNull()))
                // What is drawn after an end PDFBox read past (see [passedOver]) isn't seen: the
                // content counts as unreadable. Not an IOException, which PDFStreamEngine passes
                // over in a form a page draws, going on with the page.
                "BI" -> if (passedOver(operator.imageData)) throw IllegalStateException("Content cut short")
            }
            super.processOperator(operator, operands)
        }

        private fun follow(resource: COSBase?) {
            if (resource != null && followed.add(resource)) collect(resource, drawn)
        }

        /** The resource of the kind [kind] that [name] names, among those the content is drawn with. */
        private fun resource(kind: COSName, name: COSBase?): COSBase? =
            (name as? COSName)?.let { resources?.cosObject?.getCOSDictionary(kind)?.getDictionaryObject(it) }
    }

    /**
     * An image or form [xobject] drawn by a page: [matrix] (a, b, c, d, e, f) takes the space it is
     * drawn in, where it covers [extent] (left, bottom, right, top: the unit square for an image,
     * the bounding box for a form), to the page's own coordinates. [clip] is the area, in those, to
     * which the forms it is drawn inside and the clipping paths set before it cut it (at most: the
     * bounds of each path); null if nothing does.
     */
    class Placement(val xobject: COSBase, val matrix: FloatArray, val extent: FloatArray, val clip: FloatArray?)

    /**
     * An image a page's content draws inline (BI … ID … EI), not a stencil mask: [width] × [height]
     * pixels, its unit square taken to the page's coordinates by [matrix] and cut to [clip] as a
     * [Placement]'s are; [sum], a checksum of its data, which with its size tells the same image
     * drawn again.
     */
    class InlinePlacement(val width: Int, val height: Int, val matrix: FloatArray, val clip: FloatArray?, val sum: Long)

    /**
     * Finds where a page's content draws each image and form, those inside forms included, and each
     * image it draws inline ([inline]); with
     * [annotationsOnly], only where its annotations' appearances do (see [place]).
     */
    private class PlacedXObjects(private val annotationsOnly: Boolean = false) : PDFStreamEngine() {
        val found = ArrayList<Placement>()
        val inline = ArrayList<InlinePlacement>()
        private var inAnnotation = false
        private var clip: FloatArray? = null

        /** [clip] as each q saved it, for its Q; those below [floor] belong to the content a form is drawn in. */
        private val saved = ArrayList<FloatArray?>()
        private var floor = 0

        /** The bounds, in the page's coordinates, of the path being built, and whether it then clips (W, W*). */
        private var path: FloatArray? = null
        private var clips = false

        init {
            addOperator(Save())
            addOperator(Restore())
            addOperator(Concatenate())
            addOperator(DrawObject())
        }

        override fun processOperator(operator: Operator, operands: List<COSBase>) {
            if (annotationsOnly && !inAnnotation) return
            when (operator.name) {
                "Do" -> drawnXObject(operands)?.let { xobject ->
                    val ctm = graphicsState.currentTransformationMatrix
                    when (xobject.getCOSName(COSName.SUBTYPE)) {
                        COSName.IMAGE -> found += Placement(xobject, ctm.values(), floatArrayOf(0f, 0f, 1f, 1f), clip)
                        COSName.FORM -> PDFormXObject(xobject).let { form ->
                            form.bBox?.let { box -> found += Placement(xobject, form.matrix.multiply(ctm).values(), box.corners(), clip) }
                        }
                    }
                }
                "BI" -> operator.imageParameters?.let { parameters ->
                    val width = parameters.getInt(COSName.W, COSName.WIDTH, -1)
                    val height = parameters.getInt(COSName.H, COSName.HEIGHT, -1)
                    if (width > 0 && height > 0 && !parameters.getBoolean(COSName.IM, COSName.IMAGE_MASK, false)) {
                        val sum = CRC32().apply { operator.imageData?.let { update(it) } }.value
                        inline += InlinePlacement(width, height, graphicsState.currentTransformationMatrix.values(), clip, sum)
                    }
                }
                "q" -> saved += clip
                "Q" -> if (saved.size > floor) clip = saved.removeAt(saved.size - 1)
                // A picture cropped in Word or PowerPoint is the whole image drawn inside "x y w h re W n".
                "re" -> numbers(operands, 4)?.let { (x, y, w, h) -> extend(x, y); extend(x + w, y); extend(x, y + h); extend(x + w, y + h) }
                "m", "l" -> numbers(operands, 2)?.let { extend(it[0], it[1]) }
                // A curve stays within its points and control points.
                "c", "v", "y" -> numbers(operands, if (operator.name == "c") 6 else 4)?.let { for (i in it.indices step 2) extend(it[i], it[i + 1]) }
                "W", "W*" -> clips = true
                "n", "S", "s", "f", "F", "f*", "B", "B*", "b", "b*" -> {
                    if (clips) path?.let { area -> clip = cut(clip, area) }
                    path = null
                    clips = false
                }
            }
            super.processOperator(operator, operands)
        }

        private fun numbers(operands: List<COSBase>, count: Int): FloatArray? {
            if (operands.size < count) return null
            return FloatArray(count) { (operands[it] as? COSNumber)?.floatValue() ?: return null }
        }

        /** Adds the point ([x], [y]), in the space the content draws in, to [path]'s bounds. */
        private fun extend(x: Float, y: Float) {
            val m = graphicsState.currentTransformationMatrix
            val px = m.scaleX * x + m.shearX * y + m.translateX
            val py = m.shearY * x + m.scaleY * y + m.translateY
            if (!px.isFinite() || !py.isFinite()) return
            path = path?.let { floatArrayOf(min(it[0], px), min(it[1], py), max(it[2], px), max(it[3], py)) } ?: floatArrayOf(px, py, px, py)
        }

        /** [outer] cut to [area]: nothing at all if they don't overlap. */
        private fun cut(outer: FloatArray?, area: FloatArray) = outer?.let { Areas.intersection(it, area) ?: floatArrayOf(0f, 0f, 0f, 0f) } ?: area

        // A form draws only inside its bounding box.
        override fun showForm(form: PDFormXObject) = inside(form) { super.showForm(form) }

        override fun showTransparencyGroup(form: PDTransparencyGroup) = inside(form) { super.showTransparencyGroup(form) }

        private fun inside(form: PDFormXObject, draw: () -> Unit) {
            within(form.bBox?.let { box -> Areas.mapped(form.matrix.multiply(graphicsState.currentTransformationMatrix).values(), box.corners()) }, draw)
        }

        /** Runs [draw] cut to [area] (in the page's coordinates; null for no cut), as a form's content is to its box. */
        private fun within(area: FloatArray?, draw: () -> Unit) {
            val outer = clip
            val outerFloor = floor
            if (area != null) clip = cut(outer, area)
            floor = saved.size
            try {
                draw()
            } finally {
                // What the form saved and didn't restore, and the clip it set, end with it.
                while (saved.size > floor) saved.removeAt(saved.size - 1)
                floor = outerFloor
                clip = outer
                path = null
                clips = false
            }
        }

        /**
         * Where [annotation]'s appearance, as viewers show it in its current state, draws images and
         * forms: PDFBox fits it to the annotation's rectangle and cuts it to that. Only once [processPage]
         * has set the page up.
         */
        fun place(annotation: PDAnnotation): List<Placement> {
            val rectangle = annotation.rectangle ?: return emptyList()
            val start = found.size
            inAnnotation = true
            try {
                within(rectangle.corners()) { showAnnotation(annotation) }
            } finally {
                inAnnotation = false
            }
            return found.subList(start, found.size).toList()
        }

        private fun Matrix.values() = floatArrayOf(scaleX, shearY, shearX, scaleY, translateX, translateY)

        private fun PDRectangle.corners() = floatArrayOf(lowerLeftX, lowerLeftY, upperRightX, upperRightY)
    }

    /**
     * The image or form a Do operator with [operands] draws, from the resources it is drawn with, as
     * it is stored. PDFBox would read a JPEG 2000 image to make one of it, and fails without a
     * decoder for them: such an image would seem not to be drawn, and be dropped or kept wrongly.
     */
    private fun PDFStreamEngine.drawnXObject(operands: List<COSBase>): COSStream? {
        val name = operands.firstOrNull() as? COSName ?: return null
        return resources?.cosObject?.getCOSDictionary(COSName.XOBJECT)?.getDictionaryObject(name) as? COSStream
    }

    /** Where [page]'s content draws each image and form (see [Placement]); null if its content can't be read. */
    fun placements(page: PDPage): List<Placement>? = try {
        PlacedXObjects().apply { processPage(page) }.found
    } catch (_: Exception) {
        null
    }

    /** [placements] of [page], and where it draws each image inline (see [InlinePlacement]); null if its content can't be read. */
    fun placementsAndInline(page: PDPage): Pair<List<Placement>, List<InlinePlacement>>? = try {
        PlacedXObjects().apply { processPage(page) }.let { it.found to it.inline }
    } catch (_: Exception) {
        null
    }

    /**
     * Where the appearances of [page]'s annotations draw any of [xobjects] (see [Placement]), as
     * viewers show them: each in its current state, cut to its annotation's rectangle. What else of
     * [xobjects] an annotation holds goes in [unseen], as kept out of sight: all it holds when it is
     * hidden or not for the screen, what only its other looks (pressed, another state) draw, and
     * all it holds when its appearance can't be read.
     */
    fun annotationPlacements(page: PDPage, xobjects: Set<COSBase>, unseen: MutableSet<COSBase>): List<Placement> {
        val annotations = page.cosObject.getCOSArray(COSName.ANNOTS) ?: return emptyList()
        val placed = ArrayList<Placement>()
        // Set up for the page once, and only for a page with such an annotation.
        var reader: PlacedXObjects? = null
        for (item in annotations) {
            val dictionary = item.resolve() as? COSDictionary ?: continue
            val held = identitySet<COSBase>().also { for (look in appearancesOf(dictionary)) collect(look, it) }
            held.retainAll(xobjects)
            if (held.isEmpty()) continue
            val shown = try {
                val annotation = PDAnnotation.createAnnotation(dictionary)
                if (annotation.isHidden || annotation.isNoView) {
                    emptyList()
                } else {
                    val engine = reader ?: PlacedXObjects(annotationsOnly = true).also { it.processPage(page) }
                    reader = engine
                    engine.place(annotation).filter { it.xobject in xobjects }
                }
            } catch (_: Exception) {
                // The next one is read afresh, not after an appearance cut short.
                reader = null
                emptyList()
            }
            placed += shown
            for (xobject in held) if (shown.none { it.xobject === xobject }) unseen += xobject
        }
        return placed
    }

    /**
     * Whether [page]'s resources list any of [xobjects], also inside forms and the like: if not, it
     * can't draw them, and its content needn't be read. [known] keeps the answer for resources
     * shared by several pages.
     */
    fun mayDraw(page: PDPage, xobjects: Set<COSBase>, known: MutableMap<COSBase, Boolean>): Boolean {
        val resources = page.resources?.cosObject ?: return false
        return known.getOrPut(resources) { identitySet<COSBase>().also { collect(resources, it) }.any { it in xobjects } }
    }

    /**
     * Adds to [into] the images, forms, patterns and soft masks [page] draws (see [DrawnXObjects]),
     * and those the glyphs of its Type 3 fonts and its annotations' looks draw (Chrome and Android
     * write an emoji as a glyph that draws a picture, which the font keeps in its own list): the
     * page is read a second time for those, as a page that stays is (see [readNames]). Call it
     * while the fonts still have their glyphs, before FontCleanup. If the content can't be read
     * with certainty, everything its resources and its looks list counts, so nothing it might have
     * drawn is missed.
     */
    fun drawnBy(page: PDPage, into: MutableSet<COSBase>) {
        val listed = identitySet<COSBase>()
        val found = identitySet<COSBase>()
        try {
            collect(page.resources?.cosObject, listed)
            for (look in pageLooks(page)) collect(look, listed)
            DrawnXObjects(found).processPage(page)
            val reader = readNames(page) ?: throw IOException("Content not read with certainty")
            // Only what counts as a picture here: the reader notes the glyphs and the looks themselves too.
            for (item in reader.drawn) if (item in listed) found += item
            into += found
        } catch (_: Exception) {
            into += listed
        }
    }

    /**
     * Empties, in place, each of [drawn] that none of [users] (the pages that stay) nor a font of
     * the form's default resources might still draw. Only for objects that belong to [doc] alone: a
     * document still open that shares them would lose them too.
     *
     * Of the form's default resources (/DR) a viewer takes the font a field is written in, nothing
     * else: the pictures that list holds aren't drawn through it. LibreOffice gives a PDF with a
     * form control one list for everything, every page's and the form's, so counting all it holds
     * kept every picture of the PDF whole, those only redacted pages showed too. Only what the
     * glyphs of a Type 3 font in that list draw counts (see [formFonts]).
     */
    fun emptyUnused(doc: PDDocument, drawn: Set<COSBase>, users: Iterable<PDPage>, check: () -> Unit) {
        if (drawn.isEmpty()) return
        val used = identitySet<COSBase>()
        // Most pages' resources don't reach any of [drawn], and their content needn't be read; a
        // look of an annotation can reach them through a list of its own, though.
        val reaches = IdentityHashMap<COSBase, Boolean>()
        val reading = KeptReading()
        for (page in users) {
            check()
            if (mayDraw(page, drawn, reaches) || pageLooks(page).any { look -> identitySet<COSBase>().also { collect(look, it) }.any { it in drawn } }) usedBy(page, used, reading)
        }
        formFonts(doc.documentCatalog.cosObject.getCOSDictionary(COSName.ACRO_FORM)?.getDictionaryObject(COSName.DR) as? COSDictionary, used)
        // What an image drawn there needs to look as it does: its soft mask, its mask, its
        // alternates. [drawn] can hold them too, when a page that went couldn't be read.
        for (xobject in used.toList()) {
            if (xobject is COSStream && xobject.getCOSName(COSName.SUBTYPE) == COSName.IMAGE) collect(xobject, used)
        }
        for (xobject in drawn) {
            if (xobject in used) continue
            // A stream is a picture, a form, a pattern or a shading; a dictionary, a shading or a named list of marked content.
            if (xobject is COSStream) empty(xobject) else if (xobject is COSDictionary && (xobject.containsKey(COSName.SHADING_TYPE) || isPropertyList(xobject))) xobject.clear()
        }
    }

    /**
     * Adds to [into] what the glyphs of each Type 3 font in [resources]' list of fonts draw (the
     * form's default resources: a field may be written in such a font). Each glyph is read, with the
     * font's own resources before [resources], so that of a list every page shares only what the
     * glyphs name counts. A font whose glyphs can't be read counts with all it reaches.
     */
    private fun formFonts(resources: COSDictionary?, into: MutableSet<COSBase>) {
        val fonts = resources?.getDictionaryObject(COSName.FONT) as? COSDictionary ?: return
        for (name in fonts.keySet()) {
            val font = fonts.getDictionaryObject(name) as? COSDictionary ?: continue
            if (font.getCOSName(COSName.SUBTYPE) != COSName.TYPE3) continue
            // A reader of its own for each font: one that failed half way mustn't be trusted for the next.
            val reader = NamedResources()
            try {
                reader.font(font, listOf(resources), 1)
                into += reader.drawn
            } catch (_: Exception) {
                collect(font, into)
            }
        }
    }

    /**
     * Adds to [into] every image, form and pattern [page] might draw: every one its content and its
     * annotations' looks name, in each list of resources they are drawn with, and the forms,
     * pattern cells, soft masks and Type 3 glyphs those draw, all of it read (see [namedBy]). Only
     * what is named of a list counts: a pattern, a soft mask, a font or a look whose resources are
     * the list the page shares with others names what it draws, as the page does, and the list's
     * other pictures (those of pages that went) aren't counted for it. The fonts of the looks of a
     * field, or of a comment that says how its text is set (/DA), count whole: a viewer draws such a
     * look again with them (a value typed, a button pressed, /NeedAppearances), whatever it shows
     * now, and FontCleanup keeps them whole for it. Of a Type 3 font there, that is what every glyph
     * of it draws, all of them read: its resources may be the list every page shares, all of which
     * would count otherwise. If the content can't be read with certainty, everything its resources
     * list counts, and all its looks hold. [reading] is shared by the pages of one clean-up, whose
     * [into] is the same for each.
     */
    private fun usedBy(page: PDPage, into: MutableSet<COSBase>, reading: KeptReading) {
        val reader = readNames(page, reading)
        if (reader == null) {
            collect(page.resources?.cosObject, into)
            // Each look by itself: a state of a check box can be named /P, which isn't a link up there.
            for (look in pageLooks(page)) collect(look, into)
            return
        }
        val chain = listOfNotNull(page.resources?.cosObject)
        // Once a glyph can't be read, the reader is no longer trusted for this page (see [KeptReading]).
        var readable = true
        for (item in page.cosObject.getCOSArray(COSName.ANNOTS) ?: COSArray()) {
            val annotation = item.resolve() as? COSDictionary ?: continue
            if (annotation.getCOSName(COSName.SUBTYPE) != COSName.WIDGET && !annotation.containsKey(COSName.DA)) continue
            for (look in looksOf(annotation)) {
                val own = look.getDictionaryObject(COSName.RESOURCES) as? COSDictionary
                val fonts = own?.getDictionaryObject(COSName.FONT) as? COSDictionary ?: continue
                for (name in fonts.keySet()) {
                    val font = fonts.getDictionaryObject(name)
                    if (readable && font is COSDictionary && font.getCOSName(COSName.SUBTYPE) == COSName.TYPE3) {
                        try {
                            reader.font(font, listOf(own) + chain.filter { it !== own }, 1)
                            continue
                        } catch (_: Exception) {
                            readable = false
                            reading.reader = null
                        }
                    }
                    collect(font, into)
                }
            }
        }
        // What a stream read for a page before draws is in [into] already: the reader won't read it again.
        into += reader.drawn
        reader.drawn.clear()
    }

    /**
     * What the pages that stay of one [emptyUnused] are read with: one reader for all of them, so
     * that a form, a pattern cell, a soft mask or a Type 3 glyph drawn with the same lists (pages
     * often share one list, which those name as their own) is read once, not again for each page.
     * After a page that can't be read to its end, the next starts with a new reader: what that page
     * left half read mustn't count as read.
     */
    private class KeptReading {
        var reader: NamedResources? = null
    }

    /** The looks of [page]'s annotations (see [looksOf]). */
    private fun pageLooks(page: PDPage): List<COSStream> =
        page.cosObject.getCOSArray(COSName.ANNOTS)?.flatMap { annotation -> (annotation.resolve() as? COSDictionary)?.let(::looksOf).orEmpty() }.orEmpty()

    /** The streams [annotation] is drawn with: its appearances, in every state (see [appearancesOf]), and a button's icons. */
    private fun looksOf(annotation: COSDictionary): List<COSStream> {
        val icons = annotation.getDictionaryObject(COSName.MK) as? COSDictionary
        return appearancesOf(annotation) + listOf(COSName.I, COSName.RI, COSName.IX).mapNotNull { icons?.getDictionaryObject(it) as? COSStream }
    }

    /** [annotation]'s appearances (normal, rollover, down), each in every state it has. */
    private fun appearancesOf(annotation: COSDictionary): List<COSStream> {
        val appearances = annotation.getDictionaryObject(COSName.AP) as? COSDictionary ?: return emptyList()
        val found = ArrayList<COSStream>()
        for (key in listOf(COSName.N, COSName.R, COSName.D)) {
            when (val value = appearances.getDictionaryObject(key)) {
                is COSStream -> found += value
                is COSDictionary -> for (state in value.keySet()) (value.getDictionaryObject(state) as? COSStream)?.let(found::add)
            }
        }
        return found
    }

    /**
     * Adds to [into] every image, form and (tiling) pattern stream reachable from [start], not
     * following links up to pages (/Parent, /P). In a list of resources those two are names like
     * any other (a picture named /P): there they are followed. Every shading counts too (a mesh is
     * a drawing by itself), and every named list of what marked content says of itself (an entry
     * of /Properties: its text, or the metadata of a placed graphic), but a layer.
     */
    private fun collect(start: COSBase?, into: MutableSet<COSBase>) {
        val seen = identitySet<COSBase>()
        // The lists of names read whole, their /P and /Parent too.
        val whole = identitySet<COSBase>()
        val pending = ArrayDeque<Pair<COSBase, Boolean>>()
        start?.resolve()?.let { pending.add(it to false) }
        while (pending.isNotEmpty()) {
            val (item, names) = pending.removeLast()
            // Met before as something other than a list of names: only what was passed over then is read.
            val again = item in seen
            if (again && (!names || item in whole)) continue
            seen += item
            if (names) whole += item
            when (item) {
                is COSDictionary -> {
                    if (!again && item is COSStream) {
                        val subtype = item.getCOSName(COSName.SUBTYPE)
                        if (subtype == COSName.IMAGE || subtype == COSName.FORM || item.containsKey(COSName.PATTERN_TYPE)) into += item
                    }
                    if (!again && item.containsKey(COSName.SHADING_TYPE)) into += item
                    for ((key, value) in item.entrySet()) {
                        val up = key == COSName.PARENT || key == COSName.P
                        if (if (up) !names else again) continue
                        val held = value.resolve() ?: continue
                        if (key == COSName.PROPERTIES && !names && held is COSDictionary) {
                            for (entry in held.values) (entry.resolve() as? COSDictionary)?.let { if (isPropertyList(it)) into += it }
                        }
                        pending.add(held to (key in NAME_LISTS))
                    }
                }
                is COSArray -> if (!again) item.forEach { value -> value.resolve()?.let { pending.add(it to false) } }
            }
        }
    }

    /**
     * The entries of resources whose keys are names a PDF's maker chose (/Im1, /P, /Parent...), not
     * keys PDF gives a meaning: those of a list of images and forms, of patterns and so on, and the
     * glyphs of a Type 3 font.
     */
    private val NAME_LISTS = setOf(
        COSName.XOBJECT, COSName.PATTERN, COSName.EXT_G_STATE, COSName.FONT, COSName.SHADING, COSName.COLORSPACE, COSName.PROPERTIES, COSName.CHAR_PROCS,
    )

    /** Whether [item], an entry of /Properties, is a list of what marked content says of itself: not a layer, nor what says which layers show. */
    private fun isPropertyList(item: COSDictionary) = item !is COSStream && item.getCOSName(COSName.TYPE).let { it != COSName.OCG && it != OCMD }

    private val OCMD = COSName.getPDFName("OCMD")

    /**
     * Adds to [into] the shadings and the named lists of marked content (see [collect]) in the
     * resources [page] is drawn with, and in those of all they hold: what a page that goes may have
     * drawn or said with them. Which of them it did isn't read; all count, the more to empty if no
     * page that stays names it (see [emptyUnused]).
     */
    fun listedBy(page: PDPage, into: MutableSet<COSBase>) {
        val found = identitySet<COSBase>()
        collect(page.resources?.cosObject, found)
        for (item in found) if (item is COSDictionary && (item !is COSStream || item.containsKey(COSName.SHADING_TYPE))) into += item
    }

    /** Empties an image, form or pattern that only pages which have gone drew: a white pixel, or nothing to draw. */
    private fun empty(stream: COSStream) {
        if (stream.containsKey(COSName.SHADING_TYPE)) {
            // A shading that is a stream (a mesh, or one given by samples): nothing of it stays.
            stream.clear()
            stream.createOutputStream().close()
            return
        }
        val image = stream.getCOSName(COSName.SUBTYPE) == COSName.IMAGE
        val keep = when {
            image -> setOf(COSName.TYPE, COSName.SUBTYPE)
            stream.containsKey(COSName.PATTERN_TYPE) -> setOf(
                COSName.TYPE, COSName.PATTERN_TYPE, COSName.PAINT_TYPE, COSName.TILING_TYPE, COSName.BBOX, COSName.X_STEP, COSName.Y_STEP, COSName.MATRIX,
            )
            else -> setOf(COSName.TYPE, COSName.SUBTYPE, COSName.BBOX, COSName.MATRIX, COSName.FORMTYPE)
        }
        for (key in stream.keySet().toList()) if (key !in keep) stream.removeItem(key)
        if (image) {
            stream.setInt(COSName.WIDTH, 1)
            stream.setInt(COSName.HEIGHT, 1)
            stream.setInt(COSName.BITS_PER_COMPONENT, 8)
            stream.setItem(COSName.COLORSPACE, COSName.DEVICEGRAY)
            stream.createOutputStream().use { it.write(0xFF) }
        } else {
            stream.setItem(COSName.RESOURCES, COSDictionary())
            stream.createOutputStream().close()
        }
    }

    /**
     * A copy of [resources] (a page's) whose list of images and forms keeps only those [page] draws,
     * for a page copied into another document: the others would go with it. The rest is shared.
     * [resources] itself if the page's content can't be read.
     */
    fun drawnOnly(page: PDPage, resources: COSDictionary): COSDictionary {
        val xobjects = resources.getDictionaryObject(COSName.XOBJECT) as? COSDictionary ?: return resources
        val drawn = identitySet<COSBase>()
        try {
            DrawnXObjects(drawn).processPage(page)
        } catch (_: Exception) {
            return resources
        }
        val kept = COSDictionary()
        for (name in xobjects.keySet()) {
            if (xobjects.getDictionaryObject(name) in drawn) kept.setItem(name, xobjects.getItem(name))
        }
        if (kept.size() == xobjects.size()) return resources
        return COSDictionary(resources).apply { setItem(COSName.XOBJECT, kept) }
    }

    // What a page names of its resources, for the parts of a split. [drawnOnly] keeps of a page's
    // list the images and forms it draws; a part still got every page's patterns and soft masks
    // with the list, and the whole list again through a form that names it as its own.

    /**
     * The kinds of resources of which a part of a split keeps only what its pages name. Not the
     * fonts, of which it still gets every one a list holds.
     */
    private val NAMED_KINDS = listOf(COSName.XOBJECT, COSName.PATTERN, COSName.EXT_G_STATE)

    /**
     * Forms in forms deeper than this, or more content behind one page than this many streams or
     * than this many bytes (decoded, each held whole while it is read), are taken for unreadable.
     */
    private const val MAX_FORM_DEPTH = 50
    private const val MAX_NAMED_STREAMS = 20000
    private const val MAX_NAMED_BYTES = 16L * 1024 * 1024

    /**
     * Reads a page's content, and all the content that draws (forms, the cells of tiling patterns,
     * soft masks, the glyphs of Type 3 fonts), noting which names each list of resources is asked
     * for. A name is looked up in the list of the content that uses it, then in those of the
     * content it is drawn in, out to the page's: a form without the name in its own list takes the
     * page's in some viewers, and it must not go missing for them. Throws when content can't be
     * read to its end.
     */
    private class NamedResources {
        /** By list of resources: by kind, the names asked of it. Every list read with is in it. */
        val named = IdentityHashMap<COSDictionary, MutableMap<COSName, MutableSet<COSName>>>()

        /** Every stream named (an image, a form, a pattern) and every one read (those, soft masks, glyphs, looks). */
        val drawn = identitySet<COSBase>()

        /** Every stream and Type 3 font read with resources of its own (see [Names.owners]). */
        val owners = identitySet<COSDictionary>()

        /** Each stream is read once with each chain of lists it is drawn with. */
        private val done = IdentityHashMap<COSStream, MutableSet<List<Int>>>()
        private val ids = IdentityHashMap<COSDictionary, Int>()
        private var streams = 0
        private var decoded = 0L

        private fun kindsOf(resources: COSDictionary) = named.getOrPut(resources) { HashMap() }

        /** Starts on another page: the limits count what is read for each page by itself. */
        fun startPage() {
            streams = 0
            decoded = 0L
        }

        /** All of [input], decoded content; throws rather than fill memory once more than [MAX_NAMED_BYTES] has been read in all. */
        fun bytesOf(input: InputStream): ByteArray = input.use {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = it.read(buffer)
                if (count < 0) break
                decoded += count
                if (decoded > MAX_NAMED_BYTES) throw IOException("Too much content")
                out.write(buffer, 0, count)
            }
            out.toByteArray()
        }

        /** Notes that [name] is asked of the first list of [chain] that has it under [kind], and returns what it names there. */
        private fun use(chain: List<COSDictionary>, kind: COSName, name: COSName): COSBase? {
            for (resources in chain) {
                val list = resources.getDictionaryObject(kind) as? COSDictionary ?: continue
                if (list.getItem(name) == null) continue
                kindsOf(resources).getOrPut(kind) { HashSet() } += name
                // A shading and a named list of marked content count as drawn whatever they are: neither is read further.
                return list.getDictionaryObject(name)?.also { if (it is COSStream || kind == COSName.SHADING || kind == COSName.PROPERTIES) drawn += it }
            }
            return null
        }

        fun read(bytes: ByteArray, chain: List<COSDictionary>, depth: Int) {
            for (resources in chain) kindsOf(resources)
            val parser = PDFStreamParser(bytes)
            val operands = ArrayList<COSBase>()
            var last: Any? = null
            var count = 0L
            var met = 0L
            while (true) {
                val token = parser.parseNextToken() ?: break
                last = token
                if (token is COSBase) {
                    operands += token
                    continue
                }
                if (token is Operator) {
                    count++
                    met = met * 1000003 + token.name.hashCode()
                }
                // What is drawn after an end of an inline image PDFBox read past wasn't seen.
                if (token is Operator && token.name == "BI" && passedOver(token.imageData)) throw IOException("Content cut short")
                // PDFBox takes a comment or a stray delimiter right after an operator for part of its name: which one it was isn't known.
                if (token is Operator && token.name.any { it in GLUED }) throw IOException("Content cut short")
                // Every name before the operator counts, should there be more than the one it takes.
                if (token is Operator && token.name in NAMING) {
                    for (name in operands) if (name is COSName) named(token.name, name, chain, depth)
                }
                // pdf.js keeps what stood before an operator it doesn't know for the one after it
                // (/S x sh paints with /S there): so are the names kept here.
                if (token is Operator && token.name !in OPERATORS) operands.retainAll { it is COSName } else operands.clear()
            }
            // An inline image or a list without its end took the rest for its data: what is drawn after its start wasn't seen.
            if (cutShort(last, bytes)) throw IOException("Content cut short")
            // PDFBox's parser and the app's own reader don't take damaged content the same way: an
            // operator inside an array or a string without its end, a stray ID. What either sees
            // named is looked up, which only keeps more; and unless both met the very same
            // operators in the same order, the content wasn't read with certainty. (A count and a
            // running sum of them: nothing is kept of a stream that may be long.)
            var seen = 0L
            val kept = ArrayList<ContentTokens.Name>()
            try {
                ContentTokens.each(bytes) { operation ->
                    count--
                    seen = seen * 1000003 + operation.op.hashCode()
                    if (operation.op in NAMING) {
                        for (name in kept + operation.args) if (name is ContentTokens.Name) for (spelt in spellings(name.bytes)) named(operation.op, spelt, chain, depth)
                    }
                    if (operation.op !in OPERATORS) operation.args.filterIsInstanceTo(kept) else kept.clear()
                }
            } catch (_: OutOfMemoryError) {
                throw IOException("Too much content")
            }
            if (count != 0L || seen != met) throw IOException("Content cut short")
        }

        /** The names PDFBox may have made of [bytes] where a list of resources was read: as UTF-8, and byte by byte. */
        private fun spellings(bytes: ByteArray): Set<COSName> =
            setOf(String(bytes, Charsets.UTF_8), String(bytes, Charsets.ISO_8859_1), String(bytes, WINDOWS_1252)).mapTo(HashSet()) { COSName.getPDFName(it) }

        private fun named(operator: String, name: COSName, chain: List<COSDictionary>, depth: Int) {
            when (operator) {
                "Do" -> (use(chain, COSName.XOBJECT, name) as? COSStream)?.let { if (it.getCOSName(COSName.SUBTYPE) == COSName.FORM) show(it, chain, depth + 1) }
                "gs" -> state(use(chain, COSName.EXT_G_STATE, name) as? COSDictionary, chain, depth)
                // Noted too, though a part keeps every font.
                "Tf" -> font(use(chain, COSName.FONT, name) as? COSDictionary, chain, depth)
                "sh" -> use(chain, COSName.SHADING, name)
                // The tag of marked content is a name too, and no resource: looked up all the same, it only keeps more.
                "BDC", "DP" -> use(chain, COSName.PROPERTIES, name)
                // A tiling pattern's cell is content; a shading pattern paints with its shading and
                // may set a graphics state, also one that was written as a stream.
                else -> (use(chain, COSName.PATTERN, name) as? COSDictionary)?.let { pattern ->
                    pattern.getDictionaryObject(COSName.SHADING)?.let { drawn += it }
                    state(pattern.getDictionaryObject(COSName.EXT_G_STATE) as? COSDictionary, chain, depth)
                    if (pattern is COSStream && pattern.getInt(COSName.PATTERN_TYPE) != 2) show(pattern, chain, depth + 1)
                }
            }
        }

        /** Reads [stream]'s content, drawn with the resources [owner] holds as its own (the stream, or a Type 3 font for its glyph) before those of [chain]. */
        fun show(stream: COSStream, chain: List<COSDictionary>, depth: Int, owner: COSDictionary = stream) {
            if (depth > MAX_FORM_DEPTH) throw IOException("Forms nested too deeply")
            drawn += stream
            val own = owner.getDictionaryObject(COSName.RESOURCES) as? COSDictionary
            if (own != null) owners += owner
            val inner = if (own != null && chain.firstOrNull() !== own) listOf(own) + chain.filter { it !== own } else chain
            val key = inner.map { ids.getOrPut(it) { ids.size } }
            if (!done.getOrPut(stream) { HashSet() }.add(key)) return
            if (++streams > MAX_NAMED_STREAMS) throw IOException("Too much content")
            read(bytesOf(stream.createInputStream()), inner, depth)
        }

        /** A graphics state's soft mask is content too, and so are the glyphs of a Type 3 font it sets. */
        private fun state(state: COSDictionary?, chain: List<COSDictionary>, depth: Int) {
            if (state == null) return
            ((state.getDictionaryObject(COSName.SMASK) as? COSDictionary)?.getDictionaryObject(COSName.G) as? COSStream)?.let { show(it, chain, depth + 1) }
            font((state.getDictionaryObject(COSName.FONT) as? COSArray)?.getObject(0) as? COSDictionary, chain, depth)
        }

        /** The glyphs of a Type 3 font: drawn with the font's resources, or without any with the page's. */
        fun font(font: COSDictionary?, chain: List<COSDictionary>, depth: Int) {
            if (font == null || font.getCOSName(COSName.SUBTYPE) != COSName.TYPE3) return
            val glyphs = font.getDictionaryObject(COSName.CHAR_PROCS) as? COSDictionary ?: return
            for (glyph in glyphs.keySet()) (glyphs.getDictionaryObject(glyph) as? COSStream)?.let { show(it, chain, depth + 1, font) }
        }

        /**
         * Whether the content [bytes] ends inside what its [last] token began: an inline image
         * without its EI, an array, a dictionary or a string without its end. PDFBox's parser then
         * takes the rest of the content for it, and any operators in it are lost.
         */
        private fun cutShort(last: Any?, bytes: ByteArray): Boolean {
            var end = bytes.size
            while (end > 0 && bytes[end - 1].toInt() in WHITE) end--
            fun endsWith(text: String) = end >= text.length && text.indices.all { bytes[end - text.length + it] == text[it].code.toByte() }
            return when (last) {
                is Operator -> last.name == "BI" && !endsWith("EI")
                is COSArray -> !endsWith("]")
                is COSDictionary -> !endsWith(">>")
                is COSString -> !endsWith(")") && !endsWith(">")
                else -> false
            }
        }

        private companion object {
            val NAMING = setOf("Do", "scn", "SCN", "sc", "SC", "gs", "Tf", "sh", "BDC", "DP")
            const val GLUED = "()<>[]{}/%"

            /** Every operator of the PDF format. After another one, a viewer may keep what stood before it. */
            val OPERATORS = setOf(
                "b", "B", "b*", "B*", "BDC", "BI", "BMC", "BT", "BX", "c", "cm", "CS", "cs", "d", "d0", "d1", "Do", "DP", "EI", "EMC",
                "ET", "EX", "f", "F", "f*", "G", "g", "gs", "h", "i", "ID", "j", "J", "K", "k", "l", "m", "M", "MP", "n", "q", "Q", "re",
                "RG", "rg", "ri", "s", "S", "SC", "sc", "SCN", "scn", "sh", "T*", "Tc", "Td", "TD", "Tf", "Tj", "TJ", "TL", "Tm", "Tr",
                "Ts", "Tw", "Tz", "v", "w", "W", "W*", "y", "'", "\"",
            )
            val WINDOWS_1252: java.nio.charset.Charset = java.nio.charset.Charset.forName("windows-1252")
            val WHITE = setOf(0, 9, 10, 12, 13, 32)
        }
    }

    /**
     * Whether an inline image's [data], as PDFBox's parser read it, holds an EI that other viewers
     * end the image at. PDFBox ends one only at an EI that Q, EMC or S follows, and reads on past
     * any other to the next, taking what the content draws in between for the image's data. Binary
     * data can hold those bytes by chance: the content then counts as unreadable, which only keeps more.
     */
    private fun passedOver(data: ByteArray?): Boolean {
        if (data == null) return false
        for (i in 0 until data.size - 1) {
            if (data[i] != 'E'.code.toByte() || data[i + 1] != 'I'.code.toByte()) continue
            if (i + 2 == data.size || (data[i + 2].toInt() and 0xFF) in AFTER_EI) return true
        }
        return false
    }

    /** What ends an EI for a viewer that reads it as a word: white space or a delimiter. */
    private val AFTER_EI = " \t\r\n\u000C\u0000()<>[]{}/%".map { it.code }.toSet()

    /**
     * What [page] asks of the lists of resources its content is drawn with: for each list (the
     * page's own or inherited one; those of the forms, pattern cells, soft masks and Type 3 glyphs
     * it draws and of its annotations' looks), the names used of its images and forms (/XObject),
     * its patterns and its graphics states (/ExtGState), by kind. A list read with of which nothing
     * is asked is in it too, without names. The fonts it selects are noted as well, under /Font.
     *
     * Null when the content can't be read with certainty (it can't be decoded, an inline image or a
     * list in it has no end, PDFBox read past an inline image's end (see [passedOver]), forms nest
     * too deeply, there is too much of it): nothing may then be left out of what it lists.
     */
    fun namedBy(page: PDPage): Names? = readNames(page)?.let { Names(it.named, it.owners) }

    /**
     * What [namedBy] finds a page asks: by list of resources, the names asked of it, by kind
     * ([named]); and the forms, pattern cells, soft masks' groups, looks and Type 3 fonts read with
     * resources of their own ([owners]), through which alone a page meets a list other than its own.
     */
    class Names(val named: Map<COSDictionary, Map<COSName, Set<COSName>>>, val owners: Set<COSDictionary>)

    /**
     * [page]'s content and its annotations' looks, read (see [NamedResources]); null if not with
     * certainty (see [namedBy]). With [reading], by the reader the pages before used.
     */
    private fun readNames(page: PDPage, reading: KeptReading? = null): NamedResources? {
        val reader = if (reading == null) NamedResources() else reading.reader ?: NamedResources().also { reading.reader = it }
        reader.startPage()
        val chain = listOfNotNull(page.resources?.cosObject)
        return try {
            reader.read(reader.bytesOf(page.contents), chain, 0)
            // PDFBox draws an annotation's look that has no resources of its own with the page's.
            for (look in pageLooks(page)) reader.show(look, chain, 1)
            reader
        } catch (_: Exception) {
            reading?.reader = null
            null
        }
    }

    /**
     * A copy of [resources] (a list of resources) that keeps, of its images and forms, its patterns
     * and its graphics states, only the entries [named] has (by kind: what [namedBy] gives for the
     * list; none of them without it). The others would bring other pages' pictures, pattern cells
     * and soft masks into a part of a split. Everything else in the list is shared with it;
     * [resources] itself when nothing has to go.
     */
    fun namedOnly(resources: COSDictionary, named: Map<COSName, Set<COSName>>?): COSDictionary {
        var copy = resources
        for (kind in NAMED_KINDS) {
            val list = resources.getDictionaryObject(kind) as? COSDictionary ?: continue
            val kept = keeping(list, named?.get(kind).orEmpty())
            if (kept === list) continue
            if (copy === resources) copy = COSDictionary(resources)
            copy.setItem(kind, kept)
        }
        return copy
    }

    /**
     * What is left for the glyphs of [font], a Type 3 font some of whose glyphs have just gone, of
     * the resources it holds as its own: a copy that lists, of its pictures, patterns, graphics
     * states, shadings and named lists of marked content, only those the glyphs it still has name
     * (all of them read, with the forms and pattern cells they draw). The picture of a glyph that
     * went, and the name it had there, would stay in the file otherwise. Null when the font has no
     * resources of its own, when nothing has to go, or when its glyphs can't be read with certainty.
     * The list itself isn't changed: something else may hold it too.
     */
    fun glyphResources(font: COSDictionary): COSDictionary? {
        val own = (font.getDictionaryObject(COSName.RESOURCES) as? COSDictionary)?.takeIf { it !is COSStream } ?: return null
        return try {
            val reader = NamedResources()
            reader.font(font, listOf(own), 1)
            val named = reader.named[own]
            var copy = namedOnly(own, named)
            for (kind in listOf(COSName.SHADING, COSName.PROPERTIES)) {
                val list = own.getDictionaryObject(kind) as? COSDictionary ?: continue
                val kept = keeping(list, named?.get(kind).orEmpty())
                if (kept === list) continue
                if (copy === own) copy = COSDictionary(own)
                copy.setItem(kind, kept)
            }
            copy.takeIf { it !== own }
        } catch (_: Exception) {
            null
        } catch (_: StackOverflowError) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    /** A copy of [entries] (resources of one kind, by name) keeping those [wanted] names; [entries] itself when nothing has to go. */
    private fun keeping(entries: COSDictionary, wanted: Set<COSName>): COSDictionary {
        val kept = COSDictionary()
        // As they are, a reference staying a reference.
        for (name in entries.keySet()) if (name in wanted) kept.setItem(name, entries.getItem(name))
        return if (kept.size() == entries.size()) entries else kept
    }

    /**
     * For the parts of a split of [pages]: whether pages outside a part meet a list of pictures,
     * of patterns or of graphics states that a form, a pattern cell, a soft mask's group, a look or
     * a Type 3 font of the part holds in its own resources (see [outside]). The forms of several
     * pages can share one. What each page can draw with, from its list of resources and its
     * annotations' looks, is followed once, for the first part that asks, without reading any
     * content; a page is read (by [readings], once for all the parts) only where that can't tell.
     */
    class Sharing(private val pages: List<PDPage>, private val readings: List<Lazy<Names?>>, private val check: () -> Unit) {
        /** Each list, form, pattern, graphics state, font and soft mask followed, by what holds it. */
        private val parents = IdentityHashMap<COSDictionary, MutableList<COSDictionary>>()

        /** Each list of pictures, of patterns or of graphics states, by the lists of resources that hold it as that kind. */
        private val holders = IdentityHashMap<COSDictionary, MutableList<COSDictionary>>()

        /** Each list of resources, by the streams and Type 3 fonts that hold it as their own. */
        private val owners = IdentityHashMap<COSDictionary, MutableList<COSDictionary>>()

        /** The pages (by index) drawn with each list of resources, and those with each look. */
        private val roots = IdentityHashMap<COSDictionary, BitSet>()
        private var followed = false

        /**
         * Whether a page outside [part] (indexes in [pages]) meets [entries] through a stream or a
         * Type 3 font that holds a list holding [entries] as its own resources and that the part's
         * pages don't read ([read]: what [Names.owners] gives for them). Through one they read, a
         * page asks of [entries] what they ask, its own list being looked in first. A page that
         * can't be read with certainty meets none.
         */
        fun outside(entries: COSDictionary, part: BitSet, read: Set<COSDictionary>): Boolean {
            if (!followed) follow()
            val others = identitySet<COSDictionary>()
            for (holder in holders[entries].orEmpty()) for (owner in owners[holder].orEmpty()) if (owner !in read) others += owner
            if (others.isEmpty()) return false
            // The pages that can reach one of them, other than through what the part's pages read.
            val reaching = BitSet()
            val seen = identitySet<COSDictionary>()
            val pending = ArrayDeque<COSDictionary>(others)
            while (pending.isNotEmpty()) {
                val item = pending.removeLast()
                if (!seen.add(item) || item in read) continue
                roots[item]?.let(reaching::or)
                parents[item]?.let(pending::addAll)
            }
            reaching.andNot(part)
            var index = reaching.nextSetBit(0)
            while (index >= 0) {
                check()
                if (readings[index].value?.owners?.any { it in others } == true) return true
                index = reaching.nextSetBit(index + 1)
            }
            return false
        }

        /** Follows what each page can draw with, as [NamedResources] reads it, noting what holds each list and stream. */
        private fun follow() {
            followed = true
            // Each with whether it is a list of resources; else a form, a pattern, a graphics state, a font or a look.
            val pending = ArrayDeque<Pair<COSDictionary, Boolean>>()
            val seenLists = identitySet<COSDictionary>()
            val seenItems = identitySet<COSDictionary>()
            val seenKinds = identitySet<COSDictionary>()
            var visited = 0
            fun reach(from: COSDictionary, to: COSBase?, resources: Boolean = false) {
                val item = to?.resolve() as? COSDictionary ?: return
                parents.getOrPut(item) { ArrayList() } += from
                pending += item to resources
            }
            for ((index, page) in pages.withIndex()) {
                for (start in listOfNotNull<COSDictionary>(page.resources?.cosObject) + pageLooks(page)) {
                    roots.getOrPut(start) { BitSet() }.set(index)
                    pending += start to (start !is COSStream)
                }
                while (pending.isNotEmpty()) {
                    val (item, resources) = pending.removeLast()
                    if (!(if (resources) seenLists else seenItems).add(item)) continue
                    if (++visited % 2000 == 0) check()
                    if (resources) {
                        for (kind in FOLLOWED_KINDS) {
                            val list = item.getDictionaryObject(kind) as? COSDictionary ?: continue
                            if (kind != COSName.FONT) holders.getOrPut(list) { ArrayList() } += item
                            parents.getOrPut(list) { ArrayList() } += item
                            if (seenKinds.add(list)) for (name in list.keySet()) reach(list, list.getDictionaryObject(name))
                        }
                        continue
                    }
                    // Resources of its own: a form's, a pattern cell's, a look's, a soft mask's group's, a Type 3 font's.
                    val own = item.getDictionaryObject(COSName.RESOURCES) as? COSDictionary
                    if (own != null && (item is COSStream || item.getCOSName(COSName.SUBTYPE) == COSName.TYPE3)) {
                        owners.getOrPut(own) { ArrayList() } += item
                        reach(item, own, resources = true)
                    }
                    if (item is COSStream) continue
                    // A graphics state's soft mask and font, a shading pattern's graphics state.
                    (item.getDictionaryObject(COSName.SMASK) as? COSDictionary)?.takeIf { it !is COSStream }?.let { mask ->
                        parents.getOrPut(mask) { ArrayList() } += item
                        reach(mask, mask.getDictionaryObject(COSName.G))
                    }
                    reach(item, (item.getDictionaryObject(COSName.FONT) as? COSArray)?.getObject(0))
                    reach(item, item.getDictionaryObject(COSName.EXT_G_STATE))
                }
            }
        }
    }

    /** The kinds of resources [Sharing] follows: those whose own resources a page's content can draw with. */
    private val FOLLOWED_KINDS = NAMED_KINDS + COSName.FONT

    /**
     * For a part of a split, [doc], whose pages' [readings] (by [namedBy]) were all certain: a form,
     * a pattern, a soft mask, a font or a look of the part may name one of [lists] (the lists of
     * resources the source's pages are drawn with) as its own, and would bring all of it into the
     * part. Each such reference leads instead to a copy of the list that keeps what the part's pages
     * name of it (see [namedOnly]), and no other picture, pattern or graphics state. So does a list
     * of pictures, of patterns or of graphics states that one of [lists] holds, or that the part's
     * pages and pages outside the part meet ([sharedOutside]: given the list and what the part's
     * pages read with resources of their own, see [Sharing]), wherever a list of resources holds it
     * as that kind: pages' lists of their own can share it, and the forms, pattern cells and soft
     * masks of several pages can name it in their own resources. A list only the part's own pages
     * meet is theirs, and stays whole. So, without asking, does one they name all of, and one a
     * form or a font they read holds in itself, in resources it holds in itself: no other can
     * reach it. So does one they never meet, such as the own list of a Type 3 font a field keeps
     * that they don't write in. Nowhere else: the same dictionary can be a list's fonts or colour
     * spaces too, or another page's, and those stay whole. Those objects are shared with the
     * source: each change is noted in [changes], to be put back once [doc] is saved.
     */
    fun narrowLists(
        doc: PDDocument,
        lists: Set<COSDictionary>,
        readings: List<Names>,
        sharedOutside: (entries: COSDictionary, read: Set<COSDictionary>) -> Boolean,
        changes: PageCleanup.Changes,
        check: () -> Unit,
    ) {
        val copies = IdentityHashMap<COSDictionary, COSDictionary>()
        fun copyOf(list: COSDictionary) = copies.getOrPut(list) {
            val named = HashMap<COSName, MutableSet<COSName>>()
            for (reading in readings) reading.named[list]?.forEach { (kind, names) -> named.getOrPut(kind) { HashSet() } += names }
            namedOnly(list, named)
        }
        // The lists of one kind [lists] hold, and the names the part's pages ask of each list of one
        // kind, through whatever list of resources holds it: read before anything is changed.
        val kindLists = identitySet<COSDictionary>()
        for (list in lists) for (kind in NAMED_KINDS) (list.getDictionaryObject(kind) as? COSDictionary)?.let { if (it !in lists) kindLists += it }
        val asked = IdentityHashMap<COSDictionary, MutableSet<COSName>>()
        for (reading in readings) {
            for ((resources, kinds) in reading.named) for (kind in NAMED_KINDS) {
                val entries = resources.getDictionaryObject(kind) as? COSDictionary ?: continue
                asked.getOrPut(entries) { HashSet() } += kinds[kind].orEmpty()
            }
        }
        // What the part's pages read with resources of their own; and the lists those hold in
        // themselves (not by a reference), in resources they hold in themselves: such a list is
        // the form's or the font's alone, and a page drawing it asks of it what the part's pages ask.
        val read = identitySet<COSDictionary>()
        for (reading in readings) read += reading.owners
        val alone = identitySet<COSDictionary>()
        for (owner in read) {
            val resources = owner.getItem(COSName.RESOURCES) as? COSDictionary ?: continue
            for (kind in NAMED_KINDS) (resources.getItem(kind) as? COSDictionary)?.let(alone::add)
        }
        /** What the part keeps of [entries], a list of one kind: those the part's pages name; [entries] itself if that is all. */
        fun cutDown(entries: COSDictionary) = copies.getOrPut(entries) { keeping(entries, asked[entries].orEmpty()) }
        // The lists to cut, settled before anything is changed, so that pages outside the part are
        // read as the source has them; only asked of one that holds what the part's pages don't
        // name. Not one they never read with (a font's they don't write in, a copy made for them):
        // as it is, it can't be told whose it is.
        val shared = identitySet<COSDictionary>().apply { addAll(kindLists) }
        for (entries in asked.keys) {
            if (entries in shared || entries in lists || entries in alone || cutDown(entries) === entries) continue
            if (sharedOutside(entries, read)) shared += entries
        }
        // A list of resources whose pictures, patterns or graphics states are cut: its copy, by the list.
        val holders = IdentityHashMap<COSDictionary, COSDictionary>()
        /** What a reference to [value] leads to instead; null for a value left as it is. */
        fun narrowed(value: COSBase?): COSDictionary? {
            if (value !is COSDictionary) return null
            if (value in lists) return copyOf(value)
            // A stream holds its resources in a list of their own, met next.
            if (value is COSStream) return null
            holders[value]?.let { return it }
            var copy: COSDictionary? = null
            for (kind in NAMED_KINDS) {
                val entries = value.getDictionaryObject(kind) as? COSDictionary ?: continue
                if (entries in lists || entries !in shared) continue
                val kept = cutDown(entries)
                if (kept === entries) continue
                if (copy == null) copy = COSDictionary(value)
                copy.setItem(kind, kept)
            }
            return copy?.also { holders[value] = it }
        }
        val seen = identitySet<COSBase>()
        val pending = ArrayDeque<COSBase>()
        pending.add(doc.document.trailer)
        var visited = 0
        while (pending.isNotEmpty()) {
            val current = pending.removeLast()
            if (!seen.add(current)) continue
            if (++visited % 2000 == 0) check()
            when (current) {
                is COSDictionary -> for (key in current.keySet().toList()) {
                    val value = current.getDictionaryObject(key)
                    val copy = narrowed(value)
                    if (copy != null) {
                        if (copy !== value) changes.set(current, key, copy)
                        pending.add(copy)
                    } else if (value is COSDictionary || value is COSArray) {
                        pending.add(value)
                    }
                }
                is COSArray -> for (i in 0 until current.size()) {
                    val value = current.getObject(i)
                    val copy = narrowed(value)
                    if (copy != null) {
                        if (copy !== value) changes.set(current, i, copy)
                        pending.add(copy)
                    } else if (value is COSDictionary || value is COSArray) {
                        pending.add(value)
                    }
                }
            }
        }
    }

    private fun COSBase.resolve(): COSBase? = if (this is COSObject) `object` else this

    private fun <T> identitySet(): MutableSet<T> = Collections.newSetFromMap(IdentityHashMap())
}
