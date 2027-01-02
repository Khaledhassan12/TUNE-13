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

    /**
     * The layer a tab is drawn on: the tab on screen on the app's own, a tab that is not on
     * screen behind it.
     *
     * It must never be above the app's own layer. The floating bars are Haze surfaces that
     * sample the page through the source the page is drawn into, and Haze only samples what
     * sits at or below the effect that reads it. A tab lifted to a higher layer takes the whole
     * page out of the bars' reach, and a Haze surface with nothing to sample draws nothing at
     * all - not even its own fill - so the bars came out with no surface: the page read straight
     * through them, at full colour, unblurred. That is the transparent bar 1.23.0 shipped, and
     * the keep-alive brought it back in 1.23.7.
     *
     * Ordering is still what it was: the tab on screen is above the tabs it is kept beside, and
     * a tap is tested against it first. Only the value changed - from a layer above the app to
     * the app's own.
     */
    fun tabLayer(onScreen: Boolean): Float = if (onScreen) 0f else -1f
}
