package io.github.nath_goa.usugami.ui.tools

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.page.SignatureLayout
import io.github.nath_goa.usugami.data.tools.Signature
import io.github.nath_goa.usugami.data.tools.SignatureInk
import io.github.nath_goa.usugami.ui.Motion
import io.github.nath_goa.usugami.ui.kit.BarTitle
import io.github.nath_goa.usugami.ui.kit.GlyphButton
import io.github.nath_goa.usugami.ui.kit.PrimaryButton
import io.github.nath_goa.usugami.ui.kit.QuietButton
import io.github.nath_goa.usugami.ui.kit.UsugamiTopBar
import io.github.nath_goa.usugami.ui.kit.paperEdge
import kotlin.math.hypot

/** The pen, in pad units, as the screen draws it; the PDF's image is drawn with the same width and ends. */
internal val SignaturePen = Stroke(SignatureLayout.PEN_WIDTH, cap = StrokeCap.Round, join = StrokeJoin.Round)

@StringRes
internal fun inkLabel(ink: SignatureInk): Int = when (ink) {
    SignatureInk.BLACK -> R.string.color_black
    SignatureInk.BLUE -> R.string.color_blue
}

/**
 * A full-screen pad to sign on with a finger, starting from [initial] if there is one. "Done" hands
 * the drawing to [onDone]; closing keeps the signature there was.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SignaturePadDialog(initial: Signature?, onDone: (Signature) -> Unit, onDismiss: () -> Unit) {
    var draft by rememberSaveable { mutableStateOf(initial ?: Signature(emptyList(), SignatureInk.BLACK)) }
    // Done, tapped with another finger, takes the stroke being drawn too; Clear drops it.
    val drawing = remember { DrawingStroke() }
    // Edge to edge like the screens, so nothing of the screen below shows around it, even beside a
    // camera cutout in landscape.
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BarIconsLikeTheScreens()
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                UsugamiTopBar(
                    title = { BarTitle(stringResource(R.string.sign_draw)) },
                    // Clear of a camera cutout beside it in landscape, too: the bar keeps out of the
                    // system bars inside this, by what the cutout has not already taken (together, the
                    // safe drawing area). What lies beside it there is the pad's ground, as the bar is.
                    modifier = Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
                    navigationIcon = {
                        GlyphButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cancel)) }
                    },
                )
            },
            bottomBar = {
                PrimaryButton(
                    onClick = { onDone(drawing.addedTo(draft)) },
                    enabled = !draft.isEmpty,
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) { Text(stringResource(R.string.crop_done)) }
            },
        ) { padding ->
            Column(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    stringResource(R.string.sign_pad_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                // As wide as the screen; in landscape, as tall as the room left.
                Box(Modifier.weight(1f, fill = false).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    SignaturePad(draft, drawing, onStroke = { draft += it }, Modifier.aspectRatio(SignatureLayout.PAD_WIDTH / SignatureLayout.PAD_HEIGHT))
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.sign_ink), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.width(8.dp))
                    ColorSwatches(SignatureInk.entries, draft.ink, onSelect = { draft = draft.withInk(it) }, argb = { it.argb }, label = ::inkLabel)
                    Spacer(Modifier.weight(1f))
                    QuietButton(onClick = {
                        draft = draft.cleared()
                        drawing.drop()
                    }, enabled = !draft.isEmpty) { Text(stringResource(R.string.sign_clear)) }
                }
            }
        }
    }
}

/**
 * Gives the dialog's own window the bar icons the screens have: dark on a light theme. A dialog's
 * window starts with light icons, which, drawn over a light pad, left the clock and battery unseen.
 */
@Composable
private fun BarIconsLikeTheScreens() {
    val view = LocalView.current
    val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).run {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}

/** The stroke a finger is drawing on the pad, in pad units: x, y, x, y, … */
@Stable
private class DrawingStroke {
    val points = mutableStateListOf<Float>()

    /** Clear was tapped while it was drawn: the rest of it isn't drawn either. */
    var dropped = false
        private set

    fun start() {
        points.clear()
        dropped = false
    }

    fun drop() {
        points.clear()
        dropped = true
    }

    /** [signature] with this stroke, as far as it has been drawn. */
    fun addedTo(signature: Signature) = if (points.isEmpty()) signature else signature + points.toFloatArray()
}

/**
 * White, like paper, with a line to sign on. Strokes are kept in pad units, so a drawing keeps its
 * place when the pad changes size, as it does on rotation.
 */
@Composable
private fun SignaturePad(signature: Signature, drawing: DrawingStroke, onStroke: (FloatArray) -> Unit, modifier: Modifier) {
    val stroke = drawing.points
    val latest by rememberUpdatedState(signature)
    val finish by rememberUpdatedState(onStroke)
    val drawn = remember(signature.strokes) { signature.path().asComposePath() }
    val ink by animateColorAsState(Color(signature.ink.argb), Motion.short(), label = "ink")
    val shape = RoundedCornerShape(12.dp)
    val description = stringResource(R.string.sign_pad)
    Canvas(
        modifier
            // Real paper, its edge outside the pad, so the pad is exactly where it is drawn on.
            .paperEdge(radius = 12.dp)
            .clip(shape)
            // A stroke starting at the pad's edge draws, instead of going back.
            .systemGestureExclusion()
            .background(Color.White)
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val toPad = SignatureLayout.PAD_WIDTH / size.width
                    var room = Signature.MAX_POINTS - latest.pointCount
                    fun add(position: Offset) {
                        val x = (position.x * toPad).coerceIn(0f, SignatureLayout.PAD_WIDTH)
                        val y = (position.y * toPad).coerceIn(0f, SignatureLayout.PAD_HEIGHT)
                        val count = stroke.size
                        if (drawing.dropped || room <= 0 || (count >= 2 && hypot(x - stroke[count - 2], y - stroke[count - 1]) < Signature.MIN_STEP)) return
                        stroke.addAll(listOf(x, y))
                        room--
                    }
                    drawing.start()
                    add(down.position)
                    down.consume()
                    // One finger signs; others are ignored. Points between frames make the curve smoother.
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        change.historical.forEach { add(it.position) }
                        add(change.position)
                        change.consume()
                        if (!change.pressed) break
                    }
                    if (!drawing.dropped && stroke.isNotEmpty()) finish(stroke.toFloatArray())
                    stroke.clear()
                }
            },
    ) {
        val lineY = size.height * 0.72f
        drawLine(Color(0x42000000), Offset(size.width * 0.06f, lineY), Offset(size.width * 0.94f, lineY), strokeWidth = 1.dp.toPx())
        val scale = size.width / SignatureLayout.PAD_WIDTH
        withTransform({ scale(scale, scale, pivot = Offset.Zero) }) {
            drawPath(drawn, ink, style = SignaturePen)
            if (stroke.isNotEmpty()) drawPath(Signature.smoothPath(listOf(stroke.toFloatArray())).asComposePath(), ink, style = SignaturePen)
        }
    }
}
