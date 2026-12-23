package io.github.nath_goa.usugami.data.tools

import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField

/**
 * A field's attributes with inheritance. PDFBox's own reader of them is protected, and its flag
 * getters and the class it picks for a field look only at the field itself.
 */
internal fun PDField.attribute(key: COSName): COSBase? =
    generateSequence(this) { it.parent }.firstOrNull { it.cosObject.containsKey(key) }?.cosObject?.getDictionaryObject(key)

/** A number attribute such as /MaxLen; 0 when there is none. */
internal fun PDField.inherited(key: COSName): Int = (attribute(key) as? COSNumber)?.intValue() ?: 0

internal fun PDField.flags(): Int = inherited(COSName.FF)
