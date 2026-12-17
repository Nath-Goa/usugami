package io.github.nath_goa.usugami.ui.scan

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import io.github.nath_goa.usugami.core.image.IdCardLayout
import io.github.nath_goa.usugami.core.page.LayoutSettings
import io.github.nath_goa.usugami.core.page.PageLayout
import io.github.nath_goa.usugami.data.image.ImageItem
import io.github.nath_goa.usugami.data.image.Thumbnails
import io.github.nath_goa.usugami.ui.Motion
import io.github.nath_goa.usugami.ui.kit.paper
import kotlin.math.roundToInt

/**
 * The page as it will come out in the PDF. A card uses [IdCardLayout] even with just its front.
 * Other pages use [PageLayout].
 */
@Composable
internal fun PagePreview(sides: List<ImageItem>, layout: LayoutSettings, thumbnails: Thumbnails, modifier: Modifier) {
    val card = sides[0].card != 0L
    val shown = sides.map { it.shownWidth to it.shownHeight }
    val places = remember(shown, layout, card) {
        if (card) IdCardLayout.compute(shown, layout)
        else listOf(PageLayout.compute(shown[0].first, shown[0].second, layout))
    }
    // Each side keeps its own thumbnail while the other changes or goes.
    val images = sides.map { side -> key(side.id) { rememberThumbnail(side, thumbnails) } }
    val placeholder = MaterialTheme.colorScheme.surfaceVariant
    val page = places[0]

    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(
            Modifier
                .aspectRatio((page.pageWidth / page.pageHeight).toFloat())
                .paper(),
        ) {
            drawRect(Color.White)
            val scale = size.width / page.pageWidth.toFloat()
            places.forEachIndexed { i, place ->
                drawPageImage(
                    images[i].image,
                    images[i].alpha,
                    sides[i].rotation,
                    placeholder,
                    left = place.imageX.toFloat() * scale,
                    top = place.imageTop.toFloat() * scale,
                    width = place.imageWidth.toFloat() * scale,
                    height = place.imageHeight.toFloat() * scale,
                )
            }
        }
    }
}

/** A page's thumbnail as it loads, and how far it has faded in: see [rememberThumbnail]. */
internal class PageThumbnail(image: State<ImageBitmap?>, alpha: State<Float>) {
    val image by image
    val alpha by alpha
}

/**
 * [item]'s thumbnail, upright. A page cropped again, or given another look or adjustments, keeps
 * showing its last picture until the new one is ready. Read it while drawing, so that its fade
 * only redraws.
 */
@Composable
internal fun rememberThumbnail(item: ImageItem, thumbnails: Thumbnails): PageThumbnail {
    val thumbnail = remember { mutableStateOf(thumbnails.cached(item)?.asImageBitmap()) }
    LaunchedEffect(item.path, item.look, item.adjustments) {
        thumbnails.load(item)?.asImageBitmap()?.let { thumbnail.value = it }
    }
    // A thumbnail that has to be decoded fades in over the placeholder; a cached one shows at once.
    val alpha = animateFloatAsState(
        targetValue = if (thumbnail.value != null) 1f else 0f,
        animationSpec = Motion.short(),
        label = "thumbnail fade",
    )
    return PageThumbnail(thumbnail, alpha)
}

/**
 * Draws a page's upright thumbnail [image] at [imageAlpha], turned by the user's [rotation], in the
 * rectangle at [left], [top] of [width] × [height], over [placeholder] until it is there.
 */
internal fun DrawScope.drawPageImage(
    image: ImageBitmap?,
    imageAlpha: Float,
    rotation: Int,
    placeholder: Color,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
) {
    if (image == null || imageAlpha < 1f) {
        drawRect(placeholder, Offset(left, top), Size(width, height))
    }
    if (image == null) return
    // The thumbnail is upright; turn it by the user's rotation around the image centre.
    val sideways = rotation % 180 != 0
    val drawW = if (sideways) height else width
    val drawH = if (sideways) width else height
    val center = Offset(left + width / 2, top + height / 2)
    rotate(rotation.toFloat(), pivot = center) {
        drawImage(
            image,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(image.width, image.height),
            dstOffset = IntOffset((center.x - drawW / 2).roundToInt(), (center.y - drawH / 2).roundToInt()),
            dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1)),
            alpha = imageAlpha,
            filterQuality = FilterQuality.Medium,
        )
    }
}
