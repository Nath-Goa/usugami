package io.github.nath_goa.usugami.ui.reader

import android.app.Application
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.isOutOfSpace
import io.github.nath_goa.usugami.core.page.RedactBox
import io.github.nath_goa.usugami.core.text.PageGlyphs
import io.github.nath_goa.usugami.data.files.DownloadsCopy
import io.github.nath_goa.usugami.data.files.PdfFile
import io.github.nath_goa.usugami.data.files.ReaderFiles
import io.github.nath_goa.usugami.data.read.ReaderDocument
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.data.tools.PdfWrongPassword
import io.github.nath_goa.usugami.ui.PdfToolsViewModel
import io.github.nath_goa.usugami.ui.tools.ToolState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

internal inline fun <T> guarded(onFail: (Throwable) -> T, block: () -> T): T = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    onFail(e)
} catch (e: LinkageError) {
    onFail(e)
} catch (e: StackOverflowError) {
    onFail(e)
} catch (e: OutOfMemoryError) {
    onFail(e)
}

/** What Find text has found so far in the PDF the reader shows. */
internal data class Found(
    /** What was searched for; empty when nothing was. */
    val query: String = "",
    /** The matches so far, in page order: each the boxes over its lines, all on one page (see Redactor.find). */
    val matches: List<List<RedactBox>> = emptyList(),
    /** The match Next and Previous stand on: an index into [matches], or -1 while there is none. */
    val current: Int = -1,
    val searching: Boolean = false,
    /** How many pages have been searched, for the bar under the search field. */
    val pagesDone: Int = 0,
    /** How many pages had text that couldn't be read: the pages of the chunks' TextSearch.unread. */
    val unread: Int = 0,
    /**
     * Counts the times a match was marked (the first one found, Next, Previous): the pages follow the
     * match marked each time, also when it is the same match again (the only one, or the same word
     * searched again). Not counted when matches of earlier pages come in before the match marked.
     */
    val moves: Int = 0,
)

/**
 * A PDF showing in the reader: [shown] (the view it is drawn and read from) open as [document], and
 * what Find text found in it. [id] is the reader's PDF's number. Used on the main thread.
 */
internal class ReaderSession(val id: Long, val shown: PdfInput, val document: ReaderDocument, private val vm: PdfToolsViewModel) {
    private val _found = MutableStateFlow(Found())

    /** What Find text found: the matches show as they are found. */
    val found: StateFlow<Found> = _found.asStateFlow()

    /** The search running, if any. */
    private var search: Job? = null

    /**
     * Searches for [query] from page [from] (zero-based) on, then from the first page up to it, CHUNK
     * pages at a time, on the document's own thread (never on the file work's: imports, saves and the
     * next file opened don't wait for it). The match marked is the first one from page [from] on, or
     * the PDF's first when there is none there. A blank query clears. Another search, or stopping,
     * stops this one.
     */
    fun find(query: String, from: Int) {
        search?.cancel()
        search = null
        if (query.isBlank()) {
            _found.value = Found()
            return
        }
        val pageCount = document.pageCount
        val start = from.coerceIn(0, maxOf(0, pageCount - 1))
        // The count of marks goes on, so a search again for the same word follows its first match too.
        _found.value = Found(query, searching = true, moves = _found.value.moves)
        // Known as the search running before it starts: what it finds is shown only while it is.
        val job = vm.viewModelScope.launch(start = CoroutineStart.LAZY) {
            val running = coroutineContext[Job]!!
            guarded(onFail = { failed(running, query) }) {
                // From the page showing to the end, then from the first page up to it.
                for (chunk in chunks(start, pageCount)) {
                    val result = document.find(query, chunk) { running.ensureActive() }
                    // Stopped, or replaced, while the chunk was read: nothing of it is shown.
                    if (search !== running) return@launch
                    if (!merge(chunk, result.matches, result.unread.size)) {
                        vm.message(vm.strings.getString(R.string.reader_find_capped, MAX_MATCHES))
                        return@launch
                    }
                }
                val done = _found.value.copy(searching = false)
                _found.value = done
                if (done.matches.isEmpty()) vm.message(vm.strings.getString(R.string.reader_find_none))
                if (done.unread > 0) vm.pluralMessage(R.plurals.reader_find_unread, done.unread)
            }
        }
        search = job
        job.start()
    }

    /**
     * Adds what the search of [chunk] found: its [matches] go in by page, before those of later
     * pages, and the match marked stays the same one. The first chunk that finds anything marks its
     * first match: from the page the search started at, the nearest; in the pages before it, the
     * PDF's first. Returns false, the search over, when that makes more than MAX_MATCHES: those found
     * first are kept, so the match marked is among them.
     */
    private fun merge(chunk: IntRange, matches: List<List<RedactBox>>, unread: Int): Boolean {
        val now = _found.value
        val room = MAX_MATCHES - now.matches.size
        val capped = matches.size > room
        val added = if (capped) matches.take(room) else matches
        // The chunks are pages apart: the chunk's matches go in as one, after those of earlier pages.
        val at = now.matches.indexOfFirst { it.first().page > chunk.first }.let { if (it < 0) now.matches.size else it }
        val merged = ArrayList<List<RedactBox>>(now.matches.size + added.size).apply {
            addAll(now.matches.subList(0, at))
            addAll(added)
            addAll(now.matches.subList(at, now.matches.size))
        }
        val current = when {
            now.current >= 0 -> if (at <= now.current) now.current + added.size else now.current
            added.isNotEmpty() -> at
            else -> -1
        }
        _found.value = now.copy(
            matches = merged,
            current = current,
            // Followed only when the first match is marked, not each time the match marked shifts.
            moves = if (now.current < 0 && current >= 0) now.moves + 1 else now.moves,
            searching = !capped,
            pagesDone = now.pagesDone + (chunk.last - chunk.first + 1),
            unread = now.unread + unread,
        )
        return !capped
    }

    /** The search by [job] for [query] failed: what it found goes, and the user is told. */
    private fun failed(job: Job, query: String) {
        if (search !== job) return
        _found.value = Found(query)
        vm.message(vm.strings.getString(R.string.redact_find_failed))
    }

    /** Moves to the next ([by] 1) or previous (-1) match, round and round. */
    fun step(by: Int) {
        val now = _found.value
        val count = now.matches.size
        if (count == 0) return
        val next = if (now.current < 0) (if (by > 0) 0 else count - 1) else Math.floorMod(now.current + by, count)
        _found.value = now.copy(current = next, moves = now.moves + 1)
    }

    /**
     * Stops a search and forgets what was found; the PDFBox document the text was read from is closed,
     * unless text is selected (see [selecting]).
     */
    fun stopFinding() {
        search?.cancel()
        search = null
        _found.value = Found()
        if (!selecting) document.releaseText()
    }

    /** The text of the pages asked for last (see [glyphs]), the one asked for last at the end. */
    private val pageGlyphs = LinkedHashMap<Int, PageGlyphs>(GLYPH_PAGES, 0.75f, true)

    /**
     * Page [page]'s text for selecting, read on the document's own thread (after the lot of pages a
     * search reads now, if one runs); kept for the GLYPH_PAGES pages asked for last. Null when it
     * can't be read (a page PDFBox can't read, a font naming an encoding it doesn't have).
     */
    suspend fun glyphs(page: Int): PageGlyphs? {
        pageGlyphs[page]?.let { return it }
        val read = guarded(onFail = { return null }) { document.glyphs(page) }
        pageGlyphs[page] = read
        while (pageGlyphs.size > GLYPH_PAGES) pageGlyphs.remove(pageGlyphs.keys.first())
        return read
    }

    /**
     * Whether text is selected on the pages: while it is, closing the search keeps the PDFBox document
     * the text is read from open. Set by the reader's selection (ReaderSelection).
     */
    var selecting = false
        private set

    /** Text is selected now. */
    fun startSelecting() {
        selecting = true
    }

    /**
     * Text is no longer selected, or a page's text was read and nothing was selected (a long-press on
     * blank paper or a page without text, the screen reader's Copy the text of this page): the text
     * read for selecting is forgotten (dense pages hold megabytes of it), and the PDFBox document it
     * was read from is closed, unless Find text still has a search (it is closed when the search is,
     * see [stopFinding]). Closing a document that isn't open does nothing.
     */
    fun stopSelecting() {
        selecting = false
        pageGlyphs.clear()
        if (search == null && _found.value.query.isEmpty()) document.releaseText()
    }

    fun close() {
        search?.cancel()
        search = null
        document.close()
    }

    companion object {
        /** How many pages are searched at a time. */
        const val CHUNK = 16

        /** The most matches kept. */
        const val MAX_MATCHES = 2000

        /** How many pages' text for selecting is kept. */
        const val GLYPH_PAGES = 24

        /** A PDF of [pageCount] pages from page [start] to its end, then from its first page up to [start], CHUNK pages at a time. */
        fun chunks(start: Int, pageCount: Int): List<IntRange> {
            val chunks = ArrayList<IntRange>()
            for (first in start until pageCount step CHUNK) chunks += first until minOf(first + CHUNK, pageCount)
            for (first in 0 until start step CHUNK) chunks += first until minOf(first + CHUNK, start)
            return chunks
        }
    }
}

/**
 * The password a preview asks for: the result's PDF at [path], named [name], of [pageCount] pages, has
 * one (Protect PDF gave it), and Usugami hasn't kept it. What is typed is held here, in memory, as
 * ProtectState holds Protect PDF's: never in the saved state, rememberSaveable, a Bundle or a PdfInput
 * that is kept. After Android closed Usugami the question comes back empty. Used on the main thread.
 */
internal class PreviewPassword(val path: String, val name: String, val pageCount: Int) {
    /** What is typed into the question. */
    var password by mutableStateOf("")

    /** What was typed is being tried: the PDF is being opened with it. */
    var trying by mutableStateOf(false)

    /** The password tried last didn't open the PDF. */
    var wrong by mutableStateOf(false)
}

/**
 * The reader's own state in the view model (see ToolState): the PDF showing, a finished PDF being
 * looked at (a preview), the password a preview asks for, and where the PDF came from. The PDF showing is the tool slot's PDF
 * (PdfToolsViewModel.inputs), drawn from its view; it goes when that PDF is put away.
 */
internal class ReaderState(
    private val vm: PdfToolsViewModel,
    // What the reader keeps in the saved state goes here, under keys that start with "reader_".
    private val handle: SavedStateHandle,
) : ToolState {
    // Nothing of vm is touched here: the view model makes its states before its file work is ready.

    private val _session = MutableStateFlow<ReaderSession?>(null)

    /** The reader's PDF, once it can be drawn; null until then and once it is put away. */
    val session: StateFlow<ReaderSession?> = _session.asStateFlow()

    /** The job getting a PDF ready to draw, and that PDF's number. */
    private var showJob: Job? = null
    private var showing: Long? = null

    private val _preview = MutableStateFlow<ReaderSession?>(null)

    /**
     * A finished PDF looked at from a result screen (a preview); null when none is. It is not the
     * tool's PDF: clear() leaves it, and it touches neither the tool's PDF nor its result.
     */
    val preview: StateFlow<ReaderSession?> = _preview.asStateFlow()

    /** The job opening a preview, and the path of the file it is (or is being) opened for. */
    private var previewJob: Job? = null
    private var previewing: String? = null

    private val _asking = MutableStateFlow<PreviewPassword?>(null)

    /**
     * The password a preview waits for, of a result's PDF that has one (see [PreviewPassword]); null
     * when it waits for none.
     */
    val asking: StateFlow<PreviewPassword?> = _asking.asStateFlow()

    /** What the screen wants run when the preview can't be shown: the newest it gave (see [openPreview]). */
    private var onPreviewFailed: () -> Unit = {}

    /**
     * The PDF (by its number) that was made of a document opened in the reader, and that document's
     * name ("Report.docx"); null when none was. It says so of that PDF only: a PDF with another number
     * was opened as it is. Not forgotten by clear(): handed to Choose a tool and chosen there again
     * for the reader, it is still the document's PDF. Kept in the saved state.
     */
    val source: StateFlow<Pair<Long, String>?> = handle.getStateFlow(KEY_SOURCE, null)

    /** The PDF [id] was made of the document [name] opened in the reader. */
    fun converted(id: Long, name: String) {
        handle[KEY_SOURCE] = id to name
    }

    private val _handingOver = MutableStateFlow(false)

    /**
     * A copy of the reader's PDF is being made for another app (see [shareCopy]). It is a real copy,
     * which takes a moment for a very large PDF: the reader shows a thin moving bar meanwhile, and a
     * second Share or Open with another app does nothing until it is made.
     */
    val handingOver: StateFlow<Boolean> = _handingOver.asStateFlow()

    /** The copy being made for another app; putting the PDF away (clear()) stops it. */
    private var copyJob: Job? = null

    private val _saving = MutableStateFlow(false)

    /**
     * The reader's PDF is being copied into Downloads (see [saveToDownloads]): the reader shows the
     * thin moving bar meanwhile, as for a copy made for another app, and a second Save to Downloads
     * does nothing until it is saved.
     */
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    /**
     * Gets [input] ready to draw: its view with the watermark kept (previewView(unmark = false)), its
     * pages' sizes, the document. Once per PDF: called again for the same PDF, it does nothing.
     * When it can't be drawn, the user is told and the PDF is put away, which empties the reader.
     */
    fun show(input: PdfInput) {
        if (_session.value?.id == input.id || (showJob?.isActive == true && showing == input.id)) return
        showJob?.cancel()
        _session.value?.close()
        _session.value = null
        showing = input.id
        showJob = vm.viewModelScope.launch {
            openDocument(
                input, _session,
                valid = { showing == input.id && vm.inputs.value.firstOrNull()?.id == input.id },
                onFail = { e -> failed(input, if (e is Exception && e.isOutOfSpace()) R.string.open_no_space else R.string.pdf_import_failed) },
            ) { check ->
                // Without a password, the PDF itself can be drawn, without its comments and form
                // fields; with one, never: on Android 8 the renderer would refuse every PDF after it.
                guarded(onFail = { if (input.password.isEmpty()) input else throw it }) {
                    vm.engine.previewView(input, check, unmark = false)
                }
            }
        }
    }

    /** [input] can't be shown: said, and the PDF put away. Nothing may suspend after it: putting it away cancels this job. */
    private fun failed(input: PdfInput, message: Int) {
        if (showing != input.id || vm.inputs.value.firstOrNull()?.id != input.id) return
        vm.message(vm.strings.getString(message))
        vm.removeInput(input.id)
    }

    /**
     * Opens [file], a result's PDF, for a preview: its view with the watermark kept, as the reader's
     * PDF is shown (when a view can't be made, the file itself). A PDF with a password (a copy Protect
     * PDF made) is asked for it first (see [asking] and [unlockPreview]): nothing of it is read until
     * then. Called again for the same file while it is open, being opened or asked about, it only takes
     * [failed], so it can be called again after a recreation. When the PDF can't be shown, the user is
     * told and the newest [failed] runs.
     */
    fun openPreview(file: PdfFile, failed: () -> Unit) {
        val path = file.file.path
        if (previewing == path && (_preview.value != null || previewJob?.isActive == true || _asking.value != null)) {
            // The screen that asked first may have been made again since (the phone was turned).
            onPreviewFailed = failed
            return
        }
        // With the view of the PDF looked at before, if one still is: it may be a copy without its password.
        closePreview()
        onPreviewFailed = failed
        previewing = path
        if (file.hasPassword) {
            _asking.value = PreviewPassword(path, file.name, file.pageCount)
        } else {
            startPreview(PdfInput(PREVIEW_ID, path, file.name, file.pageCount))
        }
    }

    /**
     * Tries what is typed on the PDF the preview asks about ([asking]): the right password shows its
     * pages, from a view made without it, and the question goes; a wrong one is said in the question,
     * which stays.
     */
    fun unlockPreview() {
        val asked = _asking.value ?: return
        // A second tap, also one in the same frame, finds the first try under way.
        if (asked.trying || asked.password.isEmpty()) return
        asked.trying = true
        asked.wrong = false
        // For this try alone, and never kept: in the saved state it would take the password there. Nor is
        // it ever put in a message, as its toString has the password.
        startPreview(PdfInput(PREVIEW_ID, asked.path, asked.name, asked.pageCount, asked.password))
    }

    /** Opens [input], the preview's PDF, with the password it carries, if any. */
    private fun startPreview(input: PdfInput) {
        val path = input.path
        previewJob = vm.viewModelScope.launch {
            // Nothing is said of a try that was cancelled: PDFBox can't be stopped as it opens a PDF, and
            // what it throws then would be taken for the next question's, about the same PDF.
            openDocument(input, _preview, valid = { previewing == path }, onFail = { if (isActive) failPreview(input, it) }) { check ->
                // A view left from the last preview would show the wrong PDF.
                claimViews(input)
                if (input.password.isEmpty()) {
                    // Without a password, when its view can't be made, it is drawn as it is.
                    guarded(onFail = { input }) { vm.engine.previewView(input, check, unmark = false) }
                } else {
                    // With one, never: on Android 8 the renderer would refuse every PDF after it.
                    vm.engine.unlockedView(input, check)
                }
            }
            // Its pages show: the question goes, and what was typed with it.
            if (isActive && previewing == path && _preview.value != null) forgetPassword()
        }
    }

    private suspend fun openDocument(
        input: PdfInput,
        target: MutableStateFlow<ReaderSession?>,
        valid: () -> Boolean,
        onFail: (Throwable) -> Unit,
        makeView: (check: () -> Unit) -> PdfInput,
    ) {
        val job = currentCoroutineContext()[Job]!!
        var drawn: ParcelFileDescriptor? = null
        var opened: ReaderDocument? = null
        try {
            guarded(onFail) {
                val (view, sizes) = withContext(vm.fileOps) {
                    val check = { job.ensureActive() }
                    val view = makeView(check)
                    check()
                    val (sizes, descriptor) = vm.engine.shownPages(view)
                    // Kept here as the document is below: what this returns is dropped when the job is cancelled.
                    drawn = descriptor
                    view to sizes
                }
                // Opened whatever happens meanwhile, and kept here rather than returned: a result is
                // dropped when this job is cancelled meanwhile, and the document would never be closed.
                withContext(NonCancellable + vm.fileOps) {
                    val descriptor = drawn!!
                    drawn = null
                    opened = ReaderDocument.open(view.file, sizes, descriptor) { vm.engine.load(view.file, "") }
                }
                if (job.isActive && valid()) {
                    target.value = ReaderSession(input.id, view, opened!!, vm)
                    opened = null
                }
            }
        } finally {
            // Not shown: the PDF went, or another took its place, while it was opened.
            opened?.close()
            try {
                drawn?.close()
            } catch (_: IOException) {
            }
        }
    }

    /**
     * The preview of [input] can't be shown. A password that didn't fit is said in the question, which
     * stays for another try. Anything else is said, the preview closes, and what the screen asked for
     * runs. What was thrown is never logged or shown. Nothing may suspend after it: closing the preview
     * cancels this job.
     */
    private fun failPreview(input: PdfInput, e: Throwable) {
        if (previewing != input.path) return
        val asked = _asking.value
        if (e is PdfWrongPassword && asked != null) {
            previewJob = null
            asked.trying = false
            // Not of what was typed since: that hasn't been tried, and may be right.
            asked.wrong = asked.password == input.password
            return
        }
        val failed = onPreviewFailed
        // Its view too, which may have been made before this went wrong: not left to the screen, which
        // may be just being made again.
        closePreview()
        vm.message(vm.strings.getString(if (e is Exception && e.isOutOfSpace()) R.string.open_no_space else R.string.pdf_import_failed))
        failed()
    }

    /**
     * Closes the preview, or stops it being opened or asked about, and deletes its views with the other
     * file work: of a PDF with a password, the view is a copy without it.
     */
    fun closePreview() {
        stopPreview()
        vm.viewModelScope.launch(vm.fileOps) { deletePreviewViews() }
    }

    /**
     * The view model goes: the preview closes, what was typed goes, and the preview's views are deleted
     * after any file work still writing one. Not in the view model's scope, which is cancelled by now;
     * [PdfToolsViewModel.fileOps] still runs what it is given.
     */
    fun viewModelGone() {
        stopPreview()
        CoroutineScope(vm.fileOps).launch { deletePreviewViews() }
    }

    private fun stopPreview() {
        previewJob?.cancel()
        previewJob = null
        previewing = null
        onPreviewFailed = {}
        forgetPassword()
        _preview.value?.close()
        _preview.value = null
    }

    /** The question goes, and what was typed with it. */
    private fun forgetPassword() {
        _asking.value?.password = ""
        _asking.value = null
    }

    /** Before a view of [input], the preview's PDF, is made: the views are this state's now, and one left from before goes. */
    private fun claimViews(input: PdfInput) = synchronized(viewsLock) {
        viewsOf = this
        vm.engine.deleteViews(input)
    }

    /**
     * Deletes the preview's views, unless another view model has made its own since. The views go by
     * the same names in every view model, while [PdfToolsViewModel.fileOps] runs one thing at a time
     * for its own view model only: what an old one deletes late, behind a long save, could be what the
     * next one's preview shows (Usugami closed and opened again at once).
     */
    private fun deletePreviewViews() = synchronized(viewsLock) {
        if (viewsOf == null || viewsOf === this) {
            vm.engine.deleteViews(PdfInput(PREVIEW_ID, "", "", 0))
            viewsOf = null
        }
    }

    /**
     * The reader's file [input] under its own name, to hand to another app (ReaderFiles.shareCopy),
     * made with the other file work; null when it can't be made, or the PDF was put away meanwhile
     * (clear() stops the copy).
     */
    suspend fun shareCopy(input: PdfInput): File? {
        copyJob?.cancel()
        _handingOver.value = true
        val copy = vm.viewModelScope.async(vm.fileOps) { ReaderFiles.shareCopy(vm.getApplication<Application>(), input) { ensureActive() } }
        copyJob = copy
        return try {
            copy.await()
        } catch (e: CancellationException) {
            // The one asking went (the screen did): the copy is no longer wanted. Else the PDF was put away.
            copy.cancel()
            currentCoroutineContext().ensureActive()
            null
        } catch (_: Exception) {
            null
        } finally {
            if (copyJob === copy) {
                copyJob = null
                _handingOver.value = false
            }
        }
    }

    /**
     * Saves the reader's file [input] into Downloads as it was opened (a PDF with a password keeps
     * it), under its own name (ReaderFiles.nameOf), with the other file work, and says the name it got
     * there ("Report (1).pdf" when "Report.pdf" was taken). Saved there already, and still there, it
     * isn't copied again and only says so again: the copy is kept in the saved state, so that holds
     * after Android stopped Usugami too. Once asked for, it is saved even when the PDF is put away
     * meanwhile: the file work that deletes the PDF comes after it. Where Android has no Downloads to
     * save to (before Android 10), it does nothing.
     */
    fun saveToDownloads(input: PdfInput) {
        // One at a time: a second tap, also one in the same frame, finds the save under way.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || _saving.value) return
        _saving.value = true
        vm.viewModelScope.launch {
            try {
                val earlier = handle.get<Triple<Long, String, String>>(KEY_DOWNLOADS)?.takeIf { it.first == input.id }
                val copy = withContext(vm.fileOps) {
                    vm.saver.saveToDownloads(
                        input.file,
                        ReaderFiles.nameOf(input),
                        earlier = earlier?.let { DownloadsCopy(it.second.toUri(), it.third) },
                        hasPassword = input.password.isNotEmpty(),
                    )
                }
                handle[KEY_DOWNLOADS] = Triple(input.id, copy.uri.toString(), copy.name)
                vm.message(vm.strings.getString(R.string.msg_saved_downloads, copy.name))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The storage may be full, or the system cleared the PDF's copy while Usugami was in the background.
                vm.message(vm.strings.getString(R.string.msg_save_failed))
            } finally {
                _saving.value = false
            }
        }
    }

    /**
     * The PDF was put away, or handed to Choose a tool (ToolState.clear): the session is closed, and a
     * copy being made for another app stopped. A save into Downloads goes on (see [saveToDownloads]),
     * and where the PDF was saved there isn't forgotten: handed to Choose a tool and chosen there again
     * for the reader, it is still that PDF. A preview stays: it is not the tool's PDF.
     */
    override fun clear() {
        showJob?.cancel()
        showJob = null
        showing = null
        _session.value?.close()
        _session.value = null
        copyJob?.cancel()
        copyJob = null
        _handingOver.value = false
    }

    private companion object {
        const val KEY_SOURCE = "reader_source"

        /** The PDF saved into Downloads last (its number), and its copy there: its address and its name. */
        const val KEY_DOWNLOADS = "reader_downloads"

        /** The number a preview's PDF goes by: no PDF taken in has a negative number. */
        const val PREVIEW_ID = -2L

        /** The state whose preview's views are on disk, or were being made last; null once they are deleted (see [deletePreviewViews]). */
        var viewsOf: ReaderState? = null
        val viewsLock = Any()
    }
}
