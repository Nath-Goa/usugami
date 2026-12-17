package io.github.nath_goa.usugami.data.tools

import android.annotation.SuppressLint
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDPage
import io.github.nath_goa.usugami.core.page.PageFrame
import java.io.File
import java.util.BitSet
import java.util.Collections
import java.util.IdentityHashMap

internal fun <T> identitySet(): MutableSet<T> = Collections.newSetFromMap(IdentityHashMap())

internal fun COSBase?.resolve(): COSBase? = if (this is COSObject) `object` else this

/** The resolved items of [array], or an empty list if it is not an array. */
internal fun items(array: COSBase?): List<COSBase?> {
    val list = array.resolve() as? COSArray ?: return emptyList()
    return (0 until list.size()).map { list.getObject(it) }
}

/** The codes in this set, in order. */
internal fun BitSet.codes(): Sequence<Int> = generateSequence(nextSetBit(0).takeIf { it >= 0 }) { nextSetBit(it + 1).takeIf { next -> next >= 0 } }

/** The page as a viewer shows it: its crop box, turned by its rotation. */
internal fun PDPage.frame(): PageFrame = cropBox.let { box -> PageFrame(box.lowerLeftX, box.lowerLeftY, box.width, box.height, rotation) }

/**
 * PDFBox's room to work on one document: memory first, then files in [dir], up to all but a reserve of
 * the storage free now. A small stream in a PDF can inflate to many gigabytes, which would otherwise
 * fill the phone, failing other apps' writes until PDFBox gives up; past the limit it fails as full
 * storage does (see isOutOfSpace), leaving the reserve free. The storage free now is what counts, not
 * what Android could free by clearing caches: it clears them only for space asked for ahead.
 */
@SuppressLint("UsableSpace")
internal fun pdfScratch(dir: File): MemoryUsageSetting =
    MemoryUsageSetting.setupMixed(SCRATCH_MEMORY, maxOf(SCRATCH_MEMORY, dir.usableSpace - SCRATCH_RESERVE)).setTempDir(dir)

private const val SCRATCH_MEMORY = 24L * 1024 * 1024

/** Left free for the phone and its other apps to go on working; Android warns of low storage at about twice this. */
private const val SCRATCH_RESERVE = 256L * 1024 * 1024
