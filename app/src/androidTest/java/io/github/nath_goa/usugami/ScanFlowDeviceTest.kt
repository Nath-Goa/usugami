package io.github.nath_goa.usugami

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import androidx.core.content.IntentCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.lifecycle.ViewModelProvider
import io.github.nath_goa.usugami.core.ShortcutTarget
import io.github.nath_goa.usugami.core.image.Compression
import io.github.nath_goa.usugami.core.image.CropQuad
import io.github.nath_goa.usugami.core.image.LookAdjustments
import io.github.nath_goa.usugami.core.image.PageLook
import io.github.nath_goa.usugami.data.AppLanguages
import io.github.nath_goa.usugami.data.AppShortcuts
import io.github.nath_goa.usugami.data.files.RecentFiles
import io.github.nath_goa.usugami.data.image.ImageItem
import io.github.nath_goa.usugami.ui.CropSession
import io.github.nath_goa.usugami.ui.MainViewModel
import io.github.nath_goa.usugami.ui.ScanStage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * A scan through its real screens, read and driven through the accessibility tree a screen reader
 * uses, with the camera app stood in for: its photos taken first, then each cropped in turn, then its
 * pages' filters, and Save. Back at each stage, Discard photo, the camera closed without a photo, Take
 * another after cropping, a scan from the pages screen, the pages screen kept out of reach meanwhile,
 * each stage kept when the phone is turned and when Android stops Usugami, what a screen reader
 * hears and does on its screens, and Start over on a scan's PDF, after which the images picked on the
 * empty pages screen are a scan again, while Images to PDF opened on its own adds them as they are.
 */
class ScanFlowDeviceTest : ScanFilterSteps() {
    private var activity: MainActivity? = null

    @Before fun setUp() {
        // The screens are in the phone's language, as [app]'s strings are.
        if (AppLanguages.reset(app)) Thread.sleep(1_000)
        RecentFiles.of(app).run { clear(); runBlocking { awaitWrites() } }
    }

    @After fun tearDown() {
        activity?.let { shown ->
            val vm = vm()
            onMain { vm.clearAll() }
            runBlocking { vm.awaitFileWork() }
            onMain { shown.finish() }
        }
        File(app.cacheDir, "test-photos").deleteRecursively()
    }

    private fun screenDump() = ". On screen: ${texts()}"

    override fun waitUntil(what: String, condition: () -> Boolean) =
        pollUntil(what, 10_000, 100, false, ::screenDump, condition)

    /** Starts Usugami on Home, the language already chosen. */
    private fun launch(): MainViewModel {
        AppLanguages.skipChoice(app)
        val intent = Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        activity = instrumentation.startActivitySync(intent) as MainActivity
        return vm()
    }

    /** The view model of the activity showing. */
    private fun vm(): MainViewModel = onMain { ViewModelProvider(activity!!)[MainViewModel::class.java] }

    /** The phone turned: the activity is recreated, its view models kept. */
    private fun turned() {
        val old = activity!!
        onMain { old.recreate() }
        activity = awaitRecreation(old, ::screenDump)
    }

    /**
     * Android stops Usugami, away behind the camera app, say, and starts it again: the activity is
     * recreated from the state it saved, with view models made anew from it, as after its process ended.
     */
    private fun stopped() {
        val old = activity!!
        onMain {
            old.viewModelStore.clear()
            old.recreate()
        }
        activity = awaitRecreation(old, ::screenDump)
    }

    private fun texts() = nodes().mapNotNull { it.text?.toString() }

    override fun find(what: String, match: (AccessibilityNodeInfo) -> Boolean) =
        findNode(what, 10_000, match, ::screenDump)

    private fun says(label: Int, vararg args: Any) = app.getString(label, *args).let { text -> nodes().any { it.says(text) } }

    /** The button labelled [label] (with [args]). */
    private fun button(label: Int, vararg args: Any) = app.getString(label, *args).let { text ->
        find("the \"$text\" button") { it.says(text) && clickableAncestor(it) != null }
    }

    /**
     * Stands in for the camera app: "takes" a page on a table into the file Usugami gives it, each
     * time, at once, or with [closed], is closed without taking one; counts the times it was opened.
     */
    private inner class Camera(private val closed: Boolean = false) : Instrumentation.ActivityMonitor() {
        private val photo: Bitmap = PagePhotos.photo()
        @Volatile var opened = 0

        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
            if (intent.action != MediaStore.ACTION_IMAGE_CAPTURE) return null
            opened++
            if (closed) return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            val output = IntentCompat.getParcelableExtra(intent, MediaStore.EXTRA_OUTPUT, Uri::class.java)!!
            app.contentResolver.openOutputStream(output)!!.use { photo.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            return Instrumentation.ActivityResult(Activity.RESULT_OK, null)
        }
    }

    private fun <T> withCamera(camera: Camera = Camera(), block: (Camera) -> T): T {
        instrumentation.addMonitor(camera)
        try {
            return block(camera)
        } finally {
            instrumentation.removeMonitor(camera)
        }
    }

    /** A scan's photos taken from the button [first] (Home's or the editor's Take photo), then with Take another, [count] in all. */
    private fun takePhotos(count: Int, first: () -> Unit = { click(button(R.string.add_from_camera)) }) = withCamera { camera ->
        first()
        scanPhotos(1)
        for (taken in 2..count) {
            press(R.string.crop_take_another)
            scanPhotos(taken)
        }
        assertEquals(count, camera.opened)
    }

    /**
     * Waits for a scan's Photos screen to show [count] photos, each with its Remove button, none still
     * being added. Its hint tells it from the editor, whose pages have Remove buttons too.
     */
    private fun scanPhotos(count: Int) = waitUntil("the scan's photos, $count of them") {
        says(R.string.scan_photos_hint) && !says(R.string.scan_adding_photo) && says(R.string.remove_page, count) && !says(R.string.remove_page, count + 1)
    }

    private fun scanImage(place: Int, total: Int) = awaitCropSession(place, total, ::vm)

    /** Next on each of a scan's [total] images, from its image [from] on: its Filters screen then shows. */
    private fun nextOnEach(total: Int, from: Int = 1) {
        for (place in from..total) {
            scanImage(place, total)
            press(R.string.crop_next)
        }
        scanFilters()
    }

    /**
     * The look [label], like a radio button, scrolled to as a screen reader would: along the looks' own
     * row (the row of the scan's pages above it may scroll too), towards the look, before those shown or after.
     */
    override fun look(label: Int): AccessibilityNodeInfo {
        val name = app.getString(label)
        val names = LOOK_IDS.map(app::getString)
        val (left, right) = AccessibilityAction.ACTION_SCROLL_LEFT to AccessibilityAction.ACTION_SCROLL_RIGHT
        // Only a look still on the screen: the accessibility cache may keep one the row has scrolled away.
        fun AccessibilityNodeInfo.shows(look: String) = says(look) && refresh()
        fun choice() = nodes().firstOrNull { it.shows(name) }?.let { node -> ancestor(node) { it.isCheckable } }
        repeat(8) {
            choice()?.let { return it }
            val row = nodes().firstOrNull { (left in it.actionList || right in it.actionList) && it.holds { look -> names.any { name -> look.says(name) } } }
            val firstShown = names.indexOfFirst { shown -> row?.holds { it.shows(shown) } == true }
            row?.performAction((if (names.indexOf(name) < firstShown) left else right).id)
            Thread.sleep(300)
        }
        var found: AccessibilityNodeInfo? = null
        waitUntil("the \"$name\" look") {
            found = choice()
            found != null
        }
        return found!!
    }

    /** The corner [name] moved [steps] steps left with a screen reader's action. */
    private fun moveLeft(name: Int, steps: Int) {
        val left = app.getString(R.string.edit_move_left)
        repeat(steps) {
            val corner = find("the corner") { it.says(app.getString(name)) && it.action(left) != null }
            assertTrue(corner.performAction(corner.action(left)!!.id))
        }
    }

    /** Where the top-left corner is on the image after [session]'s page found was moved [steps] steps left: each 0.4% of the photo's long side. */
    private fun movedLeft(session: CropSession, steps: Int): Float =
        session.found[CropQuad.TOP_LEFT].x - steps * 0.004f * PagePhotos.PHOTO_HEIGHT / PagePhotos.PHOTO_WIDTH

    /** The editor, once it shows. */
    private fun editor() = find("the editor") { it.says(app.getString(R.string.convert)) }

    /** Home, once it shows, and no empty editor with it. */
    private fun home() {
        waitUntil("Home") { says(R.string.scan_title) }
        assertFalse("The empty editor shows", says(R.string.empty_title))
    }

    /** The editor's pages, once each is made: their ids, crops and looks. */
    private fun pagesMade(count: Int): List<ImageItem> {
        val vm = vm()
        waitUntil("the $count pages to be made") {
            onMain { vm.cropping.value.isEmpty() && vm.pendingImports.value == 0 && vm.items.value.size == count && vm.scan.value == null }
        }
        return onMain { vm.items.value }
    }

    /** The launcher shortcut to [target], used while Usugami shows. */
    private fun shortcut(target: ShortcutTarget) = onMain { activity!!.startActivity(AppShortcuts.intent(activity!!, target)) }

    /** [count] made-up images of a page on a table, as a picker gives them, in files named after [name]. */
    private fun images(name: String, count: Int): List<Uri> =
        (1..count).map { Uri.fromFile(PagePhotos.jpeg(PagePhotos.photo(), File(app.cacheDir, "test-photos/$name$it.jpg"))) }

    /** Picks the images at [uris] with the button [label] (Home's Upload images, or the pages screen's Photos), the picker stood in for. */
    private fun pick(label: Int, uris: List<Uri>) = pickScan(uris) { press(label) }

    /** The pages screen's pages made into a PDF, whose result screen then shows. */
    private fun pdfMade(vm: MainViewModel) {
        onMain { vm.convert(merge = true, fileName = "Scan", compression = Compression.RECOMMENDED) }
        find("the result screen") { it.says(app.getString(R.string.result_heading_one)) }
    }

    /**
     * Start over on the result screen, whose PDF isn't saved, so it asks first: the button is scrolled
     * down to as a screen reader would (Compose leaves what is off the screen out of the tree). The
     * empty pages screen then shows.
     */
    private fun startOver() {
        val down = AccessibilityAction.ACTION_SCROLL_DOWN
        var scrolls = 0
        while (!says(R.string.start_over) && scrolls++ < 10) {
            nodes().firstOrNull { down in it.actionList }?.performAction(down.id)
            Thread.sleep(500)
        }
        press(R.string.start_over)
        find("the question") { it.says(app.getString(R.string.start_over_title)) }
        press(R.string.start_over)
        waitUntil("the empty pages screen") { says(R.string.empty_title) }
    }

    /**
     * Scan document from Home: three photos, Take photo then Take another, in the order taken; Done
     * crops each in that order, Next on each; the Filters screen gives the second page a look of its
     * own, then Same filter for all pages gives every page the next look; Save shows the three pages
     * in the editor, in order, each in its look.
     */
    @Test fun aScanGoesFromItsPhotosThroughEachCropToItsFiltersAndSave() {
        val vm = launch()
        takePhotos(3)
        val photos = onMain { vm.scan.value!!.pages }
        press(R.string.crop_done)
        for (place in 1..3) {
            assertEquals(photos[place - 1], scanImage(place, 3).itemId)
            press(R.string.crop_next)
        }
        scanFilters()
        fun looks() = onMain { vm.items.value.map { it.look } }
        waitUntil("page 1 to be shown") { scanPage(1).chosen }
        showPage(2)
        chooseLook(R.string.look_grayscale)
        waitUntil("the second page alone in grayscale") { looks() == listOf(PageLook.ENHANCED, PageLook.GRAYSCALE, PageLook.ENHANCED) }
        click(sameFilterSwitch())
        waitUntil("every page in grayscale") { looks() == List(3) { PageLook.GRAYSCALE } }
        chooseLook(R.string.look_black_white)
        waitUntil("every page in black and white") { looks() == List(3) { PageLook.BLACK_WHITE } }

        press(R.string.save)
        editor()
        val pages = pagesMade(3)
        assertEquals(photos, pages.map { it.id })
        assertTrue("$pages", pages.all { it.original != null })
        // Each page shows in its look, as a screen reader hears it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val name = app.getString(R.string.look_black_white)
            waitUntil("the pages to say their look") { nodes().count { it.stateDescription?.toString() == name } == 3 }
        }
    }

    /** Back on the scan's photos asks first: Keep stays with them, Discard drops them, and a scan from Home goes back Home. */
    @Test fun backOnThePhotosAsksFirstAndDiscardGoesHome() {
        val vm = launch()
        takePhotos(2)
        backKey()
        find("the question") { it.says(app.getString(R.string.scan_discard_title)) }
        click(button(R.string.keep))
        scanPhotos(2)
        assertEquals(ScanStage.PHOTOS to 2, onMain { vm.scan.value!!.run { stage to pages.size } })
        // The bar's arrow asks too.
        click(button(R.string.back))
        click(button(R.string.discard))
        home()
        assertNull(onMain { vm.scan.value })
        assertTrue(onMain { vm.items.value.isEmpty() })
        runBlocking { vm.awaitFileWork() }
        assertTrue("The camera's files are gone", File(app.cacheDir, "camera").list().isNullOrEmpty())
    }

    /**
     * Back on the crop screen goes to the image before, with the corners it was given with Next, and
     * from the first image to the scan's photos, all of them kept.
     */
    @Test fun backOnTheCropScreenGoesToTheImageBeforeAndFromTheFirstToThePhotos() {
        val vm = launch()
        takePhotos(2)
        press(R.string.crop_done)
        val first = scanImage(1, 2)
        moveLeft(R.string.crop_corner_top_left, 5)
        press(R.string.crop_next)
        scanImage(2, 2)
        backKey()
        val again = scanImage(1, 2)
        assertEquals(first.itemId, again.itemId)
        assertEquals(movedLeft(first, 5), again.start[CropQuad.TOP_LEFT].x, 1e-3f)
        // The bar's arrow, on the first image: its photos, both kept.
        click(button(R.string.back))
        scanPhotos(2)
        assertEquals(ScanStage.PHOTOS to 2, onMain { vm.scan.value!!.run { stage to pages.size } })
        assertNull(onMain { vm.crop.value })
    }

    /** Back on the scan's Filters goes to its last image on the crop screen; Next from there comes back to the looks chosen. */
    @Test fun backOnTheFiltersGoesToTheLastImage() {
        val vm = launch()
        takePhotos(2)
        press(R.string.crop_done)
        nextOnEach(2)
        showPage(2)
        chooseLook(R.string.look_grayscale)
        backKey()
        assertEquals(onMain { vm.scan.value!!.pages[1] }, scanImage(2, 2).itemId)
        press(R.string.crop_next)
        scanFilters()
        waitUntil("page 2, still shown") { scanPage(2).chosen }
        waitUntil("grayscale, still its look") { look(R.string.look_grayscale).chosen }
        assertEquals(listOf(PageLook.ENHANCED, PageLook.GRAYSCALE), onMain { vm.items.value.map { it.look } })
    }

    /**
     * A photo taken after going back from the Filters to the photos starts on Enhanced, as the scan's
     * other pages did when they first reached the Filters, whose own looks are kept.
     */
    @Test fun aPhotoTakenAfterGoingBackFromTheFiltersStartsOnEnhancedLikeTheOthers() {
        val vm = launch()
        takePhotos(1)
        press(R.string.crop_done)
        nextOnEach(1)
        chooseLook(R.string.look_grayscale)
        backKey()
        scanImage(1, 1)
        backKey()
        scanPhotos(1)
        withCamera {
            press(R.string.crop_take_another)
            scanPhotos(2)
        }
        press(R.string.crop_done)
        nextOnEach(2)
        showPage(2)
        waitUntil("Enhanced, the new page's look") { look(R.string.look_enhanced).chosen }
        assertEquals(listOf(PageLook.GRAYSCALE, PageLook.ENHANCED), onMain { vm.items.value.map { it.look } })
    }

    /**
     * Discard photo on the crop screen takes the photo shown out of the scan, and the next shows; on a
     * scan's only photo, the scan is over, and a scan from Home goes back Home.
     */
    @Test fun discardPhotoTakesThePhotoShownOutOfTheScan() {
        val vm = launch()
        takePhotos(2)
        val photos = onMain { vm.scan.value!!.pages }
        press(R.string.crop_done)
        scanImage(1, 2)
        press(R.string.crop_discard)
        assertEquals(photos[1], scanImage(1, 1).itemId)
        assertEquals(listOf(photos[1]), onMain { vm.items.value.map { it.id } })
        press(R.string.crop_discard)
        home()
        assertNull(onMain { vm.scan.value })
        assertTrue(onMain { vm.items.value.isEmpty() })
    }

    /** The camera closed without a photo after Take another: the scan's photos stay as they were, and Done goes on. */
    @Test fun aCameraClosedWithoutAPhotoLeavesThePhotosAsTheyWere() {
        val vm = launch()
        takePhotos(2)
        val photos = onMain { vm.scan.value!!.pages }
        withCamera(Camera(closed = true)) { camera ->
            press(R.string.crop_take_another)
            waitUntil("the camera to open") { camera.opened == 1 }
        }
        waitUntil("the camera's answer to be taken in") { onMain { !vm.cameraOpen.value } }
        scanPhotos(2)
        assertEquals(ScanStage.PHOTOS to photos, onMain { vm.scan.value!!.run { stage to pages } })
        press(R.string.crop_done)
        scanImage(1, 2)
    }

    /**
     * Take another after going back from cropping to the photos: the new photo comes after them, and
     * Done crops all of them again in order, each starting where it was left.
     */
    @Test fun takeAnotherAfterComingBackFromCroppingAddsAPhotoAfterTheOthers() {
        val vm = launch()
        takePhotos(2)
        val photos = onMain { vm.scan.value!!.pages }
        press(R.string.crop_done)
        val first = scanImage(1, 2)
        moveLeft(R.string.crop_corner_top_left, 3)
        press(R.string.crop_next)
        scanImage(2, 2)
        backKey()
        scanImage(1, 2)
        backKey()
        scanPhotos(2)
        withCamera { camera ->
            press(R.string.crop_take_another)
            scanPhotos(3)
            assertEquals(1, camera.opened)
        }
        val all = onMain { vm.scan.value!!.pages }
        assertEquals(photos, all.take(2))
        press(R.string.crop_done)
        assertEquals(movedLeft(first, 3), scanImage(1, 3).start[CropQuad.TOP_LEFT].x, 1e-3f)
        press(R.string.crop_next)
        nextOnEach(3, from = 2)
        press(R.string.save)
        editor()
        assertEquals(all, pagesMade(3).map { it.id })
    }

    /**
     * The pages screen's own Take photo: the scan's pages come after the pages already there, and its
     * Same filter for all pages reaches only its own pages, the older ones keeping their looks.
     */
    @Test fun aScanFromThePagesScreenAddsItsPagesAfterTheOthersAndGivesThemAloneItsLooks() {
        val vm = launch()
        val older = (1..2).map { Uri.fromFile(PagePhotos.jpeg(PagePhotos.photo(), File(app.cacheDir, "test-photos/older$it.jpg"))) }
        onMain { vm.addImages(older) }
        editor()
        waitUntil("the pages to be added") { onMain { vm.items.value.size == 2 && vm.pendingImports.value == 0 } }
        val olderIds = onMain { vm.items.value.map { it.id } }
        takePhotos(2) {
            click(button(R.string.add_images))
            click(button(R.string.add_from_camera))
        }
        val photos = onMain { vm.scan.value!!.pages }
        press(R.string.crop_done)
        nextOnEach(2)
        // Its own two pages, not those before.
        scanPage(2)
        assertFalse(says(R.string.pdf_page_number, 3))
        click(sameFilterSwitch())
        chooseLook(R.string.look_grayscale)
        waitUntil("the scan's pages in grayscale") { onMain { vm.items.value.filter { it.id in photos }.all { it.look == PageLook.GRAYSCALE } } }
        press(R.string.save)
        editor()
        val pages = pagesMade(4)
        assertEquals(olderIds + photos, pages.map { it.id })
        assertEquals(listOf(PageLook.ORIGINAL, PageLook.ORIGINAL, PageLook.GRAYSCALE, PageLook.GRAYSCALE), pages.map { it.look })
    }

    /**
     * Start over on the PDF of a scan from Home leaves the pages screen empty, and a scan's still: the
     * images picked there with Photos are cropped one after another and given their filters, as those
     * picked with Home's Upload images were, rather than added as they are. With pages there again,
     * the images picked join them as they are.
     */
    @Test fun afterStartOverOnAScansPdfTheImagesPickedAreAScanAgain() {
        val vm = launch()
        pick(R.string.scan_upload, images("first", 2))
        nextOnEach(2)
        press(R.string.save)
        editor()
        val first = pagesMade(2)
        pdfMade(vm)
        startOver()
        assertTrue(onMain { vm.items.value.isEmpty() })

        pick(R.string.add_from_photos, images("second", 2))
        nextOnEach(2)
        press(R.string.save)
        editor()
        val scanned = pagesMade(2)
        assertTrue("$scanned", scanned.none { page -> first.any { it.id == page.id } })
        assertTrue("$scanned", scanned.all { it.original != null && it.look == PageLook.ENHANCED })

        click(button(R.string.add_images))
        pick(R.string.add_from_photos, images("third", 1))
        val pages = pagesMade(3)
        assertEquals(scanned.map { it.id }, pages.take(2).map { it.id })
        assertNull("${pages[2]}", pages[2].original)
        assertEquals(PageLook.ORIGINAL, pages[2].look)
    }

    /**
     * Images to PDF opened on its own adds the images picked as they are, also once a scan from Home
     * was left for Home, and after Start over on its PDF too.
     */
    @Test fun imagesToPdfAddsTheImagesPickedAsTheyAreAlsoAfterAScanWasLeftForHome() {
        val vm = launch()
        pick(R.string.scan_upload, images("scanned", 1))
        nextOnEach(1)
        press(R.string.save)
        editor()
        pagesMade(1)
        backKey()
        click(button(R.string.discard))
        home()

        shortcut(ShortcutTarget.IMAGES)
        waitUntil("the empty pages screen") { says(R.string.empty_title) }
        pick(R.string.add_from_photos, images("plain", 2))
        editor()
        val pages = pagesMade(2)
        assertTrue("$pages", pages.all { it.original == null && it.look == PageLook.ORIGINAL })
        pdfMade(vm)
        startOver()

        pick(R.string.add_from_photos, images("again", 1))
        editor()
        val again = pagesMade(1)
        assertTrue("$again", again.all { it.original == null && it.look == PageLook.ORIGINAL })
    }

    /**
     * While a scan goes on, at each of its stages, the pages screen (and its Convert) can't be reached:
     * the Images to PDF shortcut, used from a tool opened over the scan, shows the scan again, and so
     * does the Scan shortcut, which starts no other scan. Only Save shows the pages screen.
     */
    @Test fun aScanUnderWayKeepsThePagesScreenOutOfReachAndTheScanShortcutBringsItBack() {
        val vm = launch()
        withCamera { camera ->
            click(button(R.string.add_from_camera))
            scanPhotos(1)
            /** Merge PDF opened over the scan with its shortcut, then the shortcut to [target], back to the scan's [stage]. */
            fun leftAndBack(stage: () -> Unit) {
                for (target in listOf(ShortcutTarget.SCAN, ShortcutTarget.IMAGES)) {
                    shortcut(ShortcutTarget.MERGE)
                    find("Merge PDF") { it.says(app.getString(R.string.tool_merge)) }
                    shortcut(target)
                    stage()
                    assertFalse("The pages screen shows", says(R.string.convert))
                    assertTrue(onMain { vm.scanUnderWay() })
                }
            }
            leftAndBack { scanPhotos(1) }
            press(R.string.crop_done)
            leftAndBack { scanImage(1, 1) }
            press(R.string.crop_next)
            leftAndBack { scanFilters() }
            assertEquals("Only the scan's own photo was taken", 1, camera.opened)
        }
        press(R.string.save)
        editor()
        assertEquals(1, pagesMade(1).size)
    }

    /**
     * The phone turned at each stage keeps it: the photos (and the question whether to discard them,
     * while it shows), the image on the crop screen with the corner moved on it, and on the Filters
     * the page shown and the switch.
     */
    @Test fun eachStageIsKeptWhenThePhoneIsTurned() {
        launch()
        takePhotos(2)
        backKey()
        find("the question") { it.says(app.getString(R.string.scan_discard_title)) }
        turned()
        find("the question, still") { it.says(app.getString(R.string.scan_discard_title)) }
        click(button(R.string.keep))
        scanPhotos(2)
        turned()
        scanPhotos(2)

        press(R.string.crop_done)
        scanImage(1, 2)
        press(R.string.crop_next)
        val second = scanImage(2, 2)
        moveLeft(R.string.crop_corner_top_left, 4)
        turned()
        assertEquals(second.itemId, scanImage(2, 2).itemId)
        press(R.string.crop_next)

        scanFilters()
        showPage(2)
        click(sameFilterSwitch())
        waitUntil("the switch to be on") { sameFilterSwitch().chosen }
        turned()
        scanFilters()
        waitUntil("page 2, still shown") { scanPage(2).chosen && !scanPage(1).chosen }
        assertTrue(sameFilterSwitch().chosen)
        press(R.string.save)
        editor()
        assertEquals(movedLeft(second, 4), pagesMade(2)[1].original!!.corners[CropQuad.TOP_LEFT].x, 1e-3f)
    }

    /**
     * Android stopping Usugami at each stage loses nothing: the photos, the image on the crop screen
     * with the corner moved on it, and on the Filters the page shown, the switch and the looks.
     */
    @Test fun eachStageIsKeptWhenAndroidStopsUsugami() {
        launch()
        takePhotos(2)
        val photos = vm().let { vm -> onMain { vm.scan.value!!.pages } }
        stopped()
        scanPhotos(2)
        val restarted = vm()
        assertEquals(ScanStage.PHOTOS to photos, onMain { restarted.scan.value!!.run { stage to pages } })

        press(R.string.crop_done)
        scanImage(1, 2)
        press(R.string.crop_next)
        val second = scanImage(2, 2)
        moveLeft(R.string.crop_corner_top_left, 4)
        stopped()
        assertEquals(second.itemId, scanImage(2, 2).itemId)
        press(R.string.crop_next)

        scanFilters()
        showPage(2)
        click(sameFilterSwitch())
        chooseLook(R.string.look_grayscale)
        stopped()
        scanFilters()
        waitUntil("page 2, still shown") { scanPage(2).chosen && !scanPage(1).chosen }
        assertTrue(sameFilterSwitch().chosen)
        waitUntil("grayscale, still chosen") { look(R.string.look_grayscale).chosen }
        press(R.string.save)
        editor()
        val pages = pagesMade(2)
        assertEquals(photos, pages.map { it.id })
        assertEquals(List(2) { PageLook.GRAYSCALE }, pages.map { it.look })
        assertEquals(movedLeft(second, 4), pages[1].original!!.corners[CropQuad.TOP_LEFT].x, 1e-3f)
    }

    /**
     * What a screen reader hears and does on a scan's screens: each screen named as a pane; the photos
     * numbered, each with its Remove button; the crop screen's place among the images; on the Filters,
     * the pages as radio buttons saying which is shown, the looks, the sliders set as a screen reader
     * sets them and the switch.
     */
    @Test fun aScreenReaderHearsAndWorksAScansScreens() {
        val vm = launch()
        // Read as Usugami writes it: before Android 9 a pane's title is among the node's extras.
        fun pane(title: String) = waitUntil("the pane \"$title\"") { nodes().any { AccessibilityNodeInfoCompat.wrap(it).paneTitle?.toString() == title } }
        takePhotos(3)
        pane(app.getString(R.string.add_from_photos))
        for (number in 1..3) find("photo $number's number") { it.says(app.getString(R.string.pdf_page_number, number)) }
        val photos = onMain { vm.scan.value!!.pages }
        click(button(R.string.remove_page, 2))
        scanPhotos(2)
        val kept = listOf(photos[0], photos[2])
        assertEquals(kept, onMain { vm.scan.value!!.pages })
        assertEquals(kept, onMain { vm.items.value.map { it.id } })
        assertFalse(says(R.string.remove_page, 3))
        press(R.string.crop_done)
        scanImage(1, 2)
        pane(app.getString(R.string.scan_pane_title, app.getString(R.string.crop_title), app.getString(R.string.reader_page_of_spoken, 1, 2)))
        for (label in listOf(R.string.back, R.string.crop_discard, R.string.crop_rotate_left, R.string.crop_rotate_right)) button(label)
        press(R.string.crop_next)
        nextOnEach(2, from = 2)
        pane(app.getString(R.string.filter_title))

        // The pages, as radio buttons: the first is shown.
        waitUntil("page 1 to be shown") { scanPage(1).chosen && !scanPage(2).chosen }
        showPage(2)
        assertFalse(scanPage(1).chosen)
        waitUntil("Enhanced, its look") { look(R.string.look_enhanced).chosen }
        chooseLook(R.string.look_ink_saver)
        val progress = Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, 25f) }
        assertTrue(slider(R.string.filter_contrast).performAction(AccessibilityAction.ACTION_SET_PROGRESS.id, progress))
        waitUntil("the contrast to be set") { slider(R.string.filter_contrast).run { refresh(); rangeInfo.current } == 25f }
        val page2 = onMain { vm.scan.value!!.pages[1] }
        waitUntil("page 2 to have them") { onMain { vm.items.value.first { it.id == page2 }.run { look == PageLook.INK_SAVER && adjustments == LookAdjustments(contrast = 25) } } }
        val same = sameFilterSwitch()
        assertFalse(same.chosen)
        click(same)
        waitUntil("the switch to be on") { sameFilterSwitch().chosen }
        waitUntil("every page with page 2's") { onMain { vm.items.value.all { it.look == PageLook.INK_SAVER && it.adjustments == LookAdjustments(contrast = 25) } } }
        press(R.string.save)
        editor()
    }
}
