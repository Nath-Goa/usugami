package io.github.nath_goa.usugami.ui.tools

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import io.github.nath_goa.usugami.data.tools.PageRendering
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.ui.Motion
import io.github.nath_goa.usugami.ui.kit.Usugami
import io.github.nath_goa.usugami.ui.kit.paper
import io.github.nath_goa.usugami.ui.kit.stack
import io.github.nath_goa.usugami.ui.kit.stackCount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Page [index] drawn as it is shown, and its shown size in points. */
class RenderedPage(val index: Int, val image: ImageBitmap, val width: Float, val height: Float)

/**
 * Page [pageIndex] of [input] as it is shown (its crop box, turned by its rotation), on white, with
 * its longer side [longSide] pixels. Given its [shown] size in points, as the PDF itself has it, the
 * page is drawn exactly as big as that (see [PageRendering]), for a preview on which places are
 * picked; without, Android's size for it, in whole points, will do. Null if it can't be rendered.
 * Reads the file: call it off the main thread.
 *
 * A PDF with a password, which the renderer can't open, isn't even tried (its view is drawn
 * instead, see [io.github.nath_goa.usugami.data.tools.PdfToolsEngine.previewView]): on Android 8, once
 * the renderer has refused a PDF it refuses every PDF after it, until Usugami is closed.
 */
fun renderShownPage(input: PdfInput, pageIndex: Int, longSide: Int, shown: Pair<Float, Float>? = null): RenderedPage? = if (input.password.isNotEmpty()) null else try {
    ParcelFileDescriptor.open(input.file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { renderer ->
            renderer.openPage(pageIndex).use { page ->
                val (width, height) = shown ?: (page.width.toFloat() to page.height.toFloat())
                val scale = longSide / maxOf(width, height)
                val bitmap = Bitmap.createBitmap(maxOf(1, (width * scale).toInt()), maxOf(1, (height * scale).toInt()), Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                if (shown != null) PageRendering.render(page, bitmap, width, height) else page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                RenderedPage(pageIndex, bitmap.asImageBitmap(), width, height)
            }
        }
    }
} catch (_: Exception) { null }

/** Like [renderShownPage], the image only. */
fun renderPdfPage(input: PdfInput, pageIndex: Int, longSide: Int): ImageBitmap? = renderShownPage(input, pageIndex, longSide)?.image

/**
 * Thumbnails are drawn one at a time: Android's renderer draws one page at a time anyway, and a
 * thumbnail scrolled away before its turn is then never drawn.
 */
private val thumbnailRendering = Dispatchers.IO.limitedParallelism(1)

/** The thumbnails drawn lately, by PDF and page, so scrolling back or moving a page shows them at once. */
private val thumbnails = object : LruCache<String, ImageBitmap>(8 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
}

@Composable
fun PdfThumbnail(input: PdfInput, pageIndex: Int, modifier: Modifier = Modifier) {
    // Each copy of a PDF has a path of its own, never reused for another.
    val key = "${input.path}#$pageIndex"
    val preview by produceState(thumbnails.get(key), key) {
        value = thumbnails.get(key) ?: withContext(thumbnailRendering) {
            thumbnails.get(key) ?: renderPdfPage(input, pageIndex, 150)?.also { thumbnails.put(key, it) }
        }
    }
    // The page fades in over the placeholder once it has been rendered, instead of popping in.
    Crossfade(
        targetState = preview,
        modifier = modifier.background(androidx.compose.ui.graphics.Color.White),
        animationSpec = Motion.short(),
        label = "pdf thumbnail",
    ) { bitmap ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (bitmap != null) Image(bitmap, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            else Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, tint = Usugami.colors.paperInk)
        }
    }
}

/**
 * A file's first page, small (44 × 58 dp), as real paper, with the file's other pages lying under it
 * (one sheet for two pages, two for more). The under-sheets reach about 12 dp beyond its start edge
 * and up to 9 dp above it: give it that room (a padding(12.dp) round it does), with nothing between
 * that clips.
 */
@Composable
fun FileThumbnail(input: PdfInput, modifier: Modifier = Modifier) {
    PdfThumbnail(
        input,
        0,
        modifier
            .size(44.dp, 58.dp)
            .stack(stackCount(input.pageCount), radius = 2.dp, rise1 = 4.5.dp, rise2 = 9.dp)
            .paper(),
    )
}
