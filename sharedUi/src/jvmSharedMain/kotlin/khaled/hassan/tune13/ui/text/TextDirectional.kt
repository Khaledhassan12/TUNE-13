package khaled.hassan.tune13.ui.text

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import java.text.Bidi

/**
 * Runs [content] in the direction [text] itself reads, rather than the direction
 * of the screen around it.
 *
 * Most text needs nothing. A single `Text` lays its own characters out with the
 * Unicode bidi algorithm, so an English song title inside an Arabic screen
 * already reads correctly, and an Arabic line inside an English screen does too.
 *
 * The exception is text the app assembles out of several composables — a word at
 * a time, or a glyph at a time — because each piece is a separate child, and a
 * `Row` or `FlowRow` orders its children by the layout direction, not by what
 * they say. That is how the Replay pill came out as "62'YALPER" in Arabic: the
 * string was correct, the ten glyphs were simply placed right to left.
 *
 * Wrapping the pieces in this makes the order follow the string's first strong
 * character, so Latin reads left to right inside an Arabic screen and an Arabic
 * sentence reads right to left inside an English one.
 */
@Composable
fun TextDirectional(text: String, content: @Composable () -> Unit) {
    val direction = remember(text) {
        val bidi = Bidi(text, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT)
        if (bidi.baseIsLeftToRight()) LayoutDirection.Ltr else LayoutDirection.Rtl
    }
    CompositionLocalProvider(LocalLayoutDirection provides direction, content = content)
}
