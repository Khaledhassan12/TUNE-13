package khaled.hassan.tune13.data.audiobooks

/**
 * Where a bookmark sits in its book: which chapter, out of how many, and how
 * much of the whole book has been heard.
 *
 * A bookmark records the chapter file it stopped in and the position inside
 * that file, which is what the player can write cheaply. Turning that into
 * "chapter 4 of 19, 23%" needs the chapter list, so it is worked out here from
 * the book's own chapters - kept beside the bookmark as well, so the history
 * still has its numbers on a cold start, before any book has been fetched.
 */
data class AudiobookPlace(
    /** Zero-based, in reading order. */
    val chapterIndex: Int,
    val chapterCount: Int,
    /** 0 to 1 across the whole book, by the chapters' own lengths. */
    val fraction: Float,
    /**
     * Whether every chapter's length was known. LibriVox leaves some blank; a
     * blank chapter cannot be counted, so the total is short by its length and
     * the share that comes out is the most he can have heard rather than the
     * share itself. The page says "about" when this is false instead of
     * claiming a figure it cannot stand behind.
     */
    val measured: Boolean,
    /**
     * How much of the book is still to hear, or null when a chapter's length is
     * missing: the same condition the share is refused on, because a total short by
     * one chapter cannot say what is left of it either.
     *
     * Milliseconds, and a Long: a book can run past 24 days of audio, where a count of
     * seconds stops fitting in an Int. The book page reads the same figure for its
     * resume bar.
     */
    val leftMs: Long? = null,
) {
    /** The same fraction as the number the page shows. */
    val percent: Int get() = (fraction * 100f).toInt().coerceIn(0, 100)

    /**
     * Whether he has heard the book out.
     *
     * Derived from the place rather than kept beside it: a bookmark stores where it
     * is, and a book is finished when that place is the end of the book. A book whose
     * lengths are not all known is never finished, because its place cannot say where
     * the end is - the same reason the page refuses its share.
     */
    val finished: Boolean get() = measured && percent >= 100
}

/**
 * A chapter as a bookmark keeps it: the file it plays from, and how long it
 * runs. No title: a place never needs one, and the bookmark is rewritten as the
 * book plays, so what it carries stays small.
 */
data class AudiobookChapterMark(val fileName: String, val durationSec: Int?)

/** The chapters of a book the page holds in full, as a bookmark keeps them. */
fun List<AudiobookChapter>.asMarks(): List<AudiobookChapterMark> =
    map { AudiobookChapterMark(it.fileName, it.durationSec) }

/**
 * How near the end of the last chapter counts as the end of the book: the player
 * stops just short of the length it was told, and a book heard out has to read as
 * heard out.
 */
private const val END_TOLERANCE_SEC = 2

/**
 * The place [fileName] and [positionMs] name, or null when the file is not one
 * of [chapters] - a book whose chapters have changed since the bookmark was
 * written, or a bookmark from another book entirely.
 */
fun audiobookPlace(
    fileName: String,
    positionMs: Long,
    chapters: List<AudiobookChapterMark>,
): AudiobookPlace? {
    if (chapters.isEmpty()) return null
    val index = chapters.indexOfFirst { it.fileName == fileName }
    if (index < 0) return null
    // A chapter with no length is left out of the total rather than counted as
    // zero as if it were empty: the sum is then short by its length, which is
    // why the place reports whether it could measure the whole book at all.
    val measured = chapters.all { (it.durationSec ?: 0) > 0 }
    val lengths = chapters.map { (it.durationSec ?: 0).coerceAtLeast(0) }
    val total = lengths.sum()
    if (total <= 0) {
        // Nothing to measure with: the chapter he is in, as a share of the chapters.
        return AudiobookPlace(index, chapters.size, (index + 1).toFloat() / chapters.size, measured = false)
    }
    val before = lengths.take(index).sum()
    val length = lengths[index]
    val inside = (positionMs / 1000L).toInt().let { if (length > 0) it.coerceIn(0, length) else 0 }
    val heard = before + inside
    // The player stops a second or two short of the length it was told - it fades the
    // last moment out - so the end of the last chapter is the end of the book within a
    // couple of seconds. Without that a book heard right through reads as 99% and is
    // never finished, which is the one thing a history is for.
    val atEnd = index == chapters.lastIndex && length > 0 && inside >= length - END_TOLERANCE_SEC
    val fraction = if (atEnd) 1f else heard.toFloat() / total.toFloat()
    return AudiobookPlace(
        chapterIndex = index,
        chapterCount = chapters.size,
        fraction = fraction.coerceIn(0f, 1f),
        measured = measured,
        // The whole book less what he heard, in the unit the player counts in, and only
        // when every chapter could be measured: a total short by an unknown chapter
        // would understate what is left of it.
        leftMs = if (measured) (total - heard).coerceAtLeast(0).toLong() * 1000L else null,
    )
}
