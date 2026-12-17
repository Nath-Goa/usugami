package io.github.nath_goa.usugami.core.font

/**
 * The glyph lists the PostScript font formats take as known: the 391 standard strings of the
 * Compact Font Format (a glyph or a text of a font is named by its number in this list, or by a
 * string of the font's own from 391 on), its predefined encodings and charsets, and Adobe's
 * StandardEncoding, which a Type 1 font may name as its own and which an accented letter put
 * together from two others (seac) names its parts by. Copied from the format's specification
 * (Adobe Technical Note 5176, appendices A to C) and checked against FontTools and FontBox.
 */
internal object PostScriptNames {
    /** The standard strings, by their number. */
    val strings: List<String> = (
        ".notdef space exclam quotedbl numbersign dollar percent ampersand quoteright parenleft parenright asterisk plus comma hyphen period slash zero one two three four five six " +
        "seven eight nine colon semicolon less equal greater question at A B C D E F G H I J K L M N O P Q R S T U V W X Y Z bracketleft backslash bracketright asciicircum " +
        "underscore quoteleft a b c d e f g h i j k l m n o p q r s t u v w x y z braceleft bar braceright asciitilde exclamdown cent sterling fraction yen florin section currency " +
        "quotesingle quotedblleft guillemotleft guilsinglleft guilsinglright fi fl endash dagger daggerdbl periodcentered paragraph bullet quotesinglbase quotedblbase " +
        "quotedblright guillemotright ellipsis perthousand questiondown grave acute circumflex tilde macron breve dotaccent dieresis ring cedilla hungarumlaut ogonek caron emdash " +
        "AE ordfeminine Lslash Oslash OE ordmasculine ae dotlessi lslash oslash oe germandbls onesuperior logicalnot mu trademark Eth onehalf plusminus Thorn onequarter divide " +
        "brokenbar degree thorn threequarters twosuperior registered minus eth multiply threesuperior copyright Aacute Acircumflex Adieresis Agrave Aring Atilde Ccedilla Eacute " +
        "Ecircumflex Edieresis Egrave Iacute Icircumflex Idieresis Igrave Ntilde Oacute Ocircumflex Odieresis Ograve Otilde Scaron Uacute Ucircumflex Udieresis Ugrave Yacute " +
        "Ydieresis Zcaron aacute acircumflex adieresis agrave aring atilde ccedilla eacute ecircumflex edieresis egrave iacute icircumflex idieresis igrave ntilde oacute " +
        "ocircumflex odieresis ograve otilde scaron uacute ucircumflex udieresis ugrave yacute ydieresis zcaron exclamsmall Hungarumlautsmall dollaroldstyle dollarsuperior " +
        "ampersandsmall Acutesmall parenleftsuperior parenrightsuperior twodotenleader onedotenleader zerooldstyle oneoldstyle twooldstyle threeoldstyle fouroldstyle fiveoldstyle " +
        "sixoldstyle sevenoldstyle eightoldstyle nineoldstyle commasuperior threequartersemdash periodsuperior questionsmall asuperior bsuperior centsuperior dsuperior esuperior " +
        "isuperior lsuperior msuperior nsuperior osuperior rsuperior ssuperior tsuperior ff ffi ffl parenleftinferior parenrightinferior Circumflexsmall hyphensuperior Gravesmall " +
        "Asmall Bsmall Csmall Dsmall Esmall Fsmall Gsmall Hsmall Ismall Jsmall Ksmall Lsmall Msmall Nsmall Osmall Psmall Qsmall Rsmall Ssmall Tsmall Usmall Vsmall Wsmall Xsmall " +
        "Ysmall Zsmall colonmonetary onefitted rupiah Tildesmall exclamdownsmall centoldstyle Lslashsmall Scaronsmall Zcaronsmall Dieresissmall Brevesmall Caronsmall " +
        "Dotaccentsmall Macronsmall figuredash hypheninferior Ogoneksmall Ringsmall Cedillasmall questiondownsmall oneeighth threeeighths fiveeighths seveneighths onethird " +
        "twothirds zerosuperior foursuperior fivesuperior sixsuperior sevensuperior eightsuperior ninesuperior zeroinferior oneinferior twoinferior threeinferior fourinferior " +
        "fiveinferior sixinferior seveninferior eightinferior nineinferior centinferior dollarinferior periodinferior commainferior Agravesmall Aacutesmall Acircumflexsmall " +
        "Atildesmall Adieresissmall Aringsmall AEsmall Ccedillasmall Egravesmall Eacutesmall Ecircumflexsmall Edieresissmall Igravesmall Iacutesmall Icircumflexsmall " +
        "Idieresissmall Ethsmall Ntildesmall Ogravesmall Oacutesmall Ocircumflexsmall Otildesmall Odieresissmall OEsmall Oslashsmall Ugravesmall Uacutesmall Ucircumflexsmall " +
        "Udieresissmall Yacutesmall Thornsmall Ydieresissmall 001.000 001.001 001.002 001.003 Black Bold Book Light Medium Regular Roman Semibold "
    ).trim().split(' ')

    /** The number of the standard string [name], or -1 when it is none of them. */
    fun standardId(name: String): Int = ids[name] ?: -1

    private val ids: Map<String, Int> = strings.withIndex().associate { it.value to it.index }

    // Each list below is written as runs of three numbers: where the run starts, how many entries
    // it has, and the string of its first entry; the strings of a run count up one by one.
    // Code to string: StandardEncoding.
    private val STANDARD_ENCODING = intArrayOf(
        32, 95, 1, 161, 15, 96, 177, 4, 111, 182, 8, 115, 191, 1, 123, 193, 8, 124, 202, 2, 132, 205, 4, 134, 225, 1, 138, 227, 1, 139, 232, 4, 140, 241, 1, 144, 245, 1, 145, 248, 4, 146,
    )
    // Code to string: the Expert encoding.
    private val EXPERT_ENCODING = intArrayOf(
        32, 1, 1, 33, 2, 229, 36, 8, 231, 44, 3, 13, 47, 1, 99, 48, 10, 239, 58, 2, 27, 60, 4, 249, 65, 5, 253, 73, 1, 258, 76, 4, 259, 82, 3, 263, 86, 1, 266, 87, 2, 109, 89, 3, 267, 93,
        34, 270, 161, 3, 304, 166, 5, 307, 172, 1, 312, 175, 1, 313, 178, 2, 314, 182, 3, 316, 188, 1, 158, 189, 1, 155, 190, 1, 163, 191, 7, 319, 200, 1, 326, 201, 1, 150, 202, 1, 164,
        203, 1, 169, 204, 52, 327,
    )
    // Glyph to string: the Expert charset.
    private val EXPERT = intArrayOf(
        1, 1, 1, 2, 10, 229, 12, 3, 13, 15, 1, 99, 16, 10, 239, 26, 2, 27, 28, 18, 249, 46, 2, 109, 48, 52, 267, 100, 1, 158, 101, 1, 155, 102, 1, 163, 103, 8, 319, 111, 1, 150, 112, 1,
        164, 113, 1, 169, 114, 52, 327,
    )
    // Glyph to string: the Expert Subset charset.
    private val EXPERT_SUBSET = intArrayOf(
        1, 1, 1, 2, 2, 231, 4, 4, 235, 8, 3, 13, 11, 1, 99, 12, 10, 239, 22, 2, 27, 24, 3, 249, 27, 14, 253, 41, 2, 109, 43, 4, 267, 47, 1, 272, 48, 3, 300, 51, 1, 305, 52, 2, 314, 54, 1,
        158, 55, 1, 155, 56, 1, 163, 57, 7, 320, 64, 1, 150, 65, 1, 164, 66, 1, 169, 67, 20, 327,
    )

    private fun spread(runs: IntArray, size: Int) = IntArray(size).also { out ->
        for (i in runs.indices step 3) for (k in 0 until runs[i + 1]) out[runs[i] + k] = runs[i + 2] + k
    }

    /** For each code of StandardEncoding the standard string that names its glyph, 0 (.notdef) for a code without one. */
    val standardEncoding: IntArray = spread(STANDARD_ENCODING, 256)

    /** The same for the Expert encoding. */
    val expertEncoding: IntArray = spread(EXPERT_ENCODING, 256)

    /** The predefined charsets: for each glyph the standard string that names it. ISOAdobe is the first 229 strings in their order. */
    val isoAdobe: IntArray = IntArray(229) { it }
    val expert: IntArray = spread(EXPERT, 166)
    val expertSubset: IntArray = spread(EXPERT_SUBSET, 87)

    /** The name StandardEncoding gives [code], or null for a code without a glyph. */
    fun standardName(code: Int): String? = if (code in 0..255 && standardEncoding[code] != 0) strings[standardEncoding[code]] else null
}
