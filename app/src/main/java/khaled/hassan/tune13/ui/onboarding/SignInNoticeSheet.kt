package khaled.hassan.tune13.ui.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import khaled.hassan.tune13.R
import khaled.hassan.tune13.sharedui.resources.Res
import khaled.hassan.tune13.sharedui.resources.ic_logo
import khaled.hassan.tune13.ui.icons.SfIcons
import org.jetbrains.compose.resources.painterResource

/**
 * What is about to happen, said before it does.
 *
 * Signing in opens Google's own page inside the app, which is a strange thing
 * for a music player to do if nobody explains it: the listener sees an address
 * bar they have never seen in this app, a password field, and a list of things
 * the app could now reach. Three short answers, in the order the questions
 * come, then the choice. Nothing here is a permission request — the app never
 * asks Google for anything beyond the session — so the sheet says what it does
 * and gets out of the way.
 */
@Composable
fun SignInNoticeSheet(
    onContinue: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The sheet rises once, on the frame it appears; the scrim behind it fades
    // with the same timing so the two read as one movement.
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(onClick = onDismiss),
        )
        AnimatedVisibility(
            visibleState = visible,
            enter = slideInVertically(tween(320)) { it } + fadeIn(tween(200)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(SheetColor)
                    .navigationBarsPadding()
                    .padding(start = 26.dp, end = 26.dp, top = 24.dp, bottom = 16.dp),
            ) {
                Image(
                    painter = painterResource(Res.drawable.ic_logo),
                    contentDescription = null,
                    modifier = Modifier.size(width = 40.dp, height = 26.dp),
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.sign_in_notice_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontSize = 24.sp,
                    color = Color.White,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.sign_in_notice_why),
                    style = MaterialTheme.typography.bodyLarge,
                    lineHeight = 22.sp,
                    color = Color.White.copy(alpha = 0.70f),
                )
                Spacer(Modifier.height(20.dp))
                NoticeRow(SfIcons.Lock, stringResource(R.string.sign_in_notice_https))
                NoticeRow(SfIcons.Key, stringResource(R.string.sign_in_notice_session))
                NoticeRow(SfIcons.VisibilityOff, stringResource(R.string.sign_in_notice_private))
                Spacer(Modifier.height(22.dp))
                PillButton(
                    label = stringResource(R.string.sign_in_notice_continue),
                    onClick = onContinue,
                    primary = true,
                )
                Spacer(Modifier.height(10.dp))
                PillButton(
                    label = stringResource(R.string.sign_in_notice_not_now),
                    onClick = onDismiss,
                    primary = false,
                )
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

/** One of the three answers: a glyph in the margin, the sentence beside it. */
@Composable
private fun NoticeRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.Start,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.55f),
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            lineHeight = 20.sp,
            color = Color.White.copy(alpha = 0.88f),
        )
    }
}

/**
 * Darker than the mesh it sits on rather than lighter: the welcome pages are
 * already colour, and a white sheet over them would read as a different app
 * having interrupted this one.
 */
private val SheetColor = Color(0xFF161616)
