/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.data.audiobooks

/**
 * How much time he has actually heard, worked out from where the player says it is.
 *
 * A bookmark keeps a position, not a stopwatch. The position jumps forward when he
 * drags the bar, and it holds still while he is paused, so a difference between two
 * samples is only listening when it is the small forward step the player reports while
 * audio is coming out - about a second at a time. A step of ten seconds or more is the
 * listener moving the bar, and a step backwards is the same; neither is time heard, and
 * neither is counted.
 *
 * A chapter change is skipped for the same reason: the next file starts at zero, so the
 * step from the end of one chapter to the start of the next describes nothing heard.
 *
 * The total is kept in memory between writes. The bookmark file is rewritten every few
 * seconds while a book plays (see [AudiobookProgress.record]); the seconds heard since
 * the last write wait here rather than being written one at a time.
 */
internal class AudiobookListening {

    private var book: String? = null
    private var file: String? = null
    private var positionMs = 0L
    private var pendingMs = 0L

    /** Starts following [book], in [file] at [positionMs], counting nothing yet. */
    @Synchronized
    fun anchor(book: String, file: String, positionMs: Long) {
        this.book = book
        this.file = file
        this.positionMs = positionMs
        pendingMs = 0L
    }

    /** Forgets [bookId], when it is the book being followed; another book is left alone. */
    @Synchronized
    fun forget(bookId: String) {
        if (book != bookId) return
        reset()
    }

    /** Forgets whatever is being followed, for a list of bookmarks that is replaced whole. */
    @Synchronized
    fun reset() {
        book = null
        file = null
        positionMs = 0L
        pendingMs = 0L
    }

    /**
     * Takes one sample of the player and returns the time heard since the last write:
     * what this sample added, on top of what earlier samples have added since then.
     * [commit] is the caller saying it wrote that time down.
     */
    @Synchronized
    fun sample(book: String, file: String, positionMs: Long): Long {
        if (book == this.book && file == this.file) {
            val step = positionMs - this.positionMs
            if (step in 1 until MAX_STEP_MS) pendingMs += step
        }
        this.book = book
        this.file = file
        this.positionMs = positionMs
        return pendingMs
    }

    /** The time heard but not yet written, after the bookmark carrying it was saved. */
    @Synchronized
    fun commit(): Long = pendingMs.also { pendingMs = 0L }

    companion object {
        /**
         * The longest step that is listening rather than a seek. The player reports
         * about once a second; ten seconds of movement between two reports is the
         * listener moving the bar, however the audio got there.
         */
        const val MAX_STEP_MS = 10_000L
    }
}
