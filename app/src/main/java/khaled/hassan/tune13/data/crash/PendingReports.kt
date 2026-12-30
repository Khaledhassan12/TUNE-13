package khaled.hassan.tune13.data.crash

import java.io.File

/**
 * The folder a report waits in when it could not be sent, and how much may wait
 * there.
 *
 * Writing first and sending second is what keeps a crash from being lost, but a
 * folder with no ceiling grows for as long as the phone stays offline, and
 * every start reads the whole of it. The oldest report goes first once either
 * limit is reached: the newest crash is the one still worth reading.
 */
internal object PendingReports {

    /** How many reports may wait. */
    const val MAX_COUNT = 50

    /** How much room they may take together. */
    const val MAX_BYTES = 2L * 1024 * 1024

    /**
     * Drops the oldest reports until both limits hold. Files are named by the
     * millisecond they were written, so name order is write order.
     */
    fun prune(folder: File) {
        val waiting = folder.listFiles()?.sortedBy { it.name } ?: return
        var count = waiting.size
        var bytes = waiting.sumOf { it.length() }
        for (file in waiting) {
            if (count <= MAX_COUNT && bytes <= MAX_BYTES) return
            val size = file.length()
            if (file.delete()) {
                count--
                bytes -= size
            }
        }
    }

    /** Removes the folder and everything waiting in it. */
    fun discard(folder: File) {
        folder.deleteRecursively()
    }
}
