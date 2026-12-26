package khaled.hassan.tune13.ui.lockscreen

/**
 * Whether every switch the lock screen player needs is on, decided from the
 * four answers alone.
 *
 * The player is an activity started by the playback service the moment the
 * screen goes off, and two separate things have to allow that:
 *
 * - **Display over other apps.** Android 10 and later refuse a start from the
 *   background unless the app holds this access. It is the documented
 *   exemption, and the one a music app can ask for; a full-screen-intent
 *   notification is reserved for calls and alarms.
 * - **MIUI / HyperOS's own two switches**, "Show on lock screen" and "Display
 *   pop-up windows while running in the background". They are off for every
 *   app until someone turns them on, and while they are off `setShowWhenLocked`
 *   and a background start both quietly do nothing.
 *
 * The second pair only exists on MIUI, so every other ROM is granted on the
 * first answer alone. Kept apart from [LockScreenAccess] — which is the part
 * that has to ask Android — so the decision itself can be tested without a
 * device that is willing to turn its own switches off.
 */
internal fun granted(
    canDrawOverlays: Boolean,
    isMiui: Boolean,
    showOnLock: Boolean,
    backgroundStart: Boolean,
): Boolean = canDrawOverlays && (!isMiui || (showOnLock && backgroundStart))
