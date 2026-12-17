package io.github.nath_goa.usugami.data

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSObject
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
