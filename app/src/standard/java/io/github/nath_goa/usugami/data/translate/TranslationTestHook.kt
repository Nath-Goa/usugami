package io.github.nath_goa.usugami.data.translate

import android.content.Context
import io.github.nath_goa.usugami.data.read.OcrEngine
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.data.tools.PdfToolsEngine

/**
 * Where Translate PDF's screen gets its engine, its runs and its language detection: the real ones
 * ([translationEngine], [translatePdf], [detectSourceLanguage]) unless a device test puts its own in
 * their place, so the screen can be tested without a network or ML Kit. Nothing in the app sets them.
 */
internal object TranslationTestHook {
    /** Makes the engine in place of [translationEngine], when set. */
    @Volatile
    var engine: ((Context) -> TranslationEngine)? = null

    /** Runs a translation: [translatePdf], with the same parameters, the PDF tools' engine first. */
    @Volatile
    var runner: suspend (
        engine: PdfToolsEngine,
        input: PdfInput,
        pages: List<Int>,
        translation: TranslationEngine,
        ocr: OcrEngine?,
        source: String,
        target: String,
        typedName: String,
        check: () -> Unit,
        onProgress: (TranslateProgress) -> Unit,
    ) -> TranslateOutcome = PdfToolsEngine::translatePdf

    /** Detects a PDF's language: [detectSourceLanguage], with the same parameters, the PDF tools' engine first. */
    @Volatile
    var detector: suspend (engine: PdfToolsEngine, input: PdfInput, translation: TranslationEngine, check: () -> Unit) -> String? = PdfToolsEngine::detectSourceLanguage

    /** Puts the real ones back. */
    fun reset() {
        engine = null
        runner = PdfToolsEngine::translatePdf
        detector = PdfToolsEngine::detectSourceLanguage
    }
}

/** The translation engine Translate PDF uses: a device test's (see [TranslationTestHook.engine]), else [translationEngine]'s. */
internal fun currentTranslationEngine(context: Context): TranslationEngine {
    val override = TranslationTestHook.engine ?: return translationEngine(context)
    return override(context)
}
