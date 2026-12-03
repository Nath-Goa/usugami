package io.github.nath_goa.usugami.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.VisibleForTesting
import androidx.core.content.edit
import io.github.nath_goa.usugami.core.RatePlace
import io.github.nath_goa.usugami.core.RateRules
import io.github.nath_goa.usugami.core.RateSession
import io.github.nath_goa.usugami.core.ResultKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Usugami's request to be rated: on Google Play for a copy Google Play installed, with a star on
 * GitHub for every other. It is asked once each time Usugami runs (from its start until Android
 * stops it), after the first result saved or shared (its share screen opened: Usugami doesn't ask
 * Android which app, if any, was then picked), until the user opens the page to rate or star it or
 * asks not to be asked again, which is remembered. The question is Usugami's own dialog and the page
 * a link handed to another app: no library of Google's is used, and nothing is sent anywhere.
 */
object RatePrompts {
    private const val PREFS = "rate"
    private const val KEY_ANSWERED = "answered"

    /**
     * Whether Usugami asks at all. The device tests turn it off, so the question never covers the
     * screens they read; the test of the question itself turns it on.
     */
    @Volatile
    @VisibleForTesting
    internal var enabled = true

    /**
     * Gives the package name of the app that installed Usugami: Android's answer, unless a device
     * test puts its own in its place (a copy installed for a test was never installed by Google Play).
     */
    @Volatile
    @VisibleForTesting
    internal var installerOf: (Context) -> String? = ::installer

    // The question's turn while Usugami runs: one for the whole app, as both view models' results count.
    private var session = RateSession()

    // The result the screen shows, as the screen says (see resultShows); null on every other screen.
    private var showing: ResultKind? = null
    private val _due = MutableStateFlow(false)

    /** A result was saved or shared and the question waits to be asked, once the result screen is free. */
    val due: StateFlow<Boolean> = _due.asStateFlow()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Whether the user opened the page to rate or star Usugami, or asked not to be asked again: it never asks then. */
    fun isAnswered(context: Context): Boolean = prefs(context).getBoolean(KEY_ANSWERED, false)

    /** The user opened the page to rate or star Usugami, or asked not to be asked again. */
    fun answered(context: Context) = prefs(context).edit { putBoolean(KEY_ANSWERED, true) }

    /**
     * The screen now shows the result [of]; null for every other screen. A save goes on when its
     * result is left: one that ends over another screen, or over the other kind's result, isn't
     * counted (see [resultUsed]).
     */
    @Synchronized
    fun resultShows(of: ResultKind?) {
        showing = of
    }

    /**
     * The result [of] was saved, or the share screen opened for it: the moment after which Usugami
     * asks, when that result is the one the screen shows.
     */
    @Synchronized
    fun resultUsed(context: Context, of: ResultKind) {
        if (!enabled) return
        session.resultUsed(of, showing, isAnswered(context))
        _due.value = session.due
    }

    /** The result was left before the question was asked: it waits for the next one saved or shared. */
    @Synchronized
    fun resultLeft() {
        session.resultLeft()
        _due.value = session.due
    }

    /** The question shows: it isn't asked again while Usugami runs. */
    @Synchronized
    fun asking() {
        session.asking()
        _due.value = session.due
    }

    /** Where this copy of Usugami asks to be rated (see [RateRules.place]). */
    fun place(context: Context): RatePlace = RateRules.place(onGooglePlay = Edition.current == Edition.OCR, installer = installerOf(context))

    /** The app Android says installed Usugami; null when it names none (an APK installed by hand, say). */
    private fun installer(context: Context): String? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getInstallerPackageName(context.packageName)
        }
    } catch (_: PackageManager.NameNotFoundException) {
        null
    } catch (_: IllegalArgumentException) {
        // What the older call throws for a package it doesn't know.
        null
    }

    /**
     * For tests: as if Usugami had just been started, having asked nothing yet. The answer is kept,
     * and so is the result the screen shows.
     */
    @Synchronized
    @VisibleForTesting
    internal fun restarted() {
        session = RateSession()
        _due.value = false
    }

    /**
     * For tests: forgets the answer too, as on a fresh install just started, and asks Android for the
     * installer again.
     */
    @VisibleForTesting
    internal fun reset(context: Context) {
        prefs(context).edit(commit = true) { clear() }
        restarted()
        installerOf = ::installer
    }
}
