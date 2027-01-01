package khaled.hassan.tune13.ui.components

/**
 * How many tabs may stay composed, in arithmetic that can be checked without a
 * phone.
 *
 * Keeping a tab alive is not free and it is not paid in frames: it is paid in
 * heap. The covers a tab has on screen are bitmaps that Coil's memory cache
 * holds — and a tab that is still composed holds them itself, so they are
 * exactly the bitmaps the cache is no longer allowed to take back when the cap
 * is reached. Keeping tabs alive therefore spends memory *outside* the cap that
 * [khaled.hassan.tune13.Tune13Application] sets for covers, which is why the
 * number of tabs is decided by the same heap number that cap is decided by,
 * and never by raising the cap: the cap exists so the system does not kill the
 * app in the background for the covers it kept.
 *
 * What one kept tab is worth, on a phone-sized screen: a page shows six to ten
 * cards at once, and a card's cover is about half a megabyte decoded, so a kept
 * tab is in the region of five megabytes of un-evictable bitmap on top of its
 * composition.
 *
 *   - A heap of 256MB or more (a phone with room) keeps three: the tab on
 *     screen and the two it was left for. Home, Library and Search — the three
 *     he moves between — are then all still built, which is the whole of the
 *     gain.
 *   - Below that, and on any phone that calls itself low-RAM, two: the tab on
 *     screen and the one it was left for, which is the pair a listener actually
 *     moves between. Fifteen megabytes of covers no cache may reclaim, next to
 *     a cover cache of about twenty-five, is the point at which the memory
 *     starts costing more than the frames it saves.
 *   - A phone that will not say what it has is treated as the smaller one.
 *
 * Three is also the ceiling for another reason: past it the tab that would be
 * dropped is the one visited longest ago, so a fourth tab buys a return to a
 * page he is least likely to want back, at the price of the one he left first.
 */
internal object TabKeepAliveRules {

    /**
     * Whether a visited tab stays composed at all.
     *
     * Off in this build. A kept tab is drawn under the page, inside the box
     * that owns the haze source, and that extra wrapper is the one thing this
     * release added to the draw path the glass samples - the path that stops
     * the app on a phone whose driver faults there. The feature comes back when
     * it can be done without sitting between the page and the blur.
     */
    const val KEEP_ALIVE_ENABLED = false

    /** Kept on a phone with room: the tab on screen and the two before it. */
    const val ROOMY = 3

    /** Kept on a phone without it: the tab on screen and the one before it. */
    const val TIGHT = 2

    /**
     * The heap this is decided on, in megabytes.
     *
     * The same 256MB line the cover cache uses — above it the app holds a
     * quarter of the heap in covers rather than a fifth, and it is that quarter
     * that pays for a third kept tab.
     */
    const val ROOMY_HEAP_MB = 256

    fun aliveTabs(lowRamDevice: Boolean, memoryClassMb: Int): Int =
        if (lowRamDevice || memoryClassMb < ROOMY_HEAP_MB) TIGHT else ROOMY
}
