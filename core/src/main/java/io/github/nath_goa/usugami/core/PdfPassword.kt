package io.github.nath_goa.usugami.core

import java.text.Normalizer

/** Why a password can't be put on a PDF (see [PdfPassword.problem]). */
enum class PdfPasswordProblem { TOO_LONG, CHARACTER, DIRECTION }

/**
 * Which passwords a protected PDF may be given. AES-256 PDFs (PDF 2.0, revision 6) prepare a
 * password with SASLprep and keep 127 bytes of its UTF-8, but not every reader does the preparing.
 * So only a password that preparation leaves unchanged is accepted: every reader then uses the
 * same bytes.
 */
object PdfPassword {
    const val MAX_BYTES = 127

    /**
     * What is wrong with [password], the first of these that applies; null when it can be used. An
     * empty one passes: whether a password is needed is for the screen to say. Spaces count.
     */
    fun problem(password: String): PdfPasswordProblem? = when {
        password.toByteArray(Charsets.UTF_8).size > MAX_BYTES -> PdfPasswordProblem.TOO_LONG
        hasChangedCharacter(password) -> PdfPasswordProblem.CHARACTER
        !directionsAgree(password) -> PdfPasswordProblem.DIRECTION
        else -> null
    }

    /** Whether preparation would refuse or change a character of [password]. */
    private fun hasChangedCharacter(password: String): Boolean =
        password.codePoints().anyMatch(::isRefused) ||
            Normalizer.normalize(password, Normalizer.Form.NFKC) != password

    private fun isRefused(codePoint: Int): Boolean {
        when (Character.getType(codePoint).toByte()) {
            Character.CONTROL, Character.FORMAT, Character.PRIVATE_USE, Character.SURROGATE,
            Character.UNASSIGNED, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> return true
            Character.SPACE_SEPARATOR -> return codePoint != ' '.code
        }
        return when (codePoint) {
            // Dropped by preparation, or not allowed in a prepared password.
            0x034F, 0x1806, in 0x180B..0x180D, in 0xFE00..0xFE0F, in 0x2FF0..0x2FFB, 0xFFFC, 0xFFFD -> true
            // PDFBox looks at only the low 16 bits of a character beyond U+FFFF when it looks for
            // controls and spaces (SaslPrep.prohibited), and refuses one whose low bits are theirs.
            else -> codePoint > 0xFFFF && when (codePoint and 0xFFFF) {
                in 0x0000..0x001F, 0x007F, 0x00A0, 0x1680, in 0x2000..0x200B, 0x202F, 0x205F, 0x3000 -> true
                else -> false
            }
        }
    }

    /**
     * Right-to-left letters (Hebrew, Arabic) can't be mixed with left-to-right ones, and a password
     * with any must begin and end with one.
     */
    private fun directionsAgree(password: String): Boolean {
        val codePoints = password.codePoints().toArray()
        if (codePoints.none(::isRightToLeft)) return true
        return isRightToLeft(codePoints.first()) && isRightToLeft(codePoints.last()) &&
            codePoints.none { Character.getDirectionality(it) == Character.DIRECTIONALITY_LEFT_TO_RIGHT }
    }

    private fun isRightToLeft(codePoint: Int): Boolean {
        val direction = Character.getDirectionality(codePoint)
        return direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT ||
            direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
    }
}
