package io.github.nath_goa.usugami.core

/** Where the request to rate Usugami leads: its page on Google Play, or its repository on GitHub, to be starred. */
enum class RatePlace { GOOGLE_PLAY, GITHUB }

object RateRules {
    /** The package name of the Google Play Store app, which Android names as the installer of what it installed. */
    const val GOOGLE_PLAY = "com.android.vending"

    /**
     * Where a copy of Usugami asks to be rated. Google Play only has the one edition ([onGooglePlay]),
     * which GitHub, F-Droid and Obtainium have too, under the same app ID: only a copy of it that
     * Google Play installed ([installer], the package name of the app that did, null when Android names
     * none) has a page there to rate it on. Every other copy asks for a star on GitHub.
     */
    fun place(onGooglePlay: Boolean, installer: String?): RatePlace =
        if (onGooglePlay && installer == GOOGLE_PLAY) RatePlace.GOOGLE_PLAY else RatePlace.GITHUB
}

/** Whose result a screen shows, or was saved or shared: Images to PDF's (a scan's too), or a PDF tool's. */
enum class ResultKind { IMAGES_TO_PDF, PDF_TOOL }

/**
 * When Usugami asks to be rated, from the time it starts until Android stops it: once, after a
 * result was saved or shared (the share screen opened for it: Usugami doesn't ask Android which app,
 * if any, was then picked), and never before. Not safe for threads: its owner sees to that.
 */
class RateSession {
    private var asked = false

    /** A result was saved or shared and the question hasn't been asked: it is asked once the result screen is free. */
    var due = false
        private set

    /**
     * The result [of] was saved or shared, while the screen shows the result [showing] (null: no
     * result). A save can end after its result was left, over another screen or the other kind's
     * result: that one doesn't count, as the question is asked over the result it is for. [answered]
     * says the user answered for good at some earlier time (opened the page to rate or star, or
     * asked not to be asked again): then nothing is ever due.
     */
    fun resultUsed(of: ResultKind, showing: ResultKind?, answered: Boolean) {
        if (!asked && !answered && of == showing) due = true
    }

    /** The result was left before the question was asked: it waits for the next one saved or shared. */
    fun resultLeft() {
        due = false
    }

    /** The question shows: it isn't asked again while Usugami runs, whatever the answer. */
    fun asking() {
        asked = true
        due = false
    }
}
