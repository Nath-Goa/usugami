package io.github.nath_goa.usugami.core.text

/** The pages of a translated PDF: each is a picture of the page, with the translated text on it as real text. */
object TranslatedPages {
    /**
     * Pages are drawn at this resolution: the translated text over them is real text, sharp at any
     * zoom, so the picture only has to keep what isn't translated (pictures, numbers, lines)
     * readable, with fewer bytes than Redact PDF's 200 dpi.
     */
    const val DPI = 150
}
