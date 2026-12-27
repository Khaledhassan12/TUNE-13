package khaled.hassan.tune13.data.audiobooks

/**
 * What a book card says about where he got to, or null when the card is only a
 * cover, a title and an author.
 *
 * A card is small and a shelf is a rhythm, so a card grows its third line - and
 * the hairline over its cover - only for a book he has actually opened and that
 * the page can measure. A book he has never opened keeps the two lines it has
 * always had, which is what stops the catalogue, Home and the Library growing a
 * ragged extra row: most of the catalogue is books nobody has started.
 */
data class AudiobookCardPlace(
    /** Zero-based, in reading order. */
    val chapterIndex: Int,
    val chapterCount: Int,
    /**
     * The share of the book heard, or null when a chapter's length is unknown
     * and no honest figure can be given. No figure, no hairline: the line is
     * where the number goes, and a track over the cover would claim a
     * measurement the page does not have.
     */
    val percent: Int?,
) {
    /** The hairline's fill, 0 to 1, when there is a share to draw. */
    val bar: Float? get() = percent?.let { it / 100f }
}

/**
 * The card place of the book whose bookmark is at [fileName], [positionMs],
 * read against [chapters] - the chapters the page is holding for the book, or
 * the ones the bookmark kept.
 *
 * Null when the book has never been opened ([fileName] is null), and when the
 * bookmark's chapter is not one of [chapters]: the same refusal
 * [audiobookPlace] makes, because a place worked out against another book's
 * chapters is worse than no place at all.
 */
fun audiobookCardPlace(
    fileName: String?,
    positionMs: Long,
    chapters: List<AudiobookChapterMark>,
): AudiobookCardPlace? {
    val place = fileName?.let { audiobookPlace(it, positionMs, chapters) } ?: return null
    return AudiobookCardPlace(
        chapterIndex = place.chapterIndex,
        chapterCount = place.chapterCount,
        percent = if (place.measured) place.percent else null,
    )
}
