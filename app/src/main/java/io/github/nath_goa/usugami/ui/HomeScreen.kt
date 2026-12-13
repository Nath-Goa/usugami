package io.github.nath_goa.usugami.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BrandingWatermark
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.ViewQuilt
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.ImportContacts
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.RecentFile
import io.github.nath_goa.usugami.core.ToolSearch
import io.github.nath_goa.usugami.ui.kit.ButtonGlyph
import io.github.nath_goa.usugami.ui.kit.ButtonWithGlyphPadding
import io.github.nath_goa.usugami.ui.kit.DividedColumn
import io.github.nath_goa.usugami.ui.kit.GlyphButton
import io.github.nath_goa.usugami.ui.kit.PaperButton
import io.github.nath_goa.usugami.ui.kit.PrimaryButton
import io.github.nath_goa.usugami.ui.kit.QuietButton
import io.github.nath_goa.usugami.ui.kit.SectionHeading
import io.github.nath_goa.usugami.ui.kit.Sheet
import io.github.nath_goa.usugami.ui.kit.SheetRow
import io.github.nath_goa.usugami.ui.kit.Space
import io.github.nath_goa.usugami.ui.kit.Usugami
import io.github.nath_goa.usugami.ui.kit.UsugamiTopBar
import io.github.nath_goa.usugami.ui.kit.WellField
import io.github.nath_goa.usugami.ui.kit.stack

// The lists below are written one tool per line, so that a change to one tool changes one line.
// They must stay above PdfToolSections: a list written below it would still be null when it is built.

/** The tools under "View" on Home: the reader. */
private val ViewTools = listOf(
    PdfTool.READER,
)

/**
 * Documents to PDF, under "Create PDF" on Home after Images to PDF: one card for the Word, PowerPoint,
 * Excel and EPUB converters, which picks files and opens the converter for them. The search finds
 * it by everything that finds those converters.
 */
private val DocumentsCard = HomeCard(
    null,
    Icons.Rounded.Description,
    R.string.tool_documents,
    R.string.tool_documents_detail,
    keywords = R.string.search_keywords_word,
    alsoFoundAs = listOf(
        PdfTool.WORD,
        PdfTool.POWERPOINT,
        PdfTool.EXCEL,
        PdfTool.EPUB,
    ),
)

/** The tools under "Organize" on Home, in order: those that change which pages there are and how they lie. */
private val OrganizeTools = listOf(
    PdfTool.MERGE,
    PdfTool.SPLIT,
    PdfTool.REORGANIZE,
    PdfTool.PAGE_LAYOUT,
)

/** The tools under "Edit and sign" on Home, in order: those that add to the pages. */
private val EditTools = listOf(
    PdfTool.FILL_FORM,
    PdfTool.SIGN,
    PdfTool.PAGE_NUMBERS,
    PdfTool.WATERMARK,
)

/** The tools under "Optimize and protect" on Home, in order. */
private val OptimizeTools = listOf(
    PdfTool.COMPRESS,
    PdfTool.REDACT,
    PdfTool.FLATTEN,
    PdfTool.DOCUMENT_INFO,
)

/**
 * The tools under "Convert from PDF" on Home, in order: those that make other files of a PDF.
 * Translate PDF only in the edition that translates (see translationAvailable), so Home, its search
 * and Choose a tool all leave it out elsewhere; PDF to EPUB and PDF to Word are in every edition.
 */
private val FromPdfTools = listOfNotNull(
    PdfTool.PDF_TO_IMAGES_OR_TEXT,
    PdfTool.PDF_TO_EPUB,
    PdfTool.PDF_TO_WORD,
    PdfTool.TRANSLATE.takeIf { translationAvailable },
)

/** The tools that work on PDFs, under their headings, as Home shows them (see [ShareScreen]). */
internal val PdfToolSections = listOf(
    R.string.home_section_view to ViewTools,
    R.string.home_section_organize to OrganizeTools,
    R.string.home_section_edit to EditTools,
    R.string.home_section_optimize to OptimizeTools,
    R.string.home_section_from_pdf to FromPdfTools,
)

/** A tool's name: on its card on Home and at the top of its screen. */
@get:StringRes
internal val PdfTool.title: Int
    get() = when (this) {
        PdfTool.SPLIT -> R.string.tool_split
        PdfTool.MERGE -> R.string.tool_merge
        PdfTool.COMPRESS -> R.string.tool_compress
        PdfTool.PAGE_NUMBERS -> R.string.tool_page_numbers
        PdfTool.WATERMARK -> R.string.tool_watermark
        PdfTool.FILL_FORM -> R.string.tool_fill_form
        PdfTool.SIGN -> R.string.tool_sign
        PdfTool.WORD -> R.string.tool_word
        PdfTool.POWERPOINT -> R.string.tool_powerpoint
        PdfTool.EXCEL -> R.string.tool_excel
        PdfTool.REORGANIZE -> R.string.tool_reorganize
        PdfTool.FLATTEN -> R.string.tool_flatten
        PdfTool.EPUB -> R.string.tool_epub
        PdfTool.REDACT -> R.string.tool_redact
        PdfTool.PDF_TO_IMAGES_OR_TEXT -> R.string.tool_pdf_to_images_or_text
        PdfTool.PDF_TO_EPUB -> R.string.tool_pdf_to_epub
        PdfTool.PDF_TO_WORD -> R.string.tool_pdf_to_word
        PdfTool.PAGE_LAYOUT -> R.string.tool_page_layout
        PdfTool.DOCUMENT_INFO -> R.string.tool_document_info
        PdfTool.READER -> R.string.tool_reader
        // Its texts are the standard edition's own (see TranslateFeature): the other editions carry none.
        PdfTool.TRANSLATE -> translateTitle()
    }

/** What a tool does, in a short line under its name on Home. */
@get:StringRes
internal val PdfTool.detail: Int
    get() = when (this) {
        PdfTool.SPLIT -> R.string.tool_split_detail
        PdfTool.MERGE -> R.string.tool_merge_detail
        PdfTool.COMPRESS -> R.string.tool_compress_detail
        PdfTool.PAGE_NUMBERS -> R.string.tool_page_numbers_detail
        PdfTool.WATERMARK -> R.string.tool_watermark_detail
        PdfTool.FILL_FORM -> R.string.tool_fill_form_detail
        PdfTool.SIGN -> R.string.tool_sign_detail
        PdfTool.WORD -> R.string.tool_word_detail
        PdfTool.POWERPOINT -> R.string.tool_powerpoint_detail
        PdfTool.EXCEL -> R.string.tool_excel_detail
        PdfTool.REORGANIZE -> R.string.tool_reorganize_detail
        PdfTool.FLATTEN -> R.string.tool_flatten_detail
        PdfTool.EPUB -> R.string.tool_epub_detail
        PdfTool.REDACT -> R.string.tool_redact_detail
        PdfTool.PDF_TO_IMAGES_OR_TEXT -> R.string.tool_pdf_to_images_or_text_detail
        PdfTool.PDF_TO_EPUB -> R.string.tool_pdf_to_epub_detail
        PdfTool.PDF_TO_WORD -> R.string.tool_pdf_to_word_detail
        PdfTool.PAGE_LAYOUT -> R.string.tool_page_layout_detail
        PdfTool.DOCUMENT_INFO -> R.string.tool_document_info_detail
        PdfTool.READER -> R.string.tool_reader_detail
        PdfTool.TRANSLATE -> translateDetail()
    }

internal val PdfTool.icon: ImageVector
    get() = when (this) {
        PdfTool.SPLIT -> Icons.Rounded.Splitscreen
        PdfTool.MERGE -> Icons.Rounded.Collections
        PdfTool.COMPRESS -> Icons.Rounded.Compress
        PdfTool.PAGE_NUMBERS -> Icons.Rounded.FormatListNumbered
        PdfTool.WATERMARK -> Icons.AutoMirrored.Rounded.BrandingWatermark
        PdfTool.FILL_FORM -> Icons.Rounded.Checklist
        PdfTool.SIGN -> Icons.Rounded.Draw
        PdfTool.WORD -> Icons.Rounded.Description
        PdfTool.POWERPOINT -> Icons.Rounded.Slideshow
        PdfTool.EXCEL -> Icons.Rounded.TableChart
        PdfTool.REORGANIZE -> Icons.Rounded.GridView
        PdfTool.FLATTEN -> Icons.Rounded.Layers
        PdfTool.EPUB -> Icons.Rounded.AutoStories
        PdfTool.REDACT -> Icons.Rounded.VisibilityOff
        PdfTool.PDF_TO_IMAGES_OR_TEXT -> Icons.Rounded.Image
        // An open book and a page with lines to edit: not EPUB to PDF's and Word to PDF's own.
        PdfTool.PDF_TO_EPUB -> Icons.Rounded.ImportContacts
        PdfTool.PDF_TO_WORD -> Icons.Rounded.EditNote
        PdfTool.PAGE_LAYOUT -> Icons.AutoMirrored.Rounded.ViewQuilt
        PdfTool.DOCUMENT_INFO -> Icons.Rounded.Info
        PdfTool.READER -> Icons.AutoMirrored.Rounded.MenuBook
        PdfTool.TRANSLATE -> Icons.Rounded.Translate
    }

/** Hidden words, separated by commas, that also find a tool in Home's search. */
@get:StringRes
private val PdfTool.keywords: Int
    get() = when (this) {
        PdfTool.SPLIT -> R.string.search_keywords_split
        PdfTool.MERGE -> R.string.search_keywords_merge
        PdfTool.COMPRESS -> R.string.search_keywords_compress
        PdfTool.PAGE_NUMBERS -> R.string.search_keywords_page_numbers
        PdfTool.WATERMARK -> R.string.search_keywords_watermark
        PdfTool.FILL_FORM -> R.string.search_keywords_fill_form
        PdfTool.SIGN -> R.string.search_keywords_sign
        PdfTool.WORD -> R.string.search_keywords_word
        PdfTool.POWERPOINT -> R.string.search_keywords_powerpoint
        PdfTool.EXCEL -> R.string.search_keywords_excel
        PdfTool.REORGANIZE -> R.string.search_keywords_reorganize
        PdfTool.FLATTEN -> R.string.search_keywords_flatten
        PdfTool.EPUB -> R.string.search_keywords_epub
        PdfTool.REDACT -> R.string.search_keywords_redact
        PdfTool.PDF_TO_IMAGES_OR_TEXT -> R.string.search_keywords_pdf_to_images_or_text
        PdfTool.PDF_TO_EPUB -> R.string.search_keywords_pdf_to_epub
        PdfTool.PDF_TO_WORD -> R.string.search_keywords_pdf_to_word
        PdfTool.PAGE_LAYOUT -> R.string.search_keywords_page_layout
        PdfTool.DOCUMENT_INFO -> R.string.search_keywords_document_info
        PdfTool.READER -> R.string.search_keywords_reader
        PdfTool.TRANSLATE -> translateKeywords()
    }

/**
 * A card on Home: Images to PDF, Documents to PDF or Scan document, which have no [tool], or one of
 * the PDF tools. The search also finds it by the texts of the tools it stands for, [alsoFoundAs]:
 * their names as its name, their descriptions and keywords as its other text; and by the texts
 * [alsoFoundBy] (string resources), as its other text, never its name.
 */
private class HomeCard(
    val tool: PdfTool?,
    val icon: ImageVector,
    @param:StringRes val title: Int,
    @param:StringRes val detail: Int,
    @param:StringRes val keywords: Int,
    val alsoFoundAs: List<PdfTool> = emptyList(),
    val alsoFoundBy: List<Int> = emptyList(),
)

/**
 * Edit PDF's name, description and hidden words: Edit PDF, a tool until 2.0.0, is the reader's
 * Annotate, so what found it finds Read and annotate, in every language.
 */
private val EditPdfWords = listOf(
    R.string.tool_edit,
    R.string.tool_edit_detail,
    R.string.search_keywords_edit,
)

private fun cards(tools: List<PdfTool>) = tools.map {
    HomeCard(it, it.icon, it.title, it.detail, it.keywords, alsoFoundBy = if (it == PdfTool.READER) EditPdfWords else emptyList())
}

/** Scan document, as the search finds it: it shows with its two buttons, as at the top of Home. */
private val ScanCard = HomeCard(null, Icons.Rounded.DocumentScanner, R.string.scan_title, R.string.scan_detail, R.string.search_keywords_scan)

private class HomeSection(@param:StringRes val heading: Int, val cards: List<HomeCard>)

/** Home's sections in order, each a heading over its cards. The search looks through these same cards. */
private val HomeSections = listOf(
    HomeSection(R.string.home_section_view, cards(ViewTools)),
    HomeSection(
        R.string.home_section_create,
        listOf(
            HomeCard(null, Icons.Rounded.PictureAsPdf, R.string.tool_images, R.string.tool_images_detail, R.string.search_keywords_images),
            DocumentsCard,
        ),
    ),
    HomeSection(R.string.home_section_organize, cards(OrganizeTools)),
    HomeSection(R.string.home_section_edit, cards(EditTools)),
    HomeSection(R.string.home_section_optimize, cards(OptimizeTools)),
    HomeSection(R.string.home_section_from_pdf, cards(FromPdfTools)),
)

/**
 * Home: Scan document at the top, whose two buttons take a photo ([onScanPhoto]) or pick images
 * ([onScanUpload]) to make pages of, and a quieter one scans an ID card's two sides onto one page
 * ([onScanCard]), then the files saved last ([recentFiles], if any), then the tools in their
 * sections, and a search field above them. Documents to PDF picks files ([onDocuments]), and Read
 * and annotate a file to open in the reader ([onOpenFile]).
 * While something is typed, what it finds (Scan document too) shows in one list instead, without the
 * sections, and Scan document and the files leave the top.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    snackbar: SnackbarHostState,
    query: String,
    onQueryChange: (String) -> Unit,
    onScanPhoto: () -> Unit,
    onScanUpload: () -> Unit,
    onScanCard: () -> Unit,
    recentFiles: List<RecentFile>,
    recentActions: RecentFileActions,
    onAllRecentFiles: () -> Unit,
    onImages: () -> Unit,
    onDocuments: () -> Unit,
    onTool: (PdfTool) -> Unit,
    onSettings: () -> Unit,
    onFeedback: () -> Unit,
    onOpenFile: () -> Unit,
) {
    // A hairline shows under the bar once the page scrolls under it.
    val barScroll = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(barScroll.nestedScrollConnection),
        topBar = {
            UsugamiTopBar(
                scrollBehavior = barScroll,
                title = { BarTitle(stringResource(R.string.home_title), wordmark = true) },
                actions = {
                    GlyphButton(onClick = onSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings))
                    }
                },
            )
        },
        // Messages can arrive on any screen, such as about shared images Usugami can't use. One with
        // nowhere to show would wait, and show up later on another screen.
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val open = { card: HomeCard ->
            when {
                card === DocumentsCard -> onDocuments()
                card.tool == null -> onImages()
                card.tool == PdfTool.READER -> onOpenFile()
                else -> onTool(card.tool)
            }
        }
        // The list ends above the keyboard, so every tool found can be scrolled to while typing.
        // The screen's margin is each block's own, not the column's: the sheets under the Scan block
        // reach into it, and what shows and hides the block clips to its own bounds.
        Column(
            Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = HomeWidth).fillMaxWidth()) {
                Text(
                    stringResource(R.string.home_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                // While searching, it shows among what is found, if it is.
                AnimatedVisibility(
                    visible = query.isBlank(),
                    enter = Motion.sectionEnter(),
                    exit = Motion.sectionExit(),
                    label = "scan card",
                ) {
                    // The room above and at the start for the sheets under it lies inside the clip.
                    ScanDocumentCard(onScanPhoto, onScanUpload, onScanCard, Modifier.padding(start = 16.dp, top = 18.dp, end = 16.dp))
                }
                AnimatedVisibility(
                    visible = query.isBlank() && recentFiles.isNotEmpty(),
                    enter = Motion.sectionEnter(),
                    exit = Motion.sectionExit(),
                    label = "recent files",
                ) {
                    // The last file removed fades out as it was.
                    RecentFilesSection(freezeWhen(recentFiles.isEmpty(), recentFiles), recentActions, onAllRecentFiles)
                }
                // 14 above, not 16: lines of text take whole pixels, which costs Home about 2 dp above
                // Images to PDF, and the row must end where it ended in 2.0.1, on the first screen.
                SearchField(query, onQueryChange, Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp))
                // The margins are inside the layer that fades, so the sheets under a Scan block found by
                // the search are not cut off while it fades.
                Crossfade(targetState = query.isNotBlank(), animationSpec = Motion.short(), label = "homeSearch") { searching ->
                    if (searching) {
                        // Once the search is cleared, the results fade out as they were (not as "no tools
                        // match", which a screen reader would also read out).
                        SearchResults(freezeWhen(query.isBlank(), query), open, onFeedback, Modifier.padding(horizontal = 16.dp)) {
                            ScanDocumentCard(onScanPhoto, onScanUpload, onScanCard, Modifier.padding(top = 18.dp))
                        }
                    } else {
                        // To add a tool, add its card to its section.
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            for (section in HomeSections) {
                                ToolSection(section.heading) {
                                    for (card in section.cards) ToolCard(card.icon, card.title, card.detail) { open(card) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** How wide Home's content gets: the widest content, with the screen's margin on each side. */
private val HomeWidth = Space.content + Space.screen * 2

/**
 * The files saved last, newest first, under a heading with See all, which opens the Recent files
 * screen with every file on the list.
 */
@Composable
private fun RecentFilesSection(files: List<RecentFile>, actions: RecentFileActions, onSeeAll: () -> Unit) {
    // The file whose menu is open, kept when the activity is recreated.
    val menu = rememberSaveable { mutableStateOf<String?>(null) }
    val today = rememberToday()
    Column(Modifier.padding(horizontal = 16.dp)) {
        // On one line with See all: the heading's room above it would put it lower than See all if
        // the two were centred.
        Row {
            SectionHeading(stringResource(R.string.recent_title), Modifier.weight(1f).alignByBaseline(), top = 16.dp, bottom = 0.dp)
            QuietButton(onClick = onSeeAll, modifier = Modifier.alignByBaseline()) { Text(stringResource(R.string.recent_see_all)) }
        }
        // The rows were cards of their own: the sheet round them is only drawn, as no node (R17).
        Sheet(Modifier.fillMaxWidth(), group = false) {
            DividedColumn {
                for (file in files.take(HOME_RECENT_FILES)) {
                    key(file.uri) { RecentFileRow(file, today, menu, actions) }
                }
            }
        }
    }
}

/** How many of the files saved last Home shows. */
private const val HOME_RECENT_FILES = 3

/** The search well. The keyboard's search key just closes the keyboard. */
@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    WellField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(R.string.home_search_hint)) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        trailingIcon = if (query.isNotEmpty()) {
            {
                GlyphButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.home_search_clear))
                }
            }
        } else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            keyboard?.hide()
            focus.clearFocus()
        }),
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * The tools [query] finds, in one list without the sections, under a line saying how many there are
 * (or that there are none), which a screen reader reads out as the user types. Scan document shows
 * as [scanCard] when it is found, first, above one sheet of the tools found.
 */
@Composable
private fun SearchResults(query: String, open: (HomeCard) -> Unit, onFeedback: () -> Unit, modifier: Modifier = Modifier, scanCard: @Composable () -> Unit) {
    val cards = listOf(ScanCard) + HomeSections.flatMap { it.cards }
    // Each card's name, then what it says it does and its hidden keywords, in the screens' language,
    // with those of the tools it stands for. The tools that take several files at once are also
    // found by words such as "batch".
    val batch = stringResource(R.string.search_keywords_batch)
    val texts = cards.associateWith { card ->
        val names = listOf(stringResource(card.title)) + card.alsoFoundAs.map { stringResource(it.title) }
        val more = listOf(stringResource(card.detail), stringResource(card.keywords)) +
            card.alsoFoundAs.flatMap { listOf(stringResource(it.detail), stringResource(it.keywords)) } +
            // Edit PDF, a tool until 2.0.0, is the reader's Annotate: what found it finds the reader, in every language.
            card.alsoFoundBy.map { stringResource(it) } +
            if (card.tool?.isBatch == true || card.alsoFoundAs.any { it.isBatch }) listOf(batch) else emptyList()
        names.joinToString(" ") to more.joinToString(" ")
    }
    val found = remember(query, texts) {
        ToolSearch.search(cards, query, name = { texts.getValue(it).first }, moreText = { texts.getValue(it).second })
    }
    Column(modifier) {
        // One line for both, so a screen reader hears each change of it.
        val none = found.isEmpty()
        Text(
            if (none) stringResource(R.string.home_search_none, query.trim()) else pluralStringResource(R.plurals.home_search_results, found.size, found.size),
            style = if (none) MaterialTheme.typography.bodyLarge else Usugami.type.section,
            color = if (none) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .padding(start = 8.dp, top = if (none) 24.dp else 16.dp, end = 8.dp, bottom = 8.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (none) QuietButton(onClick = onFeedback) { Text(stringResource(R.string.feedback_ask)) }
        // Scan document is a block of its own, not a row: it comes first, whatever its rank.
        val scan = ScanCard in found
        if (scan) scanCard()
        val tools = found.filter { it !== ScanCard }
        if (tools.isNotEmpty()) {
            if (scan) Spacer(Modifier.height(Space.gap))
            // The cards found were cards of their own: the sheet round them is only drawn, as no node (R17).
            Sheet(Modifier.fillMaxWidth(), group = false) {
                DividedColumn {
                    for (card in tools) ToolCard(card.icon, card.title, card.detail) { open(card) }
                }
            }
        }
    }
}

/**
 * Scan document: a lilac sheet with two more lying under it, larger than the tools' rows, with a
 * button that takes a photo and one that picks images, each starting at once, and under them a
 * quieter one that scans an ID card's front and back ([onIdCard]). The sheets under it need room
 * above it and at its start, with nothing that clips in between: [modifier] gives it.
 */
@Composable
private fun ScanDocumentCard(onTakePhoto: () -> Unit, onUpload: () -> Unit, onIdCard: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Usugami.colors
    Sheet(modifier.fillMaxWidth().stack(2), color = colors.lilac, border = null) {
        Column(Modifier.padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(44.dp))
                Spacer(Modifier.width(16.dp))
                // One item for a screen reader, a heading as the tools' sections have, before the buttons.
                Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
                    Text(stringResource(R.string.scan_title), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.scan_detail), style = MaterialTheme.typography.bodyMedium, color = colors.onLilacVariant)
                }
            }
            Spacer(Modifier.height(16.dp))
            // Side by side, as tall as each other when a long label takes two lines. A word too wide for
            // its button (in German on a narrow phone) makes both labels a little smaller, one size,
            // rather than breaking; set here, not by auto-size, so the buttons are as tall as the labels
            // shown. Where they would get smaller than ScanLabelSmallest (German with a large font size),
            // the buttons go one above the other instead, each across the card, at the font size chosen.
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val photo = stringResource(R.string.add_from_camera)
                val upload = stringResource(R.string.scan_upload)
                val labels = listOf(photo, upload)
                val style = MaterialTheme.typography.labelLarge
                val beside = wholeWordsFontSize(labels, style, (maxWidth - ScanButtonGap) / 2 - ScanButtonChrome)
                val stacked = beside < ScanLabelSmallest
                val size = if (stacked) wholeWordsFontSize(labels, style, maxWidth - ScanButtonChrome) else beside
                val labelStyle = style.withEmLineHeight().copy(fontSize = size)
                val takePhoto: @Composable (Modifier) -> Unit = { modifier ->
                    PrimaryButton(onClick = onTakePhoto, modifier = modifier, contentPadding = ButtonWithGlyphPadding) {
                        ButtonGlyph(Icons.Rounded.PhotoCamera)
                        Text(photo, style = labelStyle, textAlign = TextAlign.Center, autoSize = WholeWordsAutoSize(size))
                    }
                }
                val pick: @Composable (Modifier) -> Unit = { modifier ->
                    PaperButton(onClick = onUpload, modifier = modifier, contentPadding = ButtonWithGlyphPadding) {
                        ButtonGlyph(Icons.Rounded.PhotoLibrary)
                        Text(upload, style = labelStyle, textAlign = TextAlign.Center, autoSize = WholeWordsAutoSize(size))
                    }
                }
                if (stacked) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        takePhoto(Modifier.fillMaxWidth())
                        pick(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(ScanButtonGap)) {
                        takePhoto(Modifier.weight(1f).fillMaxHeight())
                        pick(Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            // Quieter than the two above, in the sheet's own colour.
            QuietButton(
                onClick = onIdCard,
                modifier = Modifier.fillMaxWidth(),
                contentColor = colors.onLilac,
                contentPadding = ButtonWithGlyphPadding,
            ) {
                ButtonGlyph(Icons.Rounded.Badge)
                Text(stringResource(R.string.scan_id_card), textAlign = TextAlign.Center)
            }
        }
    }
}

/** Between the Scan document card's two buttons. */
private val ScanButtonGap = 10.dp

/** A Scan document button's width besides its label: its padding (16 dp each side), glyph and the gap after it. */
private val ScanButtonChrome = 16.dp + 16.dp + 20.dp + 8.dp

/**
 * The smallest the Scan document buttons' labels get side by side, as small as the app's other labels
 * that shrink to fit get: a word that would need smaller puts the buttons one above the other.
 */
private val ScanLabelSmallest = 11.sp

/** A small heading, which a screen reader can jump to, over one sheet of tool rows. */
@Composable
internal fun ToolSection(@StringRes heading: Int, cards: @Composable () -> Unit) {
    SectionHeading(stringResource(heading), top = 16.dp, bottom = 8.dp)
    // The tools were cards of their own: the sheet round them is only drawn, as no node (R17).
    Sheet(Modifier.fillMaxWidth(), group = false) {
        DividedColumn(content = cards)
    }
}

/** A tool's row: one button holding its name and what it does. */
@Composable
internal fun ToolCard(icon: ImageVector, @StringRes title: Int, @StringRes detail: Int, onClick: () -> Unit) {
    // Compact, so more of the tools fit on a screen.
    SheetRow(icon = icon, onClick = onClick, padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
