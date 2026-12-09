package io.github.nath_goa.usugami.data

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.util.Collections
import java.util.IdentityHashMap

/**
 * The names a PDF gives its layers, its page numbers and the places its links jump to, which no
 * page shows: a viewer lists a layer's name in its layers panel, and writes a page label's prefix
 * before the page's number ("Smith-12"); a place a link jumps to by name (a named destination) is
 * often named after its heading. Each can say what a redacted page hid, and Find text reads none
 * of them, so Redact PDF takes them all out, whatever they say. The layers, the numbering and the
 * links go on working as they did.
 */
internal object NameCleanup {
    private val CONFIGS = COSName.getPDFName("Configs")
    private val ORDER = COSName.getPDFName("Order")
    private val USAGE = COSName.getPDFName("Usage")
    private val INTENT = COSName.getPDFName("Intent")

    /** All a layer keeps: what kind it is, and when it shows (see [USAGE_KEYS]). */
    private val LAYER_KEYS = setOf(COSName.TYPE, COSName.NAME, INTENT, USAGE)

    /**
     * What a layer's /Usage keeps: when it shows (on the screen, printed, exported, at which zoom, in
     * which language) and which part of a page it is. Not who made it (/CreatorInfo) nor the people
     * it is meant for (/User), which are names.
     */
    private val USAGE_KEYS = listOf("Export", "Zoom", "Print", "View", "Language", "PageElement").map(COSName::getPDFName).toSet()

    /**
     * What a way of showing the layers (/D, and each of /Configs) keeps: which are on, off or locked,
     * how they are listed, and which go together. Not its own name nor who made it (/Name, /Creator).
     */
    private val CONFIG_KEYS = (
        listOf(COSName.BASE_STATE, COSName.ON, COSName.OFF, INTENT, ORDER) +
            listOf("AS", "ListMode", "RBGroups", "Locked").map(COSName::getPDFName)
        ).toSet()

    /** A page label keeps its kind of number and where it starts: not its prefix (/P). */
    private val LABEL_PREFIX = COSName.P

    /** Takes out of [doc] every layer's name and all else it says in words, and every page label's prefix. */
    fun forget(doc: PDDocument) {
        val catalog = doc.documentCatalog.cosObject
        layers(catalog)
        labels(catalog.getDictionaryObject(COSName.PAGE_LABELS) as? COSDictionary, identitySet(), 0)
    }

    /**
     * Names every layer "Layer 1", "Layer 2", … in the order the PDF lists them, and leaves each only
     * what makes it work (see [LAYER_KEYS]). So does every way of showing them, and the headings
     * their lists have between the layers become "Group 1", "Group 2", …: a heading taken out
     * would put the layers under it below the layer before them.
     *
     * A layer the PDF's own list leaves out is found too, wherever it is (a page's resources, a
     * picture, a comment), since its name is in the file all the same: everything the PDF holds is
     * looked through for them.
     */
    private fun layers(catalog: COSDictionary) {
        val properties = catalog.getDictionaryObject(COSName.OCPROPERTIES) as? COSDictionary
        val found = ArrayList<COSDictionary>()
        val known = identitySet<COSBase>()
        (properties?.getDictionaryObject(COSName.OCGS) as? COSArray)?.let { listed ->
            // Only a layer: a damaged list may name something else (a page, a group of layers), which stays as it is.
            for (i in 0 until listed.size()) {
                val layer = listed.getObject(i) as? COSDictionary ?: continue
                if (layer is COSStream || layer.getCOSName(COSName.TYPE).let { it != null && it != COSName.OCG }) continue
                if (known.add(layer)) found += layer
            }
        }
        for (layer in unlisted(catalog)) if (known.add(layer)) found += layer
        found.forEachIndexed { index, layer ->
            for (key in layer.keySet().toList()) if (key !in LAYER_KEYS) layer.removeItem(key)
            layer.setString(COSName.NAME, "Layer ${index + 1}")
            when (val usage = layer.getDictionaryObject(USAGE)) {
                null -> Unit
                is COSDictionary -> for (key in usage.keySet().toList()) if (key !in USAGE_KEYS) usage.removeItem(key)
                else -> layer.removeItem(USAGE)
            }
        }
        if (properties == null) return
        for (key in properties.keySet().toList()) if (key != COSName.OCGS && key != COSName.D && key != CONFIGS) properties.removeItem(key)
        val configs = ArrayList<COSDictionary>()
        (properties.getDictionaryObject(COSName.D) as? COSDictionary)?.let(configs::add)
        (properties.getDictionaryObject(CONFIGS) as? COSArray)?.let { others ->
            for (i in 0 until others.size()) (others.getObject(i) as? COSDictionary)?.let(configs::add)
        }
        var headings = 0
        val seen = identitySet<COSBase>()
        for (config in configs) {
            if (!seen.add(config)) continue
            for (key in config.keySet().toList()) if (key !in CONFIG_KEYS) config.removeItem(key)
            val pending = ArrayDeque<COSArray>()
            (config.getDictionaryObject(ORDER) as? COSArray)?.let(pending::add)
            while (pending.isNotEmpty()) {
                val list = pending.removeLast()
                if (!seen.add(list)) continue
                for (i in 0 until list.size()) {
                    when (val item = list.getObject(i)) {
                        is COSArray -> pending += item
                        is COSString -> list.set(i, COSString("Group ${++headings}"))
                        else -> Unit
                    }
                }
            }
        }
    }

    /** Every layer (a dictionary of /Type /OCG) that anything [catalog] leads to holds. */
    private fun unlisted(catalog: COSDictionary): List<COSDictionary> {
        val found = ArrayList<COSDictionary>()
        val seen = identitySet<COSBase>()
        val pending = ArrayDeque<COSBase>()
        pending += catalog
        while (pending.isNotEmpty()) {
            val item = pending.removeLast().let { if (it is COSObject) it.`object` else it } ?: continue
            when (item) {
                is COSDictionary -> if (seen.add(item)) {
                    if (item.getCOSName(COSName.TYPE) == COSName.OCG) found += item
                    for (value in item.values) pending += value
                }
                is COSArray -> if (seen.add(item)) for (i in 0 until item.size()) item.get(i)?.let(pending::add)
                else -> Unit
            }
        }
        return found
    }

    /** Takes the prefix off every label under [node] of the page labels' tree (/Nums, and /Kids below it). */
    private fun labels(node: COSDictionary?, seen: MutableSet<COSBase>, depth: Int) {
        if (node == null || depth > 32 || !seen.add(node)) return
        (node.getDictionaryObject(COSName.NUMS) as? COSArray)?.let { nums ->
            for (i in 0 until nums.size()) (nums.getObject(i) as? COSDictionary)?.removeItem(LABEL_PREFIX)
        }
        (node.getDictionaryObject(COSName.KIDS) as? COSArray)?.let { kids ->
            for (i in 0 until kids.size()) labels(kids.getObject(i) as? COSDictionary, seen, depth + 1)
        }
    }

    /**
     * Gives every named destination of [catalog] a name that says nothing ("d0000001", …): those of
     * the name tree in the order it lists them, so that it stays sorted by name as a viewer needs
     * it, with each node's first and last name (/Limits) set again; then those of the older list
     * (/Dests). [renamed] is told each new name, for the links that jump by the old one (see
     * [Leftovers.sweep]). Called once the destinations that lead to redacted pages are out.
     */
    fun renameDestinations(catalog: COSDictionary, renamed: Leftovers.Renamed) {
        var count = 0
        fun next() = "d" + (++count).toString().padStart(7, '0')
        val seen = identitySet<COSBase>()
        fun rename(node: COSDictionary, root: Boolean, depth: Int): Pair<COSString, COSString>? {
            if (depth > 64 || !seen.add(node)) return null
            var first: COSString? = null
            var last: COSString? = null
            (node.getDictionaryObject(COSName.NAMES) as? COSArray)?.let { pairs ->
                var i = 0
                while (i + 1 < pairs.size()) {
                    val fresh = COSString(next())
                    (pairs.getObject(i) as? COSString)?.let { renamed.movedStrings.putIfAbsent(it.string, fresh.string) }
                    pairs.set(i, fresh)
                    first = first ?: fresh
                    last = fresh
                    i += 2
                }
            }
            (node.getDictionaryObject(COSName.KIDS) as? COSArray)?.let { kids ->
                for (i in 0 until kids.size()) {
                    val (from, to) = (kids.getObject(i) as? COSDictionary)?.takeIf { it !is COSStream }?.let { rename(it, false, depth + 1) } ?: continue
                    first = first ?: from
                    last = to
                }
            }
            val from = first
            val to = last
            if (root || from == null || to == null) {
                node.removeItem(COSName.LIMITS)
                return null
            }
            node.setItem(COSName.LIMITS, COSArray().apply {
                add(from)
                add(to)
            })
            return from to to
        }
        ((catalog.getDictionaryObject(COSName.NAMES) as? COSDictionary)?.getDictionaryObject(COSName.DESTS) as? COSDictionary)?.let { rename(it, true, 0) }
        (catalog.getDictionaryObject(COSName.DESTS) as? COSDictionary)?.takeIf { it !is COSStream }?.let { old ->
            val entries = old.keySet().toList().map { it to old.getItem(it) }
            old.clear()
            for ((key, destination) in entries) {
                val fresh = next()
                renamed.movedNames.putIfAbsent(key.name, fresh)
                old.setItem(COSName.getPDFName(fresh), destination)
            }
        }
    }

    private fun <T> identitySet(): MutableSet<T> = Collections.newSetFromMap(IdentityHashMap())
}
