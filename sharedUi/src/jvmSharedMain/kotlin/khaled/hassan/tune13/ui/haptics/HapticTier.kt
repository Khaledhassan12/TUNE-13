package khaled.hassan.tune13.ui.haptics

/**
 * Which of the vibrator's three ways of being driven a phone gets.
 *
 * Chosen from what the device reports about itself rather than from the API
 * level alone: the API level says what the platform can *describe*, not what
 * the motor under it can render.
 */
enum class HapticTier {
    /** Real primitives, handed to the vibrator as a composition. */
    COMPOSITION,

    /** A waveform with a strength for each pulse. */
    WAVEFORM,

    /** A waveform of on and off timings only, for a motor with one volume. */
    PLAIN_WAVEFORM,
}

/**
 * The best tier [sdkInt] and the device's own answers support.
 *
 * [hasAmplitudeControl] decides the most on the phones this app meets in the
 * field. A composition is only ever rendered by a resonant actuator, so a phone
 * that reports no amplitude control is driving an ERM, and several ERM phones
 * (Xiaomi and MediaTek boards among them) still answer "all primitives
 * supported" and then play nothing at all: the effect is accepted, the request
 * succeeds, and the phone stays still. Primitives are therefore asked for only
 * where the motor can also scale them, and everything else gets a waveform,
 * which every vibrator can play.
 *
 * What this does not cover: a phone that reports amplitude control *and*
 * primitive support and still cannot render them, because its board is an ERM
 * behind a HAL that answers for an LRA. No public API tells the two apart, so
 * that phone keeps the composition tier and may stay silent. It is the one
 * case this ladder cannot see, and it is not the common one.
 */
fun hapticTier(
    sdkInt: Int,
    hasAmplitudeControl: Boolean,
    primitivesSupported: Boolean,
): HapticTier = when {
    sdkInt >= 30 && hasAmplitudeControl && primitivesSupported -> HapticTier.COMPOSITION
    hasAmplitudeControl -> HapticTier.WAVEFORM
    else -> HapticTier.PLAIN_WAVEFORM
}
