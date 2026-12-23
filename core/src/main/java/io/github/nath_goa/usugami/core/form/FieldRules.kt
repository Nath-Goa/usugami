package io.github.nath_goa.usugami.core.form

/** A form field's flags (/Ff, with inheritance), and which fields can be filled in. */
object FieldRules {
    const val READ_ONLY = 1

    // Text fields.
    const val MULTILINE = 1 shl 12
    const val PASSWORD = 1 shl 13
    const val FILE_SELECT = 1 shl 20

    // Buttons.
    const val NO_TOGGLE_TO_OFF = 1 shl 14
    const val RADIO = 1 shl 15
    const val PUSH_BUTTON = 1 shl 16
    const val RADIOS_IN_UNISON = 1 shl 25

    // Choice fields.
    const val COMBO = 1 shl 17
    const val EDIT = 1 shl 18
    const val MULTI_SELECT = 1 shl 21

    enum class Type { TEXT, BUTTON, CHOICE, SIGNATURE, OTHER }

    /**
     * Whether a field of [type] with [flags] is one to fill in. A choice field also needs options or
     * typing ([ChoiceList.read]), and every field a widget that can be tapped.
     */
    fun canFill(type: Type, flags: Int): Boolean = flags and READ_ONLY == 0 && when (type) {
        Type.TEXT -> flags and (PASSWORD or FILE_SELECT) == 0
        Type.BUTTON -> flags and PUSH_BUTTON == 0
        Type.CHOICE -> true
        Type.SIGNATURE, Type.OTHER -> false
    }

    /**
     * How many fields can't be filled in: those [visible] (terminal fields with a widget to see, by
     * number) but not [offered], and the [ownerless] groups of widgets no field owns.
     */
    fun leftOut(visible: Set<Int>, offered: Set<Int>, ownerless: Int): Int = visible.count { it !in offered } + ownerless
}
