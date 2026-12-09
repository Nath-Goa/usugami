package io.github.nath_goa.usugami.data

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNull
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import java.util.Collections
import java.util.IdentityHashMap

/**
 * What a PDF would keep of things Redact PDF takes out, because something that stays still leads
 * to them. Taking an entry out of the catalog removes one way to what it held; a link on a page
 * that stays can be another (to the tags, by a structure destination; to an article, by its
 * action; to a page another app cut out of the PDF, by a destination). Saving writes all that can
 * still be reached, so what goes is emptied where it is, as the comments and fields of a redacted
 * page are: whatever still leads there finds nothing.
 */
internal object Leftovers {
    private val STRUCTURE_DESTINATION = COSName.getPDFName("SD")

    /** A page an app hid: not in the page tree, and with the content it had. */
    private val TEMPLATE = COSName.getPDFName("Template")
    private val ASSOCIATED_FILES = COSName.getPDFName("AF")

    /** The files a named list of marked content attaches to a part of a page, and what tells a file specification. */
    private val MARKED_CONTENT_FILES = COSName.getPDFName("MCAF")
    private val FILE_SPECIFICATION = COSName.getPDFName("Filespec")
    private val FILE_KEYS = listOf(COSName.F, COSName.getPDFName("UF"), COSName.EF, COSName.getPDFName("RF"))
    private val GO_TO = listOf("GoTo", "GoToR", "GoToE").map(COSName::getPDFName).toSet()
    private val GO_TO_HERE = COSName.getPDFName("GoTo")
    private val THREAD = COSName.getPDFName("Thread")
    private val RENDITION = COSName.getPDFName("Rendition")
    private val TARGET_ANNOTATION = COSName.getPDFName("TA")

    /** The actions that play a sound, a film or other media in a comment, and what of it they hold themselves. */
    private val PLAYING = setOf(RENDITION, COSName.getPDFName("RichMediaExecute"))
    private val SHOWN_IN = COSName.getPDFName("AN")
    private val PLAYED = listOf(COSName.R, SHOWN_IN, COSName.getPDFName("TI"), TARGET_ANNOTATION)

    /** The actions that open or read a file, and where a file specification keeps the file itself. */
    private val OPENING = listOf("Launch", "GoToR", "GoToE", "ImportData", "SubmitForm").map(COSName::getPDFName).toSet()
    private val KEPT_INSIDE = listOf(COSName.EF, COSName.getPDFName("RF"))
    private val BEAD = COSName.getPDFName("Bead")

    /** What the tags are made of, where it says what it is: the tree, its elements, and what says which part of a page or which comment one is. */
    private val TAG_TYPES = listOf("StructTreeRoot", "StructElem", "MCR", "OBJR").map(COSName::getPDFName).toSet()
    private val ROOT_KEYS = listOf("K", "ParentTree", "IDTree", "RoleMap", "ClassMap").map { COSName.getPDFName(it) }

    /**
     * Empties the tags for screen readers under [root] (the catalog's /StructTreeRoot): every
     * element, with its title, its alternate and actual text and the files attached to it, and
     * what says which part of a page it is. Only the tree itself is walked, down its /K: not the
     * pages, pictures and comments the tags are about (/Pg, /Stm, /Obj), which are left alone.
     */
    fun emptyTags(root: COSBase?) {
        val seen = identitySet<COSBase>()
        val pending = ArrayDeque<COSBase>()
        val top = root.resolved()
        top?.let(pending::add)
        while (pending.isNotEmpty()) {
            when (val item = pending.removeLast()) {
                is COSArray -> if (seen.add(item)) for (i in 0 until item.size()) item.getObject(i)?.let(pending::add)
                is COSDictionary -> if (seen.add(item)) {
                    // Only what the tags are made of: a damaged tree may lead to a page or a comment where an
                    // element should be (a comment needn't say what it is, but has a /Subtype, which no tag has).
                    if (item is COSStream || item.containsKey(COSName.SUBTYPE) || item.getCOSName(COSName.TYPE).let { it != null && it !in TAG_TYPES }) continue
                    // One that doesn't say what it is must at least have what every element has, its kind (/S,
                    // a name) and the element above it (/P): a damaged tree may lead to a list of resources, a
                    // graphics state, an action or a border, some of which have an /S of their own. The
                    // root must then have something only the root of the tags has.
                    if (!item.containsKey(COSName.TYPE)) {
                        val marked = if (item === top) ROOT_KEYS.any(item::containsKey)
                        else item.getDictionaryObject(COSName.S) is COSName && item.getDictionaryObject(COSName.P).let { it is COSDictionary && it !is COSStream }
                        if (!marked) continue
                    }
                    item.getDictionaryObject(COSName.K)?.let(pending::add)
                    item.clear()
                }
                else -> Unit
            }
        }
    }

    /**
     * Empties the articles in [threads] (the catalog's /Threads): each with its title, author,
     * subject and keywords, and each of its parts (beads), which say where on which page a column
     * of it is.
     */
    fun emptyThreads(threads: COSBase?) {
        val list = threads.resolved() as? COSArray ?: return
        val seen = identitySet<COSBase>()
        for (i in 0 until list.size()) emptyThread(list.getObject(i), seen)
    }

    /**
     * Empties the article [thread] with its parts, and every article and part those lead to: a part
     * names its article (/T), the parts before and after it (/V, /N), round to where they start
     * again. One list of work for both, however long the chain. An article or a part needn't say
     * what it is (/Type), but then it must have what every one has, as the format has it: a part
     * its place on a page (/R, four numbers), an article its first part (/F, which is such a
     * part). A damaged link may lead to something else (a function has an /N, a comment an /F,
     * a look an /R), which stays as it is.
     */
    private fun emptyThread(thread: COSBase?, seen: MutableSet<COSBase>) = emptyArticles(thread, null, seen)

    /** Empties [bead] and those that follow it (/N) and come before it (/V), and the article they are parts of (see [emptyThread]). */
    private fun emptyBeads(bead: COSBase?, seen: MutableSet<COSBase>) = emptyArticles(null, bead, seen)

    /** Whether [item] is a part of an article: it says so, or it says nothing and has a part's place on a page. */
    private fun isBead(item: COSBase?): Boolean {
        if (item !is COSDictionary || item is COSStream) return false
        val type = item.getCOSName(COSName.TYPE)
        return if (type != null) type == BEAD else item.getDictionaryObject(COSName.R) is COSArray
    }

    private fun emptyArticles(thread: COSBase?, bead: COSBase?, seen: MutableSet<COSBase>) {
        val articles = ArrayDeque<COSBase>()
        val parts = ArrayDeque<COSBase>()
        thread.resolved()?.let(articles::add)
        bead.resolved()?.let(parts::add)
        while (articles.isNotEmpty() || parts.isNotEmpty()) {
            if (parts.isNotEmpty()) {
                val part = parts.removeLast() as? COSDictionary ?: continue
                if (!isBead(part)) continue
                if (!seen.add(part)) continue
                part.getDictionaryObject(COSName.N)?.let(parts::add)
                part.getDictionaryObject(COSName.V)?.let(parts::add)
                part.getDictionaryObject(COSName.T)?.let(articles::add)
                part.clear()
                continue
            }
            val article = articles.removeLast() as? COSDictionary ?: continue
            val type = article.getCOSName(COSName.TYPE)
            if (article is COSStream || type != null && type != THREAD || type == null && !isBead(article.getDictionaryObject(COSName.F))) continue
            if (!seen.add(article)) continue
            (article.getDictionaryObject(COSName.I) as? COSDictionary)?.let { if (it !is COSStream) it.clear() }
            article.getDictionaryObject(COSName.F)?.let(parts::add)
            article.clear()
        }
    }

    /**
     * What became of the PDF's named destinations, for [sweep]. Those that led to a redacted page
     * went: each name, as a text ([strings], of the name tree) or as a name ([names], of the older
     * list), with the page it led to, if that is one of [redacted] (and null for a page that is
     * none of the PDF's any more). Those that stay have names that say nothing ([movedStrings],
     * [movedNames]: the old name and the new, see NameCleanup).
     */
    class Renamed(val redacted: Set<COSBase>) {
        val strings = HashMap<String, COSBase?>()
        val names = HashMap<String, COSBase?>()
        val movedStrings = HashMap<String, String>()
        val movedNames = HashMap<String, String>()

        /**
         * What takes the place of [destination] (a link's /Dest, a jump's /D), if it must change:
         * the page alone, the destination's new name, or nothing (for a name that
         * leads nowhere). A text names a destination of
         * the name tree and a name one of the older list; where it isn't in its own, viewers look
         * in the other, and so is it here.
         */
        fun instead(destination: COSBase?): Change? {
            val text = when (destination) {
                is COSString -> destination.string
                is COSName -> destination.name
                // Where on a redacted page a link led (a heading's place, how far in) goes as well.
                is COSArray -> return destination.takeIf { placed(it) }?.getObject(0)?.takeIf { it in redacted }?.let { Change(whole(it)) }
                else -> return null
            }
            // Its own list first, whole: the same name may be in both, for different places.
            for (own in if (destination is COSString) listOf(true, false) else listOf(false, true)) {
                val gone = if (own) strings else names
                if (gone.containsKey(text)) return Change(gone[text]?.let { whole(it) })
                (if (own) movedStrings else movedNames)[text]?.let { fresh -> return Change(if (own) COSString(fresh) else COSName.getPDFName(fresh)) }
            }
            // A name no list has leads nowhere, and may be the heading of a page all the same (the
            // links of a PDF another app split, which kept them and dropped the list): it goes.
            return Change(null)
        }

        /** Whether [destination] says where on its page it leads: anything but the whole page. */
        private fun placed(destination: COSArray): Boolean = (2 until destination.size()).any { destination.getObject(it).let { part -> part != null && part !is COSNull } }

        /** [page] as a destination that says no place on it: a viewer shows it as it shows the page it is on (/XYZ with nothing set). */
        private fun whole(page: COSBase) = COSArray().apply {
            add(page)
            add(COSName.getPDFName("XYZ"))
            repeat(3) { add(COSNull.NULL) }
        }
    }

    /** What [Renamed.instead] gives: the destination to put there, or null to take the entry out. */
    class Change(val destination: COSBase?)

    /**
     * Looks through everything [catalog] still leads to, once the rest of the redaction is done:
     * - a page that isn't one of the PDF's pages ([pages]: its pages and the tree they are listed
     *   in), such as one another app cut out, or hid as a template, and a bookmark, a link or a
     *   form field still leads to, is emptied: it had all its text and pictures, where no box
     *   could be drawn on it;
     * - a link's structure destination (/SD), which leads to a tag, goes (the link still jumps by
     *   its own destination), and so do the article an action opens and its parts;
     * - a link or a jump to a redacted page by the name of a place there ([renamed]) leads to the
     *   page instead: the name can repeat a heading; so does one to a place on such a page; and
     *   one to a place that stays jumps by its new name;
     * - the files attached to a picture or a form (/AF) go, as those attached to pages and
     *   comments do, and so do those attached to a marked part of a page's content (an entry of a
     *   list of resources' /Properties that is a bare list of files, or a named list's /MCAF), a
     *   file kept inside an action that opens or jumps into it, and the sound or film an action
     *   plays in a comment that went with its page.
     * Returns whether a web link that stays gives its address as only a part of one, to be read
     * after the catalog's base address (/URI), which is then still needed.
     */
    fun sweep(catalog: COSDictionary, pages: Set<COSBase>, renamed: Renamed): Boolean {
        var relative = false
        val threads = identitySet<COSBase>()
        val seen = identitySet<COSBase>()
        val pending = ArrayDeque<COSBase>()
        pending += catalog
        while (pending.isNotEmpty()) {
            val item = pending.removeLast().resolved() ?: continue
            when (item) {
                is COSArray -> if (seen.add(item)) for (i in 0 until item.size()) item.get(i)?.let(pending::add)
                is COSDictionary -> {
                    if (!seen.add(item)) continue
                    val type = item.getCOSName(COSName.TYPE)
                    if ((type == COSName.PAGE || type == COSName.PAGES || type == TEMPLATE) && item !in pages && item !is COSStream) {
                        item.clear()
                        continue
                    }
                    val action = item.getCOSName(COSName.S)
                    if (action in GO_TO || item.getDictionaryObject(COSName.D) is COSArray) item.removeItem(STRUCTURE_DESTINATION)
                    // A jump within this PDF: one into another file names a place there.
                    if (action == GO_TO_HERE) replace(item, COSName.D, renamed)
                    if (item.getCOSName(COSName.SUBTYPE) == COSName.getPDFName("Link")) replace(item, COSName.DEST, renamed)
                    if (action == THREAD) {
                        emptyThread(item.getDictionaryObject(COSName.D), threads)
                        emptyBeads(item.getDictionaryObject(COSName.B), threads)
                    }
                    if (action == COSName.URI && (item.getDictionaryObject(COSName.URI) as? COSString)?.let { isRelative(it.string) } == true) relative = true
                    if (action in PLAYING && item !is COSStream) {
                        val target = item.getDictionaryObject(if (action == RENDITION) SHOWN_IN else TARGET_ANNOTATION)
                        if (target is COSDictionary && target.size() == 0) for (key in PLAYED) item.removeItem(key)
                    }
                    if (action in OPENING) (item.getDictionaryObject(COSName.F) as? COSDictionary)?.let { file -> for (key in KEPT_INSIDE) file.removeItem(key) }
                    if (item is COSStream && (item.getCOSName(COSName.SUBTYPE).let { it == COSName.IMAGE || it == COSName.FORM } || item.containsKey(COSName.PATTERN_TYPE))) {
                        item.removeItem(ASSOCIATED_FILES)
                    }
                    // Only the files are taken out of such a list: whatever else an entry holds stays as it is.
                    (item.getDictionaryObject(COSName.PROPERTIES) as? COSDictionary)?.takeIf { it !is COSStream }?.let { lists ->
                        for (entry in lists.values) when (val list = entry.resolved()) {
                            is COSArray -> for (i in list.size() - 1 downTo 0) if (isFile(list.getObject(i))) list.remove(i)
                            is COSDictionary -> if (list !is COSStream) list.removeItem(MARKED_CONTENT_FILES)
                            else -> Unit
                        }
                    }
                    for (value in item.values) pending += value
                }
                else -> Unit
            }
        }
        return relative
    }

    private fun replace(holder: COSDictionary, key: COSName, renamed: Renamed) {
        val change = renamed.instead(holder.getDictionaryObject(key)) ?: return
        if (change.destination == null) holder.removeItem(key) else holder.setItem(key, change.destination)
    }

    /** The page tree under [root] (the catalog's /Pages): every node and every page it lists, down its /Kids. */
    fun pageTree(root: COSBase?): MutableSet<COSBase> {
        val nodes = identitySet<COSBase>()
        val pending = ArrayDeque<COSBase>()
        root.resolved()?.let(pending::add)
        while (pending.isNotEmpty()) {
            val node = pending.removeLast() as? COSDictionary ?: continue
            if (node is COSStream || !nodes.add(node)) continue
            val kids = node.getDictionaryObject(COSName.KIDS) as? COSArray ?: continue
            for (i in 0 until kids.size()) kids.getObject(i)?.let(pending::add)
        }
        return nodes
    }

    /**
     * Takes the list of resources (/Resources) off every node of the page tree ([tree]: its nodes
     * and pages) that none of [staying] takes its resources from. A page without a list of its
     * own takes the one of the nearest node above it that has one; a page turned into a picture
     * has its own, and so needs none.
     */
    fun dropUnusedTreeResources(tree: Set<COSBase>, staying: Collection<COSDictionary>) {
        val needed = identitySet<COSBase>()
        for (page in staying) {
            if (page.getDictionaryObject(COSName.RESOURCES) != null) continue
            var node = page.getDictionaryObject(COSName.PARENT) as? COSDictionary
            var depth = 0
            // Every node up to the one whose list it is: a damaged tree may give the nearest no list a viewer accepts.
            while (node != null && depth++ < 64) {
                needed += node
                node = node.getDictionaryObject(COSName.PARENT) as? COSDictionary
            }
        }
        for (node in tree) {
            if (node !is COSDictionary || node in needed) continue
            val type = node.getCOSName(COSName.TYPE)
            if (type == COSName.PAGES || type == null && node.containsKey(COSName.KIDS)) node.removeItem(COSName.RESOURCES)
        }
    }

    /** Whether [address] is only a part of a web address: one that doesn't start with a scheme (https:, mailto:, …). */
    private fun isRelative(address: String): Boolean {
        val colon = address.indexOf(':')
        if (colon <= 0) return true
        return !(address[0].isLetter() && address.substring(0, colon).all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' })
    }

    /** Whether [item] is a file specification: it says so, or names a file or holds one. */
    private fun isFile(item: COSBase?): Boolean =
        item is COSDictionary && item !is COSStream && (item.getCOSName(COSName.TYPE) == FILE_SPECIFICATION || FILE_KEYS.any(item::containsKey))

    private fun COSBase?.resolved(): COSBase? = if (this is COSObject) `object` else this

    private fun <T> identitySet(): MutableSet<T> = Collections.newSetFromMap(IdentityHashMap())
}
