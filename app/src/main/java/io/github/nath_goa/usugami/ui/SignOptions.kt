package io.github.nath_goa.usugami.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.East
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.North
import androidx.compose.material.icons.rounded.South
import androidx.compose.material.icons.rounded.West
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.SignatureLayout
import io.github.nath_goa.usugami.core.SignaturePlacement
import io.github.nath_goa.usugami.data.PdfInput
import io.github.nath_goa.usugami.data.Signature
import io.github.nath_goa.usugami.ui.kit.GlyphButton
import io.github.nath_goa.usugami.ui.kit.PressIndication
import io.github.nath_goa.usugami.ui.kit.SectionHeading
import io.github.nath_goa.usugami.ui.kit.Sheet
import io.github.nath_goa.usugami.ui.kit.SheetDivider
import io.github.nath_goa.usugami.ui.kit.SheetRow
import io.github.nath_goa.usugami.ui.kit.SheetShape
import io.github.nath_goa.usugami.ui.kit.TileShape
import io.github.nath_goa.usugami.ui.kit.Usugami
import io.github.nath_goa.usugami.ui.kit.UsugamiSlider
import io.github.nath_goa.usugami.ui.kit.fadingEdges
import io.github.nath_goa.usugami.ui.kit.paper
import io.github.nath_goa.usugami.ui.kit.paperEdge
import io.github.nath_goa.usugami.ui.kit.tile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min

// Sign PDF's options: the signature, the page it goes on, and where on that page. They sit in
// PdfToolScreen's column, between the PDF and the file name.

/** Each nudge button moves the signature by this share of the page. */
private const val NUDGE = 0.02f

/** Keeps a placement across rotation and process death; null (not placed yet) isn't saved. */
internal val SignaturePlacementSaver = Saver<SignaturePlacement?, FloatArray>(
    save = { placement -> placement?.let { floatArrayOf(it.centerX, it.centerY, it.width) } },
    restore = { SignaturePlacement(it[0], it[1], it[2]) },
)

/**
 * [placement] null means the signature hasn't been moved: it then sits where
 * [SignatureLayout.default] puts it on whichever page is chosen. [onNudge] applies a move to the
 * placement as it is at that moment, which may be newer than the [placement] last shown.
 * [pageSizes] reads every page's size as shown, exactly, from the PDF itself.
 */
@Composable
internal fun SignOptions(
    input: PdfInput,
    signature: Signature?,
    onDraw: () -> Unit,
    page: Int,
    onPage: (Int) -> Unit,
    placement: SignaturePlacement?,
    onPlacement: (SignaturePlacement) -> Unit,
    onNudge: (SignatureMove) -> Unit,
    pageSizes: suspend (PdfInput) -> List<Pair<Float, Float>>?,
) {
    SectionHeading(stringResource(R.string.sign_signature), top = 8.dp, bottom = 0.dp)
    Column {
        SignatureCard(signature, onDraw)
        Text(
            stringResource(R.string.sign_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, top = 8.dp, end = 8.dp),
        )
        // Choosing the page and the place comes once there is a signature to place.
        val shown = freezeWhen(signature == null, signature)
        AnimatedVisibility(visible = signature != null, enter = Motion.sectionEnter(), exit = Motion.sectionExit(), label = "placement") {
            if (shown != null) {
                Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (input.pageCount > 1) {
                        SectionHeading(stringResource(R.string.sign_page), top = 8.dp, bottom = 0.dp)
                        PageStrip(input, page, onPage)
                    }
                    SignaturePlacer(input, page, shown, placement, onPlacement, onNudge, pageSizes)
                }
            }
        }
    }
}

/** Opens the pad: to draw a signature, or to change the one shown. */
@Composable
private fun SignatureCard(signature: Signature?, onDraw: () -> Unit) {
    if (signature == null) {
        // The row is the one clickable, with its words and no role, as the card was; the sheet round
        // it is only drawn.
        Sheet(Modifier.fillMaxWidth(), group = false) {
            // The row fills the sheet: its press tint and focus outline follow the sheet's corners.
            CompositionLocalProvider(LocalIndication provides PressIndication.shaped(SheetShape)) {
                SheetRow(onClick = onDraw, icon = Icons.Rounded.Draw) {
                    Text(stringResource(R.string.sign_draw), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    } else {
        val change = stringResource(R.string.sign_change)
        Sheet(onClick = onDraw, modifier = Modifier.fillMaxWidth().semantics { contentDescription = change }) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                // On real paper, like the pad, so black ink shows in the dark theme too.
                SignatureDrawing(
                    signature,
                    Modifier
                        .weight(1f)
                        .height(72.dp)
                        .paper(radius = 4.dp) // 16 − 12
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
                Spacer(Modifier.width(12.dp))
                Icon(Icons.Rounded.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** [signature] as big as fits, centred. */
@Composable
private fun SignatureDrawing(signature: Signature, modifier: Modifier) {
    val path = remember(signature) { signature.path().asComposePath() }
    val ink = Color(signature.ink.argb)
    Canvas(modifier) {
        val bounds = signature.bounds ?: return@Canvas
        val scale = min(size.width / bounds.width, size.height / bounds.height)
        withTransform({
            translate((size.width - bounds.width * scale) / 2, (size.height - bounds.height * scale) / 2)
            scale(scale, scale, pivot = Offset.Zero)
            translate(-bounds.x, -bounds.y)
        }) {
            drawPath(path, ink, style = SignaturePen)
        }
    }
}

/**
 * The pages in a row, each a radio button named after its number. Pages in [marked] have a dot
 * under their number, and a screen reader says [markedLabel] for them.
 */
@Composable
internal fun PageStrip(input: PdfInput, selected: Int, onSelect: (Int) -> Unit, marked: Set<Int> = emptySet(), markedLabel: String? = null) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = maxOf(0, selected - 1))
    LazyRow(state = state, modifier = Modifier.fillMaxWidth().fadingEdges(state).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(input.pageCount) { index ->
            val active = index == selected
            val label = stringResource(R.string.pdf_page_number, index + 1)
            val isMarked = index in marked
            // A tile: lilac with a purple edge when it is the page chosen (the tile animates both).
            Column(
                Modifier
                    .width(72.dp)
                    .tile(active)
                    .selectable(
                        selected = active,
                        interactionSource = null,
                        indication = PressIndication.shaped(TileShape, focusInset = 2.dp),
                        role = Role.RadioButton,
                        onClick = { onSelect(index) },
                    )
                    .semantics {
                        contentDescription = label
                        if (isMarked && markedLabel != null) stateDescription = markedLabel
                    },
            ) {
                PdfThumbnail(input, index, Modifier.padding(4.dp).fillMaxWidth().height(84.dp).paper())
                Row(Modifier.align(Alignment.CenterHorizontally).padding(4.dp).clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${index + 1}",
                        style = Usugami.type.tabular(MaterialTheme.typography.labelMedium),
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                    if (isMarked) {
                        Spacer(Modifier.width(4.dp))
                        Box(Modifier.size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                    }
                }
            }
        }
    }
}

/**
 * The chosen page with the signature on it, to drag into place, then a size slider and buttons that
 * move it a step at a time (for those who can't drag).
 */
@Composable
private fun SignaturePlacer(
    input: PdfInput,
    pageIndex: Int,
    signature: Signature,
    placement: SignaturePlacement?,
    onPlacement: (SignaturePlacement) -> Unit,
    onNudge: (SignatureMove) -> Unit,
    pageSizes: suspend (PdfInput) -> List<Pair<Float, Float>>?,
) {
    // Every page's size as shown, exactly, as the signed PDF has it: the page is drawn again exactly
    // that big once it is known, as Redact PDF's preview is, so the signature lands where it shows.
    val sizes by produceState<List<Pair<Float, Float>>?>(null, input.path) { value = pageSizes(input) }
    // The page last drawn stays while the next one is drawn, instead of flashing blank.
    var page by remember(input.path) { mutableStateOf<RenderedPage?>(null) }
    LaunchedEffect(input.path, pageIndex, sizes) {
        page = withContext(Dispatchers.IO) { renderShownPage(input, pageIndex, 1000, sizes?.getOrNull(pageIndex)) }
    }
    // Until the page has been drawn, an A4 page stands in for it.
    val pageWidth = page?.width ?: 595f
    val pageHeight = page?.height ?: 842f
    val aspect = signature.aspect
    fun fit(wanted: SignaturePlacement) = SignatureLayout.clamp(wanted, pageWidth, pageHeight, aspect)
    fun placed(from: SignaturePlacement?) = fit(from ?: SignatureLayout.default(pageWidth, pageHeight, aspect))
    val current = placed(placement)
    // A step on from where the signature is when the button is pressed, which may be further than
    // the screen shows yet: quick presses each move it a step.
    fun step(dx: Float, dy: Float): SignatureMove = { latest -> placed(latest).let { fit(it.copy(centerX = it.centerX + dx, centerY = it.centerY + dy)) } }

    SectionHeading(stringResource(R.string.sign_place), top = 8.dp, bottom = 0.dp)
    Column {
        PlacementPreview(page, pageWidth / pageHeight, signature, current, onMove = { onPlacement(fit(it)) }, stringResource(R.string.sign_preview_description, pageIndex + 1))
        Text(
            stringResource(R.string.sign_place_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, top = 8.dp, end = 8.dp).align(Alignment.CenterHorizontally),
        )
    }
    val range = SignatureLayout.widthRange(pageWidth, pageHeight, aspect)
    val sizeDescription = stringResource(R.string.sign_size_description)
    // Size and the steps, on one sheet. Before, these lay bare on the ground: the sheet is only drawn.
    Sheet(Modifier.fillMaxWidth(), group = false) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.page_numbers_size), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.clearAndSetSemantics {})
            Spacer(Modifier.width(16.dp))
            UsugamiSlider(
                value = current.width,
                onValueChange = { onPlacement(fit(current.copy(width = it))) },
                // A page too small to choose a size on has one size.
                valueRange = if (range.endInclusive > range.start) range else range.start..range.start + 1f,
                enabled = range.endInclusive > range.start,
                modifier = Modifier.weight(1f).semantics { contentDescription = sizeDescription },
            )
        }
        SheetDivider()
        Unmirrored {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.Center) {
                NudgeButton(Icons.Rounded.West, R.string.sign_move_left, step(-NUDGE, 0f), current, onNudge)
                NudgeButton(Icons.Rounded.North, R.string.sign_move_up, step(0f, -NUDGE), current, onNudge)
                NudgeButton(Icons.Rounded.South, R.string.sign_move_down, step(0f, NUDGE), current, onNudge)
                NudgeButton(Icons.Rounded.East, R.string.sign_move_right, step(NUDGE, 0f), current, onNudge)
            }
        }
    }
}

/** A move of the signature: where it goes from where it is (null: not moved yet). */
internal typealias SignatureMove = (SignaturePlacement?) -> SignaturePlacement

/** Moves the signature by [move]; off once it is against that edge of the page. */
@Composable
private fun NudgeButton(icon: ImageVector, @StringRes label: Int, move: SignatureMove, current: SignaturePlacement, onNudge: (SignatureMove) -> Unit) {
    GlyphButton(onClick = { onNudge(move) }, enabled = move(current) != current) {
        Icon(icon, contentDescription = stringResource(label))
    }
}

/**
 * [page] with [signature] where [placement] puts it, drawn as the PDF will have it. Dragging the
 * signature moves it; tapping elsewhere on the page moves it there. A swipe that starts off the
 * signature scrolls the screen, so the large preview doesn't trap scrolling.
 */
@Composable
private fun PlacementPreview(
    page: RenderedPage?,
    pageAspect: Float,
    signature: Signature,
    placement: SignaturePlacement,
    onMove: (SignaturePlacement) -> Unit,
    description: String,
) {
    val latest by rememberUpdatedState(placement)
    val move by rememberUpdatedState(onMove)
    val signatureAspect by rememberUpdatedState(signature.aspect)
    var dragging by remember { mutableStateOf(false) }
    // A tap or a nudge glides the signature to its new place; a drag follows the finger exactly.
    val x by animateFloatAsState(placement.centerX, if (dragging) snap() else Motion.short(), label = "signature x")
    val y by animateFloatAsState(placement.centerY, if (dragging) snap() else Motion.short(), label = "signature y")
    val path = remember(signature) { signature.path().asComposePath() }
    val ink = Color(signature.ink.argb)
    val frame = Usugami.colors.paperInk
    // A tall page is at most 440 dp high, and less in landscape, so the whole page fits on the screen.
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val tallest = min(440.dp, max(240.dp, windowHeight - 180.dp))
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val width = min(maxWidth, tallest * pageAspect)
        Canvas(
            Modifier
                .size(width, width / pageAspect)
                // Real paper: its edge outside, and what is drawn kept to the page.
                .paperEdge()
                .clipToBounds()
                .background(Color.White)
                .semantics { contentDescription = description }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val start = latest
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val halfWidth = start.width * w / 2
                        val halfHeight = halfWidth / signatureAspect
                        val reach = 16.dp.toPx()
                        val onSignature = abs(down.position.x - start.centerX * w) <= halfWidth + reach &&
                            abs(down.position.y - start.centerY * h) <= halfHeight + reach
                        if (onSignature) {
                            down.consume()
                            dragging = true
                            try {
                                drag(down.id) { change ->
                                    val moved = change.position - down.position
                                    move(start.copy(centerX = start.centerX + moved.x / w, centerY = start.centerY + moved.y / h))
                                    change.consume()
                                }
                            } finally {
                                dragging = false
                            }
                        } else {
                            val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                            up.consume()
                            move(start.copy(centerX = up.position.x / w, centerY = up.position.y / h))
                        }
                    }
                },
        ) {
            page?.let { drawImage(it.image, dstSize = IntSize(size.width.toInt(), size.height.toInt())) }
            val bounds = signature.bounds ?: return@Canvas
            val boxWidth = placement.width * size.width
            val boxHeight = boxWidth / signature.aspect
            val left = x * size.width - boxWidth / 2
            val top = y * size.height - boxHeight / 2
            val scale = boxWidth / bounds.width
            withTransform({
                translate(left, top)
                scale(scale, scale, pivot = Offset.Zero)
                translate(-bounds.x, -bounds.y)
            }) {
                drawPath(path, ink, style = SignaturePen)
            }
            // A dashed frame shows what can be dragged. It isn't part of the PDF.
            val gap = 4.dp.toPx()
            drawRect(
                frame,
                topLeft = Offset(left - gap, top - gap),
                size = Size(boxWidth + 2 * gap, boxHeight + 2 * gap),
                style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
            )
        }
    }
}
