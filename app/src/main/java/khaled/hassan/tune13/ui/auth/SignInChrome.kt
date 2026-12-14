package khaled.hassan.tune13.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import khaled.hassan.tune13.R
import khaled.hassan.tune13.auth.SignInHost

/**
 * Amber, the one colour in the app that means "look at this", and never part
 * of the palette: a page that has left Google's hosts is the only thing that
 * gets it, so it cannot come to mean anything else.
 */
private val OffGoogle = Color(0xFFFFB300)

/**
 * The address of the page in the sign-in bar.
 *
 * Google's own pages read as the quiet chip a browser puts beside a padlock.
 * Anywhere else the chip turns amber and shows the host as it actually is,
 * which is the whole point: a login page that is not Google's has to look
 * different from one that is, before anything is typed into it.
 */
@Composable
fun SignInDomainChip(host: SignInHost?, modifier: Modifier = Modifier) {
    if (host == null) return
    val google = host.google
    val tint = if (google) MaterialTheme.colorScheme.onSurfaceVariant else OffGoogle
    Row(
        modifier = modifier
            .widthIn(max = 190.dp)
            .clip(CircleShape)
            .background(
                if (google) MaterialTheme.colorScheme.surfaceVariant else OffGoogle.copy(alpha = 0.16f),
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (google) Icons.Rounded.Lock else Icons.Rounded.ErrorOutline,
            contentDescription = if (google) null else stringResource(R.string.sign_in_domain_off_google),
            tint = tint,
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = host.host,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The line under the page for as long as it is Google's.
 *
 * The app cannot read what is typed into a page it does not own, and saying so
 * on the page itself is worth more than saying it beforehand: it answers the
 * question a listener has while looking at a password field.
 */
@Composable
fun SignInPageFooter(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.sign_in_page_footer),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 20.dp, vertical = 10.dp),
    )
}
