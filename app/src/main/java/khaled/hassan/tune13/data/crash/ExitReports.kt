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

    /**
     * How much of a native tombstone is kept. Larger than [MAX_CHARS] because a
     * tombstone's most useful part - the memory map that names every loaded
     * library - is at the end, and 32 KB of it is not enough to reach it.
     */
    private const val NATIVE_MAX_CHARS = 36000

    private const val OUR_PACKAGE = "khaled.hassan.tune13"

    /**
     * The body of a stop report, from the trace Android kept for us.
     *
     * A Java crash's trace is text. A native crash's is not: on Android 12 and
     * up `ApplicationExitInfo.getTraceInputStream` hands back the tombstone as a
     * protobuf, and reading that as text turned it into a wall of half-words -
     * the frames, the thread that faulted and the list of loaded libraries all
     * went with it. So a native trace is reduced to the printable strings it
     * carries, which is where the symbols and the library paths live, and it is
     * not trimmed by line count: the map that names the libraries sits at the
     * end of it.
     */
    fun bodyFor(reason: Int, trace: ByteArray?): String {
        if (trace == null || trace.isEmpty()) return ""
        return if (reason == REASON_CRASH_NATIVE) {
            val text = printableStrings(trace)
            if (text.length <= NATIVE_MAX_CHARS) text else text.substring(0, NATIVE_MAX_CHARS)
        } else {
            trimTrace(String(trace, Charsets.UTF_8))
        }
    }

    /** Every run of printable text in [bytes], one per line. */
    private fun printableStrings(bytes: ByteArray, minimum: Int = 4): String {
        val out = StringBuilder(bytes.size / 3)
        val run = StringBuilder(128)
        for (byte in bytes) {
            val code = byte.toInt() and 0xFF
            if (code in 0x20..0x7E || code == 0x09) {
                run.append(code.toChar())
            } else {
                if (run.length >= minimum) out.append(run).append('\n')
                run.setLength(0)
            }
        }
        if (run.length >= minimum) out.append(run).append('\n')
        return out.toString()
    }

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
