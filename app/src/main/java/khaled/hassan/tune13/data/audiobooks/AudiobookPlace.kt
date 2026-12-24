package khaled.hassan.tune13.data.audiobooks

/**
 * Where a bookmark sits in its book: which chapter, out of how many, and how
 * much of the whole book has been heard.
 *
 * A bookmark records the chapter file it stopped in and the position inside
 * that file, which is what the player can write cheaply. Turning that into
 * "chapter 4 of 19, 23%" needs the chapter list, so it is worked out here from
 * the book's own chapters rather than stored and allowed to go stale when a
 * book is re-read or its chapters change.
 */
data class AudiobookPlace(
    /** Zero-based, in reading order. */
    val chapterIndex: Int,
    val chapterCount: Int,
    /** 0 to 1 across the whole book, by the chapters' own lengths. */
    val fraction: Float,
) {
    /** The same fraction as the number the page shows. */
    val percent: Int get() = (fraction * 100f).toInt().coerceIn(0, 100)
}

/**
 * The place [fileName] and [positionMs] name, or null when the file is not one
 * of [chapters] - a book whose chapters have changed since the bookmark was
 * written, or a bookmark from another book entirely.
 */
fun audiobookPlace(
    fileName: String,
    positionMs: Long,
    chapters: List<AudiobookChapter>,
): AudiobookPlace? {
    if (chapters.isEmpty()) return null
    val index = chapters.indexOfFirst { it.fileName == fileName }
    if (index < 0) return null
    // A chapter with no length is left out of the total rather than counted as
    // zero, and a book that reports no lengths at all still has a place: the
    // chapter it is in, as a share of the chapters.
    val lengths = chapters.map { it.durationSec ?: 0 }
    val total = lengths.sum()
    if (total <= 0) {
        return AudiobookPlace(index, chapters.size, (index + 1).toFloat() / chapters.size)
    }
    val before = lengths.take(index).sum()
    val length = lengths[index]
    val inside = (positionMs / 1000L).toInt().let { if (length > 0) it.coerceIn(0, length) else 0 }
    val fraction = (before + inside).toFloat() / total.toFloat()
    return AudiobookPlace(index, chapters.size, fraction.coerceIn(0f, 1f))
}
