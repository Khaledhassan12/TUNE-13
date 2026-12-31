package khaled.hassan.tune13.data.crash

/**
 * Startup steps that failed before anybody could be told.
 *
 * A store that throws while the app is starting does not crash it: the step
 * runner logs the failure and carries on with the rest, which is the right
 * behaviour and also why a broken feature can go unnoticed for weeks - nothing
 * crashed, so there is nothing to report. This holds those failures until the
 * saved settings have been read, which is the first moment the crash-report
 * switch can answer, and then they leave as reports of their own.
 *
 * Small on purpose: a phone where every step fails writes one entry per step,
 * and there are only a handful of steps.
 */
internal object StartupFailures {

    /** How many are kept before the oldest is dropped. */
    const val CAPACITY = 12

    private val entries = ArrayDeque<String>(CAPACITY)

    fun add(step: String, stack: String) {
        synchronized(entries) {
            if (entries.size == CAPACITY) entries.removeFirst()
            entries.addLast(step + "\n" + stack)
        }
    }

    /** Everything waiting, oldest first, and the buffer is empty afterwards. */
    fun takeAll(): List<String> = synchronized(entries) {
        val all = entries.toList()
        entries.clear()
        all
    }

    fun size(): Int = synchronized(entries) { entries.size }
}
