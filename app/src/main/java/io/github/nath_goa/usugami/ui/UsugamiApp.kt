package io.github.nath_goa.usugami.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.OutputType
import io.github.nath_goa.usugami.core.ReadFrom
import io.github.nath_goa.usugami.core.RecentFile
import io.github.nath_goa.usugami.core.ResultKind
import io.github.nath_goa.usugami.core.SharedFiles
import io.github.nath_goa.usugami.core.SharedKind
import io.github.nath_goa.usugami.core.ShortcutPlace
import io.github.nath_goa.usugami.core.ShortcutRules
import io.github.nath_goa.usugami.core.ShortcutScene
import io.github.nath_goa.usugami.core.ShortcutStep
import io.github.nath_goa.usugami.core.ShortcutTarget
import io.github.nath_goa.usugami.core.ZipArchive
import io.github.nath_goa.usugami.core.page.PageGroups
import io.github.nath_goa.usugami.data.AppLanguage
import io.github.nath_goa.usugami.data.AppLanguages
import io.github.nath_goa.usugami.data.Appearance
import io.github.nath_goa.usugami.data.LegalDocument
import io.github.nath_goa.usugami.data.RatePrompts
import io.github.nath_goa.usugami.data.files.PdfFile
import io.github.nath_goa.usugami.data.files.PdfPrinting
import io.github.nath_goa.usugami.data.files.PdfSaver
import io.github.nath_goa.usugami.data.files.RecentFiles
import io.github.nath_goa.usugami.data.image.ImageItem
import io.github.nath_goa.usugami.data.image.ImageStore
import io.github.nath_goa.usugami.data.office.DocumentSorter
import io.github.nath_goa.usugami.data.office.OfficeKind
import io.github.nath_goa.usugami.data.tools.DrawnPdf
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.ui.home.HomeScreen
import io.github.nath_goa.usugami.ui.home.RecentFileActions
import io.github.nath_goa.usugami.ui.home.RecentFilesScreen
import io.github.nath_goa.usugami.ui.home.ShareScreen
import io.github.nath_goa.usugami.ui.kit.QuietButton
import io.github.nath_goa.usugami.ui.kit.Usugami
import io.github.nath_goa.usugami.ui.kit.UsugamiDialog
import io.github.nath_goa.usugami.ui.kit.blockTouches
import io.github.nath_goa.usugami.ui.reader.ReaderActions
import io.github.nath_goa.usugami.ui.reader.ReaderScreen
import io.github.nath_goa.usugami.ui.result.ResultActions
import io.github.nath_goa.usugami.ui.result.ResultScreen
import io.github.nath_goa.usugami.ui.result.ResultWarning
import io.github.nath_goa.usugami.ui.result.ZipProgressDialog
import io.github.nath_goa.usugami.ui.result.copyResultText
import io.github.nath_goa.usugami.ui.result.exportNotesText
import io.github.nath_goa.usugami.ui.result.textPreviewOf
import io.github.nath_goa.usugami.ui.scan.CardSide
import io.github.nath_goa.usugami.ui.scan.ConvertSheet
import io.github.nath_goa.usugami.ui.scan.CropActions
import io.github.nath_goa.usugami.ui.scan.CropScreen
import io.github.nath_goa.usugami.ui.scan.EditorActions
import io.github.nath_goa.usugami.ui.scan.EditorScreen
import io.github.nath_goa.usugami.ui.scan.IdCardScreen
import io.github.nath_goa.usugami.ui.scan.OcrProblemDialog
import io.github.nath_goa.usugami.ui.scan.ProgressDialog
import io.github.nath_goa.usugami.ui.scan.ScanLooksActions
import io.github.nath_goa.usugami.ui.scan.ScanLooksScreen
import io.github.nath_goa.usugami.ui.scan.ScanPhotosActions
import io.github.nath_goa.usugami.ui.scan.ScanPhotosScreen
import io.github.nath_goa.usugami.ui.settings.AboutScreen
import io.github.nath_goa.usugami.ui.settings.DONATE_URL
import io.github.nath_goa.usugami.ui.settings.DonateScreen
import io.github.nath_goa.usugami.ui.settings.FeedbackDialog
import io.github.nath_goa.usugami.ui.settings.GitHubSponsorsScreen
import io.github.nath_goa.usugami.ui.settings.LanguageScreen
import io.github.nath_goa.usugami.ui.settings.LegalDocumentScreen
import io.github.nath_goa.usugami.ui.settings.RATE_WAIT_MS
import io.github.nath_goa.usugami.ui.settings.RateDialog
import io.github.nath_goa.usugami.ui.settings.SOURCE_CODE_URL
import io.github.nath_goa.usugami.ui.settings.SettingsScreen
import io.github.nath_goa.usugami.ui.settings.openRatePage
import io.github.nath_goa.usugami.ui.tools.PasswordDialog
import io.github.nath_goa.usugami.ui.tools.PdfToolScreen
import io.github.nath_goa.usugami.ui.tools.RedoWorkingDialog
import io.github.nath_goa.usugami.ui.tools.ToolAction
import io.github.nath_goa.usugami.ui.tools.TranslateNotes
import io.github.nath_goa.usugami.ui.tools.documentNotesText
import io.github.nath_goa.usugami.ui.tools.translateFeature
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream

/** Only Standard supplies these resources and composables. */
internal class TranslateFeature(
    @param:StringRes val title: Int,
    @param:StringRes val detail: Int,
    @param:StringRes val keywords: Int,
    @param:StringRes val action: Int,
    val options: @Composable (PdfInput, PdfInput, PdfToolsViewModel, ToolAction) -> Unit,
    val notes: @Composable (TranslateNotes?) -> String?,
)

@Composable
fun UsugamiApp(
    vm: MainViewModel,
    onChooseLanguage: (AppLanguage) -> Unit,
    onChooseAppearance: (Appearance) -> Unit,
    /** Puts Usugami behind the app that was showing before it; false when it can't. */
    onLeaveToBack: () -> Boolean,
    /**
     * Opens Android's print screen for the PDF the function gives, under the name given; false when
     * printing couldn't be started. It goes through the activity, which only it can (see MainActivity.print).
     */
    onPrint: (name: String, open: () -> InputStream) -> Boolean,
) {
    val context = LocalContext.current
    // The first time Usugami opens, it asks for a language before anything else. Choosing one
    // usually recreates the activity in that language; this state carries over, so Home follows.
    var languageChosen by rememberSaveable { mutableStateOf(AppLanguages.isChosen(context)) }
    if (!languageChosen) {
        LanguageScreen { language ->
            languageChosen = true
            onChooseLanguage(language)
        }
        return
    }
    val pdfVm: PdfToolsViewModel = viewModel()
    val items by vm.items.collectAsStateWithLifecycle()
    val layout by vm.layout.collectAsStateWithLifecycle()
    val merge by vm.merge.collectAsStateWithLifecycle()
    val pictures by vm.pictureCompression.collectAsStateWithLifecycle()
    val pendingImports by vm.pendingImports.collectAsStateWithLifecycle()
    val crop by vm.crop.collectAsStateWithLifecycle()
    val openingCrop by vm.openingCrop.collectAsStateWithLifecycle()
    val cameraOpen by vm.cameraOpen.collectAsStateWithLifecycle()
    // The scan going on, from its photos to its pages' looks.
    val scan by vm.scan.collectAsStateWithLifecycle()
    val photosAdding by vm.photosAdding.collectAsStateWithLifecycle()
    // The ID card being scanned, while Home's ID card flow goes on.
    val card by vm.card.collectAsStateWithLifecycle()
    val cropping by vm.cropping.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val cancelling by vm.cancelling.collectAsStateWithLifecycle()
    val ocrProblem by vm.ocrProblem.collectAsStateWithLifecycle()
    val result by vm.result.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val busySaving by vm.busySaving.collectAsStateWithLifecycle()
    val pdfResult by pdfVm.result.collectAsStateWithLifecycle()
    val pdfProcessing by pdfVm.processing.collectAsStateWithLifecycle()
    val pdfSaved by pdfVm.saved.collectAsStateWithLifecycle()
    val pdfSaving by pdfVm.saving.collectAsStateWithLifecycle()
    val pdfSavedFiles by pdfVm.savedFiles.collectAsStateWithLifecycle()
    val pdfPasswordRemoved by pdfVm.passwordRemoved.collectAsStateWithLifecycle()
    val redactFontsTell by pdfVm.redactFontsTell.collectAsStateWithLifecycle()
    val everyPage by pdfVm.redactEveryPage.collectAsStateWithLifecycle()
    val finding by pdfVm.finding.collectAsStateWithLifecycle()
    val fromPdfNotes by pdfVm.fromPdf.notes.collectAsStateWithLifecycle()
    val fromPdfOcrProblem by pdfVm.fromPdf.ocrProblem.collectAsStateWithLifecycle()
    val documentNotes by pdfVm.document.notes.collectAsStateWithLifecycle()
    val documentOcrProblem by pdfVm.document.ocrProblem.collectAsStateWithLifecycle()
    val translateNotes by pdfVm.translate.notes.collectAsStateWithLifecycle()
    val zipProgress by vm.zipProgress.collectAsStateWithLifecycle()
    val pdfZipProgress by pdfVm.zipProgress.collectAsStateWithLifecycle()
    // One setting for the whole app: either view model gives it.
    val mark by vm.mark.collectAsStateWithLifecycle()
    val marking by vm.marking.collectAsStateWithLifecycle()
    val pdfMarking by pdfVm.marking.collectAsStateWithLifecycle()
    val markPreview by vm.markPreview.collectAsStateWithLifecycle()
    val pdfMarkPreview by pdfVm.markPreview.collectAsStateWithLifecycle()
    val sharedFiles by vm.sharedFiles.collectAsStateWithLifecycle()
    val sharing by vm.sharing.collectAsStateWithLifecycle()
    val pdfInputs by pdfVm.inputs.collectAsStateWithLifecycle()
    val pdfLocked by pdfVm.locked.collectAsStateWithLifecycle()
    val pdfImporting by pdfVm.importing.collectAsStateWithLifecycle()
    val pdfDocuments by pdfVm.documents.collectAsStateWithLifecycle()
    // A file opened (from another app, or Home) is being copied in for the reader, or waits for it.
    val reading by vm.reading.collectAsStateWithLifecycle()
    // The PDF the reader made of a document opened, and the PDF it shows (for Print).
    val readerSource by pdfVm.reader.source.collectAsStateWithLifecycle()
    val readerSession by pdfVm.reader.session.collectAsStateWithLifecycle()
    val recent = remember(context) { RecentFiles.of(context) }
    val recentFiles by recent.files.collectAsStateWithLifecycle()

    var route by rememberSaveable { mutableStateOf(if (vm.items.value.isNotEmpty()) "images" else "home") }

    val snackbar = remember { SnackbarHostState() }
    // Given to a screen while it animates away, so a message never shows on two screens at once.
    val idleSnackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }
    LaunchedEffect(pdfVm) {
        // A long message (several files that couldn't be made, and why) stays
        // until it is closed: nobody reads a paragraph in the four seconds a short one shows.
        pdfVm.messages.collect {
            val long = it.length > LONG_MESSAGE
            snackbar.showSnackbar(it, withDismissAction = long, duration = if (long) SnackbarDuration.Indefinite else SnackbarDuration.Short)
        }
    }
    // Android closed Usugami while it took in files shared to it, which are gone: said once. Taken in
    // by the reader, it was a file opened, and is said as one (each is asked, so that each is said once).
    LaunchedEffect(vm, pdfVm) {
        val shared = vm.takeShareInterrupted()
        val taking = pdfVm.takeShareInterrupted()
        val opened = vm.takeOpenInterrupted()
        val reader = route == "reader"
        if (shared || (taking && !reader)) vm.showMessage(R.string.msg_share_interrupted)
        if (opened || (taking && reader)) vm.showMessage(R.string.reader_open_interrupted)
    }
    // A ZIP file of the result's PDFs is shared once it is ready, while Usugami is on screen: an app
    // in the background can't open the share screen.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(vm, pdfVm, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            merge(vm.zipShares.map { it to ResultKind.IMAGES_TO_PDF }, pdfVm.zipShares.map { it to ResultKind.PDF_TOOL }).collect { (intent, of) ->
                try {
                    context.startActivity(intent)
                    RatePrompts.resultUsed(context, of)
                } catch (_: ActivityNotFoundException) {
                    vm.showMessage(R.string.msg_no_share_app)
                }
            }
        }
    }
    // Set when images were shared while a PDF tool had a PDF that would be lost by leaving it.
    var confirmLeavePdf by rememberSaveable { mutableStateOf(false) }
    // The user chose to stay with that PDF: more shared images don't ask again until they leave the tool.
    var stayOnPdf by rememberSaveable { mutableStateOf(false) }
    // What was done to a tool's PDF is asked about before it is thrown away: "leave" when leaving the
    // tool, "remove" when removing its PDF, "tools" when the reader's Tools leaves it for Choose a tool.
    var discardWork by rememberSaveable { mutableStateOf<String?>(null) }
    // Set when PDFs or documents were shared while a PDF tool had a PDF that would be lost by leaving it.
    var confirmShare by rememberSaveable { mutableStateOf(false) }
    // The launcher shortcut used (its ShortcutTarget's id) while a PDF tool had work that opening the
    // shortcut's screen would throw away: asked about first (see shortcutScene).
    var confirmShortcut by rememberSaveable { mutableStateOf<String?>(null) }
    // The tool showing was opened from Choose a tool, which it goes back to.
    var toolFromShare by rememberSaveable { mutableStateOf(false) }
    // The converter showing was opened for Word, PowerPoint, Excel or EPUB files shared to Usugami.
    var docsFromShare by rememberSaveable { mutableStateOf(false) }
    // Said once that the files shared open when the PDF being made is done.
    var toldShareWaits by rememberSaveable { mutableStateOf(false) }
    // Where the file in the reader was opened from (a ReadFrom's name), which is where Back leads;
    // null for a PDF chosen on Choose a tool.
    var readerFrom by rememberSaveable { mutableStateOf<String?>(null) }
    // Back left the reader for the app that opened its file: Usugami is stepping behind that app,
    // and the reader is put away once it no longer shows (see finishLeaving).
    var leavingToSender by rememberSaveable { mutableStateOf(false) }
    // The path of the result's PDF being looked at in a preview (a result screen's Open); null when none is.
    var previewing by rememberSaveable { mutableStateOf<String?>(null) }
    // Counts the previews opened. Each is a screen of its own, also when one is opened while the last is
    // still sliding away: it shows "Opening…" and then its own PDF, from its first page.
    var previewOpening by rememberSaveable { mutableIntStateOf(0) }
    // Back in the editor asks whether to discard its images. Files shared meanwhile open another
    // screen, which the question doesn't belong to: it goes.
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(route) {
        if (route != "images") confirmDiscard = false
        if (!isPdfToolRoute(route)) {
            confirmLeavePdf = false
            stayOnPdf = false
            discardWork = null
            confirmShare = false
            confirmShortcut = null
        }
    }
    // How many images there were when the list last changed. Restored with the activity, so the list
    // restored with it (after a rotation, a new language or theme, or Android restarting Usugami) isn't
    // taken for images just shared, which would leave the screen showing for the editor.
    var imagesSeen by rememberSaveable { mutableIntStateOf(vm.items.value.size) }
    LaunchedEffect(items.size) {
        val arrived = items.size > imagesSeen
        imagesSeen = items.size
        // Images shared from another app can arrive on any screen, a PDF tool's included: show them.
        // Leaving a tool discards its PDF, so ask first while one is being made, isn't saved yet, or
        // has work on it that would be lost.
        if (!arrived || route == "images" || stayOnPdf) return@LaunchedEffect
        // Not while files shared to Usugami are waiting or being copied in, or are open on Choose a tool,
        // a tool opened from it, or the converter documents shared opened (also while it still takes them
        // in): they would go. The images wait in the editor, which Back from there leads to.
        val tool = PdfTool.entries.firstOrNull { it.name.equals(route, ignoreCase = true) }
        val sharedDocumentsOpen = docsFromShare && (pdfVm.documents.value.isNotEmpty() || pdfVm.importing.value)
        val sharedFilesOpen = route == "share" || tool != null && (toolFromShare || sharedDocumentsOpen)
        if (sharedFilesOpen || vm.sharedFiles.value.isNotEmpty() || vm.sharing.value != null) return@LaunchedEffect
        val unsavedPdf = pdfVm.processing.value ||
            (if (pdfVm.result.value != null) !pdfVm.saved.value else tool != null && pdfVm.hasUnsavedWork(tool))
        if (tool != null && unsavedPdf) confirmLeavePdf = true else route = "images"
    }

    // Home's Scan document opened the editor, which hasn't been left since (see where it ends, below).
    // Empty again (Start over on the scan's PDF, or its pages removed), it is still a scan's: the
    // images picked with its Photos and Files are cropped one after another and given their filters,
    // as those picked with Home's Upload images are. With pages in it, the images picked join them as
    // they are, as in an editor opened any other way.
    var editorForScan by rememberSaveable { mutableStateOf(false) }

    /** The images picked in the editor, at [uris]: a scan's in an empty editor that is one's (see [editorForScan]), else added as they are. */
    fun addPicked(uris: List<Uri>) {
        if (editorForScan && vm.items.value.isEmpty() && vm.pendingImports.value == 0) vm.scanImages(uris) else vm.addImages(uris)
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { addPicked(it) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { addPicked(it) }
    // The editor was opened by Home's Scan document, whose scan is still going on.
    var scanFromHome by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(route) {
        // Files shared to Usugami meanwhile open their tool, or Choose a tool, over the scan, and Back
        // from there comes back to it: it is still the scan from Home.
        val sharedOver = (route == "share" || isPdfToolRoute(route)) && vm.scanUnderWay()
        if (route != "images" && !sharedOver) scanFromHome = false
    }
    // Once the camera and the scan's screens have closed, the scan from Home is over. With a page in
    // the editor, the editor is as it always is from then on, also when the user removes that page
    // while it is still being cropped. With no page, once nothing is still being added, it goes back to
    // Home rather than to an empty editor: the camera closed without a photo, the photos discarded, or
    // nothing picked could be added. The view model is asked as it is now: its flows reach the screen
    // one at a time.
    LaunchedEffect(scanFromHome, route, items.isEmpty(), pendingImports, openingCrop, crop, scan, cameraOpen, card) {
        if (!scanFromHome || route != "images" || vm.scanUnderWay()) return@LaunchedEffect
        if (vm.items.value.isNotEmpty()) scanFromHome = false else if (vm.pendingImports.value == 0) route = "home"
    }
    // An ID card flow is never left behind Home (see afterTool), where nothing could show it again.
    LaunchedEffect(route) { if (route == "home") vm.endCard() }
    // Scan document's Upload images: the images picked are added, cropped one after another, then
    // given their looks. Nothing picked leaves Home as it was.
    val scanPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        if (uris.isNotEmpty()) {
            vm.scanImages(uris)
            if (route == "home") {
                route = "images"
                scanFromHome = true
                editorForScan = true
            }
        }
    }
    // The ID card flow's Choose image: one image, the side its prompt asks for.
    val cardPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.cardImage(uri) }
    // The phone's own camera app takes the photos, into a file Usugami gives it: Usugami needs no
    // camera permission. Also when Android closed Usugami while it was open, this comes back.
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture(), vm::photoTaken)
    // The PDF tool whose picker is open. What is picked goes to that tool while it shows, and not to
    // Home or another tool when the user left before the picker covered Usugami.
    var pickingFor by rememberSaveable { mutableStateOf<String?>(null) }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && route == pickingFor) pdfVm.addPdfs(listOf(uri), replace = true)
    }
    val pdfMultiPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (route == pickingFor) pdfVm.addPdfs(uris, replace = false)
    }
    // Reorganize PDF's "Add pages": one more PDF, whose pages go where the tool said.
    val pdfAddPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && route == pickingFor) pdfVm.addPdfs(listOf(uri), replace = false)
    }
    // Annotate's pictures (the reader's), from the system photo picker (or the file picker where there is none).
    val picturePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && route == pickingFor) pdfVm.addPicture(uri)
    }
    // For Word, PowerPoint, Excel and EPUB to PDF: the tool showing says which kind of file it takes.
    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val kind = PdfTool.entries.firstOrNull { it.name.equals(route, ignoreCase = true) }?.officeKind
        if (kind != null && route == pickingFor) pdfVm.addDocuments(uris, kind)
    }
    // "Save as" for one file of a result, offered as what it is: a PDF, an image or a text file.
    val createDocument = rememberLauncherForActivityResult(CreateFileDocument()) { uri ->
        if (uri != null) {
            if (route == "images") vm.saveTo(uri) else pdfVm.saveTo(uri)
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            if (route == "images") vm.saveToFolder(uri) else pdfVm.saveToFolder(uri)
        }
    }
    val createZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ZipArchive.MIME)) { uri ->
        if (uri != null) {
            if (route == "images") vm.saveZipTo(uri) else pdfVm.saveZipTo(uri)
        }
    }
    // Home's Documents to PDF: the files picked are sorted by kind, then open their converter (see
    // vm.pickedDocuments). Not when the user left Home before the picker covered Usugami.
    val documentsPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (route == "home" && pickingFor == "home") vm.pickDocuments(uris)
    }
    // Home's Read and annotate: the file picked opens in the reader. Nothing picked leaves Home as it was.
    val openPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && route == "home" && pickingFor == "home") vm.open(uri, null, ReadFrom.HOME)
    }

    // Images shared while the user stayed with a tool's PDF wait for them in the editor, and an ID card
    // flow or a scan (a tool opened over it for files shared or opened) waits there too, also a scan
    // whose first photo is still in the camera app.
    fun afterTool(): String =
        if (vm.items.value.isNotEmpty() || vm.pendingImports.value > 0 || vm.card.value != null || vm.scan.value != null) "images" else "home"

    // The editor Scan document opened is left once Home shows, or a tool opened over it while it held
    // nothing, which Back from there doesn't lead back to: opened again, it adds images as they are.
    LaunchedEffect(route) {
        if (route == "home" || (route != "images" && afterTool() == "home")) editorForScan = false
    }

    /**
     * Where the shared files waiting, or else being copied in, open (see [sharedRoute]); null for none.
     * A file opened, coming in or waiting, opens in the reader.
     */
    fun shareTarget(): String? {
        if (vm.reading.value != null) return "reader"
        return sharedRoute(SharedFiles.chosen(vm.sharedFiles.value.map { it.kind }) ?: vm.sharing.value)
    }

    /** Usugami went behind the app whose file it showed: the reader is put away, and its file freed. */
    fun finishLeaving() {
        if (!leavingToSender) return
        leavingToSender = false
        if (route == "reader") {
            route = afterTool()
            pdfVm.reset()
        }
    }

    // Another app's screen opens once per burst of taps (see ScreenOpener).
    val opener = remember { ScreenOpener() }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> opener.covered()
                Lifecycle.Event.ON_RESUME -> opener.back()
                Lifecycle.Event.ON_STOP -> {
                    // Files may be deleted, moved or renamed while Usugami is away.
                    recent.checkAgain()
                    finishLeaving()
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    /**
     * Starts another app's screen with [block]; [noApp] is shown when no app can handle it. A tap
     * while one is already on its way does nothing.
     */
    fun launch(@StringRes noApp: Int, block: () -> Unit) {
        if (!opener.open()) return
        try {
            block()
        } catch (_: ActivityNotFoundException) {
            opener.notOpened()
            vm.showMessage(noApp)
        }
    }

    /**
     * Opens the share screen for the files of the result [of], which [intent] gives, as [launch]
     * does. Opening it counts as sharing (Usugami doesn't ask Android which app, if any, was then
     * picked): Usugami may now ask to be rated (see RatePrompts).
     */
    fun shareResult(@StringRes noApp: Int, of: ResultKind, intent: () -> Intent) = launch(noApp) {
        context.startActivity(intent())
        RatePrompts.resultUsed(context, of)
    }

    fun openSourceCode() = launch(R.string.msg_no_browser) { context.startActivity(Intent(Intent.ACTION_VIEW, SOURCE_CODE_URL.toUri())) }

    fun openDonate() = launch(R.string.msg_no_browser) { context.startActivity(Intent(Intent.ACTION_VIEW, DONATE_URL.toUri())) }

    // No Print anywhere on a phone without printing.
    val canPrint = remember(context) { PdfPrinting.available(context) }
    val scope = rememberCoroutineScope()

    /**
     * Opens Android's print screen for a PDF, once per burst of taps (see ScreenOpener). [open] gives it
     * as Android can draw all of it (see [DrawnPdf.stream]).
     */
    fun startPrint(name: String, open: () -> InputStream) {
        if (!opener.open()) return
        if (!onPrint(name, open)) {
            opener.notOpened()
            vm.showMessage(R.string.msg_no_printing)
        }
    }

    // The listed file Usugami found it can no longer open, whose dialog shows.
    var lostFile by rememberSaveable { mutableStateOf<String?>(null) }

    /**
     * Starts another app's screen for a listed file with [intent], as [launch] does. When Usugami's
     * access to the file has ended, the system refuses to pass it on: a dialog says so instead.
     */
    fun launchRecent(file: RecentFile, @StringRes noApp: Int, intent: () -> Intent) {
        if (file.uri in recent.unreachable.value) {
            lostFile = file.uri
            return
        }
        launch(noApp) {
            try {
                context.startActivity(intent())
            } catch (_: SecurityException) {
                opener.notOpened()
                lostFile = file.uri
            }
        }
    }

    /** Prints a listed file; one Usugami can no longer read gets the dialog that says so, as Open does. */
    fun printRecent(file: RecentFile) {
        // Not offered for a PDF that needs a password, which the print screen couldn't read.
        if (file.hasPassword) return
        if (file.uri in recent.unreachable.value) {
            lostFile = file.uri
            return
        }
        scope.launch {
            // Looked at first, off the main thread, so the print screen never opens on a file that has gone.
            val readable = withContext(Dispatchers.IO) { recent.canRead(file) }
            // The user may have left the list, or Usugami, meanwhile: neither the print screen nor the dialog
            // opens over another screen or app. Print is tapped again once back.
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || (route != "home" && route != "recent")) return@launch
            if (readable) startPrint(file.name) { DrawnPdf.stream { recent.open(file) } } else lostFile = file.uri
        }
    }

    val recentActions = RecentFileActions(
        // A PDF opens in the reader, and Back leads back to the list it was tapped in. Other files (a ZIP
        // file, images, text) open in another app, as before: Usugami doesn't open those.
        open = { file ->
            if (file.type != PdfSaver.PDF_MIME) {
                launchRecent(file, noAppToOpen(file.type)) { recent.viewIntent(file) }
            } else if (file.uri in recent.unreachable.value) {
                lostFile = file.uri
            } else {
                vm.open(file.uri.toUri(), file.type, if (route == "recent") ReadFrom.RECENT else ReadFrom.HOME)
            }
        },
        // As for a tool's result; a ZIP file keeps the message it had.
        share = { file ->
            val noApp = if (OutputType.ofMime(file.type) == OutputType.PDF) R.string.msg_no_share_app else R.string.msg_no_share_app_files
            launchRecent(file, noApp) { recent.shareIntent(file) }
        },
        remove = recent::remove,
        print = if (canPrint) ::printRecent else null,
    )

    /**
     * Opens the camera app to take a photo: for a page, the scan's next photo (a scan starts with it
     * if none is going on), which its photos show when it comes back; during the ID card flow, the
     * side it asks for, which is cropped when it comes back. Returns whether it opened.
     */
    fun takePhoto(): Boolean {
        if (!opener.open()) return false
        // The scan is in the saved state before the camera opens: the photo may come back after
        // Android has started Usugami again, and it goes to the scan.
        if (vm.card.value == null && !vm.startScan()) {
            opener.notOpened()
            return false
        }
        try {
            camera.launch(vm.newCapture())
            return true
        } catch (_: ActivityNotFoundException) {
            opener.notOpened()
            vm.photoTaken(false)
            vm.showMessage(R.string.msg_no_camera)
            return false
        }
    }

    // A tool's choices (its options, a signature's place) are kept while its result shows, so
    // "Back to editing" returns to them. Opening the tool from Home starts afresh.
    val toolStates = rememberSaveableStateHolder()
    // Counts the tools opened from Home. Each opening is a screen of its own, with choices of its own,
    // also when a tool is opened again while its last screen is still sliding away.
    var toolOpening by rememberSaveable { mutableIntStateOf(0) }
    // What the crop screen chose for its page (the corners moved, the step, the look), and what a
    // scan's other screens show, is kept while files shared to Usugami open their tool over them, so
    // Back returns to the page as it was left.
    val cropStates = rememberSaveableStateHolder()
    // Counts the times the crop screen, or a scan, opened. Each is a screen of its own (a scan's
    // stages one each), whose choices are forgotten once its pages are done with: not between a
    // scan's stages, which go back and forth.
    var cropOpening by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(crop == null && scan == null) {
        if (crop == null && scan == null) {
            ScanScreens.forEach { cropStates.removeState(scanStateKey(it, cropOpening)) }
            cropOpening++
        }
    }

    /** Opens [target] for files shared to Usugami. What showed goes, as when a tool is opened from Home. */
    fun openForShare(target: String) {
        pdfVm.reset()
        if (target != "share") {
            toolStates.removeState(toolStateKey(toolOpening))
            toolOpening++
        }
        toolFromShare = false
        docsFromShare = target != "share"
        // The reader is left for where its file was opened from.
        readerFrom = if (target == "reader") vm.reading.value else null
        leavingToSender = false
        toldShareWaits = false
        // What was asked about the last tool, and the choice to stay with its PDF, go with it: also when
        // a converter opens, a tool's route, which doesn't clear them as other routes do.
        stayOnPdf = false
        confirmLeavePdf = false
        discardWork = null
        confirmShare = false
        confirmDiscard = false
        confirmShortcut = null
        route = target
    }

    /** Opens [tool] from Home, empty: the last tool's choices are forgotten. */
    fun openTool(tool: PdfTool) {
        pdfVm.reset()
        // The last tool's choices are forgotten, also while its screen is still sliding away.
        toolStates.removeState(toolStateKey(toolOpening))
        toolOpening++
        toolFromShare = false
        docsFromShare = false
        route = tool.name.lowercase()
    }

    /** Starts a scan from Home: the camera opens over the scan's photos, where its photo is added. */
    fun startScan() {
        if (takePhoto()) {
            route = "images"
            scanFromHome = true
            editorForScan = true
        }
    }

    /**
     * After [step], which may end the scan (its photos discarded, its last photo removed or discarded,
     * its cropping stopped before an image came): a scan from Home that kept nothing goes straight
     * back Home, in the same step, not by way of the empty editor, as the end of a scan would a moment
     * later.
     */
    fun leavingScan(step: () -> Unit) {
        step()
        if (scanFromHome && route == "images" && vm.items.value.isEmpty() && vm.pendingImports.value == 0 && !vm.scanUnderWay()) route = "home"
    }

    /** Where Usugami is for a launcher shortcut used now (see ShortcutRules). The view models are asked as they are now. */
    fun shortcutScene(): ShortcutScene {
        // The reader's route gives PdfTool.READER: a tool here, whose file only being read is put away.
        val tool = PdfTool.entries.firstOrNull { it.name.equals(route, ignoreCase = true) }
        return ShortcutScene(
            place = when {
                tool != null -> ShortcutPlace.TOOL
                route == "images" -> ShortcutPlace.EDITOR
                route == "share" -> ShortcutPlace.CHOOSE_TOOL
                else -> ShortcutPlace.HOME
            },
            working = pdfVm.processing.value || vm.progress.value != null,
            // Files shared are waiting or being copied in, a file opened is on its way to the reader, or a
            // "Discard?" question shows: those come first.
            waiting = vm.sharedFiles.value.isNotEmpty() || vm.sharing.value != null || vm.reading.value != null ||
                confirmShare || confirmLeavePdf || discardWork != null || confirmDiscard || confirmShortcut != null,
            // As files shared to Usugami ask: over a result not saved yet, or work done on the tool's PDF (in
            // the reader, Annotate's additions not saved).
            unsaved = tool != null && (if (pdfVm.result.value != null) !pdfVm.saved.value else pdfVm.hasUnsavedWork(tool)),
            // No photo is added while a scan's page is still on its way (the camera, a scan's stages).
            editorIdle = route == "images" && vm.result.value == null && !vm.scanUnderWay(),
        )
    }

    /**
     * Opens [target]'s screen for a launcher shortcut, as its Home tile or Scan document's Take photo
     * does. What showed goes, as Back would let it go; the images in the editor wait there for Back.
     */
    fun runShortcut(target: ShortcutTarget) {
        // Choose a tool's PDFs go, as Back from it lets them go (the screen opened frees them).
        if (route == "share") vm.dropShares()
        stayOnPdf = false
        confirmLeavePdf = false
        discardWork = null
        confirmShare = false
        confirmDiscard = false
        confirmShortcut = null
        when (target) {
            // A scan still going on behind a tool or Choose a tool (its photos, the crop screen, the
            // looks) is shown again: there is one scan at a time. Otherwise the camera opens; with no
            // camera app, Usugami says so and stays where it was.
            ShortcutTarget.SCAN -> if (vm.scanUnderWay()) {
                toolFromShare = false
                docsFromShare = false
                route = "images"
            } else {
                startScan()
            }
            // A tool left for the editor frees its files once the editor has settled.
            ShortcutTarget.IMAGES -> {
                toolFromShare = false
                docsFromShare = false
                route = "images"
            }
            ShortcutTarget.MERGE -> openTool(PdfTool.MERGE)
            ShortcutTarget.COMPRESS -> openTool(PdfTool.COMPRESS)
        }
    }

    // A launcher shortcut used (see MainActivity.handleShortcut) is acted on once Usugami shows, then
    // forgotten. Declared after the effect that lets taps open screens again once Usugami is back
    // (opener), so that the camera the Scan shortcut asks for opens also when Usugami was in the background.
    LaunchedEffect(vm, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            vm.shortcut.collect { pending ->
                if (pending == null) return@collect
                val target = vm.takeShortcut() ?: return@collect
                when (ShortcutRules.step(target, shortcutScene())) {
                    ShortcutStep.OPEN -> runShortcut(target)
                    // As the editor's own Take photo: a scan whose pages join its images.
                    ShortcutStep.ADD_PHOTO -> takePhoto()
                    ShortcutStep.ASK -> confirmShortcut = target.id
                    // Not remembered: it would ask "Discard?" minutes later, when the job ends.
                    ShortcutStep.BUSY -> vm.showMessage(R.string.shortcut_busy)
                    ShortcutStep.STAY -> Unit
                }
            }
        }
    }

    // Documents to PDF opens the matching converter. Back from it goes Home.
    val pickedDocuments by vm.pickedDocuments.collectAsStateWithLifecycle()
    LaunchedEffect(pickedDocuments) {
        val pick = vm.takePickedDocuments() ?: return@LaunchedEffect
        // Only from Home, where they were picked: the user may have opened something else while they were sorted.
        if (route != "home") return@LaunchedEffect
        val tool = PdfTool.entries.first { it.name.equals(sharedRoute(pick.kind), ignoreCase = true) }
        openTool(tool)
        pdfVm.addDocuments(pick.uris, tool.officeKind!!)
    }

    /**
     * Leaves the PDF tool showing: for the files shared meanwhile, if any; else for Choose a tool if the
     * tool was opened from it, with its PDFs (the images shared meanwhile wait, as Back from there
     * leads to them); else for those images, in the editor; else for Home.
     */
    fun exitTool(toSender: Boolean = true) {
        val target = shareTarget()
        // Leaving the tool shared files are being copied in for, the user doesn't want them any more.
        // The reader, left while a file opened meanwhile waits, shows that file; left before its own
        // file came in, that file is no longer wanted.
        val another = target == "reader" && route == "reader" && pdfVm.readerHasFile
        if (target == route && !another) vm.dropShares() else if (target != null) return openForShare(target)
        docsFromShare = false
        val tool = PdfTool.entries.firstOrNull { it.name.equals(route, ignoreCase = true) }
        val reader = tool == PdfTool.READER && !toolFromShare
        val next = when {
            toolFromShare && tool != null && (pdfVm.inputs.value.isNotEmpty() || pdfVm.locked.value.isNotEmpty()) -> {
                pdfVm.clearToolWork(tool)
                "share"
            }
            reader && readerFrom == ReadFrom.RECENT.name -> "recent"
            else -> afterTool()
        }
        // A file another app opened: Usugami steps behind that app, and the reader is put away once it no longer shows.
        if (toSender && reader && readerFrom == ReadFrom.OUTSIDE.name && onLeaveToBack()) leavingToSender = true else route = next
    }

    // Where Usugami never stops on stepping behind the app (split screen), the reader goes after a moment.
    LaunchedEffect(leavingToSender) {
        if (leavingToSender) {
            delay(1_000)
            finishLeaving()
        }
    }

    /** Leaves Choose a tool: its PDFs go, and those still being copied in for it. */
    fun exitShare() {
        vm.dropShares()
        route = afterTool()
    }

    /** Starts [intent], another app's screen, as [launch] does; [noApp] is said when no app can handle it. */
    fun startScreen(@StringRes noApp: Int, intent: Intent) = launch(noApp) { context.startActivity(intent) }

    /**
     * Hands the reader's file [input], under its own name, to another app: [intent] makes the screen to
     * start for the copy, and names the message for a phone with no such app.
     */
    fun handOver(input: PdfInput, intent: (PdfFile) -> Pair<Intent, Int>) {
        // One at a time: a tap while the copy is still being made opens nothing more. Started at once, so
        // that a second tap in the same frame already finds the copy under way.
        if (pdfVm.reader.handingOver.value) return
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val copy = pdfVm.reader.shareCopy(input)
            // Not over another screen or app, nor for another file: the reader may have been left, or
            // shown another file, meanwhile. Tapped again once back.
            if (route != "reader" || pdfVm.inputs.value.firstOrNull()?.id != input.id) return@launch
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
            if (copy == null) return@launch vm.showMessage(R.string.pdf_process_failed)
            val (start, noApp) = intent(PdfFile(copy, input.pageCount, 0))
            startScreen(noApp, start)
        }
    }

    /** The reader's Tools: Choose a tool, with the reader's PDF in it. Back from there goes Home. */
    fun openTools() {
        pdfVm.clearToolWork(PdfTool.READER)
        toolFromShare = false
        docsFromShare = false
        readerFrom = null
        route = "share"
    }

    /** A result screen's Open: [file], a PDF, shows in a preview, over the result, which stays as it is. */
    fun preview(file: PdfFile) {
        // Not when it is opened again after Android restarted Usugami, nor by a second tap on Open.
        if (previewing == null) previewOpening++
        previewing = file.file.path
        pdfVm.reader.openPreview(file) { previewing = null }
    }

    // PDFs, Word, PowerPoint, Excel and EPUB files shared to Usugami open where they belong (see [sharedRoute]).
    // Leaving a PDF tool discards its PDF, so a tool with work that isn't saved asks first, and a PDF
    // being made is waited for. Once copied in, the files go to the tool that opened for them.
    LaunchedEffect(sharedFiles, sharing, reading, route, pdfResult != null, pdfProcessing, progress != null, pdfImporting, confirmShare, stayOnPdf) {
        val target = shareTarget()
        if (target == null) {
            confirmShare = false
            toldShareWaits = false
            return@LaunchedEffect
        }
        if (confirmShare) return@LaunchedEffect
        if (pdfVm.processing.value || vm.progress.value != null) {
            if (!toldShareWaits) {
                toldShareWaits = true
                vm.showMessage(if (vm.reading.value != null) R.string.reader_open_waits else R.string.share_waits)
            }
            return@LaunchedEffect
        }
        // The reader gives way to the next file opened: it is another file, not more for the one showing.
        val another = target == "reader" && route == "reader" && pdfVm.readerHasFile
        if (route != target || pdfVm.result.value != null || another) {
            val tool = PdfTool.entries.firstOrNull { it.name.equals(route, ignoreCase = true) }
            if (tool != null) {
                // The user chose to stay with the tool's PDF: the files wait until they leave it.
                if (stayOnPdf) return@LaunchedEffect
                val unsaved = if (pdfVm.result.value != null) !pdfVm.saved.value else pdfVm.hasUnsavedWork(tool)
                if (unsaved) {
                    // Asked once the files are copied in, not while they are only being copied: the
                    // question says they are ready, and the copy may yet fail, which would leave
                    // nothing to open for the PDF thrown away. This runs again when they are in.
                    if (vm.sharedFiles.value.isNotEmpty()) confirmShare = true
                    return@LaunchedEffect
                }
            }
            openForShare(target)
        }
        if (vm.sharedFiles.value.isNotEmpty() && !pdfVm.importing.value) pdfVm.addShared(vm.takeSharedFiles())
    }

    // What is typed into Home's search field. It is kept while a tool opened from the results shows,
    // so going back returns to them.
    var homeQuery by rememberSaveable { mutableStateOf("") }
    var feedback by rememberSaveable(route) { mutableStateOf(false) }

    var showConvertSheet by rememberSaveable { mutableStateOf(false) }

    // A result's arrival plays once: not again after its preview, a rotation or Android restarting Usugami.
    // Images to PDF's result and the PDF tools' result each have their own, so one that arrives while the
    // other is still held plays its arrival too.
    var resultGreeted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(result == null) { if (result == null) resultGreeted = false }
    var pdfResultGreeted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(pdfResult == null) { if (pdfResult == null) pdfResultGreeted = false }

    // Which screen is showing. The result screens sit one level deeper than their editors, which
    // sit one level deeper than home, and so do Recent files ("recent"), Settings ("settings"), About
    // ("settings/about") and Donate ("settings/donate"), and the texts About opens
    // ("settings/about/privacy") and the GitHub Sponsors steps Donate opens ("settings/donate/github");
    // that depth decides the slide direction.
    // A tool opened from Choose a tool ("share") sits one level deeper than it. The crop screen sits
    // beside the editor's result, and so do a scan's stages, one after another (see comesOver): its
    // photos ("images/photos"), the crop screen, which keeps showing while its next image is awaited,
    // and its pages' looks ("images/looks"). The ID card flow's prompt ("images/card") sits beside them.
    val scanning = scan
    val base = when {
        route == "home" || route.startsWith("settings") || route == "share" || route == "recent" -> route
        route == "images" -> when {
            result != null -> "images/result"
            crop != null -> "images/crop"
            scanning != null -> scanScreen(scanning.stage)
            card != null -> "images/card"
            else -> "images"
        }
        else -> (if (toolFromShare) "share/" else "") + if (pdfResult == null) route else "$route/result"
    }
    // A result's PDF looked at in a preview sits one level deeper than the result.
    val screen = if (previewing != null && base.endsWith("/result")) "$base/view" else base
    // The preview goes with the result (cleared, started over, files shared or opened over it). After
    // Android restarted Usugami it opens again (a PDF with a password asks for it again, as it was never
    // kept); it is opened once however often this runs.
    LaunchedEffect(base, previewing, result, pdfResult) {
        val path = previewing ?: return@LaunchedEffect
        val file = if (base.endsWith("/result")) (if (route == "images") result else pdfResult)?.firstOrNull { it.file.path == path } else null
        if (file != null) {
            preview(file)
        } else {
            previewing = null
            pdfVm.reader.closePreview()
        }
    }

    // Usugami asks to be rated (see RatePrompts) once a result was saved or its share screen opened:
    // over that result's screen, a moment later, while Usugami shows and nothing else goes on there (a
    // save, a ZIP file, the watermark, a question, a menu, files shared on their way in).
    val rateDue by RatePrompts.due.collectAsStateWithLifecycle()
    var askingToRate by rememberSaveable { mutableStateOf(false) }
    // One of the result screen's own dialog or menus is open, which Usugami doesn't see otherwise.
    var resultOverlay by remember { mutableStateOf(false) }
    val onResult = base.endsWith("/result")
    // The result screen the question is for; null on every other screen.
    var rateResult by rememberSaveable { mutableStateOf(if (onResult) base else null) }
    // The question belongs to its result screen. A result left before it was asked isn't asked over
    // later, on another screen or over the next result before that is saved: the question waits for
    // the next one saved or shared. So does one whose save only ended after its screen was left (a
    // save goes on when images shared meanwhile put the result away): whatever is due off a result
    // screen is dropped, and RatePrompts is told whose result shows, so that a save ending over the
    // other kind's result isn't counted. Another result can open straight over this one (a shortcut
    // from a tool's result to Images to PDF's, which waited behind it): that is another screen too,
    // and a question showing goes with the result it was for.
    LaunchedEffect(base, rateDue) {
        val now = if (onResult) base else null
        if (now == null || (rateResult != null && rateResult != now)) {
            RatePrompts.resultLeft()
            askingToRate = false
        }
        rateResult = now
        RatePrompts.resultShows(now?.let { if (it == "images/result") ResultKind.IMAGES_TO_PDF else ResultKind.PDF_TOOL })
    }
    val showing by lifecycle.currentStateAsState()
    val rateFree = onResult && screen == base && showing.isAtLeast(Lifecycle.State.RESUMED) && !resultOverlay &&
        progress == null && !pdfProcessing && !busySaving && !pdfSaving && zipProgress == null && pdfZipProgress == null &&
        !marking && !pdfMarking && ocrProblem == null && fromPdfOcrProblem == null &&
        !confirmShare && !confirmLeavePdf && confirmShortcut == null && discardWork == null &&
        sharedFiles.isEmpty() && sharing == null && reading == null
    LaunchedEffect(rateDue && rateFree) {
        if (rateDue && rateFree) {
            // Starts again whenever something comes in between: the share screen covering Usugami, say.
            delay(RATE_WAIT_MS)
            RatePrompts.asking()
            askingToRate = true
        }
    }
    // It also goes when files shared or a shortcut bring a question of their own (two questions never
    // lie over each other). It isn't asked again while Usugami runs.
    LaunchedEffect(confirmShare, confirmLeavePdf, confirmShortcut) {
        if (confirmShare || confirmLeavePdf || confirmShortcut != null) askingToRate = false
    }
    // Also when it shows again with the screen after Android stopped Usugami: that is then this run's question.
    LaunchedEffect(askingToRate) { if (askingToRate) RatePrompts.asking() }

    // Where shared files are going, for the screen they open in to say more are coming.
    val receivingFor = if (reading != null) "reader" else sharedRoute(SharedFiles.chosen(sharedFiles.map { it.kind }) ?: sharing)

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val screens = updateTransition(
        Shown(
            screen,
            when {
                screen.endsWith("/view") -> previewOpening
                isPdfToolRoute(route) -> toolOpening
                screen in ScanScreens -> cropOpening
                else -> 0
            },
        ),
        label = "screen",
    )
    screens.AnimatedContent(
        modifier = Modifier.background(Usugami.colors.screenDim),
        transitionSpec = {
            Motion.screenTransition(
                forward = comesOver(targetState.screen, initialState.screen),
                depth = screenDepth(targetState.screen),
                rtl = rtl,
            ).apply { targetContentZIndex = screenLayer(targetState.screen, initialState.screen) }
        },
    ) { shown ->
        val current = shown.screen.removePrefix("share/")
        // While a screen animates away it must not handle Back or touches, and it keeps showing
        // its last data. A screen reader no longer finds it either: its buttons could still be
        // pressed through the screen reader, and parts of it the new screen doesn't cover yet
        // would be read out with the new screen.
        val active = transition.targetState == EnterExitState.Visible
        // A screen that came over the one before slides in, decided once as it is first shown. Only its
        // picture moves: it is in its place from the first frame.
        val cameOver = remember { screens.segment.let { comesOver(it.targetState.screen, it.initialState.screen) } }
        val away = slideInProgress(cameOver)
        val screenSnackbar = if (active) snackbar else idleSnackbar
        Box(Modifier.screenSlide(away, rtl).then(if (active) Modifier else Modifier.clearAndSetSemantics {})) {
            if (current == "home" || current == "recent") {
                // The files listed are looked over while they show, once each time Usugami comes back.
                LaunchedEffect(recent, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { recent.check() } }
            }
            if (current == "home" || current == "recent" || current.startsWith("images")) {
                // Once a PDF tool's screens have gone (the user went home or to Recent files, or shared
                // images opened the editor), nothing of that tool can be shown again: opening a tool starts
                // afresh. Its copies and results are freed as soon as the new screen has settled. Not when files shared
                // to Usugami opened a tool meanwhile, even before this screen was first drawn.
                val settled = transition.currentState == EnterExitState.Visible && transition.targetState == EnterExitState.Visible
                LaunchedEffect(settled) { if (settled && route == current.substringBefore('/')) pdfVm.reset() }
            }
            when {
                current == "home" -> {
                    // Back clears a search first, then leaves Usugami.
                    BackHandler(enabled = active && homeQuery.isNotEmpty()) { homeQuery = "" }
                    HomeScreen(
                        snackbar = screenSnackbar,
                        query = homeQuery,
                        onQueryChange = { homeQuery = it },
                        onScanPhoto = ::startScan,
                        // Its prompt shows over the editor, which a scan from Home leaves for Home if it adds nothing.
                        onScanCard = {
                            vm.startCard()
                            route = "images"
                            scanFromHome = true
                            editorForScan = true
                        },
                        onScanUpload = {
                            launch(R.string.msg_no_picker) {
                                scanPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        },
                        recentFiles = recentFiles,
                        recentActions = recentActions,
                        onAllRecentFiles = { route = "recent" },
                        onImages = { route = "images" },
                        onDocuments = {
                            launch(R.string.msg_no_picker) {
                                pickingFor = "home"
                                documentsPicker.launch(DocumentSorter.pickerTypes)
                            }
                        },
                        onTool = ::openTool,
                        onSettings = { route = "settings" },
                        onFeedback = { feedback = true },
                        onOpenFile = {
                            launch(R.string.msg_no_picker) {
                                pickingFor = "home"
                                openPicker.launch(ReaderTypes)
                            }
                        },
                    )
                }
                current == "recent" -> {
                    BackHandler(enabled = active) { route = "home" }
                    RecentFilesScreen(
                        files = recentFiles,
                        snackbar = screenSnackbar,
                        actions = recentActions,
                        onClear = recent::clear,
                        onBack = { route = "home" },
                    )
                }
                current == "settings" -> {
                    BackHandler(enabled = active) { route = "home" }
                    val signatureSaved by pdfVm.signatureSaved.collectAsStateWithLifecycle()
                    SettingsScreen(
                        snackbar = screenSnackbar,
                        onBack = { route = "home" },
                        onChooseLanguage = onChooseLanguage,
                        onChooseAppearance = onChooseAppearance,
                        onSourceCode = { openSourceCode() },
                        onFeedback = { feedback = true },
                        onDonate = { route = "settings/donate" },
                        onAbout = { route = "settings/about" },
                        onDeleteSignature = if (signatureSaved) pdfVm::deleteSavedSignature else null,
                    )
                }
                current == "settings/donate" -> {
                    BackHandler(enabled = active) { route = "settings" }
                    DonateScreen(
                        snackbar = screenSnackbar,
                        onBack = { route = "settings" },
                        onOpenCoffee = { openDonate() },
                        onGitHubSponsors = { route = "settings/donate/github" },
                    )
                }
                current == "settings/donate/github" -> {
                    BackHandler(enabled = active) { route = "settings/donate" }
                    GitHubSponsorsScreen(snackbar = screenSnackbar, onBack = { route = "settings/donate" }, onOpenGitHub = { openSourceCode() })
                }
                current == "settings/about" -> {
                    BackHandler(enabled = active) { route = "settings" }
                    AboutScreen(
                        snackbar = screenSnackbar,
                        onBack = { route = "settings" },
                        onDocument = { document -> route = "settings/about/${document.name.lowercase()}" },
                    )
                }
                current.startsWith("settings/about/") -> {
                    val document = LegalDocument.valueOf(current.substringAfterLast('/').uppercase())
                    BackHandler(enabled = active) { route = "settings/about" }
                    LegalDocumentScreen(document, snackbar = screenSnackbar, onBack = { route = "settings/about" })
                }
                current == "share" -> {
                    BackHandler(enabled = active) { exitShare() }
                    // With no PDF left to choose a tool for (each removed, or none could be opened), it goes. The
                    // view models are asked as they are now: their flows reach the screen one at a time.
                    val empty = pdfInputs.isEmpty() && pdfLocked.isEmpty() && !pdfImporting && receivingFor != "share"
                    LaunchedEffect(empty, active) {
                        val none = pdfVm.inputs.value.isEmpty() && pdfVm.locked.value.isEmpty() && !pdfVm.importing.value && shareTarget() != "share"
                        if (empty && none && active && route == "share") exitShare()
                    }
                    ShareScreen(
                        vm = pdfVm,
                        receiving = receivingFor == "share",
                        snackbar = screenSnackbar,
                        onBack = { exitShare() },
                        onTool = { tool ->
                            // Its own screen, with choices of its own, as when opened from Home.
                            toolStates.removeState(toolStateKey(toolOpening))
                            toolOpening++
                            toolFromShare = true
                            docsFromShare = false
                            route = tool.name.lowercase()
                        },
                    )
                }
                current == "images" -> {
                    // Images still being imported count too: they would arrive at home and reopen the editor.
                    // Not while a PDF is being made: Back pressed right after Create, before the progress
                    // shows, would offer to discard the images being made into it.
                    val leave: () -> Unit = {
                        if (vm.progress.value == null) {
                            if (items.isEmpty() && pendingImports == 0) route = "home" else confirmDiscard = true
                        }
                    }
                    BackHandler(enabled = active, onBack = leave)
                    EditorScreen(
                        items = freezeWhen(!active, items),
                        layout = layout,
                        pendingImports = pendingImports,
                        thumbnails = vm.thumbnails,
                        snackbar = screenSnackbar,
                        actions = EditorActions(
                            addFromPhotos = {
                                launch(R.string.msg_no_picker) {
                                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                            },
                            addFromFiles = { launch(R.string.msg_no_picker) { filePicker.launch(ImageStore.pickableTypes) } },
                            takePhoto = ::takePhoto,
                            changeLayout = vm::setLayout,
                            rotate = vm::rotate,
                            crop = vm::openCrop,
                            remove = vm::removePage,
                            addCardBack = vm::addCardBack,
                            move = vm::move,
                            moveBy = vm::moveBy,
                            sort = vm::sort,
                            clearAll = vm::clearAll,
                            // Not while a PDF is being made: a tap that lands just after Create would open the
                            // sheet again over the progress. Nor while a page's crop screen is opening: it would
                            // open under the sheet, and Create would make the PDF with that screen still open.
                            // Nor once a scan has started (the editor still sliding away), whose photos are
                            // to be cropped first.
                            convert = { if (vm.progress.value == null && !vm.openingCrop.value && vm.scan.value == null) showConvertSheet = true },
                        ),
                        onBack = leave,
                        cropping = cropping,
                    )
                }
                current == "images/photos" -> {
                    // Back is the screen's own: it asks before the photos go.
                    cropStates.SaveableStateProvider(scanStateKey(current, shown.opening)) {
                        ScanPhotosScreen(
                            photos = scanPages(freezeWhen(!active, scan), freezeWhen(!active, items)),
                            adding = freezeWhen(!active, photosAdding),
                            thumbnails = vm.thumbnails,
                            active = active,
                            snackbar = screenSnackbar,
                            actions = ScanPhotosActions(
                                // Once per burst of taps, as every Take photo.
                                takeAnother = { takePhoto() },
                                done = vm::cropScan,
                                remove = { id -> leavingScan { vm.remove(id) } },
                                discard = { leavingScan(vm::discardScan) },
                            ),
                        )
                    }
                }
                current == "images/crop" -> {
                    // Back is the screen's own: on its second step, it goes back to the first; on a scan's
                    // image, to the image before.
                    cropStates.SaveableStateProvider(scanStateKey(current, shown.opening)) {
                        CropScreen(
                            session = freezeWhen(!active, crop),
                            items = freezeWhen(!active, items),
                            scan = freezeWhen(!active, scan),
                            active = active,
                            arrived = active && transition.currentState == EnterExitState.Visible,
                            snackbar = screenSnackbar,
                            actions = CropActions(
                                done = { vm.finishCrop(it.corners, it.look, it.allPages, it.adjustments, it.rotation) },
                                close = vm::closeCrop,
                                back = { leavingScan(vm::scanBack) },
                                discard = { leavingScan(vm::discardScanPhoto) },
                                stop = { leavingScan(vm::stopScanCropping) },
                            ),
                        )
                    }
                }
                current == "images/looks" -> {
                    // Back is the screen's own: the scan's last image on the crop screen again.
                    cropStates.SaveableStateProvider(scanStateKey(current, shown.opening)) {
                        val shownScan = freezeWhen(!active, scan)
                        ScanLooksScreen(
                            pages = scanPages(shownScan, freezeWhen(!active, items)),
                            selected = shownScan?.selected ?: 0L,
                            sameForAll = shownScan?.sameLook == true,
                            cropping = freezeWhen(!active, cropping),
                            thumbnails = vm.thumbnails,
                            active = active,
                            snackbar = screenSnackbar,
                            actions = ScanLooksActions(
                                select = vm::selectScanPage,
                                look = vm::setScanLook,
                                adjust = vm::setScanAdjustments,
                                sameForAll = vm::setScanSameLook,
                                save = vm::saveScan,
                                back = vm::scanLooksBack,
                            ),
                        )
                    }
                }
                current == "images/card" -> {
                    // Cancel on the front's prompt, No back side or Back. A flow started on Home that added
                    // nothing goes straight back Home, not by way of the empty editor.
                    val end: () -> Unit = {
                        vm.endCard()
                        if (scanFromHome && vm.items.value.isEmpty() && vm.pendingImports.value == 0 && !vm.scanUnderWay()) route = "home"
                    }
                    BackHandler(enabled = active, onBack = end)
                    // The side's photo or image is on its way, or its page being looked for.
                    val busy = cameraOpen || openingCrop || pendingImports > cropping.size
                    IdCardScreen(
                        // The side asked for until its crop screen has come: the view model already wants
                        // the back once the front is in, a moment before.
                        side = freezeWhen(!active || busy, card)?.side ?: CardSide.FRONT,
                        busy = busy,
                        snackbar = screenSnackbar,
                        onTakePhoto = { takePhoto() },
                        onChooseImage = {
                            launch(R.string.msg_no_picker) {
                                cardPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        },
                        onEnd = end,
                    )
                }
                current.endsWith("/result/view") -> {
                    val close = {
                        previewing = null
                        pdfVm.reader.closePreview()
                    }
                    BackHandler(enabled = active, onBack = close)
                    val file = (if (route == "images") result else pdfResult)?.firstOrNull { it.file.path == previewing }
                    ReaderScreen(
                        vm = pdfVm,
                        preview = true,
                        active = active,
                        receiving = false,
                        snackbar = screenSnackbar,
                        actions = ReaderActions(
                            back = close,
                            openElsewhere = file?.let { pdf -> { startScreen(R.string.msg_no_pdf_app, pdfVm.viewElsewhereIntent(pdf)) } },
                        ),
                    )
                    // A PDF with a password (a copy Protect PDF made) is asked for it over its preview, which
                    // shows the pages once it fits; Cancel, Back or a tap outside closes the preview. Not over
                    // the next screen while this one slides away, nor with a question about the result (two
                    // questions never lie over each other): what is typed waits in the view model meanwhile.
                    val asking by pdfVm.reader.asking.collectAsStateWithLifecycle()
                    if (active && !confirmShare && !confirmLeavePdf && confirmShortcut == null) asking?.let { asked ->
                        PasswordDialog(
                            name = asked.name,
                            password = asked.password,
                            onPassword = {
                                asked.password = it
                                asked.wrong = false
                            },
                            wrong = asked.wrong,
                            trying = asked.trying,
                            // The result is in the cache, which the system may have cleared while the password was looked up.
                            onUnlock = { if (pdfVm.checkResult()) pdfVm.reader.unlockPreview() },
                            onDismiss = close,
                        )
                    }
                }
                current == "images/result" -> {
                    val files = freezeWhen(!active, result) ?: emptyList()
                    BackHandler(enabled = active) { vm.backToEditing() }
                    ResultScreen(
                        files = files,
                        saved = saved,
                        busy = busySaving,
                        snackbar = screenSnackbar,
                        actions = ResultActions(
                            back = vm::backToEditing,
                            // A PDF shows in a preview inside Usugami.
                            open = { file ->
                                if (vm.checkResult()) {
                                    if (file.isPdf) preview(file) else launch(R.string.msg_no_pdf_app) { context.startActivity(vm.viewIntent(file)) }
                                }
                            },
                            share = { if (vm.checkResult()) shareResult(R.string.msg_no_share_app, ResultKind.IMAGES_TO_PDF) { vm.shareIntent(files) } },
                            saveToDownloads = if (vm.canSaveToDownloads) vm::saveToDownloads else null,
                            saveAs = {
                                if (vm.checkResult()) {
                                    launch(R.string.msg_no_file_picker) {
                                        if (files.size == 1) createDocument.launch(files[0]) else pickFolder.launch(null)
                                    }
                                }
                            },
                            startOver = vm::startOver,
                            shareZip = { if (vm.checkResult()) vm.shareZip() },
                            // Not while a ZIP file is being made, which "Share ZIP" tapped in the same frame starts.
                            saveZip = {
                                if (vm.zipProgress.value == null && vm.checkResult()) {
                                    launch(R.string.msg_no_file_picker) { createZip.launch(vm.zipFileName()) }
                                }
                            },
                            setMark = vm::setMark,
                            setMarkStyle = vm::setMarkStyle,
                            // What Open would show: the file as the mark was last put on or taken off.
                            print = { file: PdfFile -> if (vm.checkResult()) startPrint(file.name) { DrawnPdf.stream(file.file) } }.takeIf { canPrint },
                        ),
                        zipProgress = zipProgress,
                        mark = mark,
                        marking = marking,
                        markPreview = markPreview,
                        greeted = resultGreeted,
                        onGreeted = { resultGreeted = true },
                        onOverlay = { resultOverlay = it },
                    )
                }
                current.endsWith("/result") -> {
                    val files = freezeWhen(!active, pdfResult) ?: emptyList()
                    val redactWarning = if (redactFontsTell) {
                        ResultWarning(
                            text = stringResource(R.string.redact_font_order),
                            actionLabel = stringResource(R.string.redact_redo_pictures),
                            enabled = !finding,
                            // Not once the PDF it was made from has gone, or when every page was a picture already.
                            action = { pdfVm.redoRedactAsPictures() }.takeIf { pdfInputs.size == 1 && !everyPage },
                        )
                    } else {
                        null
                    }
                    // Start over forgets the notes as the screen starts to slide away with its files.
                    val notes = freezeWhen(!active, fromPdfNotes)
                    val documented = freezeWhen(!active, documentNotes)
                    val translated = freezeWhen(!active, translateNotes)
                    BackHandler(enabled = active) { pdfVm.backToEditing() }
                    ResultScreen(
                        files = files,
                        saved = pdfSaved,
                        busy = pdfSaving || pdfProcessing,
                        snackbar = screenSnackbar,
                        actions = ResultActions(
                            back = pdfVm::backToEditing,
                            // A PDF shows in a preview inside Usugami, one with a password once it is typed (see
                            // ReaderState.openPreview); images, text files, e-books and Word documents open in
                            // another app (never Usugami: see PdfSaver.viewIntent).
                            open = { file ->
                                if (pdfVm.checkResult()) {
                                    if (file.isPdf) preview(file) else launch(noAppToOpen(file.type.mime)) { context.startActivity(pdfVm.viewIntent(file)) }
                                }
                            },
                            share = { if (pdfVm.checkResult()) shareResult(noAppToShare(files), ResultKind.PDF_TOOL) { pdfVm.shareIntent(files) } },
                            saveToDownloads = if (pdfVm.canSaveToDownloads) pdfVm::saveToDownloads else null,
                            saveAs = {
                                if (pdfVm.checkResult()) {
                                    launch(R.string.msg_no_file_picker) {
                                        if (files.size == 1) {
                                            pdfVm.prepareSaveAs(null)
                                            createDocument.launch(files[0])
                                        } else {
                                            pickFolder.launch(null)
                                        }
                                    }
                                }
                            },
                            startOver = pdfVm::startOver,
                            shareZip = { if (pdfVm.checkResult()) pdfVm.shareZip() },
                            // As for Images to PDF's result.
                            saveZip = {
                                if (pdfVm.zipProgress.value == null && pdfVm.checkResult()) {
                                    launch(R.string.msg_no_file_picker) { createZip.launch(pdfVm.zipFileName()) }
                                }
                            },
                            // Each PDF of several also has Share and Save buttons of its own.
                            shareOne = { file -> if (pdfVm.checkResult()) shareResult(noAppToShare(listOf(file)), ResultKind.PDF_TOOL) { pdfVm.shareIntent(listOf(file)) } },
                            saveOneToDownloads = if (pdfVm.canSaveToDownloads) pdfVm::saveOneToDownloads else null,
                            saveOneAs = { file ->
                                if (pdfVm.checkResult()) {
                                    launch(R.string.msg_no_file_picker) {
                                        pdfVm.prepareSaveAs(file)
                                        createDocument.launch(file)
                                    }
                                }
                            },
                            setMark = pdfVm::setMark,
                            setMarkStyle = pdfVm::setMarkStyle,
                            print = { file: PdfFile -> if (pdfVm.checkResult()) startPrint(file.name) { DrawnPdf.stream(file.file) } }.takeIf { canPrint },
                            copyText = pdfVm::copyResultText,
                        ),
                        zipProgress = pdfZipProgress,
                        warning = freezeWhen(!active, redactWarning),
                        // Said of PDFs only, and the notes of PDF to images or text's images or text only: never both.
                        // Translate PDF's notes are of a PDF, which may have had a password too: both, one after the other.
                        // PDF to EPUB's and PDF to Word's are of their file, which never has a password.
                        // Protect PDF's copies with a password say so instead.
                        note = listOfNotNull(
                            when {
                                files.any { it.hasPassword } -> stringResource(R.string.protect_result_note)
                                pdfPasswordRemoved -> pluralStringResource(R.plurals.pdf_password_removed, files.size)
                                else -> exportNotesText(notes)
                            },
                            documentNotesText(documented),
                            translateFeature?.notes?.invoke(translated),
                        ).joinToString("\n\n").ifEmpty { null },
                        savedFiles = pdfSavedFiles,
                        mark = mark,
                        marking = pdfMarking,
                        markPreview = pdfMarkPreview,
                        text = textPreviewOf(files),
                        greeted = pdfResultGreeted,
                        onGreeted = { pdfResultGreeted = true },
                        onOverlay = { resultOverlay = it },
                    )
                    // Redact PDF's redo runs from this screen.
                    if (active && pdfProcessing) RedoWorkingDialog(pdfVm)
                }
                else -> {
                    // Translate PDF is no tool in an edition without translating, whatever route says.
                    val tool = PdfTool.entries.firstOrNull { it.name.equals(current, ignoreCase = true) }
                        ?.takeIf { it != PdfTool.TRANSLATE || translateFeature != null }
                    if (tool == null) {
                        // A route no tool has, kept from a version that had other tools: Home.
                        LaunchedEffect(current) { route = "home" }
                    } else {
                        val leaveTool: () -> Unit = { if (pdfVm.hasUnsavedWork(tool)) discardWork = "leave" else exitTool() }
                        BackHandler(enabled = active, onBack = leaveTool)
                        toolStates.SaveableStateProvider(toolStateKey(shown.opening)) {
                            if (tool == PdfTool.READER) {
                                // With no file left (it couldn't be opened, was put away, or its copy was cleared), the
                                // reader goes: not behind another app, so the message shows. Not while Usugami steps
                                // behind the app that opened the file (Cancel during "Opening…"): finishLeaving() puts
                                // the reader away then. The view models are asked as they are now: their flows reach
                                // the screen one at a time.
                                val none = pdfInputs.isEmpty() && pdfLocked.isEmpty() && pdfDocuments.isEmpty() && !pdfImporting && receivingFor != "reader"
                                LaunchedEffect(none, active, leavingToSender) {
                                    if (none && active && !leavingToSender && route == "reader" && !pdfVm.readerHasFile && shareTarget() != "reader") exitTool(toSender = false)
                                }
                                val input = pdfInputs.singleOrNull()
                                // A PDF opened as it is, not one made of a document: that one is shared and printed from
                                // the result Save as PDF leads to, with the Usugami mark when it is on.
                                val plain = input?.takeIf { readerSource?.first != it.id }
                                ReaderScreen(
                                    vm = pdfVm,
                                    preview = false,
                                    active = active,
                                    // A file opened is being copied in for it, or waits to be shown.
                                    receiving = receivingFor == "reader" && pdfResult == null,
                                    snackbar = screenSnackbar,
                                    actions = ReaderActions(
                                        back = leaveTool,
                                        // The file as it was opened, as Share gives it; not before Android 10, which has no Downloads to save to.
                                        saveToDownloads = plain?.takeIf { pdfVm.canSaveToDownloads }?.let { pdf -> { pdfVm.reader.saveToDownloads(pdf) } },
                                        share = plain?.let { pdf -> { handOver(pdf) { pdfVm.shareIntent(listOf(it)) to R.string.msg_no_share_app } } },
                                        // What the reader draws (its view: no password, comments drawn in), so the paper shows what the screen does.
                                        print = plain?.takeIf { canPrint }?.let { pdf ->
                                            { readerSession?.takeIf { it.id == pdf.id }?.let { shown -> startPrint(pdf.name) { DrawnPdf.stream(shown.document.file) } } }
                                        },
                                        tools = { if (pdfVm.hasUnsavedWork(tool)) discardWork = "tools" else openTools() },
                                        openElsewhere = plain?.let { pdf -> { handOver(pdf) { pdfVm.viewElsewhereIntent(it) to R.string.msg_no_pdf_app } } },
                                        pickPicture = {
                                            launch(R.string.msg_no_picker) {
                                                pickingFor = current
                                                picturePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                            }
                                        },
                                    ),
                                )
                            } else PdfToolScreen(
                                tool = tool,
                                vm = pdfVm,
                                // Files shared to Usugami are being copied in for it.
                                receiving = receivingFor == current && pdfResult == null,
                                snackbar = screenSnackbar,
                                onBack = leaveTool,
                                onRemove = { if (pdfVm.hasUnsavedWork(tool)) discardWork = "remove" else pdfVm.startOver() },
                                pickSingle = {
                                    launch(R.string.msg_no_picker) {
                                        pickingFor = current
                                        pdfPicker.launch(arrayOf(PdfSaver.PDF_MIME))
                                    }
                                },
                                // Word, PowerPoint, Excel and EPUB to PDF take several files of their kind.
                                pickMultiple = {
                                    val kind = tool.officeKind
                                    launch(R.string.msg_no_picker) {
                                        pickingFor = current
                                        if (kind != null) documentPicker.launch(kind.pickerTypes) else pdfMultiPicker.launch(arrayOf(PdfSaver.PDF_MIME))
                                    }
                                },
                                pickAdd = {
                                    launch(R.string.msg_no_picker) {
                                        pickingFor = current
                                        pdfAddPicker.launch(arrayOf(PdfSaver.PDF_MIME))
                                    }
                                },
                            )
                        }
                    }
                }
            }
            // As behind the working dialog, also while it waits to show.
            if (!active || (pdfProcessing && current.endsWith("/result"))) {
                Box(Modifier.matchParentSize().blockTouches())
            }
        }
    }

    // The sheet is closed for good once it can't show (the images went, say, while Usugami was away),
    // so it doesn't pop up by itself when images are added later. It belongs to the editor: a photo
    // taken while it was open (the camera app opened beside Usugami, or a tap landed before it covered
    // Usugami) opens the crop screen, which closes it.
    LaunchedEffect(screen, items.isEmpty()) {
        if (screen != "images" || items.isEmpty()) showConvertSheet = false
    }
    if (showConvertSheet && screen == "images" && items.isNotEmpty()) {
        ConvertSheet(
            imageCount = items.size,
            pageCount = PageGroups.pages(items) { it.card }.size,
            layout = layout,
            initialMerge = merge,
            pictures = pictures,
            onPictures = vm::changePictureCompression,
            initialChoices = remember { vm.initialChoices() },
            // A photo just taken is still to go through the crop screen while its page is looked for.
            importing = pendingImports > 0 || openingCrop,
            saving = busySaving,
            onDismiss = { showConvertSheet = false },
            onCreate = { mergeAll, name, ocr ->
                showConvertSheet = false
                // The level as it is now: the screen may not show the last tap yet.
                vm.convert(mergeAll, name, vm.pictureCompression.value.level, ocr)
            },
        )
    }

    progress?.let { ProgressDialog(it, cancelling, onCancel = vm::cancelConversion) }
    // Over whichever screen shows: a ZIP file being saved goes on when images shared meanwhile open
    // the editor, and Create waits for it there.
    ZipProgressDialog(zipProgress, onCancel = vm::cancelZip)
    ZipProgressDialog(pdfZipProgress, onCancel = pdfVm::cancelZip)
    ocrProblem?.let { OcrProblemDialog(it, onDismiss = vm::dismissOcrProblem) }
    // PDF to images or text's, over its screen: no text was made, and its own switch is the way out.
    fromPdfOcrProblem?.let { OcrProblemDialog(it, retry = R.string.export_text_ocr_retry, onDismiss = { pdfVm.fromPdf.ocrProblem.value = null }) }
    documentOcrProblem?.let { OcrProblemDialog(it, retry = R.string.pdf_to_document_ocr_retry, onDismiss = { pdfVm.document.ocrProblem.value = null }) }

    if (feedback) {
        FeedbackDialog(onDismiss = { feedback = false }) { intent, noApp ->
            if (feedback) {
                feedback = false
                launch(noApp) { context.startActivity(intent) }
            }
        }
    }

    if (askingToRate) {
        // Google Play for a copy Google Play installed, GitHub for every other.
        val place = remember(context) { RatePrompts.place(context) }
        RateDialog(
            place = place,
            onRate = {
                // Once: a second tap before the dialog has gone finds it answered.
                if (askingToRate) {
                    // Closed first, so that a message that no app can open the page isn't hidden under it.
                    askingToRate = false
                    launch(R.string.msg_no_browser) {
                        openRatePage(context, place)
                        // Remembered once the page opens: with no app to open it, Usugami asks again another time.
                        RatePrompts.answered(context)
                    }
                }
            },
            onLater = { askingToRate = false },
            onNever = {
                if (askingToRate) {
                    askingToRate = false
                    RatePrompts.answered(context)
                }
            },
        )
    }

    // The dialog belongs to the list: it goes when another screen opens (images shared meanwhile, say),
    // and when the file has left the list.
    LaunchedEffect(route, recentFiles) {
        if ((route != "home" && route != "recent") || recentFiles.none { it.uri == lostFile }) lostFile = null
    }
    recentFiles.firstOrNull { it.uri == lostFile }?.let { file ->
        UsugamiDialog(
            onDismissRequest = { lostFile = null },
            title = { Text(stringResource(R.string.recent_lost_title)) },
            text = { Text(stringResource(R.string.recent_lost_body, file.name)) },
            confirmButton = {
                QuietButton(onClick = {
                    lostFile = null
                    recent.remove(file)
                }) { Text(stringResource(R.string.recent_remove)) }
            },
            dismissButton = { QuietButton(onClick = { lostFile = null }) { Text(stringResource(R.string.keep)) } },
        )
    }

    if (confirmDiscard && route == "images") {
        DiscardDialog(
            title = stringResource(R.string.discard_title),
            body = stringResource(R.string.discard_body),
            onDiscard = {
                confirmDiscard = false
                vm.clearAll()
                route = "home"
            },
            onKeep = { confirmDiscard = false },
        )
    }

    discardWork?.let { action ->
        DiscardDialog(
            title = stringResource(R.string.tool_discard_title),
            body = null,
            onDiscard = {
                discardWork = null
                when (action) {
                    "leave" -> exitTool()
                    "tools" -> openTools()
                    else -> pdfVm.startOver()
                }
            },
            onKeep = { discardWork = null },
        )
    }

    if (confirmShare) {
        val keepPdf = {
            confirmShare = false
            stayOnPdf = true
        }
        // Asked over changes made to the tool's PDF, rather than over a PDF made; over images or a
        // text file made, in words of their own.
        val changes = pdfResult == null
        val notPdf = pdfResult?.none { it.isPdf } == true
        // A file opened, rather than shared, is said to be so.
        val opened = reading != null
        DiscardDialog(
            title = stringResource(discardTitle(changes, notPdf)),
            body = stringResource(
                when {
                    changes -> if (opened) R.string.reader_open_discard_changes else R.string.share_discard_changes
                    notPdf -> if (opened) R.string.reader_open_discard_files else R.string.share_discard_body_files
                    else -> if (opened) R.string.reader_open_discard_body else R.string.share_discard_body
                },
            ),
            onDiscard = {
                // Once: a second tap before the dialog has gone finds it answered.
                if (confirmShare) {
                    confirmShare = false
                    shareTarget()?.let(::openForShare)
                }
            },
            onKeep = keepPdf,
        )
    }

    // A launcher shortcut used over a tool's work not saved yet: Discard opens the shortcut's screen; Keep,
    // Back or a tap outside leaves everything as it was, and the shortcut is forgotten.
    ShortcutTarget.of(confirmShortcut)?.let { target ->
        // Asked over changes made to the tool's PDF, rather than over a PDF made; over images or a text
        // file made, in words of their own.
        val changes = pdfResult == null
        val notPdf = pdfResult?.none { it.isPdf } == true
        DiscardDialog(
            title = stringResource(discardTitle(changes, notPdf)),
            body = stringResource(
                when {
                    changes -> R.string.shortcut_discard_changes
                    notPdf -> R.string.shortcut_discard_files
                    else -> R.string.shortcut_discard_body
                },
            ),
            onDiscard = {
                // Once: a second tap before the dialog has gone finds it answered.
                if (confirmShortcut != null) {
                    confirmShortcut = null
                    runShortcut(target)
                }
            },
            onKeep = { confirmShortcut = null },
        )
    }
    // Files or images shared meanwhile bring their own question, which takes this one's place: two
    // questions never lie over each other.
    LaunchedEffect(confirmShare, confirmLeavePdf) {
        if (confirmShare || confirmLeavePdf) confirmShortcut = null
    }

    if (confirmLeavePdf) {
        val keepPdf = {
            confirmLeavePdf = false
            stayOnPdf = true
        }
        // Asked over changes made to the tool's PDF, rather than over a PDF made or being made; over
        // images or a text file made, in words of their own (while a job runs, what it makes isn't
        // known yet: the PDF's words stay).
        val changes = pdfResult == null && !pdfProcessing
        val notPdf = pdfResult?.none { it.isPdf } == true
        DiscardDialog(
            title = stringResource(discardTitle(changes, notPdf)),
            body = stringResource(
                when {
                    changes -> R.string.pdf_discard_shared_changes
                    notPdf -> R.string.files_discard_shared_body
                    else -> R.string.pdf_discard_shared_body
                },
            ),
            onDiscard = {
                confirmLeavePdf = false
                // The editor frees the tool's files once it has opened.
                route = "images"
            },
            onKeep = keepPdf,
        )
    }
}

@StringRes
private fun discardTitle(changes: Boolean, notPdf: Boolean): Int = when {
    changes -> R.string.tool_discard_title
    notPdf -> R.string.files_discard_title
    else -> R.string.pdf_discard_title
}

@Composable
private fun DiscardDialog(title: String, body: String?, onDiscard: () -> Unit, onKeep: () -> Unit) {
    UsugamiDialog(
        onDismissRequest = onKeep,
        title = { Text(title) },
        text = body?.let { { Text(it) } },
        confirmButton = { QuietButton(danger = true, onClick = onDiscard) { Text(stringResource(R.string.discard)) } },
        dismissButton = { QuietButton(onClick = onKeep) { Text(stringResource(R.string.keep)) } },
    )
}

/**
 * A screen as the screen animation tells them apart: [screen] (see UsugamiApp), and for a PDF tool's
 * screens, which time the tool was opened from Home, for the crop screen which time it opened, for a
 * result's preview which preview it is. Opened again while its last screen is still sliding away, a
 * tool, the crop screen or a preview is a new screen rather than that one coming back.
 */
private data class Shown(val screen: String, val opening: Int)

/** Where the choices of the tool opened [opening]th are kept. */
private fun toolStateKey(opening: Int) = "tool$opening"

/** A scan's screens, in the order of its stages; the crop screen also shows alone, to crop a page again. */
private val ScanScreens = listOf("images/photos", "images/crop", "images/looks")

/** A message longer than this many characters stays on the screen until it is closed. */
private const val LONG_MESSAGE = 200

/** The screen of a scan at [stage]. */
private fun scanScreen(stage: ScanStage): String = when (stage) {
    ScanStage.PHOTOS -> "images/photos"
    ScanStage.CROP -> "images/crop"
    ScanStage.LOOKS -> "images/looks"
}

/** Where what [screen], a scan's (or the crop screen), shows the [opening]th time is kept. */
private fun scanStateKey(screen: String, opening: Int) = "$screen#$opening"

/** The [scan]'s pages, in its order, among [items]. */
private fun scanPages(scan: ScanQueue?, items: List<ImageItem>): List<ImageItem> {
    val pages = scan?.pages ?: return emptyList()
    val byId = items.associateBy { it.id }
    return pages.mapNotNull(byId::get)
}

/**
 * Whether [target] comes over [initial], sliding in, rather than [initial] sliding away from it: a
 * deeper screen comes over, and so does a scan's later stage, beside the one before at the same depth.
 */
private fun comesOver(target: String, initial: String): Boolean {
    val (to, from) = screenDepth(target) to screenDepth(initial)
    if (to != from) return to > from
    val (later, earlier) = ScanScreens.indexOf(target) to ScanScreens.indexOf(initial)
    return later < 0 || earlier < 0 || later >= earlier
}

/**
 * Which screen lies over which while [target] replaces [initial]: the deeper one, and of a scan's
 * stages, all as deep, the later one, so that Back to an earlier stage slides the later one away over
 * it, as Back does elsewhere, rather than the earlier stage coming back over it.
 */
private fun screenLayer(target: String, initial: String): Float {
    val stage = ScanScreens.indexOf(target)
    return screenDepth(target) + if (stage >= 0 && initial in ScanScreens) stage / 10f else 0f
}

/**
 * Opens other apps' screens (a picker, the "Save as" screen, the share screen, a PDF viewer, a
 * browser) once per burst of taps. Such a screen takes a moment to cover Usugami, and a second tap
 * before it does would open a second one on top, whose pick or document would then be dropped. Taps
 * open screens again once Usugami is back, or after [COVER_WAIT_MS] if nothing covered it (a screen
 * opened beside Usugami in split screen, say).
 */
private class ScreenOpener {
    private var opening = false
    private var openedAt = 0L
    private var hidden = false

    /** Whether a tap may open a screen now. If so, one is taken to be on its way. */
    fun open(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (opening && (hidden || now - openedAt < COVER_WAIT_MS)) return false
        opening = true
        openedAt = now
        hidden = false
        return true
    }

    /** No screen opened after all (no app can open it). */
    fun notOpened() {
        opening = false
        hidden = false
    }

    /** Usugami was paused: the screen on its way covers it. */
    fun covered() {
        if (opening) hidden = true
    }

    /** Usugami shows again, back from that screen. */
    fun back() {
        if (hidden) notOpened()
    }

    private companion object {
        const val COVER_WAIT_MS = 1_000L
    }
}

/**
 * Where files shared to Usugami of [kind] open: Choose a tool ("share") for PDFs, their converter for
 * Word, PowerPoint, Excel and EPUB files. Null for none, and for images, which go to the editor.
 */
private fun sharedRoute(kind: SharedKind?): String? = when (kind) {
    SharedKind.PDF -> "share"
    SharedKind.WORD -> PdfTool.WORD.name.lowercase()
    SharedKind.POWERPOINT -> PdfTool.POWERPOINT.name.lowercase()
    SharedKind.EPUB -> PdfTool.EPUB.name.lowercase()
    SharedKind.EXCEL -> PdfTool.EXCEL.name.lowercase()
    else -> null
}

/**
 * What Home's Read and annotate offers in the file picker: PDFs and the documents the reader makes
 * into PDFs, each type once ("binary data" among them, which some providers call EPUB files).
 */
private val ReaderTypes: Array<String> =
    (listOf(PdfSaver.PDF_MIME) + OfficeKind.entries.flatMap { it.pickerTypes.asList() }).distinct().toTypedArray()

/** What is said when no app on the phone opens a file of the type [mime]. */
@StringRes
private fun noAppToOpen(mime: String): Int = if (mime == ZipArchive.MIME) R.string.msg_no_zip_app else when (OutputType.ofMime(mime)) {
    OutputType.PDF -> R.string.msg_no_pdf_app
    OutputType.JPEG, OutputType.PNG -> R.string.msg_no_image_app
    OutputType.TEXT -> R.string.msg_no_text_app
    OutputType.EPUB -> R.string.msg_no_epub_app
    OutputType.DOCX -> R.string.msg_no_word_app
}

/** What is said when no app on the phone takes [shared], a tool's files, to share: PDFs, or other files. */
@StringRes
private fun noAppToShare(shared: List<PdfFile>): Int = if (shared.all { it.isPdf }) R.string.msg_no_share_app else R.string.msg_no_share_app_files

/** Whether [route] is a PDF tool's screen (its result included: that shares the tool's route). */
private fun isPdfToolRoute(route: String): Boolean = PdfTool.entries.any { it.name.equals(route, ignoreCase = true) }

/**
 * How deep a screen is: home 0, a tool's editor, Choose a tool, Recent files or Settings 1, a result,
 * a tool opened from Choose a tool, About or Donate 2, a text About opens or Donate's GitHub Sponsors
 * steps 3.
 */
private fun screenDepth(screen: String): Int = if (screen == "home") 0 else 1 + screen.count { it == '/' }
