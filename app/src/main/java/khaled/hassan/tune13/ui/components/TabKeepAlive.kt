package khaled.hassan.tune13.ui.components

import android.app.ActivityManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex

/**
 * The tabs that are on screen, kept.
 *
 * A tab used to exist only while it was the one selected. The host it lives in
 * composes the destination it was given and nothing else, so leaving a tab threw
 * its composition away — every row it had built, every cover it had asked Coil
 * for, the scroll it had already laid out — and coming back built the page again
 * from nothing. On Home that is the whole feed a second time, which is the pause
 * that reads as the app being moody and the reason he warms the tabs up by hand
 * before using them.
 *
 * Here a tab that has been visited stays composed while another one is on
 * screen. It is not drawn and it answers no taps, so what it costs is what it
 * holds rather than what it shows: the price is memory, which is why the number
 * of them is decided by the phone rather than by taste — see
 * [TabKeepAliveRules].
 *
 * @param selected the tab on screen, by its app-wide number.
 * @param blocked whether something is drawn over the whole host — a pushed
 *   page, a raised Settings. Nothing here is then on screen: a tab may still be
 *   drawing the last frames of its fade, but it is not there for a finger or a
 *   screen reader, and what is composed does not change.
 * @param keepAlive how many tabs may stay composed, the selected one included.
 * @param content the tab's page, composed once per tab and re-attached after.
 */
@Composable
fun TabKeepAlive(
    selected: Int,
    modifier: Modifier = Modifier,
    blocked: Boolean = false,
    keepAlive: Int = rememberAliveTabCount(),
    enabled: Boolean = TabKeepAliveRules.KEEP_ALIVE_ENABLED,
    content: @Composable (Int) -> Unit,
) {
    // Off by default while the glass path is being repaired: a tab kept
    // composed sits between the page and the haze source, and that wrapper is
    // what this release takes out of the draw path. See [TabKeepAliveRules].
    val cap = if (enabled) keepAlive.coerceAtLeast(1) else 1
    // Most recently used first. Only what has been visited is here, and only the
    // first [cap] of them are composed.
    val recent = remember { mutableStateListOf<Int>() }
    SideEffect {
        // Written after composition, and only when it would change: a list that
        // rewrites itself on every pass would ask for the next pass forever.
        if (recent.firstOrNull() != selected || recent.size > cap) {
            recent.remove(selected)
            recent.add(0, selected)
            while (recent.size > cap) recent.removeAt(recent.lastIndex)
        }
    }
    // The selected tab is composed from this frame rather than the next: a tab
    // must never be missing on the one frame after it was asked for.
    val alive = buildList {
        add(selected)
        for (tab in recent) if (tab != selected && size < cap) add(tab)
    }
    Box(modifier) {
        for (tab in alive) {
            key(tab) {
                val onScreen = tab == selected
                // A tab under a page is not on screen even though it is the one
                // selected: it keeps drawing the fade it is in the middle of,
                // and answers nothing.
                val answers = onScreen && !blocked
                Box(
                    Modifier
                        .fillMaxSize()
                        // The tab on screen is the one drawn last, and the one a
                        // tap is tested against first.
                        .zIndex(if (onScreen) 1f else 0f)
                        // A tab off screen draws nothing. Its composition stays
                        // — that is the whole point — but nothing of it reaches
                        // the frame, the way a page under the player is skipped.
                        .drawWithContent { if (onScreen) drawContent() }
                        // And it answers nothing, to a finger or to a screen
                        // reader: its controls are still composed, so a tap
                        // that misses every control of the page above it must
                        // not land on one underneath, and nothing behind that
                        // page may be read out as if it were on it.
                        .then(
                            if (answers) {
                                Modifier
                            } else {
                                Modifier
                                    .clearAndSetSemantics { }
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                awaitPointerEvent(PointerEventPass.Initial)
                                                    .changes.forEach { it.consume() }
                                            }
                                        }
                                    }
                            },
                        ),
                ) {
                    content(tab)
                }
            }
        }
    }
}

/**
 * How many tabs may stay composed on this phone.
 *
 * Read once per composition: both answers come from a binder call, and neither
 * changes while the app is running.
 */
@Composable
fun rememberAliveTabCount(): Int {
    val context = LocalContext.current
    return remember(context) {
        val manager = context.getSystemService(ActivityManager::class.java)
        TabKeepAliveRules.aliveTabs(
            lowRamDevice = manager?.isLowRamDevice == true,
            memoryClassMb = manager?.memoryClass ?: 0,
        )
    }
}
