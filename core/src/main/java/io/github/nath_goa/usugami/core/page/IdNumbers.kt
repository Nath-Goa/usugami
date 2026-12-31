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
 * - **GSTIN**: a state's code, a PAN, a character, Z and a check character. Sure when that passes.
 * - **Mobile**: ten digits, the first 6 to 9, with or without the country code. Nothing in it can
 *   be checked. Sure with +91 or beside a word such as "mobile".
 *
 * The rules follow those of Usugami Redact, by the same author.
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

    // No letter or digit may touch a number: it would be part of something longer.
    private const val START = "(?<![0-9A-Za-z])"
    private const val END = "(?![0-9A-Za-z])"
    private const val HOLDER = "[ABCFGHJLPTabcfghjlpt]"

    /** Between two groups of digits: a space or a hyphen, with or without spaces round it. */
    private const val GAP = "(?: ?- ?| )"
    private const val PAN = "[A-Za-z]{3}$HOLDER[A-Za-z][0-9]{4}[A-Za-z]"

    private val GSTIN_SHAPE = Regex("$START[0-9]{2}$PAN[1-9A-Za-z][Zz][0-9A-Za-z]$END")
    private val PAN_SHAPE = Regex("$START$PAN$END")
    private val AADHAAR_SHAPE = Regex("$START[2-9][0-9]{3}$GAP?[0-9]{4}$GAP?[0-9]{4}$END")
    private val MOBILE_SHAPE = Regex(
        // +91, 0091, 91 or 0, then ten digits: in one piece, or in groups of 5-5, 3-3-4, 4-3-3 or 4-6.
        "$START(?:\\(?(?:\\+ ?91|0091|91|0)\\)?$GAP?)?" +
            "(?:[6-9][0-9]{4}$GAP?[0-9]{5}|[6-9][0-9]{2}$GAP[0-9]{3}$GAP[0-9]{4}|[6-9][0-9]{3}$GAP[0-9]{3}$GAP[0-9]{3}|[6-9][0-9]{3}$GAP[0-9]{6})$END",
    )

    /** The end of a text that leads up to a number with another country's code: a + and one to three digits. */
    private val ABROAD = Regex("\\+[0-9]{0,3}\\)?[ -]?$")

    /** A group of four digits right after, or right before, three others: a card number, or a Virtual ID. */
    private val FOUR_AFTER = Regex("^$GAP([0-9]{4})(?![0-9])")
    private val FOUR_BEFORE = Regex("(?<![0-9])([0-9]{4})$GAP$")

    /**
     * The words that say what a number beside them is: English, Hindi in Latin letters and in
     * Devanagari, folded as [PageText.fold] folds a page's text, which takes the dot under फ़ apart.
     */
    private val WORDS: Map<IdKind, Regex> = mapOf(
        IdKind.AADHAAR to words("a+dh?a+r|uid|uidai", "आधार|यूआईडी"),
        IdKind.PAN to words("pan|permanent account (?:number|no)|income tax", "पैन|स्थायी (?:लेखा|खाता) संख्या"),
        IdKind.GSTIN to words("gst|gstin", "जीएसटी"),
        IdKind.MOBILE to words("mobiles?|mob|phones?|ph|tel|telephone|contact|cell|whatsapp|call", "मोबाइल|फोन|फ़ोन|दूरभाष|संपर्क"),
    )

    // A Latin word stands alone ("pan" isn't in "company"); a Hindi one may take an ending.
    private fun words(latin: String, hindi: String) =
        Regex("(?<![A-Za-z])(?:$latin)(?![A-Za-z])|${PageText.fold(hindi)}", RegexOption.IGNORE_CASE)

    /**
     * The numbers in [text], in order, none overlapping another. [text] is folded as [PageText.fold]
     * does it: plain spaces and hyphens. Digits of other scripts (Devanagari ones, say) count as digits.
     */
    fun find(text: String): List<IdMatch> {
        val plain = asciiDigits(text)
        val found = ArrayList<IdMatch>()
        fun free(start: Int, end: Int) = found.none { it.start < end && start < it.end }
        fun add(kind: IdKind, at: MatchResult, value: String, sure: Boolean) {
            found += IdMatch(kind, at.range.first, at.range.last + 1, at.value, value, sure)
        }
        // From the shape that says most to the one that says least: a GSTIN holds a PAN.
        for (match in GSTIN_SHAPE.findAll(plain)) {
            val value = match.value.uppercase()
            val state = value.take(2).toInt()
            if (value.substring(7, 11) == "0000") continue
            val checks = (state in 1..38 || state == 97 || state == 99) && luhn36(value)
            if (checks || beside(IdKind.GSTIN, plain, match.range, found)) add(IdKind.GSTIN, match, value, checks)
        }
        for (match in PAN_SHAPE.findAll(plain)) {
            val value = match.value.uppercase()
            if (value.substring(5, 9) == "0000") continue
            add(IdKind.PAN, match, value, match.value == value || beside(IdKind.PAN, plain, match.range, found))
        }
        for (match in AADHAAR_SHAPE.findAll(plain)) {
            if (match.range.first > 0 && plain[match.range.first - 1] == '+') continue
            val value = match.value.filter { it.isDigit() }
            val checks = verhoeff(value)
            val named = beside(IdKind.AADHAAR, plain, match.range, found)
            if (!checks && !(named && lastNamed(plain, match.range, found) == IdKind.AADHAAR)) continue
            if (inLongerNumber(plain, match.range, value, named)) continue
            val inFours = match.value.length > value.length
            add(IdKind.AADHAAR, match, value, checks && (named || inFours))
        }
        for (match in MOBILE_SHAPE.findAll(plain)) {
            if (!free(match.range.first, match.range.last + 1)) continue
            // After another country's code it is that country's number.
            if (ABROAD.containsMatchIn(plain.substring(maxOf(0, match.range.first - 6), match.range.first))) continue
            val value = match.value.filter { it.isDigit() }.takeLast(10)
            val sure = '+' in match.value || match.value.trimStart('(').startsWith("0091") || beside(IdKind.MOBILE, plain, match.range, found)
            // Groups of digits with more groups on both sides are a longer number, or a row of figures.
            if (!sure && inRow(plain, match.range)) continue
            add(IdKind.MOBILE, match, value, sure)
        }
        return found.sortedBy { it.start }
    }

    /**
     * The number in [text] that a line break at [at] cuts in two, as in a table's narrow column: the
     * break has been taken out, and the first character after it is at [at]. Two lines that merely
     * follow each other can look like one too, so it is sure only when a check character says so.
     */
    fun across(text: String, at: Int): IdMatch? = find(text).firstOrNull { it.start < at && at < it.end }
        ?.let { it.copy(sure = it.sure && it.kind == IdKind.GSTIN) }

    /** [text] with every script's decimal digits as 0 to 9, a character for a character. */
    private fun asciiDigits(text: String): String {
        if (text.none { it > '9' && it.isDigit() }) return text
        return String(CharArray(text.length) { i -> text[i].let { if (it.isDigit()) '0' + Character.digit(it, 10) else it } })
    }

    /** The text before [range] where its word may be: not beyond a number found before it, whose word it would be. */
    private fun before(text: String, range: IntRange, found: List<IdMatch>): String {
        val other = found.filter { it.end <= range.first }.maxOfOrNull { it.end } ?: 0
        var from = range.first - BEFORE
        if (from <= other) return text.substring(other, range.first)
        // Not from the middle of a word: "Japan" cut to "pan" says nothing.
        while (from < range.first && text[from - 1].isLetter()) from++
        return text.substring(from, range.first)
    }

    /**
     * Whether the word for [kind] is beside the number at [range]: before it, or after it when that
     * word isn't there for the number that comes next ("9876543210 Mobile: 9123456780"). One word
     * is enough for a list of numbers ("Mobile: 98765 43210 / 91234 56780").
     */
    private fun beside(kind: IdKind, text: String, range: IntRange, found: List<IdMatch>): Boolean {
        val words = WORDS.getValue(kind)
        if (words.containsMatchIn(before(text, range, found))) return true
        val previous = found.filter { it.end <= range.first }.maxByOrNull { it.end }
        if (previous != null && previous.kind == kind && previous.sure && range.first - previous.end <= LISTED && text.substring(previous.end, range.first).none { it.isLetterOrDigit() }) return true
        val from = range.last + 1
        val after = text.substring(from, minOf(text.length, from + AFTER))
        val word = words.find(after) ?: return false
        if (after.substring(0, word.range.first).any { it.isDigit() }) return false
        return text.substring(from + word.range.last + 1, minOf(text.length, from + word.range.last + 9)).none { it == ':' || it.isDigit() }
    }

    /** The kind whose word comes last before the number at [range], the closest to it; null for none. */
    private fun lastNamed(text: String, range: IntRange, found: List<IdMatch>): IdKind? {
        val before = before(text, range, found)
        return WORDS.mapNotNull { (kind, words) -> words.findAll(before).lastOrNull()?.let { kind to it.range.last } }.maxByOrNull { it.second }?.first
    }

    /**
     * Whether the twelve digits [value] at [range] are part of sixteen: a payment card's number or
     * an Aadhaar Virtual ID, in groups of four. Sixteen that pass neither's check are a number with
     * another beside it, as in a table's row; without the word for it they aren't taken for one.
     */
    private fun inLongerNumber(text: String, range: IntRange, value: String, named: Boolean): Boolean {
        val after = FOUR_AFTER.find(text.substring(range.last + 1, minOf(text.length, range.last + 9)))?.groupValues?.get(1)
        val before = FOUR_BEFORE.find(text.substring(maxOf(0, range.first - 8), range.first))?.groupValues?.get(1)
        if (after == null && before == null) return false
        if (!named) return true
        fun whole(digits: String) = verhoeff(digits) || luhn(digits, 10)
        return after != null && whole(value + after) || before != null && whole(before + value)
    }

    /** Whether the number at [range] is written in groups with more digits right before them and right after them, a space or a hyphen away. */
    private fun inRow(text: String, range: IntRange): Boolean {
        val grouped = text.substring(range.first, range.last + 1).any { it == ' ' || it == '-' }
        if (!grouped) return false
        fun digit(at: Int) = text.getOrNull(at)?.isDigit() == true
        fun gap(at: Int) = text.getOrNull(at).let { it == ' ' || it == '-' }
        return gap(range.first - 1) && digit(range.first - 2) && gap(range.last + 1) && digit(range.last + 2)
    }
}
