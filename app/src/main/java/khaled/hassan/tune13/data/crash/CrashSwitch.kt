package khaled.hassan.tune13.data.crash

/**
 * The crash-report switch, asked every time instead of copied once.
 *
 * [CrashReporter.install] runs before the saved settings have been read, so the
 * answer it could take there is the default and not the listener's: a copy made
 * then keeps sending for someone who has turned reports off. This holds the
 * question and asks it again on every use.
 *
 * A question that cannot be answered counts as no. Nothing else here can stop
 * a report that has already been written from leaving the phone, and a switch
 * that throws is not a reason to send.
 */
internal class CrashSwitch(private val source: () -> Boolean) {

    fun on(): Boolean = runCatching { source() }.getOrDefault(false)
}
