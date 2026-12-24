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
) {
    /** The same fraction as the number the page shows. */
    val percent: Int get() = (fraction * 100f).toInt().coerceIn(0, 100)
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
    val fraction = (before + inside).toFloat() / total.toFloat()
    return AudiobookPlace(index, chapters.size, fraction.coerceIn(0f, 1f), measured)
}
