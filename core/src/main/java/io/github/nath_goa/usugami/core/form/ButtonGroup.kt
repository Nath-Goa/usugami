package io.github.nath_goa.usugami.core.form

import io.github.nath_goa.usugami.core.InfoText

/**
 * One widget of a check box or radio button field, as the PDF has it: [states] are the names of its
 * normal looks (none when /N is missing or is a single stream), [shown] is its /AS, and [tip] its own
 * /TU (null when the widget is the field itself, whose /TU names the field).
 */
class ButtonWidget(val states: List<String>, val shown: String?, val tip: String?)

/**
 * Which buttons of a check box or radio button field go on together, what they are called and which is
 * on. Widgets are numbered in the field's /Kids order. /Opt never decides the grouping and is never
 * written to /V.
 */
class ButtonGroup private constructor(
    val entry: FormEntry.Choice,
    val original: FormAnswer.Picked,
    private val names: List<String>,
    private val options: IntArray,
    private val values: List<String>,
) {
    /** The option widget [widget] stands for. */
    fun optionOf(widget: Int): Int = options[widget]

    /** The state name widget [widget] has when it is on. */
    fun onName(widget: Int): String = names[widget]

    /** The field's /V for [answer]. */
    fun value(answer: FormAnswer.Picked): String = answer.options.firstOrNull()?.let { values[it] } ?: OFF

    /**
     * Each widget's /AS for [answer]. Radio buttons that share a state name without going on in unison
     * are told apart here only: the names are never changed.
     */
    fun shown(answer: FormAnswer.Picked): List<String> {
        val picked = answer.options.firstOrNull()
        return names.indices.map { if (options[it] == picked) names[it] else OFF }
    }

    companion object {
        private const val OFF = "Off"

        /**
         * The buttons of a field of [kind] (CHECK or RADIO), or null without widgets. [exports] is the
         * field's /Opt (null where an entry can't be read), [value] its /V, [unison] its
         * RadiosInUnison flag and [mustStay] its NoToggleToOff flag.
         */
        fun read(
            kind: ChoiceKind,
            widgets: List<ButtonWidget>,
            exports: List<String?>?,
            value: String?,
            unison: Boolean,
            mustStay: Boolean,
        ): ButtonGroup? {
            require(kind == ChoiceKind.CHECK || kind == ChoiceKind.RADIO)
            if (widgets.isEmpty()) return null
            val radio = kind == ChoiceKind.RADIO
            val opt = exports?.takeIf { it.size == widgets.size }
            val states = widgets.map { widget -> widget.states.filterTo(LinkedHashSet()) { it.isOn() } }
            val only = states.flatMapTo(HashSet()) { it }.singleOrNull()

            // Each widget's own state name; a radio button that has none yet gets a number below.
            val known = widgets.indices.map { i ->
                val own = states[i]
                val lit = widgets[i].shown?.takeIf { it.isOn() }
                when {
                    own.isNotEmpty() -> value?.takeIf { it in own } ?: widgets[i].shown?.takeIf { it in own } ?: own.first()
                    radio -> lit
                    else -> only ?: lit ?: value?.takeIf { it.isOn() } ?: "Yes"
                }
            }
            val taken = known.filterNotNullTo(HashSet())
            val names = known.mapIndexed { i, name ->
                name ?: generateSequence(i) { it + widgets.size }.map(Int::toString).first { it !in taken }
            }

            // One option for each name, or one for each radio button that doesn't go on in unison.
            val options = IntArray(widgets.size)
            val members = ArrayList<MutableList<Int>>()
            val byName = HashMap<String, Int>()
            for (i in widgets.indices) {
                val option = if (radio && !unison) members.size else byName.getOrPut(names[i]) { members.size }
                if (option == members.size) members += ArrayList<Int>()
                members[option].add(i)
                options[i] = option
            }

            fun sources(i: Int) = listOf(widgets[i].tip, opt?.get(i), names[i].takeIf { known[i] != null })
            val seen = HashMap<String, Int>()
            val shownOptions = members.map { widgetsOfOption ->
                var label = ""
                var text = ""
                for (raw in widgetsOfOption.asSequence().flatMap { sources(it) }.filterNotNull()) {
                    val clean = InfoText.cut(InfoText.clean(raw), MAX_OPTION_LABEL)
                    if (clean.isBlank()) continue
                    label = clean
                    text = raw
                    break
                }
                if (label.isNotEmpty()) {
                    val count = (seen[label] ?: 0) + 1
                    seen[label] = count
                    if (count > 1) label = "$label ($count)"
                }
                FormOption(label, text)
            }

            // The first of the matching widgets that is lit, else the first of them.
            fun lit(i: Int) = widgets[i].shown == names[i]
            fun best(matches: List<Int>) = matches.firstOrNull { lit(it) } ?: matches.firstOrNull()
            val selected = if (value == OFF) {
                null
            } else {
                best(widgets.indices.filter { names[it] == value })
                    ?: best(widgets.indices.filter { !value.isNullOrEmpty() && opt?.get(it) == value })
                    ?: widgets.indices.firstOrNull { lit(it) }
            }
            val original = if (selected == null) FormAnswer.NONE else FormAnswer.Picked(listOf(options[selected]))
            // A first mistaken tap can be undone even where a choice, once made, stays.
            val optional = !radio || !mustStay || selected == null
            val entry = FormEntry.Choice(kind, shownOptions, many = false, words = false, optional = optional)
            return ButtonGroup(entry, original, names, options, members.map { names[it.first()] })
        }

        private fun String.isOn() = isNotEmpty() && this != OFF
    }
}
