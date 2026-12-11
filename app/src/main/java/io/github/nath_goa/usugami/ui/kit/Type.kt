package io.github.nath_goa.usugami.ui.kit

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp

// The system font, in weights 400 and 500 only. Larger is lighter and tighter; smaller is firmer.
// Hindi and Arabic keep the sizes and weights, with no tracking (their letters join, and spacing between
// them breaks the joins) and taller lines for Devanagari's marks and Arabic's tall and deep letters.

/** Usugami's text styles beyond Material's slots, read as [Usugami.type]. */
@Immutable
class UsugamiType(
    /** Section headings on the ground. */
    val section: TextStyle,
) {
    /** [style] with tabular figures: for digits that change in place or line up. */
    fun tabular(style: TextStyle) = style.copy(fontFeatureSettings = "tnum")
}

/**
 * The lines of every style as Material sets its own: the line height centred on the text and kept
 * whole above the first line and below the last, so a line of 22 sp takes 22 sp.
 */
private val WholeLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

private fun style(size: Float, line: Int, hindiLine: Int, weight: Int, tracking: Float, joined: Boolean) = TextStyle(
    fontFamily = FontFamily.Default,
    fontWeight = FontWeight(weight),
    fontSize = size.sp,
    lineHeight = (if (joined) hindiLine else line).sp,
    letterSpacing = if (joined) 0.sp else tracking.sp,
    lineHeightStyle = WholeLines,
)

/** Material's type slots in Usugami's sizes; [joined] for Hindi and Arabic. */
fun usugamiTypography(joined: Boolean): Typography {
    val display = style(30f, 36, 40, 400, -0.4f, joined)
    val headline = style(24f, 30, 34, 400, -0.25f, joined)
    return Typography(
        displayLarge = display,
        displayMedium = display,
        displaySmall = display,
        headlineLarge = headline,
        // The wordmark: "Usugami" in Home's bar only.
        headlineMedium = style(26f, 32, 36, 500, -0.5f, joined),
        headlineSmall = headline,
        titleLarge = style(20f, 26, 30, 500, -0.15f, joined),
        titleMedium = style(16f, 22, 26, 500, 0f, joined),
        titleSmall = style(15f, 20, 24, 500, 0f, joined),
        bodyLarge = style(16f, 22, 26, 400, 0f, joined),
        bodyMedium = style(14f, 20, 24, 400, 0.1f, joined),
        bodySmall = style(13f, 18, 22, 400, 0.1f, joined),
        labelLarge = style(14f, 20, 22, 500, 0.1f, joined),
        labelMedium = style(12f, 16, 20, 500, 0.3f, joined),
        labelSmall = style(11f, 16, 18, 500, 0.4f, joined),
    )
}

/** Usugami's own styles; [joined] for Hindi and Arabic. */
fun usugamiType(joined: Boolean): UsugamiType =
    UsugamiType(section = style(17f, 22, 26, 500, -0.1f, joined))
