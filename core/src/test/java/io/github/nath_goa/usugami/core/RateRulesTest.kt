package io.github.nath_goa.usugami.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RateRulesTest {
    /** A PDF tool's result is saved or shared while its own screen shows. */
    private fun RateSession.used(answered: Boolean) = resultUsed(ResultKind.PDF_TOOL, showing = ResultKind.PDF_TOOL, answered = answered)

    @Test
    fun onlyTheEditionOnGooglePlayInstalledByGooglePlayIsRatedThere() {
        assertEquals(RatePlace.GOOGLE_PLAY, RateRules.place(onGooglePlay = true, installer = "com.android.vending"))
        // The same edition from GitHub, F-Droid or Obtainium, or installed by hand or with adb.
        for (installer in listOf(null, "", "org.fdroid.fdroid", "dev.imranr.obtainium", "com.google.android.packageinstaller", "com.android.shell", "COM.ANDROID.VENDING")) {
            assertEquals("$installer", RatePlace.GITHUB, RateRules.place(onGooglePlay = true, installer = installer))
        }
        // The editions Google Play doesn't have, whatever installed them.
        for (installer in listOf(null, "com.android.vending", "org.fdroid.fdroid")) {
            assertEquals("$installer", RatePlace.GITHUB, RateRules.place(onGooglePlay = false, installer = installer))
        }
    }

    @Test
    fun theQuestionIsDueOnceAResultWasSavedOrShared() {
        val session = RateSession()
        assertFalse("Nothing made yet", session.due)
        session.used(answered = false)
        assertTrue(session.due)
        // Saved and then shared: still the one question.
        session.used(answered = false)
        assertTrue(session.due)
    }

    @Test
    fun aResultLeftBeforeTheQuestionWaitsForTheNextOneSavedOrShared() {
        val session = RateSession()
        session.used(answered = false)
        session.resultLeft()
        assertFalse("Not over the next result before it is saved", session.due)
        session.used(answered = false)
        assertTrue(session.due)
    }

    @Test
    fun aSaveThatEndsAfterItsResultWasLeftIsDroppedToo() {
        val session = RateSession()
        // Left while it was being saved; the save ends on another screen, which drops it again.
        session.resultLeft()
        session.used(answered = false)
        session.resultLeft()
        assertFalse(session.due)
        // The next result isn't asked over before it is saved or shared itself.
        session.used(answered = false)
        assertTrue(session.due)
    }

    @Test
    fun aSaveThatEndsOverAnotherScreenDoesntCount() {
        val session = RateSession()
        // Over a screen that is no result, and over the other kind's result, which wasn't saved or shared.
        session.resultUsed(ResultKind.PDF_TOOL, showing = null, answered = false)
        assertFalse(session.due)
        session.resultUsed(ResultKind.PDF_TOOL, showing = ResultKind.IMAGES_TO_PDF, answered = false)
        assertFalse(session.due)
        session.resultUsed(ResultKind.IMAGES_TO_PDF, showing = ResultKind.PDF_TOOL, answered = false)
        assertFalse(session.due)
        session.resultUsed(ResultKind.IMAGES_TO_PDF, showing = ResultKind.IMAGES_TO_PDF, answered = false)
        assertTrue(session.due)
    }

    @Test
    fun theQuestionIsAskedOnceWhileUsugamiRuns() {
        val session = RateSession()
        session.used(answered = false)
        session.asking()
        assertFalse(session.due)
        // More results saved, shared or left: not again.
        session.used(answered = false)
        assertFalse(session.due)
        session.resultLeft()
        session.used(answered = false)
        assertFalse(session.due)
        // It can show before anything is due (restored with the screen after Android stopped Usugami).
        val restored = RateSession()
        restored.asking()
        restored.used(answered = false)
        assertFalse(restored.due)
    }

    @Test
    fun anAnswerForGoodMeansItIsNeverDue() {
        val session = RateSession()
        session.used(answered = true)
        assertFalse(session.due)
        session.used(answered = true)
        assertFalse(session.due)
    }
}
