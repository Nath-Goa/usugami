package io.github.nath_goa.usugami.ui.scan

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.East
import androidx.compose.material.icons.rounded.North
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.South
import androidx.compose.material.icons.rounded.West
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.image.CropPoint
import io.github.nath_goa.usugami.core.image.CropQuad
import io.github.nath_goa.usugami.core.image.LookAdjustments
import io.github.nath_goa.usugami.core.image.PageLook
import io.github.nath_goa.usugami.data.image.ImageItem
import io.github.nath_goa.usugami.data.image.OriginalImage
import io.github.nath_goa.usugami.data.image.PageCropper
import io.github.nath_goa.usugami.ui.CropSession
import io.github.nath_goa.usugami.ui.Motion
import io.github.nath_goa.usugami.ui.ScanQueue
import io.github.nath_goa.usugami.ui.freezeWhen
import io.github.nath_goa.usugami.ui.kit.BarTitle
import io.github.nath_goa.usugami.ui.kit.ButtonGlyph
import io.github.nath_goa.usugami.ui.kit.ButtonWithGlyphPadding
import io.github.nath_goa.usugami.ui.kit.CircularProgress
import io.github.nath_goa.usugami.ui.kit.GlyphButton
import io.github.nath_goa.usugami.ui.kit.PaperButton
import io.github.nath_goa.usugami.ui.kit.PrimaryButton
import io.github.nath_goa.usugami.ui.kit.QuietButton
import io.github.nath_goa.usugami.ui.kit.Space
import io.github.nath_goa.usugami.ui.kit.TurnIcon
import io.github.nath_goa.usugami.ui.kit.Unmirrored
import io.github.nath_goa.usugami.ui.kit.Usugami
import io.github.nath_goa.usugami.ui.kit.UsugamiTopBar
import io.github.nath_goa.usugami.ui.kit.blockTouches
import io.github.nath_goa.usugami.ui.screenSlide
import io.github.nath_goa.usugami.ui.slideInProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What the crop screen chose for its page: [corners] as the screen shows the image turned [rotation]
 * degrees clockwise (the page's turn), the page's [look] and [adjustments], and whether every page
 * takes that look and those adjustments ([allPages]).
 */
class CropChoices(
    val corners: CropQuad,
    val rotation: Int,
    val look: PageLook,
    val adjustments: LookAdjustments,
    val allPages: Boolean,
)

/**
 * What the crop screen's buttons do: [done] finishes the page (an image of a scan goes on to the
 * next), and [close] leaves. On a scan's image, [back] goes to the image before, [discard] discards
 * a photo and [stop] stops cropping images picked, leaving the rest as they are.
 */
class CropActions(
    val done: (CropChoices) -> Unit,
    val close: () -> Unit,
    val back: () -> Unit,
    val discard: () -> Unit,
    val stop: () -> Unit,
)

/**
 * Crops a page out of its image in two steps. First the page itself: the image (turned as on its
 * page) with four corners and four sides to drag onto the page's edges, a magnifier under the finger
 * while dragging, and buttons that move the chosen handle a step at a time (a screen reader finds
 * each handle, with the same moves as actions). Then its look: the page straightened as it will be,
 * the looks to choose from, its brightness and contrast (see [FilterStep]). On both, Rotate left and
 * right in the bar turn the image, the corners with it. Back on the second step goes back to the
 * first, with the corners kept. The images of a scan ([scan]) have the first step alone, one after
 * another, with Next on each: Back goes to the image before (which comes back from the other side),
 * a photo can be discarded and images picked left as they are; while the next is awaited the screen
 * says so. An ID card's side says which side it is, and speaks of the card; one the ID card flow is
 * adding is discarded when left, and goes on to the back with Next, or ends with Done.
 * What the steps chose is kept through rotation, Android stopping Usugami, and a tool opened over
 * the screen for files shared to Usugami (UsugamiApp keeps it then).
 * [active] is false while the screen animates away: it then takes no Back. [arrived] is true once it
 * has come in.
 */
@Composable
fun CropScreen(
    session: CropSession?,
    items: List<ImageItem>,
    scan: ScanQueue?,
    active: Boolean,
    arrived: Boolean,
    snackbar: SnackbarHostState,
    actions: CropActions,
) {
    // Given to a page's screen while it animates away, as UsugamiApp does for screens.
    val idleSnackbar = remember { SnackbarHostState() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Where among the scan's images the page showing (or awaited) is, so the image before comes back
    // from the other side.
    val place = when {
        scan == null -> 0
        session?.staged == true -> scan.pages.indexOf(session.itemId) + 1
        else -> scan.place
    }
    // A scan's image is one screen while it is awaited and once it shows: its page found comes in
    // place of the wait, and only the next image (or the one before) slides. So does the place of an
    // image picked that is still being added. Any other opening is a screen of its own.
    val key: Any? = when {
        session?.staged == true -> ScanImage(session.itemId)
        session == null && scan != null -> scan.waiting.firstOrNull()?.let(::ScanImage) ?: ScanPlace(place)
        else -> session?.opened
    }
    val pages = updateTransition(CropPage(key, place), label = "crop page")
    pages.AnimatedContent(
        modifier = Modifier.background(Usugami.colors.screenDim),
        contentKey = { it.key },
        // A later image lies over the one before: it slides in over it, and slides away from it on Back.
        // The image awaited in its place takes it without a slide.
        transitionSpec = {
            if (initialState.awaits(targetState)) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                Motion.screenTransition(forward = targetState.place >= initialState.place, depth = targetState.place, rtl = rtl)
            }
        },
    ) { page ->
        val live = active && transition.targetState == EnterExitState.Visible
        // What it shows while it is the screen showing, and still as it goes.
        val shown = freezeWhen(!live, session)
        val item = freezeWhen(!live, items.firstOrNull { it.id == ((page.key as? ScanImage)?.id ?: shown?.itemId) })
        // The image read while its page is still looked for: a scan's image then shows with it at once.
        val photo by rememberUpright(item?.source)
        val read = photo?.takeIf { it.path == item?.source?.path }
        val settled = arrived && live && transition.currentState == EnterExitState.Visible
        val cameOver = remember { pages.segment.let { !it.initialState.awaits(it.targetState) && it.targetState.place >= it.initialState.place } }
        val away = slideInProgress(cameOver)
        Inert(!live, slide = Modifier.screenSlide(away, rtl)) {
            val messages = if (live) snackbar else idleSnackbar
            if (shown == null || (shown.staged && item != null && read == null)) {
                ScanWaiting(freezeWhen(!live, scan), live, messages, actions)
            } else {
                val shownScan = freezeWhen(!live, scan)?.takeIf { shown.staged }
                CropSteps(
                    session = shown,
                    item = item?.takeIf { it.id == shown.itemId },
                    photo = read?.bitmap,
                    pageCount = items.size,
                    scan = shownScan,
                    live = live,
                    settled = settled,
                    snackbar = messages,
                    actions = actions,
                )
            }
        }
    }
}

/**
 * The crop screen's two steps for [session]'s page. [live] is false while the page's screen animates
 * away, [settled] true once it has come in.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CropSteps(
    session: CropSession,
    item: ImageItem?,
    photo: Bitmap?,
    pageCount: Int,
    scan: ScanQueue?,
    live: Boolean,
    settled: Boolean,
    snackbar: SnackbarHostState,
    actions: CropActions,
) {
    // Kept through rotation and Android stopping Usugami.
    val state = rememberSaveable(session.opened, saver = CropState.Saver) {
        CropState(session.shown(session.start), session.rotation, session.look, session.adjustments)
    }
    val source = item?.source
    BackHandler(enabled = live) {
        when {
            // A scan's image: the image before, or out of cropping on the first.
            session.staged -> actions.back()
            state.step == CropStep.FILTERS -> state.step = CropStep.CROP
            else -> actions.close()
        }
    }
    fun choices() = CropChoices(state.corners, state.rotation, state.look, state.adjustments, state.allPages && pageCount > 1)
    fun turn(degrees: Int) = state.turn(degrees, source?.uprightWidth ?: 1, source?.uprightHeight ?: 1)
    val idleSnackbar = remember { SnackbarHostState() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    val steps = updateTransition(state.step, label = "crop step")
    steps.AnimatedContent(
        modifier = Modifier.background(Usugami.colors.screenDim),
        // A number: an enum's hash isn't the same each time Usugami starts, which would lose what
        // the step keeps for when Android stops it.
        contentKey = { it.ordinal },
        transitionSpec = { Motion.screenTransition(forward = targetState.ordinal > initialState.ordinal, depth = targetState.ordinal, rtl = rtl) },
    ) { step ->
        val filters = step == CropStep.FILTERS
        val stepLive = transition.targetState == EnterExitState.Visible
        val here = settled && stepLive && transition.currentState == EnterExitState.Visible
        val cameOver = remember { steps.segment.let { it.targetState.ordinal > it.initialState.ordinal } }
        val away = slideInProgress(cameOver)
        val title = stringResource(if (filters) R.string.filter_title else R.string.crop_title)
        // Which side of an ID card, or which image of a scan, this is goes with the name, so the next
        // one is heard coming in.
        val place = when {
            session.side != null -> stringResource(if (session.side == CardSide.FRONT) R.string.card_front else R.string.card_back)
            scan != null -> stringResource(R.string.reader_page_of_spoken, scan.place, scan.total)
            else -> null
        }
        val pane = if (place == null) title else stringResource(R.string.scan_pane_title, title, place)
        // Each step is a pane, which a screen reader names once it has come in. While it fades in, a
        // screen reader leaves it out, and only a change, such as this, makes it look again.
        Inert(!stepLive, Modifier.semantics { if (here) paneTitle = pane }, slide = Modifier.screenSlide(away, rtl)) {
            Scaffold(
                topBar = {
                    UsugamiTopBar(
                        title = { StepTitle(title, place) },
                        navigationIcon = {
                            when {
                                // A scan's image: the image before.
                                session.staged -> GlyphButton(onClick = actions.back) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                                }
                                filters -> GlyphButton(onClick = { state.step = CropStep.CROP }) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                                }
                                // An ID card's side being added goes when left.
                                session.cardScan -> GlyphButton(onClick = actions.close) {
                                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.crop_discard))
                                }
                                else -> GlyphButton(onClick = actions.close) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                                }
                            }
                        },
                        actions = {
                            // A scan's photo can be discarded, and the rest of the images picked left as they are.
                            if (session.staged) {
                                if (session.fromCamera) {
                                    GlyphButton(onClick = actions.discard) {
                                        Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.crop_discard))
                                    }
                                } else {
                                    GlyphButton(onClick = actions.stop) {
                                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.crop_stop))
                                    }
                                }
                            }
                            // Rotate left and right: a quarter turn of the image, and of the page with it.
                            GlyphButton(onClick = { turn(-90) }) {
                                TurnIcon(clockwise = false, description = stringResource(R.string.crop_rotate_left))
                            }
                            GlyphButton(onClick = { turn(90) }) {
                                TurnIcon(clockwise = true, description = stringResource(R.string.crop_rotate_right))
                            }
                        },
                        subtitle = true,
                    )
                },
                snackbarHost = { SnackbarHost(if (stepLive) snackbar else idleSnackbar) },
            ) { padding ->
                Box(Modifier.padding(padding)) {
                    if (!filters) {
                        // A scan's image has its corners alone: Next gives them to it, and the scan goes on.
                        CornersStep(session, source, photo, state, onNext = { if (session.staged) actions.done(choices()) else state.step = CropStep.FILTERS })
                    } else {
                        FilterStep(
                            photo = photo,
                            corners = session.upright(state.corners, state.rotation),
                            rotation = state.rotation,
                            look = state.look,
                            adjustments = state.adjustments,
                            allPages = state.allPages.takeIf { pageCount > 1 },
                            onLook = { state.look = it },
                            onBrightness = { state.adjustments = state.adjustments.copy(brightness = it) },
                            onContrast = { state.adjustments = state.adjustments.copy(contrast = it) },
                            onAllPages = { state.allPages = it },
                            buttons = {
                                when {
                                    // An ID card's side being added: the front goes on to the back's prompt.
                                    session.cardScan && session.side == CardSide.FRONT -> StepButtons(
                                        StepButton(R.string.crop_next, Icons.AutoMirrored.Rounded.ArrowForward, iconAfter = true) { actions.done(choices()) },
                                    )
                                    else -> StepButtons(StepButton(R.string.crop_done, Icons.Rounded.Check) { actions.done(choices()) })
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

private enum class CropStep { CROP, FILTERS }

/**
 * [source] upright, read once in the background at the size the crop screen shows it (the steps show
 * it turned as the page is): null until it has been read, then with its bitmap, null if it couldn't be.
 */
@Composable
private fun rememberUpright(source: OriginalImage?): State<Upright?> {
    val window = LocalWindowInfo.current.containerSize
    val side = min(PREVIEW_MAX, max(window.width, window.height))
    return produceState<Upright?>(null, source?.path) {
        val shown = source ?: return@produceState
        value = withContext(Dispatchers.IO) { Upright(shown.path, runCatching { PageCropper.upright(shown, side) }.getOrNull()) }
    }
}

/** The image at [path], upright, as the crop screen shows it: [bitmap], null when it couldn't be read. */
private class Upright(val path: String, val bitmap: Bitmap?)

/**
 * Which screen the crop screen shows: [key] tells them apart (a scan's image, awaited or shown, or
 * another page's opening), and [place] is where among the scan's images it is (0 outside a scan),
 * which decides the side it comes in from and which lies over which.
 */
private data class CropPage(val key: Any?, val place: Int) {
    /** Whether this is the place of an image still being added, and [next] that image in it. */
    fun awaits(next: CropPage) = key is ScanPlace && next.key is ScanImage && next.place == place
}

/** A scan's image, by its id, on the crop screen. */
private data class ScanImage(val id: Long)

/** The place among a scan's images of one picked that is still being added, on the crop screen. */
private data class ScanPlace(val place: Int)

/**
 * A step's title, and under it [place]: for an image of a scan, which of its images this is (also on
 * the scan's Filters screen, which page shows large); for an ID card's side, which side.
 */
@Composable
internal fun StepTitle(title: String, place: String?) {
    Column {
        BarTitle(title)
        if (place != null) {
            Text(
                place,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The crop screen while a scan waits for its next image: one still being added, its page being looked
 * for or its photo read, or (gone back to) being made. Back goes back as on an image; images picked
 * can be left as they are from here too.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScanWaiting(scan: ScanQueue?, live: Boolean, snackbar: SnackbarHostState, actions: CropActions) {
    BackHandler(enabled = live, onBack = actions.back)
    Scaffold(
        topBar = {
            UsugamiTopBar(
                title = { StepTitle(stringResource(R.string.crop_title), scan?.let { stringResource(R.string.reader_page_of_spoken, it.place, it.total) }) },
                navigationIcon = {
                    GlyphButton(onClick = actions.back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back)) }
                },
                actions = {
                    if (scan != null && !scan.camera) {
                        GlyphButton(onClick = actions.stop) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.crop_stop)) }
                    }
                },
                subtitle = true,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgress()
            if (scan != null && scan.waiting.isEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.adding_images),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

/**
 * What the crop screen's steps have chosen so far: the [corners] as the screen shows the image
 * turned [rotation] degrees clockwise, the handle the arrow buttons move ([chosen]: a corner, 0 to 3,
 * or a side, [CORNERS] + 0 to 3), the page's [look] and [adjustments], and whether every page takes
 * them ([allPages]).
 */
@Stable
private class CropState(
    corners: CropQuad,
    rotation: Int,
    look: PageLook,
    adjustments: LookAdjustments,
    step: CropStep = CropStep.CROP,
    chosen: Int = CropQuad.TOP_LEFT,
    allPages: Boolean = false,
) {
    var corners by mutableStateOf(corners)
    var rotation by mutableIntStateOf(rotation)
    var look by mutableStateOf(look)
    var adjustments by mutableStateOf(adjustments)
    var step by mutableStateOf(step)
    var chosen by mutableIntStateOf(chosen)
    var allPages by mutableStateOf(allPages)

    /**
     * Turns the image [degrees] clockwise (a quarter turn either way), the corners and the handle
     * chosen with it ([width] × [height]: the image upright).
     */
    fun turn(degrees: Int, width: Int, height: Int) {
        corners = corners.turned(degrees)
        val quarters = Math.floorMod(degrees, 360) / 90
        chosen = chosen / CORNERS * CORNERS + (chosen % CORNERS + quarters) % CORNERS
        rotation = Math.floorMod(rotation + degrees, 360)
        val sideways = rotation % 180 != 0
        settle(if (sideways) height else width, if (sideways) width else height)
    }

    /** Moves handle [handle] by ([dx], [dy]), as fractions of the image shown, [width] × [height] pixels. */
    fun move(handle: Int, dx: Float, dy: Float, width: Int, height: Int) {
        corners = if (handle < CORNERS) corners.moved(handle, dx, dy) else corners.movedSide(handle - CORNERS, dx, dy, width, height)
    }

    /**
     * Once a drag or a step is over, the corners take the order a page's corners have, so each is
     * named for where it is, and the handle chosen stays the same corner or side ([width] × [height]:
     * the image as shown).
     */
    fun settle(width: Int, height: Int) {
        val ordered = corners.ordered(width, height)
        if (ordered == corners || !ordered.isUsable(width, height)) return
        chosen = if (chosen < CORNERS) {
            ordered.corners.indexOf(corners[chosen]).coerceAtLeast(0)
        } else {
            val side = chosen - CORNERS
            val ends = setOf(corners[side], corners[(side + 1) % 4])
            CORNERS + ((0..3).firstOrNull { setOf(ordered[it], ordered[(it + 1) % 4]) == ends } ?: side)
        }
        corners = ordered
    }

    companion object {
        val Saver = listSaver<CropState, Any>(
            save = { state ->
                listOf(
                    FloatArray(8) { i -> state.corners[i / 2].let { if (i % 2 == 0) it.x else it.y } },
                    state.rotation,
                    state.look.ordinal,
                    state.adjustments.brightness,
                    state.adjustments.contrast,
                    state.step.ordinal,
                    state.chosen,
                    state.allPages,
                )
            },
            restore = { v ->
                val corners = v[0] as FloatArray
                CropState(
                    corners = CropQuad(List(4) { CropPoint(corners[2 * it], corners[2 * it + 1]) }),
                    rotation = v[1] as Int,
                    look = PageLook.entries[v[2] as Int],
                    adjustments = LookAdjustments(v[3] as Int, v[4] as Int),
                    step = CropStep.entries[v[5] as Int],
                    chosen = v[6] as Int,
                    allPages = v[7] as Boolean,
                )
            },
        )
    }
}

/**
 * The crop screen's first step: the image with the page's outline to drag onto the page, the hint
 * above it, the controls that move the chosen handle or reset the corners, and Next.
 */
@Composable
private fun CornersStep(session: CropSession, source: OriginalImage?, photo: Bitmap?, state: CropState, onNext: () -> Unit) {
    val sideways = state.rotation % 180 != 0
    // The image's size as the screen shows it, turned.
    val shownWidth = source?.let { if (sideways) it.uprightHeight else it.uprightWidth } ?: 1
    val shownHeight = source?.let { if (sideways) it.uprightWidth else it.uprightHeight } ?: 1
    val corners = state.corners
    val usable = corners.isWhole() || corners.ordered(shownWidth, shownHeight).isUsable(shownWidth, shownHeight)
    val image = remember(photo) { photo?.asImageBitmap() }

    // A move of the chosen handle (or of [handle]) by a step, from where it is when the button is
    // pressed: quick presses each move it a step.
    val step = STEP * max(shownWidth, shownHeight)
    fun nudge(handle: Int, dx: Int, dy: Int) {
        state.chosen = handle
        state.move(handle, dx * step / shownWidth, dy * step / shownHeight, shownWidth, shownHeight)
        state.settle(shownWidth, shownHeight)
    }

    StepLayout(
        hint = { wide ->
            // An ID card's side speaks of the card.
            val card = session.side != null
            val page = stringResource(
                when {
                    card -> if (session.foundPage) R.string.card_crop_found else R.string.card_crop_not_found
                    else -> if (session.foundPage) R.string.crop_found else R.string.crop_not_found
                },
            )
            val notAPage = stringResource(if (card) R.string.card_crop_not_a_card else R.string.crop_not_a_page)
            val align = if (wide) TextAlign.Start else TextAlign.Center
            // In lines of about the same length, rather than a last word alone, as the scan's Photos hint.
            val style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading)
            // As tall as the longer of its two texts, whichever shows: the image below stays
            // where it is when they change places under a corner being dragged.
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(
                    if (usable) notAPage else page,
                    style = style,
                    textAlign = align,
                    modifier = Modifier.fillMaxWidth().alpha(0f).clearAndSetSemantics {},
                )
                Text(
                    if (usable) page else notAPage,
                    style = style,
                    color = if (usable) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    textAlign = align,
                    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        },
        area = { modifier ->
            CropArea(
                image = image,
                rotation = state.rotation,
                aspect = shownWidth.toFloat() / shownHeight,
                corners = corners,
                chosen = state.chosen,
                onChoose = { state.chosen = it },
                onMoveCorner = { index, point -> state.corners = state.corners.with(index, point.x, point.y) },
                onMoveSide = { side, dx, dy -> state.move(CORNERS + side, dx, dy, shownWidth, shownHeight) },
                onNudge = ::nudge,
                onDragEnd = { state.settle(shownWidth, shownHeight) },
                modifier = modifier,
            )
        },
        controls = {
            CropControls(
                chosen = state.chosen,
                onNudge = { dx, dy -> nudge(state.chosen, dx, dy) },
                onReset = { state.corners = session.shown(session.found, state.rotation) },
                onWhole = { state.corners = CropQuad.WHOLE },
            )
        },
        buttons = {
            StepButtons(StepButton(R.string.crop_next, Icons.AutoMirrored.Rounded.ArrowForward, enabled = usable, iconAfter = true) {
                if (usable) {
                    state.settle(shownWidth, shownHeight)
                    onNext()
                }
            })
        },
    )
}

/**
 * The image [area] with an optional [hint] above and page [strip] below. On wide screens the
 * controls sit beside the image. In portrait the strip, [controls] and [buttons] share at most
 * [controlsShare] of the height so the controls scroll while the buttons stay in sight.
 */
@Composable
internal fun StepLayout(
    hint: (@Composable (wide: Boolean) -> Unit)?,
    area: @Composable (Modifier) -> Unit,
    controls: @Composable () -> Unit,
    buttons: @Composable () -> Unit,
    strip: (@Composable () -> Unit)? = null,
    controlsShare: Float = 0.5f,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight
        val controlsHeight = maxHeight * controlsShare
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                if (strip == null) {
                    area(Modifier.weight(1f).fillMaxHeight())
                } else {
                    Column(Modifier.weight(1f).fillMaxHeight().padding(bottom = 8.dp)) {
                        area(Modifier.weight(1f).fillMaxWidth())
                        strip()
                    }
                }
                Column(Modifier.width(320.dp).fillMaxHeight().padding(bottom = 8.dp)) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        hint?.invoke(true)
                        controls()
                    }
                    buttons()
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                hint?.invoke(false)
                area(Modifier.weight(1f).fillMaxWidth())
                Column(Modifier.heightIn(max = controlsHeight).padding(bottom = 8.dp)) {
                    strip?.invoke()
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        controls()
                    }
                    buttons()
                }
            }
        }
    }
}

/** A step's button: its label and icon (after the label, for one that goes on), and what it does. */
internal class StepButton(
    @param:StringRes val label: Int,
    val icon: ImageVector,
    val enabled: Boolean = true,
    val iconAfter: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * A step's buttons at its foot: [main], filled, and before it [other], if any. Two are side by side,
 * as tall as each other, while each label there breaks only between its words; otherwise (large text
 * on a narrow column) one above the other, [main] last, each as wide as the column.
 */
@Composable
internal fun StepButtons(main: StepButton, other: StepButton? = null) {
    val padding = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
    val mainButton = @Composable {
        PrimaryButton(onClick = main.onClick, enabled = main.enabled, contentPadding = ButtonWithGlyphPadding) {
            StepButtonContent(main)
        }
    }
    if (other == null) {
        Box(padding, propagateMinConstraints = true) { mainButton() }
        return
    }
    Layout(
        content = {
            PaperButton(onClick = other.onClick, enabled = other.enabled, contentPadding = ButtonWithGlyphPadding) {
                StepButtonContent(other)
            }
            mainButton()
        },
        modifier = padding,
    ) { buttons, constraints ->
        val width = constraints.maxWidth
        val half = (width - 12.dp.roundToPx()) / 2
        // A button is as narrow as it gets without breaking a word when its label's longest word fits.
        if (buttons.all { it.minIntrinsicWidth(Constraints.Infinity) <= half }) {
            val height = buttons.maxOf { it.maxIntrinsicHeight(half) }
            val placed = buttons.map { it.measure(Constraints.fixed(half, height)) }
            layout(width, height) {
                placed[0].placeRelative(0, 0)
                placed[1].placeRelative(width - half, 0)
            }
        } else {
            val placed = buttons.map { it.measure(Constraints(minWidth = width, maxWidth = width)) }
            val gap = 8.dp.roundToPx()
            layout(width, placed[0].height + gap + placed[1].height) {
                placed[0].placeRelative(0, 0)
                placed[1].placeRelative(0, placed[0].height + gap)
            }
        }
    }
}

@Composable
private fun StepButtonContent(button: StepButton) {
    if (!button.iconAfter) ButtonGlyph(button.icon)
    Text(stringResource(button.label), textAlign = TextAlign.Center)
    if (button.iconAfter) {
        Spacer(Modifier.width(8.dp))
        Icon(button.icon, contentDescription = null, modifier = Modifier.size(20.dp))
    }
}

/**
 * [content], which takes no touches and which a screen reader no longer finds while [inert]: a
 * screen or step animating away, whose buttons could otherwise still be pressed.
 */
@Composable
private fun Inert(inert: Boolean, modifier: Modifier = Modifier, slide: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(slide.then(if (inert) Modifier.clearAndSetSemantics {} else modifier)) {
        content()
        if (inert) {
            Box(Modifier.matchParentSize().blockTouches())
        }
    }
}

@StringRes
fun lookName(look: PageLook): Int = when (look) {
    PageLook.ORIGINAL -> R.string.look_original
    PageLook.ENHANCED -> R.string.look_enhanced
    PageLook.GRAYSCALE -> R.string.look_grayscale
    PageLook.BLACK_WHITE -> R.string.look_black_white
    PageLook.LIGHTEN -> R.string.look_lighten
    PageLook.SUPER_ENHANCED -> R.string.look_super_enhanced
    PageLook.INK_SAVER -> R.string.look_ink_saver
}

/** The controls under the image: moving the chosen handle (a side only across itself), and Reset and Whole image. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CropControls(
    chosen: Int,
    onNudge: (dx: Int, dy: Int) -> Unit,
    onReset: () -> Unit,
    onWhole: () -> Unit,
) {
    // A side moves only across itself: the top and bottom up and down, the others left and right.
    val across = chosen < CORNERS || (chosen - CORNERS) % 2 == 1
    val upDown = chosen < CORNERS || (chosen - CORNERS) % 2 == 0
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        // Which handle the arrows move; tapping a handle chooses it.
        Text(
            stringResource(HANDLE_NAMES[chosen]),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        Unmirrored {
            Row {
                GlyphButton(onClick = { onNudge(-1, 0) }, enabled = across) { Icon(Icons.Rounded.West, contentDescription = stringResource(R.string.edit_move_left)) }
                GlyphButton(onClick = { onNudge(0, -1) }, enabled = upDown) { Icon(Icons.Rounded.North, contentDescription = stringResource(R.string.edit_move_up)) }
                GlyphButton(onClick = { onNudge(0, 1) }, enabled = upDown) { Icon(Icons.Rounded.South, contentDescription = stringResource(R.string.edit_move_down)) }
                GlyphButton(onClick = { onNudge(1, 0) }, enabled = across) { Icon(Icons.Rounded.East, contentDescription = stringResource(R.string.edit_move_right)) }
            }
        }
    }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.Center) {
        QuietButton(onClick = onReset, contentPadding = ButtonWithGlyphPadding) {
            ButtonGlyph(Icons.Rounded.RestartAlt)
            Text(stringResource(R.string.crop_reset))
        }
        QuietButton(onClick = onWhole, contentPadding = ButtonWithGlyphPadding) {
            ButtonGlyph(Icons.Rounded.CropFree)
            Text(stringResource(R.string.crop_whole))
        }
    }
    // With the step buttons' own 4 above them, Space.gap.
    Spacer(Modifier.height(Space.gap - 4.dp))
}

/**
 * The image (turned [rotation] degrees) with the page's outline, the area outside it dimmed, and its
 * handles: the four corners, and a bar in the middle of each side. Pressing near a handle drags it,
 * with a magnifier showing what is under it: a corner goes where the finger takes it, a side moves
 * across itself (see [CropQuad.movedSide]). The handles are also items of their own for a screen
 * reader, which moves them with actions.
 */
@Composable
private fun CropArea(
    image: ImageBitmap?,
    rotation: Int,
    aspect: Float,
    corners: CropQuad,
    chosen: Int,
    onChoose: (Int) -> Unit,
    onMoveCorner: (Int, CropPoint) -> Unit,
    onMoveSide: (side: Int, dx: Float, dy: Float) -> Unit,
    onNudge: (handle: Int, dx: Int, dy: Int) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier,
) {
    val latest by rememberUpdatedState(corners)
    val moveCorner by rememberUpdatedState(onMoveCorner)
    val moveSide by rememberUpdatedState(onMoveSide)
    val choose by rememberUpdatedState(onChoose)
    val dragEnded by rememberUpdatedState(onDragEnd)
    // The handle being dragged and where the finger is, while one is.
    var dragging by remember { mutableStateOf<Int?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    val outline = Usugami.colors.paperInk
    val placeholder = MaterialTheme.colorScheme.surfaceVariant
    val description = stringResource(R.string.crop_image_description)
    val density = LocalDensity.current
    // Made once rather than in every frame of a drag: the outline's ink purple line, and its lilac line.
    val outlineStrokes = remember(density) { with(density) { Stroke(4.dp.toPx()) to Stroke(2.dp.toPx()) } }
    BoxWithConstraints(modifier) {
        val room = with(density) { HANDLE_SIZE.toPx() / 2 }
        val areaWidth = constraints.maxWidth.toFloat()
        val areaHeight = constraints.maxHeight.toFloat()
        // The image, as large as fits with room around it for the handles.
        val fitWidth = max(1f, areaWidth - 2 * room)
        val fitHeight = max(1f, areaHeight - 2 * room)
        val imageWidth = min(fitWidth, fitHeight * aspect)
        val imageHeight = imageWidth / aspect
        val frame = Rect(Offset((areaWidth - imageWidth) / 2, (areaHeight - imageHeight) / 2), Size(imageWidth, imageHeight))
        fun at(p: CropPoint) = Offset(frame.left + p.x * frame.width, frame.top + p.y * frame.height)
        // Read as it is now by the gesture, which a change of layout doesn't stop: a handle being
        // dragged stays under the finger.
        val shownFrame by rememberUpdatedState(frame)

        Canvas(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = description }
                .pointerInput(Unit) {
                    val reach = HANDLE_REACH.toPx()
                    fun atNow(p: CropPoint) = shownFrame.let { Offset(it.left + p.x * it.width, it.top + p.y * it.height) }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val quad = latest
                        // The nearest handle; a corner before a side as near.
                        val index = (0 until HANDLES).minBy { (atNow(quad.handle(it)) - down.position).getDistance() }
                        if ((atNow(quad.handle(index)) - down.position).getDistance() > reach) return@awaitEachGesture
                        down.consume()
                        choose(index)
                        // Where the corner is from the finger.
                        val grip = atNow(quad.handle(index)) - down.position
                        dragging = index
                        finger = down.position
                        try {
                            drag(down.id) { change ->
                                val now = shownFrame
                                finger = change.position
                                if (index < CORNERS) {
                                    val p = change.position + grip
                                    moveCorner(index, CropPoint((p.x - now.left) / now.width, (p.y - now.top) / now.height))
                                } else {
                                    // A side moves as far as the finger did since the last move.
                                    val moved = change.position - change.previousPosition
                                    moveSide(index - CORNERS, moved.x / now.width, moved.y / now.height)
                                }
                                change.consume()
                            }
                        } finally {
                            dragging = null
                            dragEnded()
                        }
                    }
                },
        ) {
            if (image == null) drawRect(placeholder, frame.topLeft, frame.size) else drawTurned(image, frame, rotation)
            val points = corners.corners.map(::at)
            val page = Path().apply {
                moveTo(points[0].x, points[0].y)
                for (i in 1..3) lineTo(points[i].x, points[i].y)
                close()
            }
            // What will be left out is dimmed.
            val outside = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(frame)
                addPath(page)
            }
            drawPath(outside, Color.Black.copy(alpha = 0.45f))
            // Two tones, as it lies on a photo, dark or light: lilac over ink purple, in both themes.
            drawPath(page, outline, style = outlineStrokes.first)
            drawPath(page, OutlineLight, style = outlineStrokes.second)
            for (side in 0..3) {
                val from = points[side]
                val to = points[(side + 1) % 4]
                drawSideHandle((from + to) / 2f, to - from, chosen == CORNERS + side, outline)
            }
            points.forEachIndexed { i, p -> drawHandle(p, i == chosen, outline) }
            val held = dragging
            if (held != null && image != null) drawMagnifier(image, frame, rotation, page, at(corners.handle(held)), finger, outline)
        }
        if (image == null) CircularProgress(Modifier.align(Alignment.Center))

        // The handles for a screen reader: each is an item named for where it is, chosen by a double
        // tap, with actions that move it (a side only across itself).
        val handleSize = with(density) { HANDLE_SIZE.toPx() }
        val left = stringResource(R.string.edit_move_left)
        val up = stringResource(R.string.edit_move_up)
        val down = stringResource(R.string.edit_move_down)
        val right = stringResource(R.string.edit_move_right)
        for (i in 0 until HANDLES) {
            val name = stringResource(HANDLE_NAMES[i])
            val across = i < CORNERS || (i - CORNERS) % 2 == 1
            val upDown = i < CORNERS || (i - CORNERS) % 2 == 0
            Box(
                Modifier
                    // From the page's left edge, whichever way the text runs: the image is not mirrored.
                    .align(AbsoluteAlignment.TopLeft)
                    .absoluteOffset {
                        val p = at(corners.handle(i))
                        IntOffset((p.x - handleSize / 2).roundToInt(), (p.y - handleSize / 2).roundToInt())
                    }
                    .size(HANDLE_SIZE)
                    .semantics {
                        contentDescription = name
                        // Which handle the arrow buttons move: one of eight, like a radio button.
                        role = Role.RadioButton
                        selected = i == chosen
                        onClick {
                            onChoose(i)
                            true
                        }
                        customActions = listOfNotNull(
                            CustomAccessibilityAction(left) { onNudge(i, -1, 0); true }.takeIf { across },
                            CustomAccessibilityAction(up) { onNudge(i, 0, -1); true }.takeIf { upDown },
                            CustomAccessibilityAction(down) { onNudge(i, 0, 1); true }.takeIf { upDown },
                            CustomAccessibilityAction(right) { onNudge(i, 1, 0); true }.takeIf { across },
                        )
                    },
            )
        }
    }
}

/** Where handle [handle] is: a corner, or the middle of a side (see [CropState.chosen]). */
private fun CropQuad.handle(handle: Int): CropPoint {
    if (handle < CORNERS) return this[handle]
    val from = this[handle - CORNERS]
    val to = this[(handle - CORNERS + 1) % 4]
    return CropPoint((from.x + to.x) / 2, (from.y + to.y) / 2)
}

/** [image], the photo upright, drawn turned [rotation] degrees clockwise to fill [frame]. */
internal fun DrawScope.drawTurned(image: ImageBitmap, frame: Rect, rotation: Int) {
    val sideways = rotation % 180 != 0
    val width = if (sideways) frame.height else frame.width
    val height = if (sideways) frame.width else frame.height
    rotate(rotation.toFloat(), pivot = frame.center) {
        drawImage(
            image,
            dstOffset = IntOffset((frame.center.x - width / 2).roundToInt(), (frame.center.y - height / 2).roundToInt()),
            dstSize = IntSize(width.roundToInt(), height.roundToInt()),
            filterQuality = FilterQuality.Medium,
        )
    }
}

/** A corner's handle: a ring, filled when it is the one the arrow buttons move. */
private fun DrawScope.drawHandle(center: Offset, chosen: Boolean, color: Color) {
    val radius = (if (chosen) 13 else 11).dp.toPx()
    drawCircle(Color.Black.copy(alpha = 0.3f), radius + 2.dp.toPx(), center)
    drawCircle(if (chosen) color else Color.White, radius, center)
    drawCircle(if (chosen) Color.White else color, radius, center, style = Stroke(2.5.dp.toPx()))
}

/**
 * A side's handle: a short rounded bar along the side ([along]: the side's direction) at its middle,
 * filled when it is the one the arrow buttons move.
 */
private fun DrawScope.drawSideHandle(center: Offset, along: Offset, chosen: Boolean, color: Color) {
    val length = 28.dp.toPx()
    val thickness = (if (chosen) 10 else 8).dp.toPx()
    val shadow = 2.dp.toPx()
    rotate((atan2(along.y, along.x) * 180 / PI).toFloat(), pivot = center) {
        // The bar lying along the x axis through its middle, [grow] larger all round.
        fun bar(grow: Float) = Rect(
            Offset(center.x - length / 2 - grow, center.y - thickness / 2 - grow),
            Size(length + 2 * grow, thickness + 2 * grow),
        )
        val outer = bar(shadow)
        val inner = bar(0f)
        drawRoundRect(Color.Black.copy(alpha = 0.3f), outer.topLeft, outer.size, CornerRadius(outer.height / 2))
        drawRoundRect(if (chosen) color else Color.White, inner.topLeft, inner.size, CornerRadius(inner.height / 2))
        drawRoundRect(if (chosen) Color.White else color, inner.topLeft, inner.size, CornerRadius(inner.height / 2), style = Stroke(2.5.dp.toPx()))
    }
}

/**
 * A round magnifier in a top corner away from the finger, showing the image around the handle being
 * dragged ([handle]), larger, with cross hairs on it: the finger hides it otherwise.
 */
private fun DrawScope.drawMagnifier(image: ImageBitmap, frame: Rect, rotation: Int, page: Path, handle: Offset, finger: Offset, color: Color) {
    val radius = MAGNIFIER_RADIUS.toPx()
    val margin = 8.dp.toPx()
    val left = Offset(margin + radius, margin + radius)
    val right = Offset(size.width - margin - radius, margin + radius)
    // Out of the finger's way: the top corner further from it.
    val center = if (hypot(finger.x - left.x, finger.y - left.y) > hypot(finger.x - right.x, finger.y - right.y)) left else right
    val lens = Path().apply { addOval(Rect(center, radius)) }
    clipPath(lens) {
        drawRect(Color.Black, Offset(center.x - radius, center.y - radius), Size(2 * radius, 2 * radius))
        withTransform({
            translate(center.x - handle.x * MAGNIFICATION, center.y - handle.y * MAGNIFICATION)
            scale(MAGNIFICATION, MAGNIFICATION, pivot = Offset.Zero)
        }) {
            drawTurned(image, frame, rotation)
            drawPath(page, color, style = Stroke(1.5.dp.toPx() / MAGNIFICATION))
        }
        val hair = 10.dp.toPx()
        val width = 1.5.dp.toPx()
        drawLine(color, Offset(center.x - hair, center.y), Offset(center.x + hair, center.y), width)
        drawLine(color, Offset(center.x, center.y - hair), Offset(center.x, center.y + hair), width)
    }
    drawCircle(Color.White, radius, center, style = Stroke(3.dp.toPx()))
    drawCircle(color, radius + 1.5.dp.toPx(), center, style = Stroke(1.dp.toPx()))
}

/** A page's four corners, then its four sides: the handles of the crop step (see [CropState.chosen]). */
private const val CORNERS = 4
private const val HANDLES = 8

/** Each handle's name: the corners in a page's corner order, then the sides, each from its corner. */
private val HANDLE_NAMES = intArrayOf(
    R.string.crop_corner_top_left,
    R.string.crop_corner_top_right,
    R.string.crop_corner_bottom_right,
    R.string.crop_corner_bottom_left,
    R.string.crop_side_top,
    R.string.crop_side_right,
    R.string.crop_side_bottom,
    R.string.crop_side_left,
)

/** A handle's touch target, and the item a screen reader finds for it. */
private val HANDLE_SIZE = 56.dp

/** How far from a handle a press still takes it. */
private val HANDLE_REACH = 40.dp

/** The page outline's light line, over its ink purple one: the light theme's lilac, the same in the dark theme. */
private val OutlineLight = Color(0xFFE8DEF8)

private val MAGNIFIER_RADIUS = 56.dp
private const val MAGNIFICATION = 2.5f

/** A step of the arrow buttons: this much of the image's long side. */
private const val STEP = 0.004f

/** The image is shown at most this many pixels on its long side. */
private const val PREVIEW_MAX = 2048
