package io.github.nath_goa.usugami.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.nath_goa.usugami.R
import io.github.nath_goa.usugami.ui.kit.QuietButton
import io.github.nath_goa.usugami.ui.kit.UsugamiDialog

private const val SUPPORT = "support@usugami.com"

/** Only the translated prompt goes to the other app. Even an unsuccessful search can hold private text. */
@Composable
internal fun FeedbackDialog(onDismiss: () -> Unit, onOpen: (Intent, Int) -> Unit) {
    val subject = Uri.encode(stringResource(R.string.feedback_subject))
    val body = Uri.encode(stringResource(R.string.feedback_body))
    UsugamiDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.feedback_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.feedback_note))
                Spacer(Modifier.height(12.dp))
                QuietButton(onClick = {
                    val draft = "mailto:$SUPPORT?subject=$subject&body=$body"
                    onOpen(Intent(Intent.ACTION_SENDTO, draft.toUri()), R.string.feedback_no_email)
                }) { Text(stringResource(R.string.feedback_email, SUPPORT)) }
                QuietButton(onClick = {
                    val page = "$SOURCE_CODE_URL/discussions/new?category=ideas&title=$subject&body=$body"
                    onOpen(Intent(Intent.ACTION_VIEW, page.toUri()), R.string.msg_no_browser)
                }) { Text(stringResource(R.string.feedback_public)) }
            }
        },
        confirmButton = { QuietButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
