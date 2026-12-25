package khaled.hassan.tune13.data.luck

/**
 * Which of the card's lines to say this time.
 *
 * A card that says the same sentence every draw reads as a template, and a
 * template is the one thing this feature must not look like. Each line it can
 * say exists in several versions — the empty card in [EMPTY_LINES], every
 * reason in [REASON_VARIANTS] — and this decides which.
 *
 * Which one is a pure function of the draw's seed, so the card holds still
 * while it is being looked at: the same seed always says the same thing, a
 * recomposition never changes the sentence under the reader's eyes, and the
 * next draw moves on. Nothing here knows a string; the caller owns the words.
 */
object LuckCopy {

    /** How many versions of the empty card's line there are. */
    const val EMPTY_LINES = 6

    /** How many versions of each reason line there are. */
    const val REASON_VARIANTS = 2

    /** Which of the [EMPTY_LINES] lines the empty card says for [seed]. */
    fun emptyLine(seed: Int): Int = index(seed, EMPTY_LINES, salt = 0)

    /** Which of the [REASON_VARIANTS] lines a pick made for [reason] says. */
    fun reasonVariant(seed: Int, reason: LuckReason): Int =
        index(seed, REASON_VARIANTS, salt = reason.ordinal + 1)

    /**
     * [seed] folded down to one of [count], with [salt] keeping two lines drawn
     * from the same seed off each other's toes.
     *
     * The seed is mixed before it is folded rather than taken modulo directly:
     * consecutive draws differ by one, and a raw modulo would walk the lines in
     * order — the same rotation a template has, only slower. The constants are
     * the usual odd multipliers for a 32-bit mix; overflow is the point.
     */
    private fun index(seed: Int, count: Int, salt: Int): Int {
        var mixed = seed * -0x61c88647 + salt * 0x9e3779b9.toInt()
        mixed = mixed xor (mixed ushr 16)
        mixed *= -0x7a143595
        mixed = mixed xor (mixed ushr 13)
        return (mixed and Int.MAX_VALUE) % count
    }
}
