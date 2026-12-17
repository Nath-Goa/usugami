package io.github.nath_goa.usugami.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.core.RatePlace
import io.github.nath_goa.usugami.core.RateRules
import io.github.nath_goa.usugami.ui.kit.QuietButton
import io.github.nath_goa.usugami.ui.kit.UsugamiDialog

/** An app's page in the Google Play Store app: the app's ID follows. */
const val PLAY_APP_PAGE = "market://details?id="

/** The same page on Google Play's website, for a phone whose Play Store app can't open it. */
const val PLAY_WEB_PAGE = "https://play.google.com/store/apps/details?id="

/** How long a result is left alone, once saved or back from the share screen, before Usugami asks to be rated: the message that it is saved is read first. */
const val RATE_WAIT_MS = 1_000L

/**
 * Usugami's request to be rated (see RatePrompts): on Google Play, or with a star on GitHub, as
 * [place] says. [onRate] opens the page; [onLater] ("Not now", Back or a tap outside) leaves it for
 * the next time Usugami runs; [onNever] is "Don't ask again".
 */
@Composable
fun RateDialog(place: RatePlace, onRate: () -> Unit, onLater: () -> Unit, onNever: () -> Unit) {
    val play = place == RatePlace.GOOGLE_PLAY
    UsugamiDialog(
        onDismissRequest = onLater,
        title = { Text(stringResource(if (play) R.string.rate_play_title else R.string.rate_github_title)) },
        // The words and the three answers scroll together: with large text in landscape the title and
        // three buttons one under the other would leave the words no room, and cut the last button off.
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    // Material keeps 24 dp under this slot for the row of buttons below it. That row is
                    // empty here, so the answers reach into it and only the dialog's own 24 dp is under them.
                    .layout { measurable, constraints ->
                        val under = 24.dp.roundToPx()
                        val placeable = measurable.measure(
                            if (constraints.hasBoundedHeight) constraints.copy(maxHeight = constraints.maxHeight + under) else constraints,
                        )
                        layout(placeable.width, (placeable.height - under).coerceAtLeast(0)) { placeable.place(0, 0) }
                    }
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(stringResource(if (play) R.string.rate_play_body else R.string.rate_github_body))
                Spacer(Modifier.height(24.dp))
                // Three answers, one under the other: side by side they don't fit a phone in any language.
                Column(Modifier.align(Alignment.End), horizontalAlignment = Alignment.End) {
                    QuietButton(onClick = onRate) {
                        Text(stringResource(if (play) R.string.rate_play_button else R.string.rate_github_button), textAlign = TextAlign.End)
                    }
                    QuietButton(onClick = onLater) { Text(stringResource(R.string.rate_later), textAlign = TextAlign.End) }
                    QuietButton(onClick = onNever) { Text(stringResource(R.string.rate_never), textAlign = TextAlign.End) }
                }
            }
        },
        // Empty: the answers are with the words above.
        confirmButton = {},
    )
}

/**
 * Opens the page [place] names in another app: Usugami's page in the Play Store app (on Google
 * Play's website when that app can't open it), or its repository on GitHub in the browser. Throws
 * ActivityNotFoundException when no app on the phone can.
 */
fun openRatePage(context: Context, place: RatePlace) {
    when (place) {
        RatePlace.GITHUB -> context.startActivity(Intent(Intent.ACTION_VIEW, SOURCE_CODE_URL.toUri()))
        RatePlace.GOOGLE_PLAY -> try {
            // The app's own ID: the page of the copy installed.
            context.startActivity(Intent(Intent.ACTION_VIEW, (PLAY_APP_PAGE + context.packageName).toUri()).setPackage(RateRules.GOOGLE_PLAY))
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent(Intent.ACTION_VIEW, (PLAY_WEB_PAGE + context.packageName).toUri()))
        }
    }
}
