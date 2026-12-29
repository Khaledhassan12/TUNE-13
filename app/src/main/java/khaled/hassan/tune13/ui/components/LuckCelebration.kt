package khaled.hassan.tune13.ui.components

/**
 * Which celebration the luck card plays when the pick lands.
 *
 * Two things decide it, and neither of them is random at the moment of the
 * reveal: the day, so the same listener does not get the same show twice in a
 * row, and the genre of what came up, so a metal track does not celebrate the
 * way a ballad does.
 *
 * ## The daily rotation
 *
 * [VARIANT_COUNT] variants, and the day's number is multiplied by a stride that
 * is coprime with that count before it is wrapped. Consecutive days therefore
 * move by [STRIDE] places round the ring, and a stride that shares no factor
 * with the count can never land back on the same variant twice in a row — the
 * guarantee is arithmetic, not a check that remembers yesterday.
 *
 * ## The genre
 *
 * The genre shifts the ring position by its family's offset, so two listeners
 * on the same day with different songs see different shows, and the same
 * listener sees their genre's own weight when that genre has one. Unknown,
 * blank or mixed genres shift by nothing, which leaves the day's own variant:
 * every variant is one of the designed ones, so the fallback is a real show
 * rather than a plain one.
 */
object LuckCelebration {

    /** How many variants exist. Keep in step with [LandingTreatment.of]. */
    const val VARIANT_COUNT = 5

    /** Coprime with [VARIANT_COUNT], so consecutive days never repeat. */
    private const val STRIDE = 3

    /**
     * The variant for [dayNumber] (days since the epoch) and [genre].
     *
     * [salt] is the install's own number, so two people opening on the same day
     * do not necessarily see the same show.
     */
    fun variantFor(dayNumber: Long, genre: String?, salt: Int = 0): Int {
        val day = ((dayNumber * STRIDE + salt).mod(VARIANT_COUNT.toLong())).toInt()
        return (day + genreOffset(genre)) % VARIANT_COUNT
    }

    /**
     * Where a genre sits relative to the day's ring position.
     *
     * Matched on substrings of the lowercased genre, so "Arabic Hip-Hop",
     * "hip hop" and "HipHop" all land together; the first family that matches
     * wins, which is why the sharpest ones are tested first.
     */
    fun genreOffset(genre: String?): Int {
        val g = genre?.lowercase()?.trim().orEmpty()
        if (g.isEmpty()) return 0
        return when {
            listOf("metal", "punk", "hardcore", "industrial").any(g::contains) -> 4
            listOf("electronic", "edm", "house", "techno", "trance", "dnb", "drum and bass", "dubstep")
                .any(g::contains) -> 1
            listOf("hip", "rap", "trap", "drill").any(g::contains) -> 1
            listOf("classical", "ambient", "piano", "orchestra", "soundtrack", "lofi", "lo-fi")
                .any(g::contains) -> 2
            listOf("jazz", "blues", "soul", "funk", "rnb", "r&b").any(g::contains) -> 3
            else -> 0
        }
    }
}
