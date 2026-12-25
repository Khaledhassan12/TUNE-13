package khaled.hassan.tune13.luck

import khaled.hassan.tune13.data.luck.LuckCandidate
import khaled.hassan.tune13.data.luck.LuckCopy
import khaled.hassan.tune13.data.luck.LuckKind
import khaled.hassan.tune13.data.luck.LuckLibrary
import khaled.hassan.tune13.data.luck.LuckPicker
import khaled.hassan.tune13.data.luck.LuckPlace
import khaled.hassan.tune13.data.luck.LuckReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules the card's draw is allowed to make, pinned one at a time.
 *
 * Every test states its own clock and its own numbers, so nothing here depends
 * on the machine's date or on a real listening history.
 */
class LuckPickerTest {

    private val now = 1_700_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun song(
        id: String,
        plays: Int = 1,
        listenedMs: Long = 10L * 60 * 1000,
        lastPlayedMs: Long = now - 2 * day,
        kind: LuckKind = LuckKind.SONG,
        place: LuckPlace? = null,
    ) = LuckCandidate(
        kind = kind,
        id = id,
        title = "title $id",
        subtitle = "artist $id",
        plays = plays,
        listenedMs = listenedMs,
        lastPlayedMs = lastPlayedMs,
        place = place,
    )

    private fun library(vararg candidates: LuckCandidate, recent: List<String> = emptyList()) =
        LuckLibrary(candidates = candidates.toList(), recentIds = recent, seed = 1, nowMs = now)

    // ── Determinism ─────────────────────────────────────────────────────────

    @Test
    fun theSamePoolAndSeedGiveTheSamePick() {
        val pool = library(song("a", plays = 5), song("b", plays = 2), song("c", plays = 9))
        val first = LuckPicker.pick(pool, seed = 42)
        val second = LuckPicker.pick(pool, seed = 42)
        assertEquals(first?.candidate?.id, second?.candidate?.id)
        assertEquals(first?.reason, second?.reason)
    }

    @Test
    fun differentSeedsMoveTheDraw() {
        // Twelve evenly matched things, so a run of one answer is not the odds.
        val pool = library(*(0 until 12).map { song("s$it", plays = 2) }.toTypedArray())
        val drawn = (0 until 12).mapNotNull { LuckPicker.pick(pool, seed = it)?.candidate?.id }.toSet()
        assertTrue("one seed should not decide every draw, got $drawn", drawn.size > 1)
    }

    @Test
    fun theDaySeedChangesWithTheDay() {
        assertNotEquals(LuckPicker.daySeed(20_000), LuckPicker.daySeed(20_001))
        assertEquals(LuckPicker.daySeed(20_000), LuckPicker.daySeed(20_000))
    }

    // ── What is never handed back ───────────────────────────────────────────

    @Test
    fun whatJustPlayedIsHeldBack() {
        val recent = (0 until LuckPicker.RECENT_PLAYS_HELD_BACK).map { "recent$it" }
        val pool = library(
            song("old", plays = 40),
            song("older", plays = 30),
            song("forgotten", plays = 0, lastPlayedMs = now - 400 * day),
            *recent.map { song(it, plays = 100) }.toTypedArray(),
            recent = recent,
        )
        // Enough seeds that a rule about odds would have broken by now.
        repeat(300) { seed ->
            val picked = LuckPicker.pick(pool, seed = seed)
            assertTrue("seed $seed handed back ${picked?.candidate?.id}", picked?.candidate?.id !in recent)
        }
    }

    @Test
    fun whatTheCardAlreadyShowedIsNotOfferedAgain() {
        val pool = library(song("a", plays = 5), song("b", plays = 5), song("c", plays = 5))
        val shown = setOf("song:a", "song:b")
        repeat(100) { seed ->
            val picked = LuckPicker.pick(pool, seed = seed, exclude = shown)
            assertEquals("c", picked?.candidate?.id)
        }
    }

    @Test
    fun aShortHistoryStillOffersSomething() {
        // Everything it knows about has just played. A repeat beats no card.
        val pool = library(song("a"), song("b"), recent = listOf("a", "b"))
        assertTrue(LuckPicker.pick(pool, seed = 3) != null)
    }

    @Test
    fun nothingToOfferGivesNothing() {
        assertNull(LuckPicker.pick(LuckLibrary(nowMs = now), seed = 1))
        val pool = library(song("a"))
        assertNull(LuckPicker.pick(pool, seed = 1, exclude = setOf("song:a")))
    }

    // ── Weighting ───────────────────────────────────────────────────────────

    @Test
    fun whatIsPlayedMoreComesUpMore() {
        val pool = library(
            song("favourite", plays = 60, listenedMs = 40L * 60 * 60 * 1000),
            song("once", plays = 1, listenedMs = 3L * 60 * 1000),
        )
        val wins = (0 until 400).count { LuckPicker.pick(pool, seed = it)?.candidate?.id == "favourite" }
        assertTrue("a favourite should dominate, won $wins of 400", wins > 300)
    }

    @Test
    fun oneHeavyThingDoesNotTakeEveryDraw() {
        val pool = library(
            song("heavy", plays = 5_000, listenedMs = 500L * 60 * 60 * 1000),
            song("light", plays = 1, listenedMs = 2L * 60 * 1000),
        )
        val wins = (0 until 400).count { LuckPicker.pick(pool, seed = it)?.candidate?.id == "light" }
        assertTrue("the log scale should keep the light one alive, won $wins of 400", wins > 10)
    }

    @Test
    fun timeSpentCountsAlongsidePlayCount() {
        val pool = library(
            song("oneLongListen", plays = 1, listenedMs = 12L * 60 * 60 * 1000),
            song("aFewShortOnes", plays = 2, listenedMs = 6L * 60 * 1000),
        )
        val wins = (0 until 400).count { LuckPicker.pick(pool, seed = it)?.candidate?.id == "oneLongListen" }
        assertTrue("hours should outweigh a couple of short plays, won $wins of 400", wins > 200)
    }

    // ── The forgotten slice ─────────────────────────────────────────────────

    @Test
    fun forgottenThingsComeBack() {
        val pool = library(
            *((0 until 20).map { song("current$it", plays = 10) }).toTypedArray(),
            song("forgotten", plays = 1, lastPlayedMs = now - 200 * day),
        )
        val wins = (0 until 400).count { LuckPicker.pick(pool, seed = it)?.candidate?.id == "forgotten" }
        // One draw in four is meant to come from the forgotten slice, where it
        // is the only thing there.
        assertTrue("a forgotten track should resurface, won $wins of 400", wins > 60)
    }

    @Test
    fun aCandidateWithNothingBehindItIsNeverPicked() {
        // Nothing played, nothing listened to: no weight to draw on and nothing
        // true to say about it, so it is not part of the pool at all.
        val pool = library(song("real", plays = 3), song("empty", plays = 0, listenedMs = 0, lastPlayedMs = 0))
        repeat(200) { seed ->
            assertNotEquals("empty", LuckPicker.pick(pool, seed = seed)?.candidate?.id)
        }
    }

    @Test
    fun aMissingTimestampIsNotSilence() {
        // A month written before the history kept a time has no number to read.
        // It is not evidence of a long silence, so it is not called forgotten.
        val pool = library(song("unmeasured", plays = 5, listenedMs = 40L * 60 * 1000, lastPlayedMs = 0))
        assertEquals(LuckReason.OFTEN, LuckPicker.pick(pool, seed = 3)?.reason)
    }

    @Test
    fun aPartListenIsHeardAndNotForgotten() {
        // Played, but never long enough to count as a whole play, and recently:
        // "listened to before" is true, "forgotten" would not be.
        val pool = library(song("partly", plays = 0, listenedMs = 90_000, lastPlayedMs = now - day))
        assertEquals(LuckReason.HEARD, LuckPicker.pick(pool, seed = 4)?.reason)
    }

    @Test
    fun aRecentThingIsNotCalledForgotten() {
        val pool = library(song("a", plays = 4, lastPlayedMs = now - day))
        assertEquals(LuckReason.OFTEN, LuckPicker.pick(pool, seed = 1)?.reason)
    }

    // ── What the card says ──────────────────────────────────────────────────

    @Test
    fun theReasonMatchesTheHistoryBehindIt() {
        fun reasonFor(candidate: LuckCandidate): LuckReason? =
            LuckPicker.pick(library(candidate), seed = 7)?.reason

        assertEquals(LuckReason.OFTEN, reasonFor(song("playedALot", plays = 5, lastPlayedMs = now - day)))
        assertEquals(LuckReason.HEARD, reasonFor(song("playedTwice", plays = 2, lastPlayedMs = now - day)))
        assertEquals(
            LuckReason.REDISCOVERED,
            reasonFor(song("silent", plays = 30, lastPlayedMs = now - 120 * day)),
        )
        assertEquals(
            LuckReason.CONTINUE,
            reasonFor(
                song(
                    "book",
                    plays = 0,
                    lastPlayedMs = now - day,
                    kind = LuckKind.CHAPTER,
                    place = LuckPlace(chapterIndex = 3, chapterCount = 12, positionMs = 60_000),
                ),
            ),
        )
    }

    @Test
    fun hoursCountAsMuchAsPlaysForTheOftenLine() {
        val pool = library(song("longOne", plays = 1, listenedMs = LuckPicker.OFTEN_LISTENED_MS, lastPlayedMs = now - day))
        assertEquals(LuckReason.OFTEN, LuckPicker.pick(pool, seed = 2)?.reason)
    }

    // ── Keys ────────────────────────────────────────────────────────────────

    @Test
    fun kindsThatShareAnIdStayApart() {
        val track = song("shared")
        val book = song("shared", kind = LuckKind.CHAPTER, place = LuckPlace(0, 4, 0))
        assertNotEquals(track.key, book.key)
        // Excluding one leaves the other available.
        val pool = library(track, book)
        val picked = LuckPicker.pick(pool, seed = 5, exclude = setOf(track.key))
        assertEquals(LuckKind.CHAPTER, picked?.candidate?.kind)
    }

    // ── A listener with no history ──────────────────────────────────────────

    @Test
    fun anEmptyHistoryDrawsFromWhatHomeAlreadyHas() {
        val pool = LuckLibrary(
            candidates = emptyList(),
            feed = listOf(song("onHome", plays = 0, listenedMs = 0)),
            seed = 1,
            nowMs = now,
        )
        val pick = LuckPicker.pick(pool, seed = 3)
        assertEquals("onHome", pick?.candidate?.id)
        // Never "because you play it a lot" about something never played.
        assertEquals(LuckReason.TODAY, pick?.reason)
    }

    @Test
    fun anEmptyPoolAndAnEmptyFeedNeverProduceAPick() {
        assertNull(LuckPicker.pick(LuckLibrary(seed = 1, nowMs = now), seed = 1))
        // A feed whose every card has already been shown is the same nothing.
        val feed = listOf(song("only", plays = 0, listenedMs = 0))
        val pool = LuckLibrary(feed = feed, seed = 1, nowMs = now)
        assertNull(LuckPicker.pick(pool, seed = 1, exclude = setOf(feed[0].key)))
    }

    @Test
    fun theFeedDrawHoldsStillForItsSeed() {
        val feed = (1..9).map { song("f$it", plays = 0, listenedMs = 0) }
        val pool = LuckLibrary(feed = feed, seed = 4, nowMs = now)
        assertEquals(
            LuckPicker.pick(pool, seed = 4)?.candidate?.id,
            LuckPicker.pick(pool, seed = 4)?.candidate?.id,
        )
        val over = (1..40).mapNotNull { LuckPicker.pick(pool, seed = it)?.candidate?.id }.toSet()
        assertTrue("the feed draw should move with the seed", over.size > 1)
    }

    @Test
    fun theHistoryStillComesFirst() {
        val pool = LuckLibrary(
            candidates = listOf(song("heard", plays = 4)),
            feed = listOf(song("onHome", plays = 0, listenedMs = 0)),
            seed = 1,
            nowMs = now,
        )
        assertEquals("heard", LuckPicker.pick(pool, seed = 1)?.candidate?.id)
    }

    // ── The card's wording ──────────────────────────────────────────────────

    @Test
    fun aSeedsWordingHoldsStill() {
        for (seed in 1..20) {
            assertEquals(LuckCopy.emptyLine(seed), LuckCopy.emptyLine(seed))
            for (reason in LuckReason.entries) {
                assertEquals(LuckCopy.reasonVariant(seed, reason), LuckCopy.reasonVariant(seed, reason))
            }
        }
    }

    @Test
    fun theWordingMovesFromDrawToDraw() {
        val lines = (1..60).map { LuckCopy.emptyLine(it) }.toSet()
        assertEquals((0 until LuckCopy.EMPTY_LINES).toSet(), lines)
        for (reason in LuckReason.entries) {
            val variants = (1..60).map { LuckCopy.reasonVariant(it, reason) }.toSet()
            assertEquals((0 until LuckCopy.REASON_VARIANTS).toSet(), variants)
        }
    }
}
