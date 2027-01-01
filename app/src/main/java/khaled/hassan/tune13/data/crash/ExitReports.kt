package khaled.hassan.tune13.data.crash

/**
 * The stops the app did not see coming, in the terms a report can carry.
 *
 * A crash goes through [CrashReporter]'s handler. An ANR, a native crash, or a
 * process the system killed for memory does not: the process is gone before any
 * of our code runs, and the only record is the one Android keeps for us. That
 * record is read at the next start, and this file is the part of the reading
 * that can be tested without a phone: which reasons are worth a report, and how
 * much of a trace is worth keeping.
 *
 * The reason numbers are ApplicationExitInfo's own constants, written out
 * rather than imported so this file stays plain Kotlin: the API itself is
 * Android 11 and up, and a class that imports it cannot be loaded on an older
 * phone even if it is never called there.
 */
internal object ExitReports {

    /** ApplicationExitInfo.REASON_ANR: the app stopped answering. */
    private const val REASON_ANR = 6

    /** ApplicationExitInfo.REASON_CRASH_NATIVE: a native crash, below our handler. */
    private const val REASON_CRASH_NATIVE = 5

    /** ApplicationExitInfo.REASON_LOW_MEMORY: the system killed it for room. */
    private const val REASON_LOW_MEMORY = 3

    /** ApplicationExitInfo.REASON_SIGNALED: something sent it a fatal signal. */
    private const val REASON_SIGNALED = 2

    /**
     * REASON_CRASH is deliberately absent: that one reached our own handler and
     * was already written, and reporting it twice would double every crash.
     * REASON_USER_REQUESTED and REASON_EXIT_SELF are the listener or the app
     * leaving on purpose, which is not a fault. Everything else is unknown and
     * is left alone rather than guessed at.
     */
    fun kindFor(reason: Int): String? = when (reason) {
        REASON_ANR -> "anr"
        REASON_CRASH_NATIVE, REASON_LOW_MEMORY, REASON_SIGNALED -> "stop"
        else -> null
    }

    /** The reason in words, for the first line of the report's stack. */
    fun nameFor(reason: Int): String = when (reason) {
        REASON_ANR -> "anr"
        REASON_CRASH_NATIVE -> "native crash"
        REASON_LOW_MEMORY -> "killed for memory"
        REASON_SIGNALED -> "killed by a signal"
        else -> "reason $reason"
    }

    /**
     * What the report says about the process that died, in megabytes.
     *
     * The platform's own figures are longs; they are megabytes here.
     *
     * Android's exit record keeps the killed process's own memory, which is the
     * only figure that can explain an eviction: the process writing this report
     * has a heap of its own and quoting that instead would say nothing about the
     * one that was taken. Both arrive in kilobytes and both are read as -1 when
     * the platform did not keep them, so a report never carries a zero that
     * would be read as "it was holding nothing".
     */
    fun megabytes(kilobytes: Long): Int = if (kilobytes <= 0L) -1 else (kilobytes / 1024L).toInt()

    /**
     * How important the dead process was, in words.
     *
     * The number is ActivityManager.RunningAppProcessInfo's own scale, and it is
     * the difference between an app killed while it was playing in the
     * background service the listener asked for and one killed after being left
     * alone: a music player that is taken at `visible` is a different bug from
     * one taken at `cached`, and the number alone does not say which.
     */
    fun importanceName(importance: Int): String = when (importance) {
        100 -> "foreground"
        125 -> "visible"
        170 -> "foreground service"
        180 -> "bound foreground service"
        200 -> "perceptible"
        230 -> "bound"
        250 -> "service"
        300 -> "cached"
        else -> "unknown"
    }

    /**
     * The first line of a stop report: why it stopped, and what it was holding.
     *
     * The first colon keeps the reason where the grouped read can find it (see
     * the intake's fingerprint), and the figures follow in a form a person can
     * read down a column. A figure the platform did not give is left out rather
     * than printed as -1, because a line that says "pss -1MB" invites somebody
     * to believe it.
     */
    fun firstLine(reason: Int, pssKb: Long, rssKb: Long, importance: Int): String {
        val head = "app stopped: " + nameFor(reason)
        val pss = megabytes(pssKb)
        val rss = megabytes(rssKb)
        val parts = buildList {
            if (pss >= 0) add("pss " + pss + "MB")
            if (rss >= 0) add("rss " + rss + "MB")
            if (importance >= 0) add("importance " + importance + " (" + importanceName(importance) + ")")
        }
        return if (parts.isEmpty()) head else head + "; " + parts.joinToString(", ")
    }

    /**
     * How much of a trace is kept.
     *
     * An ANR trace is every thread in the process and can run to hundreds of
     * kilobytes, which is far past what the intake accepts and far more than is
     * worth reading. The head of the trace is where the reason and the main
     * thread are, so the first [HEAD_LINES] lines are kept whole; after that only
     * our own frames survive, because those are the ones that can be fixed.
     */
    const val HEAD_LINES = 120
    const val MAX_CHARS = 32768

    private const val OUR_PACKAGE = "khaled.hassan.tune13"

    fun trimTrace(trace: String): String {
        if (trace.isEmpty()) return ""
        val lines = trace.lineSequence().toList()
        val kept = ArrayList<String>(minOf(lines.size, HEAD_LINES * 2))
        lines.forEachIndexed { index, line ->
            if (index < HEAD_LINES || line.contains(OUR_PACKAGE)) kept.add(line)
        }
        val joined = kept.joinToString("\n")
        return if (joined.length <= MAX_CHARS) joined else joined.substring(0, MAX_CHARS)
    }
}
