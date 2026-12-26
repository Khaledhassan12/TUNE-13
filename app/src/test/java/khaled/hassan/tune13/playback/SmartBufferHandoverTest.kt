package khaled.hassan.tune13.playback

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * [HandoverEngine] against a copy that grows while it is being read.
 *
 * The engine decides when a read comes from the buffered file and when it has
 * to go upstream, and a mistake there is not a wrong value anybody sees: it is
 * audio that glitches or stalls on a phone. These are the transitions, run on
 * the plain JVM with the file and the network replaced by byte arrays.
 */
class SmartBufferHandoverTest {

    private val payload = ByteArray(12) { it.toByte() }

    @Test
    fun `open and read are served from a complete copy`() {
        val copy = FakeBuffer(payload).apply { prefix = payload.size.toLong(); complete = true }
        val engine = HandoverEngine<String>(
            createUpstream = { FakeChannel(payload) },
            acquirePlayback = { copy },
        )

        assertEquals(payload.size.toLong(), engine.open(request(0)))
        assertTrue(engine.readingFromBuffer)
        assertArrayEquals(payload, readAll(engine))
    }

    @Test
    fun `a read that reaches the end of the copy continues upstream`() {
        val copy = FakeBuffer(payload).apply { prefix = 4 }
        val engine = HandoverEngine<String>(
            createUpstream = { FakeChannel(payload) },
            acquirePlayback = { copy },
        )

        // The track's total is known, so the whole remaining length is
        // reported even though only four bytes are on disk.
        assertEquals(payload.size.toLong(), engine.open(request(0)))
        assertArrayEquals(payload, readAll(engine))
        assertFalse(engine.readingFromBuffer)
    }

    @Test
    fun `a copy that fills mid-read takes over from upstream`() {
        val copy = FakeBuffer(payload)
        val opened = mutableListOf<String>()
        val engine = HandoverEngine<String>(
            createUpstream = { FakeChannel(payload) },
            acquirePlayback = { copy },
            onEvent = { message, _ -> opened += message },
            checkBytesFor = { 4L },
        )

        engine.open(request(0))
        assertFalse(engine.readingFromBuffer)

        // The copy completes while the first check window is being played.
        copy.prefix = payload.size.toLong()
        copy.complete = true
        val first = ByteArray(4)
        assertEquals(4, engine.read(first, 0, 4))

        val second = ByteArray(4)
        assertEquals(4, engine.read(second, 0, 4))
        assertTrue(engine.readingFromBuffer)
        assertArrayEquals(payload.copyOfRange(4, 8), second)
        assertTrue(opened.any { it.contains("from local buffer") })
    }

    @Test
    fun `a copy that refuses to open leaves the read upstream`() {
        val engine = HandoverEngine<String>(
            createUpstream = { FakeChannel(payload) },
            acquirePlayback = { null },
        )

        assertEquals(payload.size.toLong(), engine.open(request(0)))
        assertFalse(engine.readingFromBuffer)
        assertArrayEquals(payload, readAll(engine))
    }

    @Test
    fun `an upstream that fails at open is served from the range it requested`() {
        val copy = FakeBuffer(payload).apply { fillOnRequest = 8 }
        val engine = HandoverEngine<String>(
            createUpstream = { FakeChannel(payload).apply { failOnOpen = true } },
            acquirePlayback = { copy },
            // The seek-ahead length is the provider's to shape; without one the
            // engine asks for zero bytes, which no copy job would ever fetch.
            rangeRequestBytesFor = { _, _ -> 8L },
        )

        // Nothing is buffered at byte 4, so the engine asks for that range and
        // opens upstream at the same offset; the fetch lands before the open
        // fails, and the read continues locally instead of stopping.
        assertEquals(payload.size - 4L, engine.open(request(4)))
        assertTrue(engine.readingFromBuffer)
        assertEquals(listOf(4L to 8L), copy.requested)
        assertArrayEquals(payload.copyOfRange(4, 12), readExactly(engine, 8))
    }

    @Test
    fun `close releases both the copy and the upstream source`() {
        val copy = FakeBuffer(payload).apply { prefix = payload.size.toLong(); complete = true }
        val engine = HandoverEngine<String>(
            createUpstream = { FakeChannel(payload) },
            acquirePlayback = { copy },
        )

        engine.open(request(0))
        engine.close()
        assertTrue(copy.closed)
        assertFalse(engine.readingFromBuffer)
        assertEquals(-1, engine.read(ByteArray(4), 0, 4))
    }

    private fun request(position: Long) =
        HandoverRequest("tune13://watch?v=abc&clen=${payload.size}", position, -1, "key")

    private fun readAll(engine: HandoverEngine<String>): ByteArray = readExactly(engine, payload.size)

    private fun readExactly(engine: HandoverEngine<String>, size: Int): ByteArray {
        val out = ByteArray(size)
        var read = 0
        while (read < size) {
            val count = engine.read(out, read, size - read)
            if (count <= 0) break
            read += count
        }
        return out
    }

    /** The buffered copy: a payload, how much of it is on disk, and nothing else. */
    private class FakeBuffer(
        private val payload: ByteArray,
        override val totalBytes: Long = payload.size.toLong(),
    ) : BufferedPlayback {
        var prefix = 0L
        override var complete = false
        /** Bytes to make available as soon as a range is asked for, as the copy job would. */
        var fillOnRequest = 0L
        val requested = mutableListOf<Pair<Long, Long>>()
        var closed = false

        override val availablePrefix: Long get() = prefix

        override fun availableFrom(position: Long): Long {
            if (position < 0) return 0
            return (minOf(prefix, payload.size.toLong()) - position).coerceAtLeast(0)
        }

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
            if (position >= payload.size) return -1
            val available = availableFrom(position)
            if (available <= 0) return 0
            val take = minOf(length.toLong(), available).toInt()
            System.arraycopy(payload, position.toInt(), buffer, offset, take)
            return take
        }

        override fun requestRange(position: Long, length: Long) {
            requested += position to length
            if (fillOnRequest > 0) prefix = maxOf(prefix, position + fillOnRequest)
        }

        override fun close() {
            closed = true
        }
    }

    /** The upstream source: the same payload, read forward from wherever it opens. */
    private class FakeChannel(private val payload: ByteArray) : HandoverChannel<String> {
        var failOnOpen = false
        private var position = 0
        private var limit = payload.size

        override fun open(key: String, position: Long, length: Long): Long {
            if (failOnOpen) throw IOException("upstream refused")
            this.position = position.toInt()
            limit = if (length >= 0) {
                minOf(payload.size.toLong(), position + length).toInt()
            } else {
                payload.size
            }
            return (limit - this.position).toLong()
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (position >= limit) return -1
            val take = minOf(length, limit - position)
            System.arraycopy(payload, position, buffer, offset, take)
            position += take
            return take
        }

        override fun close() = Unit
    }
}
