package io.github.nath_goa.usugami.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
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

/** How long a result saved or shared is left alone before Usugami asks to be rated: the message that it is saved is read first. */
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
        // Scrolls when large text in landscape leaves too little room for all it says.
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(if (play) R.string.rate_play_body else R.string.rate_github_body))
            }
        },
        // Three answers, one under the other: side by side they don't fit a phone in any language.
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                QuietButton(onClick = onRate) {
                    Text(stringResource(if (play) R.string.rate_play_button else R.string.rate_github_button), textAlign = TextAlign.End)
                }
                QuietButton(onClick = onLater) { Text(stringResource(R.string.rate_later), textAlign = TextAlign.End) }
                QuietButton(onClick = onNever) { Text(stringResource(R.string.rate_never), textAlign = TextAlign.End) }
            }
        },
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
