package khaled.hassan.tune13.download

/**
 * Whether the recovery work for the queue in progress has to be enqueued.
 *
 * One unique WorkManager request covers the whole queue, and scheduling it again
 * per track made a 300-track album 300 cancel-and-replace transactions on the
 * same request — each one throwing away the work that exists to recover the
 * queue if the process dies, and resetting its backoff. Only the first track
 * into an empty queue needs it.
 *
 * A schedule that fails is retried by the next track rather than remembered as
 * done, and the state resets when the queue drains, so the next batch schedules
 * its own.
 */
internal class RecoveryScheduleState {

    @Volatile
    private var scheduled = false

    fun needsSchedule(): Boolean = !scheduled

    fun markScheduled(ok: Boolean) {
        scheduled = ok
    }

    fun markDrained() {
        scheduled = false
    }
}
