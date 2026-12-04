package io.github.nath_goa.usugami.ui

import android.content.Context
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.OutputType
import io.github.nath_goa.usugami.core.RecentFile
import io.github.nath_goa.usugami.core.ZipArchive
import io.github.nath_goa.usugami.data.PdfSaver
import io.github.nath_goa.usugami.ui.kit.GlyphButton
import io.github.nath_goa.usugami.ui.kit.MenuItem
import io.github.nath_goa.usugami.ui.kit.QuietButton
import io.github.nath_goa.usugami.ui.kit.Space
import io.github.nath_goa.usugami.ui.kit.Usugami
import io.github.nath_goa.usugami.ui.kit.UsugamiDialog
import io.github.nath_goa.usugami.ui.kit.UsugamiTopBar
import io.github.nath_goa.usugami.ui.kit.sheetSlice
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Date
import java.util.Locale

/** What can be done with a file on the Recent files list, on Home and on its own screen. */
class RecentFileActions(
    val open: (RecentFile) -> Unit,
    val share: (RecentFile) -> Unit,
    val remove: (RecentFile) -> Unit,
    /** Prints a PDF with Android's print screen; null where the phone can't print. */
    val print: ((RecentFile) -> Unit)? = null,
)

/**
 * Recent files: every file on the list, newest first, each opened with a tap and shared or taken off
 * the list from its menu, and Clear list, which asks first. Neither deletes a file.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentFilesScreen(
    files: List<RecentFile>,
    snackbar: SnackbarHostState,
    actions: RecentFileActions,
    onClear: () -> Unit,
    onBack: () -> Unit,
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    // The file whose menu is open: one for the whole screen, so the saved state doesn't grow with the list.
    val menu = rememberSaveable { mutableStateOf<String?>(null) }
    val today = rememberToday()
    // A hairline shows under the bar once the page scrolls under it.
    val barScroll = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(barScroll.nestedScrollConnection),
        topBar = {
            UsugamiTopBar(
                scrollBehavior = barScroll,
                title = { BarTitle(stringResource(R.string.recent_title)) },
                navigationIcon = {
                    GlyphButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    if (files.isNotEmpty()) QuietButton(onClick = { confirmClear = true }) { Text(stringResource(R.string.recent_clear)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (files.isEmpty()) {
            // Also once the list is cleared: a screen reader hears it.
            Text(
                stringResource(R.string.recent_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(padding)
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 48.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        } else {
            // The padding goes inside the list, so it scrolls behind the navigation bar.
            val direction = LocalLayoutDirection.current
            LazyColumn(
                Modifier
                    .fillMaxSize()
                    .consumeWindowInsets(padding),
                contentPadding = PaddingValues(
                    start = padding.calculateStartPadding(direction) + 16.dp,
                    top = padding.calculateTopPadding() + 8.dp,
                    end = padding.calculateEndPadding(direction) + 16.dp,
                    bottom = padding.calculateBottomPadding() + 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(0.dp),
                // On a wide screen the sheet keeps to the widest content, in the middle.
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // The rows are slices of one sheet: its corners on the first and the last.
                itemsIndexed(files, key = { _, file -> file.uri }) { index, file ->
                    RecentFileRow(
                        file,
                        today,
                        menu,
                        actions,
                        Modifier
                            .animateItem()
                            .widthIn(max = Space.content)
                            .sheetSlice(index, files.size, dividerInset = 56.dp),
                    )
                }
            }
        }
    }

    if (confirmClear && files.isNotEmpty()) {
        UsugamiDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.recent_clear_title)) },
            text = { Text(stringResource(R.string.recent_clear_body)) },
            confirmButton = {
                QuietButton(danger = true, onClick = {
                    // Once: a second tap before the dialog has gone finds it answered.
                    if (confirmClear) {
                        confirmClear = false
                        onClear()
                    }
                }) { Text(stringResource(R.string.recent_clear)) }
            },
            dismissButton = { QuietButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/**
 * A file on the Recent files list: an icon for its kind, its name, and when it was saved ([today] or
 * another day) and its size. A tap opens it; its menu also shares it, prints it (a PDF, on a phone that
 * prints) or takes it off the list. A screen reader hears the row as one item named by all three, with
 * the menu's choices as its actions. [menu] holds the address of the file whose menu is open.
 */
@Composable
internal fun RecentFileRow(
    file: RecentFile,
    today: LocalDate,
    menu: MutableState<String?>,
    actions: RecentFileActions,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val savedAt = remember(file.savedAt, locale, today) { savedWhen(context, locale, file.savedAt, today) }
    val size = file.size.takeIf { it >= 0 }?.let { Formatter.formatShortFileSize(context, it) }
    val details = if (size != null) stringResource(R.string.result_details, savedAt, size) else savedAt
    val label = listOfNotNull(file.name, savedAt, size).joinToString(", ")
    val share = stringResource(R.string.share)
    val print = stringResource(R.string.print)
    val remove = stringResource(R.string.recent_remove)
    // Only a PDF is printed: not a ZIP file, an image or a text file.
    val onPrint = actions.print?.takeIf { file.type == PdfSaver.PDF_MIME }

    // Read when tapped, not when drawn: a second tap before the screen is drawn again finds it closed.
    fun menuOpen() = menu.value == file.uri

    // A row of the sheet it lies in, which draws its edge: no card of its own.
    Row(
        modifier
            .fillMaxWidth()
            .clickable(onClick = { actions.open(file) })
            .semantics {
                contentDescription = label
                customActions = listOfNotNull(
                    CustomAccessibilityAction(share) { actions.share(file); true },
                    onPrint?.let { printFile -> CustomAccessibilityAction(print) { printFile(file); true } },
                    CustomAccessibilityAction(remove) { actions.remove(file); true },
                )
            }
            .padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            // A ZIP file, or else a PDF, an image, a text file, an e-book or a Word document, as its type says.
            if (file.type == ZipArchive.MIME) Icons.Rounded.FolderZip else OutputType.ofMime(file.type).icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(16.dp))
        // The row's label says the same.
        Column(
            Modifier
                .weight(1f)
                .padding(vertical = 8.dp)
                .clearAndSetSemantics {},
        ) {
            Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                details,
                style = Usugami.type.tabular(MaterialTheme.typography.bodySmall),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            // A screen reader has the menu's choices as the row's actions instead.
            GlyphButton(onClick = { menu.value = file.uri }, modifier = Modifier.clearAndSetSemantics {}) {
                Icon(Icons.Rounded.MoreVert, contentDescription = null)
            }
            // The items can still be tapped while the menu fades out: only the first tap counts.
            DropdownMenu(expanded = menuOpen(), onDismissRequest = { if (menuOpen()) menu.value = null }) {
                FileMenuItem(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.open)) {
                    if (menuOpen()) {
                        menu.value = null
                        actions.open(file)
                    }
                }
                FileMenuItem(Icons.Rounded.Share, share) {
                    if (menuOpen()) {
                        menu.value = null
                        actions.share(file)
                    }
                }
                if (onPrint != null) {
                    FileMenuItem(Icons.Rounded.Print, print) {
                        if (menuOpen()) {
                            menu.value = null
                            onPrint(file)
                        }
                    }
                }
                FileMenuItem(Icons.Rounded.RemoveCircleOutline, remove) {
                    if (menuOpen()) {
                        menu.value = null
                        actions.remove(file)
                    }
                }
            }
        }
    }
}

@Composable
private fun FileMenuItem(icon: ImageVector, text: String, onClick: () -> Unit) {
    MenuItem(text = { Text(text) }, leadingIcon = { Icon(icon, contentDescription = null) }, onClick = onClick)
}

/**
 * Today's date, for the rows' [savedWhen]. It moves on at midnight and is read again each time Usugami
 * comes back, so a file saved yesterday doesn't keep showing just a time, as one saved today.
 */
@Composable
internal fun rememberToday(): LocalDate {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val today by produceState(LocalDate.now(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = ZonedDateTime.now()
                value = now.toLocalDate()
                delay(Duration.between(now, value.plusDays(1).atStartOfDay(now.zone)).toMillis())
            }
        }
    }
    return today
}

/**
 * When a file was saved, in short: the time for one saved [today], else the day, with the year for one
 * saved before this year. In [locale], Usugami's language; the time as the phone shows times (12 or 24 hours).
 */
private fun savedWhen(context: Context, locale: Locale, time: Long, today: LocalDate): String {
    val saved = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()
    if (saved == today) return DateFormat.getTimeFormat(context).format(Date(time))
    val skeleton = if (saved.year == today.year) "MMMd" else "yMMMd"
    return SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(Date(time))
}
