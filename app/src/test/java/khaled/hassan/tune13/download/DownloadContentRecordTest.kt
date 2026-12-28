package khaled.hassan.tune13.download

import khaled.hassan.tune13.download.DownloadStore.ContentFingerprint
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A `content://` record is only trusted for the row it was written against.
 *
 * An exported download is recorded as `content://media/external/audio/media/<id>`,
 * and that id belongs to the device rather than to this app: the same id names a
 * different file on another phone, and can name a different one here once the
 * row it pointed at was deleted and the id handed out again. The record carries
 * what the store said about the row at the time, and a row that disagrees is not
 * this file — the app would otherwise play a stranger's track under the saved
 * song's name, and the row's delete would remove it.
 *
 * The one thing these must not do is call a record missing on a bad guess: an
 * unaskable row is "unknown", and [DownloadStore.exists] still has the last
 * word.
 */
class DownloadContentRecordTest {

    private val uri = "content://media/external/audio/media/4211"

    @Test
    fun `the row that was recorded is trusted`() {
        assertTrue(
            Downloads.contentRecordTrusted(
                uri = uri,
                expectedName = "Song.flac",
                expectedAddedSeconds = 1_700_000_000L,
                row = ContentFingerprint("Song.flac", 1_700_000_000L),
            ),
        )
    }

    @Test
    fun `another file behind the same id is not`() {
        assertFalse(
            "the id is the device's, and here it names a file this app never wrote",
            Downloads.contentRecordTrusted(
                uri = uri,
                expectedName = "Song.flac",
                expectedAddedSeconds = 1_700_000_000L,
                row = ContentFingerprint("Someone Else.mp3", 1_800_000_000L),
            ),
        )
    }

    @Test
    fun `a different creation time alone is enough to disown it`() {
        assertFalse(
            Downloads.contentRecordTrusted(
                uri = uri,
                expectedName = "Song.flac",
                expectedAddedSeconds = 1_700_000_000L,
                row = ContentFingerprint("Song.flac", 1_800_000_000L),
            ),
        )
    }

    @Test
    fun `a different name alone is enough to disown it`() {
        assertFalse(
            Downloads.contentRecordTrusted(
                uri = uri,
                expectedName = "Song.flac",
                expectedAddedSeconds = 1_700_000_000L,
                row = ContentFingerprint("Song (2).flac", 1_700_000_000L),
            ),
        )
    }

    @Test
    fun `a record written before the fingerprint existed is left as it was`() {
        assertTrue(
            "nothing to compare is not evidence of a mismatch",
            Downloads.contentRecordTrusted(uri, expectedName = null, expectedAddedSeconds = null, row = ContentFingerprint("Other.mp3", 5L)),
        )
    }

    @Test
    fun `an unaskable row is not a mismatch`() {
        assertTrue(
            Downloads.contentRecordTrusted(uri, "Song.flac", 1_700_000_000L, row = null),
        )
    }

    @Test
    fun `a file uri needs no fingerprint`() {
        assertTrue(
            Downloads.contentRecordTrusted("file:///music/a.flac", null, null, row = null),
        )
    }
}
