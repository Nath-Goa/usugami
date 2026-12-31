package io.github.nath_goa.usugami

import io.github.nath_goa.usugami.core.page.RedactBox
import io.github.nath_goa.usugami.data.tools.PdfInput
import io.github.nath_goa.usugami.data.tools.PdfToolsEngine

/** The matches of [PdfToolsEngine.searchText]. */
internal fun PdfToolsEngine.findText(input: PdfInput, query: String): List<List<RedactBox>> = searchText(input, query).matches
