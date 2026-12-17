package io.github.nath_goa.usugami

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import io.github.nath_goa.usugami.ui.CropSession
import io.github.nath_goa.usugami.ui.MainViewModel

abstract class ScanFilterSteps {
    internal val instrumentation = InstrumentationRegistry.getInstrumentation()
    internal val app = instrumentation.targetContext.applicationContext as Application

    internal abstract fun waitUntil(what: String, condition: () -> Boolean)
    internal abstract fun find(what: String, match: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo
    internal abstract fun look(label: Int): AccessibilityNodeInfo

    /**
     * Presses the enabled button [label] once it can be: one on a screen or step still sliding in
     * may not be pressable yet.
     */
    internal fun press(label: Int) {
        val text = app.getString(label)
        waitUntil("\"$text\" to be pressed") {
            nodes().firstOrNull { it.says(text) && clickableAncestor(it)?.isEnabled == true }
                ?.let { clickable(it).performAction(AccessibilityNodeInfo.ACTION_CLICK) } == true
        }
    }

    /**
     * The Back key, once Usugami's window has the focus: a dialog can leave the screen before its
     * window gives the focus back, and a key pressed in between would be lost.
     */
    internal fun backKey() {
        waitUntil("Usugami to have the focus") {
            onMain { ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).any { it is MainActivity && it.hasWindowFocus() } }
        }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
    }

    /** Waits for a scan's crop screen to show its image [place] of [total], and returns that image's session. */
    internal fun awaitCropSession(place: Int, total: Int, model: () -> MainViewModel): CropSession {
        find("image $place of $total on the crop screen") { it.says(app.getString(R.string.reader_page_of_spoken, place, total)) }
        find("its page found") { it.says(app.getString(R.string.crop_found)) }
        val vm = model()
        val id = onMain { vm.scan.value!!.pages[place - 1] }
        waitUntil("image $place's crop screen") { onMain { vm.crop.value?.itemId == id } }
        return onMain { vm.crop.value!! }
    }

    /** Waits for a scan's Filters screen. */
    internal fun scanFilters() = find("the scan's filters") { it.says(app.getString(R.string.filter_title)) }

    /** Page [number] in the row of a scan's pages on its Filters screen, chosen like a radio button. */
    internal fun scanPage(number: Int): AccessibilityNodeInfo {
        val label = app.getString(R.string.pdf_page_number, number)
        val page = find("page $number in the row of the scan's pages") { it.says(label) && ancestor(it) { node -> node.isCheckable } != null }
        return ancestor(page) { it.isCheckable }!!
    }

    /**
     * Shows the scan's page [number] large on its Filters screen, tapped as a screen reader does until it
     * is: a page on a screen still sliding in may not take the tap yet (see [press]).
     */
    internal fun showPage(number: Int) = waitUntil("page $number to be shown") {
        val page = scanPage(number)
        if (!page.chosen) page.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        page.chosen
    }

    /** The Filters screen's Same filter for all pages switch. */
    internal fun sameFilterSwitch(): AccessibilityNodeInfo {
        val label = app.getString(R.string.scan_same_look)
        return checkNotNull(ancestor(find("the \"$label\" switch") { it.says(label) }) { it.isCheckable })
    }

    /**
     * Chooses the look [label] for the page shown (or every page, with the switch on), and waits for it
     * to be the one chosen: a look on a screen still sliding in may not take the tap yet (see [press]).
     */
    internal fun chooseLook(label: Int) = waitUntil("${app.getString(label)} to be chosen") {
        val choice = look(label)
        if (!choice.chosen) choice.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        choice.chosen
    }

    /** The slider [label] (Brightness or Contrast). */
    internal fun slider(label: Int) = find("the ${app.getString(label)} slider") {
        it.says(app.getString(label)) && AccessibilityAction.ACTION_SET_PROGRESS in it.actionList
    }

    internal fun pickScan(uris: List<Uri>, launch: () -> Unit) {
        val picked = Instrumentation.ActivityResult(
            Activity.RESULT_OK,
            Intent().apply {
                data = uris[0]
                clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
            },
        )
        // The photo picker, or the file picker where there is none.
        val pickers = setOf(MediaStore.ACTION_PICK_IMAGES, "androidx.activity.result.contract.action.PICK_IMAGES", Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_GET_CONTENT)
        val picker = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent) = picked.takeIf { intent.action in pickers }
        }
        instrumentation.addMonitor(picker)
        try {
            launch()
            waitUntil("the picker") { picker.hits == 1 }
        } finally {
            instrumentation.removeMonitor(picker)
        }
    }
}

/** The looks' names. */
internal val LOOK_IDS = listOf(
    R.string.look_original, R.string.look_lighten, R.string.look_enhanced, R.string.look_super_enhanced,
    R.string.look_grayscale, R.string.look_black_white, R.string.look_ink_saver,
)
