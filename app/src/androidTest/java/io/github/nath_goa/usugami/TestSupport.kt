package io.github.nath_goa.usugami

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Parcel
import android.os.SystemClock
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.lifecycle.SavedStateHandle
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import io.github.nath_goa.usugami.data.AppLanguages
import io.github.nath_goa.usugami.ui.MainViewModel
import io.github.nath_goa.usugami.ui.PdfToolsViewModel
import java.io.File
import java.nio.charset.Charset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After

internal fun <T> onMain(block: () -> T): T {
    var result: Result<T>? = null
    InstrumentationRegistry.getInstrumentation().runOnMainSync { result = runCatching(block) }
    return result!!.getOrThrow()
}

internal fun pollUntil(
    what: String,
    timeoutMs: Long,
    stepMs: Long,
    onMainThread: Boolean,
    details: () -> String = { "" },
    condition: () -> Boolean,
) {
    val deadline = SystemClock.uptimeMillis() + timeoutMs
    while (if (onMainThread) !onMain(condition) else !condition()) {
        check(SystemClock.uptimeMillis() < deadline) { "Timed out waiting for $what${details()}" }
        Thread.sleep(stepMs)
    }
}

/** The resumed MainActivity once it is a new one, after [old] was recreated. */
internal fun awaitRecreation(old: MainActivity, details: () -> String = { "" }): MainActivity {
    var found: MainActivity? = null
    pollUntil("the activity to be recreated", 10_000, 100, false, details) {
        val resumed = onMain { ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED) }
        found = (resumed.singleOrNull() as? MainActivity)?.takeIf { it !== old }
        found != null
    }
    return found!!
}

/** What Android would write out of [this] saved state, as bytes to search with [holdsText]. */
internal fun Bundle.written(): String {
    val parcel = Parcel.obtain()
    return try {
        parcel.writeBundle(this)
        String(parcel.marshall(), Charsets.ISO_8859_1)
    } finally {
        parcel.recycle()
    }
}

/**
 * Whether [text] is anywhere in these bytes (see [written]), in one of [encodings]: a string in a
 * Bundle is written in UTF-16, and what Usugami packs into bytes itself in UTF-8.
 */
internal fun String.holdsText(text: String, vararg encodings: Charset = arrayOf(Charsets.UTF_8, Charsets.UTF_16LE)): Boolean =
    encodings.any { String(text.toByteArray(it), Charsets.ISO_8859_1) in this }

/**
 * Makes [old] again, as when the phone is turned, and returns the new activity with all that Android
 * saved of the old one, as bytes to search with [holdsText]: what the screens keep with
 * rememberSaveable as well as the view models' handles.
 */
internal fun recreateKeepingState(old: MainActivity): Pair<MainActivity, String> {
    val app = old.application
    var state: Bundle? = null
    var bytes: Result<String>? = null
    val callbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {
            if (activity === old) state = outState
        }

        // Read here: the state isn't complete yet when the call above comes, and the new activity takes
        // out of it what it restores.
        override fun onActivityDestroyed(activity: Activity) {
            if (activity === old) bytes = runCatching { checkNotNull(state) { "Nothing was saved" }.written() }
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
    }
    app.registerActivityLifecycleCallbacks(callbacks)
    try {
        onMain { old.recreate() }
        val new = awaitRecreation(old)
        pollUntil("the old activity to be destroyed", 10_000, 50, true) { bytes != null }
        return new to bytes!!.getOrThrow()
    } finally {
        app.unregisterActivityLifecycleCallbacks(callbacks)
    }
}

/**
 * Catches the next screen of another app that Usugami starts with [action], such as the share
 * screen, instead of starting it, and answers with [result].
 */
internal class Intercept(
    private val action: String,
    private val result: Instrumentation.ActivityResult = Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null),
) : Instrumentation.ActivityMonitor() {
    @Volatile var intent: Intent? = null

    override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
        if (intent.action != action) return null
        this.intent = intent
        return result
    }
}

/** Runs [block] (which makes Usugami start a screen with [action]) and returns the intent caught. */
internal fun intercept(
    action: String,
    result: Instrumentation.ActivityResult = Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null),
    timeoutMs: Long = 10_000,
    block: () -> Unit,
): Intent {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val monitor = Intercept(action, result)
    instrumentation.addMonitor(monitor)
    try {
        block()
        pollUntil("Usugami to start $action", timeoutMs, 100, false) { monitor.intent != null }
        return monitor.intent!!
    } finally {
        instrumentation.removeMonitor(monitor)
    }
}

/** Usugami's PDFs in Downloads whose names start with [prefix]: their entries and names. */
internal fun downloads(app: Context, prefix: String): List<Pair<Uri, String>> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
    val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val columns = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME)
    return app.contentResolver.query(collection, columns, "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?", arrayOf("$prefix%"), null)!!.use { c ->
        buildList { while (c.moveToNext()) add(ContentUris.withAppendedId(collection, c.getLong(0)) to c.getString(1)) }
    }
}

internal fun copyAsset(fixture: String, dir: File, name: String = fixture): File = File(dir, name).also { file ->
    file.parentFile!!.mkdirs()
    InstrumentationRegistry.getInstrumentation().context.assets.open(fixture).use { input -> file.outputStream().use(input::copyTo) }
}

/** A file the way a picker gives it, with a display name and a type. */
internal fun providerUri(file: File): Uri {
    val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    return FileProvider.getUriForFile(app, "${app.packageName}.files", file)
}

internal fun smallJpeg(file: File): Uri {
    file.parentFile!!.mkdirs()
    file.outputStream().use { Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, it) }
    return Uri.fromFile(file)
}

internal fun cleanUp(models: List<PdfToolsViewModel>, vararg dirs: File) {
    for (vm in models) {
        onMain { vm.reset() }
        // Its cleanup would delete the copies the next test makes.
        runBlocking { vm.awaitFileWork() }
    }
    dirs.forEach { it.deleteRecursively() }
}

abstract class SharedFilesTest {
    internal val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val models = ArrayList<PdfToolsViewModel>()
    internal val picked = File(app.cacheDir, "output/test-picked")
    internal val inbox = File(app.cacheDir, "shared")

    internal fun waitUntil(what: String, condition: () -> Boolean) =
        pollUntil(what, 30_000, 50, true, condition = condition)

    internal fun main(handle: SavedStateHandle = SavedStateHandle()) = onMain { MainViewModel(app, handle) }.also { runBlocking { it.awaitShares() } }

    internal fun tools(handle: SavedStateHandle = SavedStateHandle()) = onMain { PdfToolsViewModel(app, handle) }.also { models += it }

    /** A file the way another app has it: a content:// URI with a name, whose type the provider tells by the name. */
    internal fun shared(name: String, fixture: String? = null, text: String = "not a PDF"): Uri {
        val file = if (fixture != null) copyAsset(fixture, picked, name) else File(picked, name).apply {
            parentFile!!.mkdirs()
            writeText(text)
        }
        return providerUri(file)
    }

    /** In Usugami's language, which may not be English. */
    internal val strings get() = AppLanguages.localized(app).resources

    internal fun next(messages: Flow<String>) = runBlocking { withTimeout(30_000) { messages.first() } }

    @After fun tearDown() = cleanUp(models, picked, inbox)
}

abstract class BatchFilesTest(private val timeoutMs: Long) {
    internal val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val models = ArrayList<PdfToolsViewModel>()

    internal fun waitUntil(what: String, condition: () -> Boolean) =
        pollUntil(what, timeoutMs, 50, true, condition = condition)

    internal fun newViewModel(handle: SavedStateHandle = SavedStateHandle()) = onMain { PdfToolsViewModel(app, handle) }.also { models += it }

    internal val picked = File(app.cacheDir, "output/test-picked")

    /** In Usugami's language, which may not be English. */
    internal val strings get() = AppLanguages.localized(app).resources

    internal fun nextMessage(vm: PdfToolsViewModel) = runBlocking { withTimeout(30_000) { vm.messages.first() } }

    internal fun add(vm: PdfToolsViewModel, vararg uris: Uri) {
        onMain { vm.addPdfs(uris.toList(), replace = false) }
        waitUntil("the PDFs to be added") { !vm.importing.value }
    }

    @After fun tearDown() = cleanUp(models, picked)
}
