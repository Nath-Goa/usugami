package io.github.nath_goa.usugami.core.form

/**
 * What a form field is set to. A string alone can't tell the second option from the typed text "2",
 * nor hold several picks.
 */
sealed interface FormAnswer {
    /** Text typed into a field, or a choice field's value that is none of its options. */
    data class Words(val text: String) : FormAnswer

    /** The options picked, by number from 0: ascending, no repeats; empty for no answer. */
    data class Picked(val options: List<Int>) : FormAnswer

    /** For Android's saved state, and back with [restore]: "=" and the text, or "0,3", or "" for no answer. */
    fun saved(): String = when (this) {
        is Words -> "=$text"
        is Picked -> options.joinToString(",")
    }

    companion object {
        val NONE = Picked(emptyList())

        /** The answer [saved] wrote; null when [saved] is not one it writes. */
        fun restore(saved: String): FormAnswer? {
            if (saved.isEmpty()) return NONE
            if (saved[0] == '=') return Words(saved.substring(1))
            val options = ArrayList<Int>()
            for (part in saved.split(',')) {
                if (part.any { it !in '0'..'9' }) return null
                val option = part.toIntOrNull() ?: return null
                if (options.isNotEmpty() && option <= options.last()) return null
                options += option
            }
            return Picked(options)
        }
    }
}

enum class ChoiceKind { CHECK, RADIO, DROP_DOWN, LIST }

/** One thing to pick. [label] is cleaned for the screen and may be empty; [text] is as the PDF has it, for drawing. */
class FormOption(val label: String, val text: String)

/** What a field takes. */
sealed interface FormEntry {
    /** Whether the field can be set to [answer]. */
    fun accepts(answer: FormAnswer): Boolean

    /** A text field holding at most [limit] characters. */
    class Words(val multiline: Boolean, val limit: Int) : FormEntry {
        override fun accepts(answer: FormAnswer): Boolean = answer is FormAnswer.Words && typed(answer.text) == answer.text

        /** [text] as the field takes it: one kind of line break (none on one line), no U+0000, cut at [limit] code points. */
        fun typed(text: String): String {
            val lines = text.replace("\r\n", "\n").replace('\r', '\n').replace("\u0000", "")
            val value = if (multiline) lines else lines.replace('\n', ' ')
            return if (value.codePointCount(0, value.length) <= limit) value else value.substring(0, value.offsetByCodePoints(0, limit))
        }
    }

    /**
     * Buttons, a drop-down or a list box. [many] takes several picks, [words] also takes typed text,
     * and only an [optional] field can be left with no answer.
     */
    class Choice(
        val kind: ChoiceKind,
        val options: List<FormOption>,
        val many: Boolean,
        val words: Boolean,
        val optional: Boolean,
    ) : FormEntry {
        override fun accepts(answer: FormAnswer): Boolean = when (answer) {
            is FormAnswer.Words -> words && typed(answer.text) == answer
            is FormAnswer.Picked -> {
                val picked = answer.options
                when {
                    picked.isEmpty() -> optional
                    !many && picked.size > 1 -> false
                    picked.first() < 0 || picked.last() >= options.size -> false
                    else -> (1 until picked.size).all { picked[it - 1] < picked[it] }
                }
            }
        }

        /** The answer after a tap on [option] while the answer is [current]. */
        fun tapped(current: FormAnswer, option: Int): FormAnswer.Picked {
            require(option in options.indices)
            val picked = (current as? FormAnswer.Picked)?.options.orEmpty()
            val on = option in picked
            val next = when {
                many -> if (on) picked - option else (picked + option).sorted()
                on -> emptyList()
                else -> listOf(option)
            }
            // The last pick of a field that must have one stays.
            return FormAnswer.Picked(if (next.isEmpty() && !optional) picked else next)
        }

        /** What typing [text] into an editable drop-down answers: the option of that name, else the text. */
        fun typed(text: String): FormAnswer {
            val line = text.replace("\r\n", " ").replace('\r', ' ').replace('\n', ' ').replace("\u0000", "")
            if (line.isBlank()) return FormAnswer.NONE
            val option = options.indexOfFirst { it.label == line }
            return if (option >= 0) FormAnswer.Picked(listOf(option)) else FormAnswer.Words(line)
        }

        /**
         * [answer] as the screen shows it, one pick on each line; "" for no answer. A button without a
         * name is [unnamed], given its place from 1. A blank option of a list stands for no answer, so
         * it shows nothing.
         */
        fun shown(answer: FormAnswer, unnamed: (Int) -> String): String = when (answer) {
            is FormAnswer.Words -> answer.text
            is FormAnswer.Picked -> {
                val buttons = kind == ChoiceKind.CHECK || kind == ChoiceKind.RADIO
                answer.options.mapNotNull { i ->
                    val label = options.getOrNull(i)?.label ?: return@mapNotNull null
                    label.ifEmpty { if (buttons) unnamed(i + 1) else null }
                }.joinToString("\n")
            }
        }
    }
}

/** Characters of an option's label shown on the screen. */
internal const val MAX_OPTION_LABEL = 200
