package io.github.nath_goa.usugami

import android.content.Intent
import android.net.Uri
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import io.github.nath_goa.usugami.core.RateRules
import io.github.nath_goa.usugami.data.AppLanguages
import io.github.nath_goa.usugami.data.Edition
import io.github.nath_goa.usugami.data.RatePrompts
import io.github.nath_goa.usugami.data.files.RecentFiles
import io.github.nath_goa.usugami.ui.PdfToolsViewModel
import io.github.nath_goa.usugami.ui.settings.PLAY_APP_PAGE
import io.github.nath_goa.usugami.ui.settings.RATE_WAIT_MS
import io.github.nath_goa.usugami.ui.settings.SOURCE_CODE_URL
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Usugami's request to be rated: asked over a result once it was saved or its share screen opened,
 * never before, once each time Usugami runs, until its page was opened to rate or star it or "Don't
 * ask again" is chosen; with a star on GitHub for a copy Google Play didn't install, and on Google
 * Play for one it did.
 */
class RatePromptDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext
    private var activity: MainActivity? = null

    private fun waitUntil(what: String, condition: () -> Boolean) =
        pollUntil(what, 15_000, 100, false, condition = condition)

    @Before fun setUp() {
        if (AppLanguages.reset(app)) Thread.sleep(1_000)
        RecentFiles.of(app).run { clear(); runBlocking { awaitWrites() } }
        RatePrompts.reset(app)
        // Off for every other test (see UsugamiTestRunner).
        RatePrompts.enabled = true
    }

    @After fun tearDown() {
        activity?.let { onMain { it.finish() } }
        File(app.cacheDir, "output/test-picked").deleteRecursively()
        RatePrompts.enabled = false
        RatePrompts.reset(app)
    }

    private fun find(what: String, match: (AccessibilityNodeInfo) -> Boolean) =
        findNode(what, 15_000, match)

    private fun findBelow(what: String, match: (AccessibilityNodeInfo) -> Boolean) =
        scrollDownTo(match) { find(what, match) }

    private fun says(res: Int): (AccessibilityNodeInfo) -> Boolean = { it.says(app.getString(res)) }

    /** Opens Usugami and makes a PDF with Reorganize PDF; returns once its result screen shows. */
    private fun result(): PdfToolsViewModel {
        AppLanguages.skipChoice(app, null)
        val intent = Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val main = (instrumentation.startActivitySync(intent) as MainActivity).also { activity = it }
        click(findBelow("Reorganize PDF on Home") { it.text?.contains(app.getString(R.string.tool_reorganize)) == true })
        waitUntil("Home to slide away") { nodes().none { it.says(app.getString(R.string.settings)) } }
        val pdfVm = onMain { ViewModelProvider(main)[PdfToolsViewModel::class.java] }
        val picked = File(app.cacheDir, "output/test-picked/alpha.pdf").apply { parentFile!!.mkdirs() }
        instrumentation.context.assets.open("alpha.pdf").use { input -> picked.outputStream().use(input::copyTo) }
        onMain { pdfVm.addPdfs(listOf(FileProvider.getUriForFile(app, "${app.packageName}.files", picked)), replace = true) }
        waitUntil("the PDF to be added") { onMain { pdfVm.inputs.value.size } == 1 }
        click(find("page 2") { it.says(app.getString(R.string.pdf_page_number, 2)) && clickableAncestor(it) != null })
        click(find("page 2's right button") { it.says(app.getString(R.string.rotate_page_right, 2)) })
        click(find("the Save button") { it.refresh() && it.says(app.getString(R.string.pdf_edit_action)) && clickableAncestor(it)?.isEnabled == true })
        find("the result screen", says(R.string.result_heading_one))
        return pdfVm
    }

    /** Shares the result with its Share button; the share screen is caught, so Usugami stays in front. */
    private fun share() {
        // A second screen of another app opens only a second after the last (see ScreenOpener).
        Thread.sleep(1_100)
        intercept(Intent.ACTION_CHOOSER, timeoutMs = 15_000) { click(findBelow("the Share button", says(R.string.share))) }
    }

    /** Whether the question shows, in either wording. */
    private fun asked(): Boolean = nodes().any { it.says(app.getString(R.string.rate_later)) }

    /** The question doesn't come: long enough for it to have shown, were it on its way. */
    private fun assertNotAsked(why: String) {
        Thread.sleep(3 * RATE_WAIT_MS)
        assertFalse(why, asked())
        // The result screen still takes the screen reader's place. Its bar's title: share() may have
        // scrolled the heading off a short screen.
        assertTrue("The result screen still shows ($why)", nodes().any { it.says(app.getString(R.string.crop_done)) })
    }

    @Test fun aResultSharedIsAskedOverOnceARunUntilUsugamiIsStarred() {
        result()
        assertNotAsked("Not before the PDF is saved or shared")

        share()
        find("the question", says(R.string.rate_github_title))
        find("its words", says(R.string.rate_github_body))
        find("Don't ask again", says(R.string.rate_never))
        // Not now: nothing is remembered, and Usugami doesn't ask again while it runs.
        click(find("Not now", says(R.string.rate_later)))
        waitUntil("the question to go") { !asked() }
        assertFalse(RatePrompts.isAnswered(app))
        share()
        assertNotAsked("Asked once while Usugami runs")

        // The next time it runs, it asks again. The star opens Usugami's page on GitHub, and is remembered.
        RatePrompts.restarted()
        share()
        val star = find("Star on GitHub", says(R.string.rate_github_button))
        Thread.sleep(1_100)
        val page = intercept(Intent.ACTION_VIEW, timeoutMs = 15_000) { click(star) }
        assertEquals(SOURCE_CODE_URL, page.dataString)
        waitUntil("the star to be remembered") { RatePrompts.isAnswered(app) }
        waitUntil("the question to go") { !asked() }

        RatePrompts.restarted()
        share()
        assertNotAsked("Never again once starred")
    }

    @Test fun aResultSavedIsAskedOverAndDontAskAgainIsRemembered() {
        val pdfVm = result()
        val target = File(app.cacheDir, "output/test-picked/saved.pdf").apply { writeText("") }
        onMain { pdfVm.saveTo(Uri.fromFile(target)) }
        waitUntil("the PDF to be saved") { onMain { pdfVm.saved.value } }
        find("the question", says(R.string.rate_github_title))

        // No page opens: only the answer is remembered.
        val monitor = Intercept(Intent.ACTION_VIEW)
        instrumentation.addMonitor(monitor)
        try {
            click(find("Don't ask again", says(R.string.rate_never)))
            waitUntil("the answer to be remembered") { RatePrompts.isAnswered(app) }
            waitUntil("the question to go") { !asked() }
            assertEquals(null, monitor.intent)
        } finally {
            instrumentation.removeMonitor(monitor)
        }

        RatePrompts.restarted()
        share()
        assertNotAsked("Never again after Don't ask again")
    }

    @Test fun onlyTheEditionOnGooglePlayInstalledByItIsRatedThere() {
        RatePrompts.installerOf = { RateRules.GOOGLE_PLAY }
        result()
        share()
        if (Edition.current == Edition.OCR) {
            find("the question", says(R.string.rate_play_title))
            find("its words", says(R.string.rate_play_body))
            val rate = find("Rate on Google Play", says(R.string.rate_play_button))
            Thread.sleep(1_100)
            // The Play Store app, on the page of the copy installed.
            val page = intercept(Intent.ACTION_VIEW, timeoutMs = 15_000) { click(rate) }
            assertEquals(PLAY_APP_PAGE + app.packageName, page.dataString)
            assertEquals(RateRules.GOOGLE_PLAY, page.`package`)
        } else {
            // Google Play doesn't have this edition: a star, whatever installed it.
            find("the question", says(R.string.rate_github_title))
            val star = find("Star on GitHub", says(R.string.rate_github_button))
            Thread.sleep(1_100)
            val page = intercept(Intent.ACTION_VIEW, timeoutMs = 15_000) { click(star) }
            assertEquals(SOURCE_CODE_URL, page.dataString)
        }
        waitUntil("the answer to be remembered") { RatePrompts.isAnswered(app) }
    }
}
