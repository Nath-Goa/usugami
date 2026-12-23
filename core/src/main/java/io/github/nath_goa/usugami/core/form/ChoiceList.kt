package io.github.nath_goa.usugami.core.form

import io.github.nath_goa.usugami.core.InfoText

/**
 * One entry of a drop-down's or list box's /Opt: the [export] value written to /V, the [label] shown
 * for it (as the PDF has it) and its place [at] in /Opt, counting entries that can't be read.
 */
class ListOption(val export: String, val label: String, val at: Int)

/** What to write: [values] are /V (none: removed; one: a string; more: an array) and [indexes] are /I (none: removed). */
class ChoiceValue(val values: List<String>, val indexes: List<Int>)

/** A drop-down or list box: its options in /Opt order (the Sort flag is for editors, not viewers) and its answer. */
class ChoiceList private constructor(
    val options: List<ListOption>,
    val entry: FormEntry.Choice,
    val original: FormAnswer,
) {
    /** /V and /I for [answer], which the field [entry] accepts. */
    fun write(answer: FormAnswer): ChoiceValue = when (answer) {
        is FormAnswer.Words -> ChoiceValue(listOf(answer.text), emptyList())
        is FormAnswer.Picked -> {
            val picked = answer.options.map { options[it] }
            ChoiceValue(picked.map { it.export }, picked.map { it.at }.sorted())
        }
    }

    companion object {
        /** Options read per form in all. A field that would pass it is not offered: its options are never cut short. */
        const val MAX_OPTIONS = 100_000

        /**
         * A field of [kind] (DROP_DOWN or LIST) with [values] in /V and [indexes] in /I. [many] is its
         * MultiSelect flag (list boxes only) and [words] its Edit flag (drop-downs only). Null when
         * there are more than [MAX_OPTIONS] options, or none and nothing can be typed.
         */
        fun read(
            kind: ChoiceKind,
            options: List<ListOption>,
            values: List<String>,
            indexes: List<Int>,
            many: Boolean,
            words: Boolean,
        ): ChoiceList? {
            require(kind == ChoiceKind.DROP_DOWN || kind == ChoiceKind.LIST)
            val several = many && kind == ChoiceKind.LIST
            val editable = words && kind == ChoiceKind.DROP_DOWN
            if (options.size > MAX_OPTIONS || options.isEmpty() && !editable) return null
            val shown = options.map { FormOption(InfoText.cut(InfoText.clean(it.label), MAX_OPTION_LABEL), it.label) }
            // A field that already has a blank option has its "No answer": nothing is added.
            val optional = several || editable || shown.none { it.label.isEmpty() }
            val entry = FormEntry.Choice(kind, shown, several, editable, optional)
            return ChoiceList(options, entry, original(options, if (several) values else values.take(1), indexes, several))
        }

        /**
         * The label shown for the value [value]: of the options that have it as export value, the one
         * /I ([indexes]) names, else the first; [value] itself when none has.
         */
        fun labelFor(options: List<ListOption>, value: String, indexes: List<Int>): String {
            val named = indexes.toHashSet()
            var first: ListOption? = null
            for (option in options) {
                if (option.export != value) continue
                if (option.at in named) return option.label
                if (first == null) first = option
            }
            return first?.label ?: value
        }

        /**
         * The labels shown for [values], in their order, as [labelFor] one by one, except that each
         * value takes its own option of those /I ([indexes]) names, so that two picks with one export
         * value show both their names. One pass over the options, however many are picked.
         */
        fun labels(options: List<ListOption>, values: List<String>, indexes: List<Int>): List<String> {
            val named = indexes.toHashSet()
            val own = HashMap<String, ArrayDeque<String>>()
            val first = HashMap<String, String>()
            val firstNamed = HashMap<String, String>()
            for (option in options) {
                first.getOrPut(option.export) { option.label }
                if (option.at !in named) continue
                firstNamed.getOrPut(option.export) { option.label }
                own.getOrPut(option.export) { ArrayDeque() }.addLast(option.label)
            }
            return values.map { own[it]?.removeFirstOrNull() ?: firstNamed[it] ?: first[it] ?: it }
        }

        private fun original(options: List<ListOption>, values: List<String>, indexes: List<Int>, several: Boolean): FormAnswer {
            if (values.isEmpty()) return FormAnswer.NONE
            val picked = byIndex(options, values, indexes) ?: byName(options, values)
            return when {
                picked.isNotEmpty() -> FormAnswer.Picked(picked.sorted())
                several || values[0].isEmpty() -> FormAnswer.NONE
                else -> FormAnswer.Words(values[0])
            }
        }

        /** The options /I names, if their export values are exactly [values], each as often; else null, as /V wins. */
        private fun byIndex(options: List<ListOption>, values: List<String>, indexes: List<Int>): List<Int>? {
            if (indexes.size != values.size) return null
            val places = HashMap<Int, Int>()
            options.forEachIndexed { i, option -> places[option.at] = i }
            val left = HashMap<String, Int>()
            for (value in values) left[value] = (left[value] ?: 0) + 1
            val used = HashSet<Int>()
            return indexes.map { at ->
                val i = places[at] ?: return null
                val export = options[i].export
                val count = left[export] ?: 0
                if (count == 0 || !used.add(i)) return null
                left[export] = count - 1
                i
            }
        }

        /** Each value's first option not yet taken, by export value, then by label. Values of no option are left out. */
        private fun byName(options: List<ListOption>, values: List<String>): List<Int> {
            val used = BooleanArray(options.size)
            fun queues(name: (ListOption) -> String): HashMap<String, ArrayDeque<Int>> {
                val queues = HashMap<String, ArrayDeque<Int>>()
                options.forEachIndexed { i, option -> queues.getOrPut(name(option)) { ArrayDeque() }.addLast(i) }
                return queues
            }
            val exports = queues { it.export }
            val labels = queues { it.label }
            // An option taken by one name is dropped from the other's queue when it gets to the front.
            fun ArrayDeque<Int>.free(): Int? {
                while (isNotEmpty()) {
                    val i = removeFirst()
                    if (!used[i]) return i
                }
                return null
            }
            return values.mapNotNull { value ->
                (exports[value]?.free() ?: labels[value]?.free())?.also { used[it] = true }
            }
        }
    }
}
