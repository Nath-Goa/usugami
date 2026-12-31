package io.github.nath_goa.usugami.core.page

/** The numbers Find ID numbers looks for, in the order its list shows them. */
enum class IdKind { AADHAAR, PAN, GSTIN, MOBILE }

/**
 * A number found in a text: [start] and [end] (exclusive) are its place there, [shown] how it is
 * written, and [value] its digits and capitals alone, the same however it is written ("98765 43210"
 * and "+91-98765-43210" are one number). [sure] says that more than its shape speaks for it: a
 * check digit, or the word for it beside it.
 */
data class IdMatch(val kind: IdKind, val start: Int, val end: Int, val shown: String, val value: String, val sure: Boolean)

/**
 * Finds Indian ID and phone numbers in text by their shape and their check digits: Aadhaar, PAN,
 * GSTIN and mobile numbers. No model and no list of names, so it stays small and says why it found
 * what it did.
 *
 * A shape alone proves little: of random 12-digit numbers one in 12 passes for an Aadhaar number,
 * and of random 10-digit numbers four in ten look like a mobile number. So each match is [IdMatch.sure]
 * or not, and the user picks. What it misses stays in the PDF: the screen says that it can.
 *
 * - **Aadhaar**: 12 digits, the first 2 to 9, the last a Verhoeff check digit. Sure when the check
 *   passes and the digits stand in groups of four or beside a word such as "Aadhaar". One whose
 *   check fails is given, unsure, only right after such a word: a digit may be mistyped.
 * - **PAN**: five letters, the fourth for the kind of holder, four digits (not 0000) and a letter.
 *   Its last letter is a check letter, but how it is made isn't published. Sure in capitals or
 *   beside the word.
 * - **GSTIN**: a state's code, a PAN, a character, Z (C or D for those who collect or deduct tax for
 *   others) and a check character. Sure when that passes and the state exists.
 * - **Mobile**: ten digits, the first 6 to 9, with or without the country code. Nothing in it can
 *   be checked. Sure with +91 or beside a word such as "mobile".
 *
 * A text's lines may be parted by '\n' (see [PageText.idNumbers]): figures on another line say
 * nothing about a number, and one is put together from two lines only where neither has its own.
 */
object IdNumbers {
    /** How far before a number the word for it is looked for, and how far after. */
    private const val BEFORE = 60
    private const val AFTER = 24

    /** The most there is between two numbers of one list (" / "). */
    private const val LISTED = 6

    private val VERHOEFF_PRODUCT = arrayOf(
        "0123456789", "1234067895", "2340178956", "3401289567", "4012395678",
        "5987604321", "6598710432", "7659821043", "8765932104", "9876543210",
    )
    private val VERHOEFF_TURN = arrayOf(
        "0123456789", "1576283094", "5803796142", "8916043527",
        "9453126870", "4286573901", "2793806415", "7046913258",
    )

    /** Whether [digits], digits alone, end in the check digit of Verhoeff's scheme. */
    fun verhoeff(digits: String): Boolean {
        if (digits.isEmpty()) return false
        var check = 0
        for (i in digits.indices) {
            val digit = digits[digits.length - 1 - i] - '0'
            if (digit !in 0..9) return false
            check = VERHOEFF_PRODUCT[check][VERHOEFF_TURN[i % 8][digit] - '0'] - '0'
        }
        return check == 0
    }

    /** Whether [value], digits and capitals alone, ends in the check character of Luhn's scheme in base 36, as a GSTIN does. */
    fun luhn36(value: String): Boolean = luhn(value, 36)

    private fun luhn(value: String, base: Int): Boolean {
        if (value.length < 2) return false
        var sum = 0
        for (i in value.indices) {
            val c = value[value.length - 1 - i]
            var n = when (c) {
                in '0'..'9' -> c - '0'
                in 'A'..'Z' -> c - 'A' + 10
                else -> return false
            }
            if (n >= base) return false
            if (i % 2 == 1) n *= 2
            sum += n / base + n % base
        }
        return sum % base == 0
    }

    // A text's end is \z here: $ would also match before a line break that ends it.

    // No letter or digit may touch a number: it would be part of something longer.
    private const val START = "(?<![0-9A-Za-z])"
    private const val END = "(?![0-9A-Za-z])"
    private const val HOLDER = "[ABCFGHJLPTabcfghjlpt]"

    /** Between two groups of digits: a space or a hyphen, with or without spaces round it. */
    private const val GAP = "(?: ?- ?| )"

    /** The same where the line may end between the groups. */
    private const val WRAP = "(?:[ \\n]?-[ \\n]?|[ \\n])"
    private const val PAN = "[A-Za-z]{3}$HOLDER[A-Za-z][0-9]{4}[A-Za-z]"

    private val GSTIN_SHAPE = Regex("$START[0-9]{2}$PAN[1-9A-Za-z][CDZcdz][0-9A-Za-z]$END")
    private val PAN_SHAPE = Regex("$START$PAN$END")
    private val AADHAAR_LINE = aadhaarShape(GAP)
    private val AADHAAR_WRAPPED = aadhaarShape(WRAP)
    private val MOBILE_LINE = mobileShape(GAP)
    private val MOBILE_WRAPPED = mobileShape(WRAP)

    private fun aadhaarShape(gap: String) = Regex("$START[2-9][0-9]{3}$gap?[0-9]{4}$gap?[0-9]{4}$END")

    /**
     * +91, 0091 or 91, a 0 or both, then ten digits: in one piece, or in groups of 5-5, 3-3-4, 4-3-3
     * or 4-6. Its group 1 is ten digits in groups of 3-7, 2-8 or 2-4-4, which other figures have too.
     */
    private fun mobileShape(gap: String) = Regex(
        "$START(?:\\(?(?:\\+ ?\\(?|00)?91\\)?$gap?(?:\\(?0\\)?$gap?)?|\\(?0\\)?$gap?)?" +
            "(?:[6-9][0-9]{4}$gap?[0-9]{5}|[6-9][0-9]{2}$gap[0-9]{3}$gap[0-9]{4}|[6-9][0-9]{3}$gap[0-9]{3}$gap[0-9]{3}|[6-9][0-9]{3}$gap[0-9]{6}" +
            "|([6-9][0-9]{2}$gap[0-9]{7}|[6-9][0-9]$gap[0-9]{8}|[6-9][0-9]$gap[0-9]{4}$gap[0-9]{4}))$END",
    )

    /** The end of a text that leads up to a number with another country's code: a + and one to three digits, and a 0 perhaps. */
    private val ABROAD = Regex("\\+ ?\\(?(?!91)[0-9]{0,3}\\)?[ \\n-]?(?:\\(?0?\\)?[ \\n-]?)?\\z")

    /** India's code at the end of the line above a mobile number. */
    private val CODE_ABOVE = Regex("(?<![0-9A-Za-z])\\(?(?:\\+ ?\\(?|00)91\\)?(?: ?- ?)?\\n\\z")

    /** One or two groups of four digits right after, or right before, a number on its line. */
    private val FOURS_AFTER = Regex("^$GAP([0-9]{4})(?![0-9])($GAP[0-9]{4}(?![0-9]))?")
    private val FOURS_BEFORE = Regex("((?<![0-9])[0-9]{4}$GAP)?(?<![0-9])([0-9]{4})$GAP\\z")

    /** Where digits go on into a date, an amount or a time, before them and after them. */
    private val INTO_BEFORE = Regex("(?:[0-9][/.,:]|(?<![0-9])[0-9]{1,2}-)\\z")
    private val INTO_AFTER = Regex("^(?:[/.,:][0-9]|-[0-9]{1,2}(?![0-9]))")
    private val YEAR = Regex("(?:19|20)[0-9]{2}")

    /**
     * The words that say what a number beside them is: English, Hindi in Latin letters and in
     * Devanagari, folded as [PageText.fold] folds a page's text, which takes the dot under फ़ apart.
     */
    private val WORDS: Map<IdKind, Regex> = mapOf(
        IdKind.AADHAAR to words("a+dh?a+r(?:card)?|uid|uidai", "आधार|यूआईडी"),
        IdKind.PAN to words("pan(?:card)?|permanent[ \\n]account[ \\n](?:number|no)|income[ \\n]tax", "पैन|स्थायी (?:लेखा|खाता) संख्या"),
        IdKind.GSTIN to words("gst|gstin", "जीएसटी"),
        // मो. is short for a mobile number only right before one: before a name it is Mohammad.
        IdKind.MOBILE to words(
            "mobiles?|mob|phones?|ph|tel|telephone|contact|cell|whatsapp|call",
            "मोबाइल|मोबाईल|फोन|फ़ोन|दूरभाष|संपर्क|सम्पर्क|(?<![\\u0900-\\u097F])मो\\.[ \\n]?(?:नंबर|नम्बर|नं|न)?[ \\n.:-]*\\z",
        ),
    )

    // A Latin word stands alone ("pan" isn't in "company"), or with "no" written on to it; a Hindi one may take an ending.
    private fun words(latin: String, hindi: String) =
        Regex("(?<![A-Za-z])(?:$latin)(?:no|number)?(?![A-Za-z])|${PageText.fold(hindi)}", RegexOption.IGNORE_CASE)

    /** What another number is called: a word for one of [WORDS] before it is not for the number after it. */
    private val OTHER_LABEL = Regex(
        "(?<![A-Za-z])(?:account|acct?|a/c|policy|invoice|bill|order|receipt|txn|transaction|ref|reference|customer|consumer|employee|loan|folio|cheque|(?:credit|debit) card)" +
            "[ \\n./-]*(?:no|number|id)(?![A-Za-z])|${PageText.fold("खाता (?:संख्या|नंबर|नं)")}",
        RegexOption.IGNORE_CASE,
    )

    /** After a word, what says that it is for the number that comes next: a colon or a digit, with "No" or "Number" before it perhaps. */
    private val FOR_NEXT = Regex("^[^A-Za-z0-9:]*(?:(?:no|nos|number|numbers)(?![A-Za-z]))?[^A-Za-z0-9:]*[0-9:]", RegexOption.IGNORE_CASE)

    /**
     * The numbers in [text], in order. [text] is folded as [PageText.fold] does it: plain spaces and
     * hyphens. Digits of other scripts (Devanagari ones, say) count as digits. Two may overlap where
     * the text doesn't say which of its groups of digits belong together ("75000 98765 43210").
     */
    fun find(text: String): List<IdMatch> = Reading(text).read()

    /**
     * The numbers in [text] that a line break at [at] cuts in two, as in a table's narrow column: the
     * break has been taken out, and the first character after it is at [at]. Two lines that merely
     * follow each other can look like one too, so without a hyphen at the break ([hyphen]) such a
     * number is sure only when a check character says so.
     */
    internal fun across(text: String, at: Int, hyphen: Boolean): List<IdMatch> {
        if (!mayRunOn(text, at)) return emptyList()
        return find(text).filter { it.start < at && at < it.end }.map { it.copy(sure = it.sure && (hyphen || it.kind == IdKind.GSTIN)) }
    }

    /** Whether the letters and digits round [at] can be a part of a number, or a whole one: a quick look, as most line breaks are none. */
    private fun mayRunOn(text: String, at: Int): Boolean {
        var from = at
        while (from > 0 && latinOrDigit(text[from - 1])) from--
        var to = at
        while (to < text.length && latinOrDigit(text[to])) to++
        if (from == at || to == at) return false
        return to - from == 10 || to - from == 15 || (from until to).all { text[it].isDigit() }
    }

    private fun latinOrDigit(c: Char) = c in 'A'..'Z' || c in 'a'..'z' || c.isDigit()

    /** Whether the number from [start] to [end] in [text] takes digits from two lines that have ten or more in a row each: whole numbers of their own. */
    internal fun ofTwoLines(text: String, start: Int, end: Int): Boolean {
        fun wholeRow(from: Int, step: Int): Boolean {
            var digits = 0
            var k = from
            while (digits < 10 && k in text.indices && (text[k].isDigit() || text[k] == ' ' || text[k] == '-')) {
                if (text[k].isDigit()) digits++
                k += step
            }
            return digits == 10
        }
        val first = (start until end).firstOrNull { text[it] == '\n' } ?: return false
        val last = (start until end).last { text[it] == '\n' }
        return wholeRow(first - 1, -1) && wholeRow(last + 1, 1)
    }

    /** Whether other digits stand right before or right after the number from [start] to [end] on its line, a space or a hyphen away. */
    internal fun digitsBeside(text: String, start: Int, end: Int): Boolean = digitBefore(text, start) || digitAfter(text, end)

    private fun isGap(c: Char?) = c == ' ' || c == '-'
    private fun digitBefore(text: String, start: Int) = isGap(text.getOrNull(start - 1)) && text.getOrNull(start - 2)?.isDigit() == true
    private fun digitAfter(text: String, end: Int) = isGap(text.getOrNull(end)) && text.getOrNull(end + 1)?.isDigit() == true

    /** [text] with every script's decimal digits as 0 to 9, a character for a character. */
    fun asciiDigits(text: String): String {
        if (text.none { it > '9' && it.isDigit() }) return text
        return String(CharArray(text.length) { i -> text[i].let { if (it.isDigit()) '0' + Character.digit(it, 10) else it } })
    }

    /** The most characters there may be between two of a number's (see [holds]): " - ". */
    private const val PARTED = 3

    /** Before a mobile number's ten digits: nothing, or 91, 0091 or 0, and no other digit. */
    private val CODE_BEFORE = Regex("(?<![0-9])(?:(?:00)?91[^\\p{L}0-9]{0,5})?(?:0[^\\p{L}0-9]{0,3})?\\z")

    /**
     * Whether [text], folded as [PageText.fold] does it, holds the number [value] of [kind] (see
     * [IdMatch.value]). It is for a number already found elsewhere, so unlike in [find] letters may
     * touch it, as in a link or a file's name ("mailto:asha9876543210@example.com"), and a PAN is
     * also held by a GSTIN with it inside. A longer row of digits doesn't hold a number.
     */
    fun holds(text: String, kind: IdKind, value: String): Boolean {
        if (value.isEmpty()) return false
        val plain = asciiDigits(text)
        return plain.indices.any { start ->
            val end = heldUntil(plain, start, value)
            when {
                end < 0 -> false
                kind == IdKind.PAN || kind == IdKind.GSTIN -> true
                plain.getOrNull(end)?.isDigit() == true -> false
                kind == IdKind.MOBILE -> CODE_BEFORE.containsMatchIn(plain.substring(maxOf(0, start - 16), start))
                else -> plain.getOrNull(start - 1)?.isDigit() != true
            }
        }
    }

    /** Where [value] ends in [text], exclusive, when it starts at [start], with only a few separators between its characters; -1 when it doesn't. */
    private fun heldUntil(text: String, start: Int, value: String): Int {
        var k = start
        for ((i, c) in value.withIndex()) {
            val most = k + PARTED
            if (i > 0) while (k < most && k < text.length && !text[k].isLetterOrDigit()) k++
            if (k >= text.length || !text[k].equals(c, ignoreCase = true)) return -1
            k++
        }
        return k
    }

    /** One text being read: the numbers found in it so far, each kind with those before it known. */
    private class Reading(private val text: String) {
        private val plain = asciiDigits(text)
        private val found = ArrayList<IdMatch>()

        /** For each character, the number in [found] it is in, plus one; 0 for none. */
        private val taken = IntArray(text.length)

        // From the shape that says most to the one that says least: a GSTIN holds a PAN. Numbers on
        // one line come first, so that none is put together from pieces of two of them.
        fun read(): List<IdMatch> {
            for (match in GSTIN_SHAPE.findAll(plain)) readGstin(match)
            for (match in PAN_SHAPE.findAll(plain)) readPan(match)
            readAadhaar(everyMatch(AADHAAR_LINE))
            readMobiles(everyMatch(MOBILE_LINE))
            if ('\n' in plain) {
                val before = found.size
                readAadhaar(everyMatch(AADHAAR_WRAPPED).filter { whollyFree(it, before) && wraps(it) })
                val after = found.size
                readMobiles(everyMatch(MOBILE_WRAPPED).filter { whollyFree(it, after) && wraps(it) })
            }
            return found.sortedBy { it.start }
        }

        /** Every match of [shape], also one that starts inside another. */
        private fun everyMatch(shape: Regex): List<MatchResult> =
            generateSequence(shape.find(plain)) { shape.find(plain, it.range.first + 1) }.toList()

        private fun wraps(match: MatchResult) = '\n' in match.value && !ofTwoLines(plain, match.range.first, match.range.last + 1)

        /** Whether [match] has no character of the first [count] numbers found. */
        private fun whollyFree(match: MatchResult, count: Int) = match.range.none { taken[it] in 1..count }

        private fun isFree(match: MatchResult) = match.range.all { taken[it] == 0 }

        /** Whether [match] has a digit no number found so far covers. */
        private fun reachesFurther(match: MatchResult) = match.range.any { taken[it] == 0 && plain[it].isDigit() }

        private fun add(kind: IdKind, match: MatchResult, value: String, sure: Boolean, start: Int = match.range.first) {
            val end = match.range.last + 1
            found += IdMatch(kind, start, end, text.substring(start, end).replace('\n', ' '), value, sure)
            for (k in start until end) if (taken[k] == 0) taken[k] = found.size
        }

        private fun readGstin(match: MatchResult) {
            val value = match.value.uppercase()
            if (value.substring(7, 11) == "0000") return
            val state = value.take(2).toInt()
            add(IdKind.GSTIN, match, value, (state in 1..38 || state == 97 || state == 99) && luhn36(value))
        }

        private fun readPan(match: MatchResult) {
            val value = match.value.uppercase()
            if (value.substring(5, 9) != "0000") add(IdKind.PAN, match, value, match.value == value || beside(IdKind.PAN, match.range))
        }

        /**
         * Adds what [judge] makes of [matches], first those beside one another and then those that
         * overlap one of them and have digits it hasn't: which of the two is the number isn't known.
         */
        private fun addAll(matches: List<MatchResult>, judge: (MatchResult) -> Unit) {
            val rest = matches.filter { match -> !isFree(match).also { if (it) judge(match) } }
            for (match in rest) if (reachesFurther(match)) judge(match)
        }

        /** Adds the Aadhaar numbers among [matches]. */
        private fun readAadhaar(matches: List<MatchResult>) {
            val (passing, failing) = matches.filter { plain.getOrNull(it.range.first - 1) != '+' }.partition { verhoeff(digits(it)) }
            val (parts, whole) = passing.partition { intoBefore(it.range.first) || intoAfter(it.range.last + 1) }
            // One that starts or ends with a year, or with a part of a date, may have taken it from
            // beside the number: it comes after those without that it shares digits with.
            val sound = BooleanArray(plain.length)
            for (match in whole) if (!hasYearAtAnEnd(match)) sound.fill(true, match.range.first, match.range.last + 1)
            val (doubtful, others) = whole.partition { match -> hasYearAtAnEnd(match) && match.range.any { sound[it] } }
            addAll(others) { judgeAadhaar(it, false) }
            addAll(doubtful) { judgeAadhaar(it, !isFree(it)) }
            for (match in parts) if (isFree(match)) judgeAadhaar(match, false)
            // A digit may be mistyped, right after the word.
            val named = { match: MatchResult -> if (lastNamed(match.range) == IdKind.AADHAAR && !isMobileWithCode(match)) add(IdKind.AADHAAR, match, digits(match), false) }
            val (years, mistyped) = failing.filter { whollyFree(it, found.size) }.partition(::hasYearAtAnEnd)
            addAll(mistyped, named)
            for (match in years) if (isFree(match)) named(match)
        }

        /** Adds [match], whose check digit passes, unless it is part of a longer number or a mobile number. */
        private fun judgeAadhaar(match: MatchResult, doubtful: Boolean) {
            if (isMobileWithCode(match)) return
            val value = digits(match)
            val named = beside(IdKind.AADHAAR, match.range)
            val groups = match.value.split(' ', '-', '\n').filter { it.isNotEmpty() }
            val sixteen = sixteen(match.range, value)
            if (sixteen == Sixteen.WHOLE && !named && groups.size == 3) return
            val sure = when {
                doubtful || sixteen == Sixteen.WHOLE || sixteen == Sixteen.PERHAPS -> false
                named -> true
                else -> groups.size > 1 && sixteen == Sixteen.NO && !groups.all(YEAR::matches)
            }
            add(IdKind.AADHAAR, match, value, sure)
        }

        private fun hasYearAtAnEnd(match: MatchResult) = digits(match).let { YEAR.matches(it.take(4)) || YEAR.matches(it.takeLast(4)) }

        /** Twelve digits in one piece that read as 91 and a mobile number are one, unless the word nearest before them says Aadhaar. */
        private fun isMobileWithCode(match: MatchResult) = match.value.length == 12 && match.value.startsWith("91") && match.value[2] in '6'..'9' &&
            !(lastNamed(match.range) == IdKind.AADHAAR && beside(IdKind.AADHAAR, match.range))

        private fun readMobiles(matches: List<MatchResult>) {
            val starts = matches.mapTo(HashSet()) { it.range.first }
            addAll(matches) { match -> judgeMobile(match, starts) }
        }

        private fun judgeMobile(match: MatchResult, starts: Set<Int>) {
            val start = match.range.first
            val end = match.range.last + 1
            // After another country's code it is that country's number.
            if (ABROAD.containsMatchIn(plain.substring(maxOf(0, start - 12), start))) return
            val above = CODE_ABOVE.find(plain.substring(maxOf(0, start - 12), start))
            val sure = above != null || '+' in match.value || match.value.trimStart('(').startsWith("0091") || beside(IdKind.MOBILE, match.range)
            if (!sure) {
                if (match.groups[1] != null) return
                // Groups of digits with more on both sides are a longer number, or a row of figures; not when those are numbers of their own.
                val inRow = match.value.any(::isGap) && digitBefore(plain, start) && taken[start - 2] == 0 && digitAfter(plain, end) && end + 1 !in starts
                if (inRow) return
            }
            add(IdKind.MOBILE, match, digits(match).takeLast(10), sure, start - (above?.value?.length ?: 0))
        }

        private fun digits(match: MatchResult) = match.value.filter { it.isDigit() }

        private fun intoBefore(at: Int) = INTO_BEFORE.containsMatchIn(plain.substring(maxOf(0, at - 4), at))
        private fun intoAfter(at: Int) = INTO_AFTER.containsMatchIn(plain.substring(at, minOf(plain.length, at + 4)))

        /** The number found last before [start], if it ends no more than [BEFORE] characters before it. */
        private fun previous(start: Int): IdMatch? {
            for (k in start - 1 downTo maxOf(0, start - BEFORE - 1)) {
                if (taken[k] > 0) found[taken[k] - 1].let { if (it.end <= start) return it }
            }
            return null
        }

        /** The text before [range] where its word may be: not beyond a number found before it, whose word it would be. */
        private fun before(range: IntRange): String {
            val other = previous(range.first)?.end ?: 0
            var from = range.first - BEFORE
            if (from <= other) return plain.substring(other, range.first)
            // Not from the middle of a word: "Japan" cut to "pan" says nothing.
            while (from < range.first && plain[from - 1].isLetter()) from++
            return plain.substring(from, range.first)
        }

        /**
         * Whether the word for [kind] is beside the number at [range]: before it, with no other
         * number's label between them ("Mobile: NA Account No: 9876543210"), or after it when that
         * word isn't there for the number that comes next ("9876543210 Mobile: 9123456780"). One word
         * is enough for a list of numbers ("Mobile: 98765 43210 / 91234 56780").
         */
        private fun beside(kind: IdKind, range: IntRange): Boolean {
            val words = WORDS.getValue(kind)
            val before = before(range)
            val last = words.findAll(before).lastOrNull()
            if (last != null && !OTHER_LABEL.containsMatchIn(before.substring(last.range.last + 1))) return true
            val previous = previous(range.first)
            if (previous != null && previous.kind == kind && previous.sure && range.first - previous.end <= LISTED && plain.substring(previous.end, range.first).none { it.isLetterOrDigit() }) return true
            val from = range.last + 1
            val after = plain.substring(from, minOf(plain.length, from + AFTER))
            val word = words.find(after) ?: return false
            if (after.substring(0, word.range.first).any { it.isDigit() }) return false
            val next = from + word.range.last + 1
            if (plain.substring(next, minOf(plain.length, next + 8)).any { it == ':' || it.isDigit() }) return false
            return !FOR_NEXT.containsMatchIn(plain.substring(next, minOf(plain.length, next + AFTER)))
        }

        /** The kind whose word comes last before the number at [range], the closest to it; null for none. */
        private fun lastNamed(range: IntRange): IdKind? {
            val before = before(range)
            return WORDS.mapNotNull { (kind, words) -> words.findAll(before).lastOrNull()?.let { kind to it.range.last } }.maxByOrNull { it.second }?.first
        }

        /**
         * Whether the twelve digits [value] at [range] are part of sixteen: a payment card's number
         * or an Aadhaar Virtual ID, in groups of four on one line. Sixteen that pass neither's check
         * are a number with another beside it, as in a table's row.
         */
        private fun sixteen(range: IntRange, value: String): Sixteen {
            val end = range.last + 1
            val from = maxOf(0, range.first - 16)
            val after = FOURS_AFTER.find(plain.substring(end, minOf(plain.length, end + 16)))
            val before = FOURS_BEFORE.find(plain.substring(from, range.first))
            fun passes(digits: String) = verhoeff(digits) || luhn(digits, 10)
            val next = after?.groups?.get(1)
            val previous = before?.groups?.get(2)
            // A fifth group, a year or a part of a date is no part of a card's number.
            return when {
                next == null && previous == null -> Sixteen.NO
                (next == null || !passes(value + next.value)) && (previous == null || !passes(previous.value + value)) -> Sixteen.BESIDE
                next != null && previous != null || after?.groups?.get(2) != null || before?.groups?.get(1) != null -> Sixteen.PERHAPS
                YEAR.matches((next ?: previous)!!.value) -> Sixteen.PERHAPS
                next != null && intoAfter(end + next.range.last + 1) || previous != null && intoBefore(from + previous.range.first) -> Sixteen.PERHAPS
                else -> Sixteen.WHOLE
            }
        }
    }

    /**
     * What the four digits beside an Aadhaar number make of it: [NO] there are none, [BESIDE] the
     * sixteen pass no check, [PERHAPS] they pass one, by chance as it seems, [WHOLE] they are one number.
     */
    private enum class Sixteen { NO, BESIDE, PERHAPS, WHOLE }
}
