package io.github.nath_goa.usugami

import android.accessibilityservice.AccessibilityServiceInfo
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue

/** Captures the action to run on the main thread. */
internal fun SemanticsNodeInteraction.tap(): () -> Boolean {
    val config = fetchSemanticsNode().config
    check(SemanticsProperties.Disabled !in config) { "Disabled: $config" }
    return checkNotNull(config[SemanticsActions.OnClick].action) { "Not clickable: $config" }
}

/** Fetch both actions before either runs, so even a closing menu gets the second click before redraw. */
internal fun clickInOneFrame(
    first: SemanticsNodeInteraction,
    second: SemanticsNodeInteraction = first,
    afterFirst: () -> Unit = {},
) {
    val click = first.tap()
    val next = if (second === first) click else second.tap()
    onMain {
        click()
        afterFirst()
        next()
    }
}

/**
 * Every node in the window that has focus (a dialog's, while one is open), as the screen has them
 * now: the accessibility client keeps what it fetched until an event says the screen changed, and
 * that event may not come (a button that turned enabled, a page that now has boxes, while nothing
 * else moved), so a look at the screen starts with the kept nodes dropped, where Android has the call.
 *
 * Before that call, a client that doesn't ask for the list of windows, as a screen reader does, can lose
 * the window that has focus: Android 8 then goes by events alone, and once a menu, a dialog or the old
 * activity has gone it may give no window at all, though Usugami's has the focus. So it is asked for.
 */
internal fun nodes(): List<AccessibilityNodeInfo> {
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        automation.clearCache()
    } else {
        val service = automation.serviceInfo
        if (service.flags and AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS == 0) {
            service.flags = service.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            automation.serviceInfo = service
        }
    }
    val all = ArrayList<AccessibilityNodeInfo>()
    fun walk(node: AccessibilityNodeInfo) {
        all += node
        for (i in 0 until node.childCount) node.getChild(i)?.let(::walk)
    }
    automation.rootInActiveWindow?.let(::walk)
    return all
}

internal fun findNode(
    what: String,
    timeoutMs: Long,
    match: (AccessibilityNodeInfo) -> Boolean,
    details: () -> String = { "" },
): AccessibilityNodeInfo {
    var found: AccessibilityNodeInfo? = null
    pollUntil(what, timeoutMs, 100, false, details) {
        found = nodes().firstOrNull(match)
        found != null
    }
    return found!!
}

internal fun checkToolInput(title: String, name: String) {
    findNode("the tool title", 10_000, { it.says(title) })
    findNode("the PDF's card", 10_000, { it.says(name) })
}

/**
 * Like [findNode], for what may be further down: Compose leaves what is off the screen out of the
 * tree, so this scrolls down, as a screen reader does, until it shows.
 *
 * With nothing to scroll it looks again after each pause: a screen that is still sliding in or being
 * drawn anew (after Back, a turn or a dialog) has nothing to scroll down past until it shows.
 */
internal fun scrollDownTo(match: (AccessibilityNodeInfo) -> Boolean, find: () -> AccessibilityNodeInfo): AccessibilityNodeInfo {
    val down = AccessibilityAction.ACTION_SCROLL_DOWN
    repeat(10) {
        nodes().firstOrNull(match)?.let { return it }
        nodes().firstOrNull { down in it.actionList }?.performAction(down.id)
        Thread.sleep(500)
    }
    return find()
}

internal fun AccessibilityNodeInfo.says(text: String) =
    this.text?.toString() == text || contentDescription?.toString() == text

internal fun AccessibilityNodeInfo.action(label: String): AccessibilityAction? = actionList.firstOrNull { it.label == label }

/** The nearest of [node] and its parents that [match]es, if any. */
internal fun ancestor(node: AccessibilityNodeInfo, match: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
    var target: AccessibilityNodeInfo? = node
    while (target != null && !match(target)) target = target.parent
    return target
}

/** Whether one of the nodes under [this] [match]es. */
internal fun AccessibilityNodeInfo.holds(match: (AccessibilityNodeInfo) -> Boolean): Boolean =
    (0 until childCount).any { i -> getChild(i)?.let { match(it) || it.holds(match) } == true }

/** [node], or the clickable item it is part of, such as the button around a label. */
internal fun clickableAncestor(node: AccessibilityNodeInfo) = ancestor(node) { it.isClickable }

internal fun clickable(node: AccessibilityNodeInfo) = checkNotNull(clickableAncestor(node)) { "Nothing to click at $node" }

internal fun click(node: AccessibilityNodeInfo) = assertTrue(clickable(node).performAction(AccessibilityNodeInfo.ACTION_CLICK))

internal fun type(field: AccessibilityNodeInfo, text: String) {
    val arguments = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
    assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments))
}

/**
 * Whether a radio button, check box or switch is on, as Usugami says now: the node may come from
 * the accessibility cache, which isn't always told when it changes.
 */
// isChecked gives way to getChecked() from Android 16, which older devices don't have.
@Suppress("DEPRECATION")
internal val AccessibilityNodeInfo.chosen: Boolean
    get() {
        refresh()
        return isChecked
    }
