package khaled.hassan.tune13.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import khaled.hassan.tune13.R
import khaled.hassan.tune13.auth.SignInCandidate
import khaled.hassan.tune13.data.model.AccountChannel
import khaled.hassan.tune13.ui.icons.SfIcons

/**
 * What happens between a captured session and a saved one.
 *
 * The browser hands over whichever identity its page was showing; a Google
 * login can act as more than one, and the one to keep is a decision, not a
 * detail. It is worth a screen of its own for the same reason signing out is:
 * this is the moment the app starts holding a credential, and the listener
 * should be able to see whose it is and what it will be used as before that
 * happens rather than afterwards in Settings.
 */
@Composable
fun SignInConfirmScreen(
    candidate: SignInCandidate,
    saving: Boolean,
    onUseChannel: (AccountChannel) -> Unit,
    onChooseAnother: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val channels = candidate.channels
    var selectedKey by rememberSaveable(candidate.selectedKey) { mutableStateOf(candidate.selectedKey) }
    val selected = channels.firstOrNull { it.key == selectedKey } ?: channels.firstOrNull()

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(48.dp))

            Box(
                Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.confirm_channel_signed_in),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )

            Spacer(Modifier.height(26.dp))
            // The Google account the session belongs to, not the channel: the
            // channel is what the list under it is for.
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (candidate.account.thumbnailUrl != null) {
                    AsyncImage(
                        candidate.account.thumbnailUrl,
                        contentDescription = null,
                        modifier = Modifier.size(44.dp).clip(CircleShape),
                    )
                } else {
                    Icon(
                        SfIcons.AccountPlaceholder,
                        contentDescription = null,
                        modifier = Modifier.size(44.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = candidate.account.name.ifBlank { candidate.account.email },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = candidate.account.email,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.height(28.dp))
            Text(
                text = stringResource(R.string.confirm_channel_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))

            Column(Modifier.fillMaxWidth()) {
                channels.forEach { channel ->
                    ChannelChoice(
                        channel = channel,
                        selected = channel.key == selected?.key,
                        enabled = !saving,
                        onSelect = { selectedKey = channel.key },
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            Button(
                onClick = { selected?.let(onUseChannel) },
                enabled = selected != null && !saving,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(
                    text = if (saving) stringResource(R.string.checking)
                    else stringResource(R.string.confirm_channel_use),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            TextButton(onClick = onChooseAnother, enabled = !saving) {
                Text(stringResource(R.string.confirm_channel_choose_another))
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.confirm_channel_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}

/** One channel, with the radio the rest of the app already uses for a choice. */
@Composable
private fun ChannelChoice(
    channel: AccountChannel,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = 60.dp)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Icon(
            imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        if (channel.thumbnailUrl != null) {
            AsyncImage(
                channel.thumbnailUrl,
                contentDescription = null,
                modifier = Modifier.size(36.dp).clip(CircleShape),
            )
        } else {
            Icon(
                SfIcons.AccountPlaceholder,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = channel.name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(
                    if (channel.pageId != null) R.string.brand_channel else R.string.personal,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
