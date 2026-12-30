package khaled.hassan.tune13.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import khaled.hassan.tune13.R
import khaled.hassan.tune13.data.listentogether.ListenTogether
import khaled.hassan.tune13.data.listentogether.NfcState
import khaled.hassan.tune13.data.listentogether.PartyPreview
import khaled.hassan.tune13.ui.components.ALERT_CORNER
import khaled.hassan.tune13.ui.components.ALERT_WIDTH
import khaled.hassan.tune13.ui.components.AlertAction
import khaled.hassan.tune13.ui.components.AlertRule
import khaled.hassan.tune13.ui.components.PillTextField
import khaled.hassan.tune13.ui.components.QrCode
import khaled.hassan.tune13.ui.components.SCRIM_COLOR
import khaled.hassan.tune13.ui.components.lightweightLiquidGlass

/**
 * Which of the party sheets is up, if any.
 *
 * One nullable value rather than a boolean each: they are alternatives — a
 * create sheet and a join sheet can never both be open — and a set of flags
 * that must not both be true is a bug waiting for the one path that sets the
 * second without clearing the first.
 */
internal sealed interface PartySheet {
    /** Name and size, then create. */
    data object Create : PartySheet

    /** Six cells, to look a party up. */
    data object JoinCode : PartySheet

    /**
     * Who is in the party this device is about to commit a slot to.
     *
     * [server] rides along because an invite may point at somebody's own
     * server, and the join that follows has to go to the same place the
     * preview came from.
     */
    data class Confirm(val preview: PartyPreview, val server: String?) : PartySheet

    /** A link and a square, for getting somebody else in. */
    data object Invite : PartySheet

    /**
     * This phone held out, listening for the other one.
     *
     * A sheet rather than a mode on the landing screen because it is the only
     * door that has to be *held open*: reader mode runs while it is up and
     * stops when it closes, and a screen that quietly held the NFC stack for as
     * long as it was on screen would be doing something the listener never
     * asked for.
     */
    data object TapToJoin : PartySheet
}

/**
 * This device's own face, lit from behind.
 *
 * The glow is the whole of the decoration on the landing screen, and it is one
 * blurred circle rather than a pattern: the listener's picture is the subject,
 * and a field of shapes around it — the obvious thing to reach for — competes
 * with the one element that is actually about them.
 *
 * It breathes on a long, offset pair of animations so the rise and the fade do
 * not turn over together, which is what a single looping scale reads as: a
 * pulse rather than something lit.
 */
@Composable
internal fun GlowingAvatar(
    url: String?,
    modifier: Modifier = Modifier,
    size: Dp = 104.dp,
    glow: Color = MaterialTheme.colorScheme.primary,
) {
    val breathe = rememberInfiniteTransition(label = "partyGlow")
    val spread by breathe.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(
            animation = tween(2_600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "partyGlowSpread",
    )
    val intensity by breathe.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.6f,
        animationSpec = infiniteRepeatable(
            // Deliberately not the spread's period: equal periods make the
            // brightest frame always the widest one, which reads as one object
            // throbbing instead of light moving.
            animation = tween(3_400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "partyGlowIntensity",
    )

    Box(
        modifier = modifier.size(size * 2.1f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size * 1.75f)
                .scale(spread)
                // Blurred as well as faded to transparent: a radial gradient
                // alone bands visibly on the dark background at this size.
                //
                // Unbounded, which is the whole point: the default edge
                // treatment clips the blur to the layout rectangle, so a glow
                // that grows past its own box gets a straight edge sliced
                // across it — a round light inside a visible square, breathing
                // in and out of its own corners.
                .blur(28.dp, BlurredEdgeTreatment.Unbounded)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            glow.copy(alpha = intensity),
                            glow.copy(alpha = intensity * 0.35f),
                            Color.Transparent,
                        ),
                    ),
                    shape = CircleShape,
                ),
        )
        PartyFace(url = url, size = size)
    }
}

/**
 * What the screen is when there is no party yet.
 *
 * Three doors, and they are not equals. Creating is the common case and gets
 * the filled button; joining with a code is what somebody does who already has
 * one, and a text button is enough for a person who arrived looking for it;
 * tapping is the quietest of the three, because it is the only one that needs
 * something of the person on the other side too — a phone in a party, held out
 * — and offering it as loudly as the others would be offering something that
 * fails whenever the friend has not got there yet.
 */
@Composable
internal fun PartyLanding(
    avatarUrl: String?,
    enabled: Boolean,
    /**
     * Why the three controls are off, in a sentence, or null when they are not.
     *
     * Three grey buttons and no reason is the worst state this page can be in:
     * signed out, no server and a request still running all look exactly the
     * same, and the answer for each is somewhere else on the page. Saying which
     * one it is, under the buttons, is the difference between a feature that
     * looks broken and one that is waiting for something.
     */
    blockedReason: String? = null,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
    onTapToJoin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(28.dp))
        GlowingAvatar(url = avatarUrl)
        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.listen_together_landing_title),
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 30.sp,
            ),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.listen_together_landing_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onCreate,
            enabled = enabled,
            shape = RoundedCornerShape(percent = 50),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text(
                text = stringResource(R.string.listen_together_create_action),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(6.dp))
        TextButton(
            onClick = onJoin,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Text(
                text = stringResource(R.string.listen_together_join_existing),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = onTapToJoin,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Icon(
                Icons.Rounded.Nfc,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.listen_together_tap_to_join),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (blockedReason != null) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = blockedReason,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** The shared head of every sheet here: a title, and an optional line under it. */
@Composable
private fun SheetHeader(title: String, subtitle: String? = null) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    if (subtitle != null) {
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Why the last attempt from this sheet did not work, said inside the sheet.
 *
 * On the page behind it there is nothing to read: a drawer covers the bottom
 * half of the screen and a line of red underneath it is a line nobody sees,
 * which is how "no party with that code" turned into a button that appeared to
 * do nothing at all. The message belongs next to the control that produced it.
 */
@Composable
private fun SheetError(message: String?) {
    if (message.isNullOrBlank()) return
    Spacer(Modifier.height(14.dp))
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Name and size, asked once, before a party exists.
 *
 * Both are changeable afterwards from the party's own page — this is not the
 * only chance to set them — but they are the two things somebody starting a
 * party tends to have an opinion about, and asking here costs one sheet rather
 * than a trip into settings after the fact.
 */
@Composable
internal fun CreatePartySheet(
    avatarUrl: String?,
    nickname: String,
    onNicknameChange: (String) -> Unit,
    maxMembers: Int,
    onMaxMembersChange: (Int) -> Unit,
    busy: Boolean,
    enabled: Boolean,
    error: String?,
    onCreate: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SheetHeader(
            title = stringResource(R.string.listen_together_create),
            subtitle = stringResource(R.string.listen_together_create_sheet_subtitle),
        )
        Spacer(Modifier.height(22.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PartySheetAvatar(url = avatarUrl)
            Spacer(Modifier.width(ICON_GAP))
            PillTextField(
                value = nickname,
                onValueChange = onNicknameChange,
                placeholder = stringResource(R.string.listen_together_nickname_hint),
                container = MaterialTheme.colorScheme.surfaceVariant,
                enabled = enabled,
                keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            )
        }
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.listen_together_party_size),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    stringResource(R.string.listen_together_party_size_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StepperButton("−", enabled = enabled && maxMembers > 2) {
                onMaxMembersChange(maxMembers - 1)
            }
            Text(
                "$maxMembers",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.width(32.dp),
                textAlign = TextAlign.Center,
            )
            StepperButton("+", enabled = enabled && maxMembers < 10) {
                onMaxMembersChange(maxMembers + 1)
            }
        }
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onCreate,
            enabled = enabled && !busy,
            shape = RoundedCornerShape(percent = 50),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text(
                text = stringResource(
                    if (busy) R.string.listen_together_creating else R.string.listen_together_create_action,
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        SheetError(error)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun StepperButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled) {
        Text(label, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** The avatar as the sheets draw it — larger than a settings row's glyph. */
@Composable
private fun PartySheetAvatar(url: String?, size: Dp = 40.dp) {
    if (url != null) {
        AsyncImage(
            model = url,
            contentDescription = null,
            modifier = Modifier.size(size).clip(CircleShape),
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(size * 0.5f),
            )
        }
    }
}

/**
 * Six characters, and the button that looks them up.
 *
 * Looking up rather than joining: what this sheet hands back is a party to
 * *consider*, and [JoinConfirmSheet] is where the slot is actually taken.
 */
@Composable
internal fun JoinPartySheet(
    code: String,
    onCodeChange: (String) -> Unit,
    busy: Boolean,
    enabled: Boolean,
    error: String?,
    onSubmit: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SheetHeader(
            title = stringResource(R.string.listen_together_join),
            subtitle = stringResource(R.string.listen_together_code_hint),
        )
        Spacer(Modifier.height(22.dp))
        PartyCodeField(
            code = code,
            onCodeChange = onCodeChange,
            enabled = enabled && !busy,
            onSubmit = onSubmit,
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onSubmit,
            enabled = enabled && !busy && code.length == ListenTogether.CODE_LENGTH,
            shape = RoundedCornerShape(percent = 50),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text(
                text = stringResource(
                    if (busy) R.string.listen_together_joining else R.string.listen_together_join_action,
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        SheetError(error)
        Spacer(Modifier.height(16.dp))
    }
}

/**
 * The faces already in a party, overlapped, with a count for the rest.
 *
 * Three and a number rather than all of them: the row has to stay the same
 * width at two members and at ten, and past three faces nobody is identifying
 * anyone — they are reading "a few people", which the number says better.
 */
@Composable
internal fun MemberAvatarStack(
    members: List<Pair<String, String?>>,
    total: Int,
    modifier: Modifier = Modifier,
    faceSize: Dp = 52.dp,
    shown: Int = 3,
) {
    val faces = members.take(shown)
    val extra = (total - faces.size).coerceAtLeast(0)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy((-12).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        faces.forEach { (name, avatar) ->
            Box(
                modifier = Modifier
                    .size(faceSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(2.dp, MaterialTheme.colorScheme.background, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (avatar != null) {
                    AsyncImage(
                        model = avatar,
                        contentDescription = null,
                        modifier = Modifier.size(faceSize).clip(CircleShape),
                    )
                } else {
                    Text(
                        text = name.take(1).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (extra > 0) {
            Box(
                modifier = Modifier
                    .size(faceSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .border(2.dp, MaterialTheme.colorScheme.background, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+$extra",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}

/**
 * The last step before a device slot is committed: who is in there, and a way
 * out that is not the back button.
 */
@Composable
internal fun JoinConfirmSheet(
    preview: PartyPreview,
    avatarUrl: String?,
    nickname: String,
    onNicknameChange: (String) -> Unit,
    busy: Boolean,
    error: String?,
    onJoin: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MemberAvatarStack(
            members = preview.members.map { it.displayName to it.avatarUrl },
            total = preview.memberCount,
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = preview.hostName.takeIf { it.isNotBlank() }
                ?.let { stringResource(R.string.listen_together_join_question, it) }
                ?: stringResource(R.string.listen_together_join_question_unnamed),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        // Only when the server actually told us. A party looked up on a server
        // with no preview endpoint comes back as a code and nothing else, and
        // "0 of 5 listening" would be this screen inventing a fact about a
        // party it cannot see into. See ListenTogether.previewParty.
        if (preview.memberCount > 0) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        R.string.listen_together_listening,
                        preview.memberCount,
                        preview.maxMembers,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PartySheetAvatar(url = avatarUrl)
            Spacer(Modifier.width(ICON_GAP))
            PillTextField(
                value = nickname,
                onValueChange = onNicknameChange,
                placeholder = stringResource(R.string.listen_together_nickname_hint),
                container = MaterialTheme.colorScheme.surfaceVariant,
                enabled = !busy,
                keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            )
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onJoin,
            enabled = !busy && !preview.isFull,
            shape = RoundedCornerShape(percent = 50),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text(
                text = stringResource(
                    when {
                        preview.isFull -> R.string.listen_together_full
                        busy -> R.string.listen_together_joining
                        else -> R.string.listen_together_join_action
                    },
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        SheetError(error)
        Spacer(Modifier.height(4.dp))
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Text(
                text = stringResource(R.string.listen_together_not_now),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.listen_together_preview_footer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * How somebody else gets in: a tap, a link to send, or a square to point a
 * camera at.
 *
 * The tap is first because it is the fastest way into a party in the same room,
 * and the one that needs nothing read out loud. It is not offered on a phone
 * with no radio, and where the radio is switched off it says so and offers to
 * switch it on — a tap that silently does nothing is indistinguishable from a
 * phone ignoring you.
 */
@Composable
internal fun InviteSheet(
    code: String,
    link: String,
    nfc: NfcState,
    canEmulate: Boolean,
    onTurnOnNfc: () -> Unit,
    onShareLink: () -> Unit,
    onCopyCode: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SheetHeader(title = stringResource(R.string.listen_together_invite_title))
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onShareLink,
            shape = RoundedCornerShape(percent = 50),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.listen_together_share_link),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(24.dp))
        // The second way in. The subtitle is the part that matters: a tap only
        // lands when the other phone has the app open and is in a party, and
        // saying so here is cheaper than explaining it to somebody who has
        // already held two phones together for nothing.
        when (nfc) {
            // Ready to read tags is not the same as ready to be one: a phone
            // with a radio and no card-emulation controller can join a party by
            // tap and can never invite by one, and it should say so here rather
            // than after somebody has held two phones together for nothing.
            NfcState.Ready -> if (canEmulate) {
                TapInviteRow(
                    title = stringResource(R.string.listen_together_tap_invite_title),
                    subtitle = stringResource(R.string.listen_together_tap_invite_subtitle),
                )
            } else {
                TapInviteRow(
                    title = stringResource(R.string.listen_together_tap_no_emulation_title),
                    subtitle = stringResource(R.string.listen_together_tap_no_emulation_body),
                    muted = true,
                )
            }

            NfcState.Off -> TapInviteRow(
                title = stringResource(R.string.listen_together_nfc_off),
                subtitle = stringResource(R.string.listen_together_tap_nfc_off_invite),
                muted = true,
                action = {
                    TextButton(onClick = onTurnOnNfc) {
                        Text(stringResource(R.string.listen_together_tap_nfc_off_action))
                    }
                },
            )

            NfcState.Unsupported -> Unit
        }
        Spacer(Modifier.height(24.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 16.dp)) {
                Text(
                    text = stringResource(R.string.listen_together_scan_qr),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.listen_together_scan_qr_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                // The code under the square, because the square is useless to
                // somebody on the phone the party was made on — reading six
                // characters out is still the fastest way into a party in the
                // same room.
                TextButton(
                    onClick = onCopyCode,
                    contentPadding = ButtonDefaults.TextButtonWithIconContentPadding,
                    modifier = Modifier.offset(x = (-12).dp),
                ) {
                    Text(
                        text = code,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 3.sp,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            QrCode(content = link, size = 132.dp)
        }
        Spacer(Modifier.height(16.dp))
    }
}

/**
 * This phone held out, waiting for the other one to be touched against it.
 *
 * The three states are three different sheets' worth of meaning on one page,
 * because they are the same moment: the listener has committed to tapping, and
 * everything that can go wrong with that has to be answerable where they are
 * standing. A radio that is off gets a way to switch it on; a phone that cannot
 * tap at all gets the code instead; a tap that landed and was refused says why,
 * in the sheet, next to the thing that refused it.
 */
@Composable
internal fun TapToJoinSheet(
    nfc: NfcState,
    hint: String?,
    onTurnOnNfc: () -> Unit,
    onUseCode: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(8.dp))
        TapGlyph(ready = nfc == NfcState.Ready)
        Spacer(Modifier.height(16.dp))
        SheetHeader(
            title = stringResource(
                when (nfc) {
                    NfcState.Ready -> R.string.listen_together_tap_title
                    NfcState.Off -> R.string.listen_together_nfc_off
                    NfcState.Unsupported -> R.string.listen_together_tap_unavailable_title
                },
            ),
            subtitle = stringResource(
                when (nfc) {
                    NfcState.Ready -> R.string.listen_together_tap_subtitle
                    NfcState.Off -> R.string.listen_together_tap_nfc_off_body
                    NfcState.Unsupported -> R.string.listen_together_tap_unavailable_body
                },
            ),
        )
        if (nfc == NfcState.Off) {
            Spacer(Modifier.height(22.dp))
            Button(
                onClick = onTurnOnNfc,
                shape = RoundedCornerShape(percent = 50),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text(
                    text = stringResource(R.string.listen_together_nfc_turn_on),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        SheetError(hint)
        Spacer(Modifier.height(if (nfc == NfcState.Off) 4.dp else 16.dp))
        TextButton(
            onClick = onUseCode,
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Text(
                text = stringResource(R.string.listen_together_tap_use_code),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * The radio glyph, lit from behind while it is listening.
 *
 * The same light as the avatar on the landing screen, for the same reason: it
 * is the one thing on the sheet that is doing something, and it has to read as
 * alive without a spinner, which would say "working" rather than "waiting for
 * you".
 */
@Composable
private fun TapGlyph(ready: Boolean) {
    val breathe = rememberInfiniteTransition(label = "tapGlyph")
    val spread by breathe.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2_200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "tapGlyphSpread",
    )
    val tint = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Box(contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(104.dp)
                .scale(if (ready) spread else 1f)
                // Unbounded for the same reason as the avatar's glow: the
                // default edge treatment clips the blur to the layout box and
                // slices a straight edge across a round light.
                .blur(22.dp, BlurredEdgeTreatment.Unbounded)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(tint.copy(alpha = 0.4f), Color.Transparent),
                    ),
                    shape = CircleShape,
                ),
        )
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Nfc,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(34.dp),
            )
        }
    }
}

/**
 * One line about tapping, in the invite sheet.
 *
 * A row rather than a button: nothing here is pressed. The phone in the hand is
 * already doing the inviting, and what this says is what the other person has
 * to do for it to land.
 */
@Composable
private fun TapInviteRow(
    title: String,
    subtitle: String,
    muted: Boolean = false,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.Nfc,
            contentDescription = null,
            tint = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(ICON_GAP))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (action != null) action()
    }
}

/**
 * A tap that could not be made to work, and the one thing to do about it.
 *
 * Every one of these is a real answer to a phone being held against another one
 * and nothing happening, which is otherwise indistinguishable from the feature
 * being broken. It is drawn as the app's own alert: a glass card in the app's
 * styling rather than a system dialog, because a tap that failed is still part
 * of the party flow and should look like it.
 */
internal enum class JamTapTrouble {
    /** The radio is off. Android will not switch it on for an app, so this is guidance. */
    NfcOff,

    /** A radio, but no card emulation: this phone can read a tap and cannot give one. */
    NoEmulation,

    /** No NFC hardware at all. */
    NoHardware,

    /** The other phone answered, and it is not in a party. */
    NotInParty,

    /** The payload was built too long ago to trust. */
    Stale,

    /** The tag was not a TUNE 13 party. */
    NotAnInvite,

    /** This device is in that party already. */
    OwnParty,
}

@Composable
internal fun JamTapAlert(
    trouble: JamTapTrouble,
    onOpenSettings: () -> Unit,
    onUseCode: () -> Unit,
    onDismiss: () -> Unit,
) {
    val shape = RoundedCornerShape(ALERT_CORNER)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SCRIM_COLOR)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .width(ALERT_WIDTH)
                    // An alert has to be readable over anything, so the card is
                    // the plain surface first and the glass is only its tint and
                    // lit rim on top. Left as the glass alone, the tint is
                    // translucent by design and the page behind showed through
                    // it as legible text: "Create a party" and "Tap to join"
                    // read straight through the NFC alert.
                    .background(MaterialTheme.colorScheme.surface, shape)
                    .lightweightLiquidGlass(shape, MaterialTheme.colorScheme.surface)
                    // Swallows the tap before it reaches the scrim, so touching
                    // the card itself never dismisses it.
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = {},
                    ),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 19.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(trouble.titleRes()),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.W600,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(trouble.bodyRes()),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                }
                AlertRule()
                AlertAction(
                    label = stringResource(trouble.actionRes()),
                    emphasised = true,
                    onClick = when (trouble) {
                        JamTapTrouble.NfcOff -> onOpenSettings
                        JamTapTrouble.NoHardware -> onUseCode
                        else -> onDismiss
                    },
                )
                // The one case that is not self-contained: sending somebody to
                // the settings page needs a way back out of the card too.
                if (trouble == JamTapTrouble.NfcOff) {
                    AlertRule()
                    AlertAction(
                        label = stringResource(R.string.cancel),
                        emphasised = false,
                        onClick = onDismiss,
                    )
                }
            }
        }
    }
}

private fun JamTapTrouble.titleRes(): Int = when (this) {
    JamTapTrouble.NfcOff -> R.string.listen_together_nfc_off
    JamTapTrouble.NoEmulation -> R.string.listen_together_tap_no_emulation_title
    JamTapTrouble.NoHardware -> R.string.listen_together_tap_unavailable_title
    JamTapTrouble.NotInParty -> R.string.listen_together_tap_not_in_party_title
    JamTapTrouble.Stale -> R.string.listen_together_tap_stale_title
    JamTapTrouble.NotAnInvite -> R.string.listen_together_tap_not_an_invite_title
    JamTapTrouble.OwnParty -> R.string.listen_together_tap_own_party_title
}

private fun JamTapTrouble.bodyRes(): Int = when (this) {
    JamTapTrouble.NfcOff -> R.string.listen_together_tap_nfc_off_body
    JamTapTrouble.NoEmulation -> R.string.listen_together_tap_no_emulation_body
    JamTapTrouble.NoHardware -> R.string.listen_together_tap_unavailable_body
    JamTapTrouble.NotInParty -> R.string.listen_together_tap_not_in_party_body
    JamTapTrouble.Stale -> R.string.listen_together_tap_stale_body
    JamTapTrouble.NotAnInvite -> R.string.listen_together_tap_not_an_invite_body
    JamTapTrouble.OwnParty -> R.string.listen_together_tap_own_party_body
}

private fun JamTapTrouble.actionRes(): Int = when (this) {
    JamTapTrouble.NfcOff -> R.string.listen_together_tap_nfc_off_action
    JamTapTrouble.NoHardware -> R.string.listen_together_tap_use_code
    else -> R.string.listen_together_tap_ok
}

/** @see ListenTogether.myAvatarUrl */
@Composable
internal fun rememberMyAvatar(): String? = ListenTogether.myAvatarUrl()

/**
 * The party's picture, or the default avatar when there is none to show: no
 * photo on the account, not signed in, or a URL that cannot be fetched
 * because the phone is offline. An empty circle reads as a missing person,
 * which is the one thing this screen must not say when the only problem is
 * the network — so a failed load falls back to the same avatar as no URL.
 */
@Composable
private fun PartyFace(url: String?, size: Dp) {
    var failed by remember(url) { mutableStateOf(false) }
    if (url != null && !failed) {
        AsyncImage(
            model = url,
            contentDescription = null,
            onError = { failed = true },
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .border(2.dp, Color.White.copy(alpha = 0.12f), CircleShape),
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(2.dp, Color.White.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(size * 0.45f),
            )
        }
    }
}
