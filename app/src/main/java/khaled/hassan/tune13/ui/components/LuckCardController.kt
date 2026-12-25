/*
 * Copyright (C) 2026 Khaled Hassan
 *
 * Licensed under the GNU General Public License, version 3 or later.
 * You may obtain a copy of the License at
 *
 *      https://www.gnu.org/licenses/gpl-3.0.html
 */
package khaled.hassan.tune13.ui.components

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import khaled.hassan.tune13.data.YtMusicRepository
import khaled.hassan.tune13.data.audiobooks.AudiobookCache
import khaled.hassan.tune13.data.audiobooks.AudiobookSummary
import khaled.hassan.tune13.data.audiobooks.LibriVox
import khaled.hassan.tune13.data.audiobooks.tracksOf
import khaled.hassan.tune13.data.luck.LuckDeck
import khaled.hassan.tune13.data.luck.LuckKind
import khaled.hassan.tune13.data.luck.LuckPick
import khaled.hassan.tune13.data.model.PlaybackSourceType
import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.playback.QueueSource
import khaled.hassan.tune13.ui.screens.LuckCardActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * "Your luck today" as the app's body uses it: the card's state, and the one
 * way to start whatever the card is offering.
 *
 * A class rather than a dozen locals in the app's body, which is the largest
 * method in the app and has had pieces lifted out of it before to stay under
 * the JVM's 64 KB method ceiling. Everything it needs from the app arrives as a
 * callback, so nothing here knows about a view model, a navigator or a player.
 *
 * The callbacks are *assigned* on every recomposition rather than passed to the
 * constructor: the app builds its player connection asynchronously, so the
 * first composition's callbacks are made while the player is still null, and a
 * remembered copy of those would return at its first guard forever — a card
 * that plays nothing and says nothing. See [update].
 */
@Stable
class LuckCardController(
    context: Context,
    private val scope: CoroutineScope,
) {
    private val deck = LuckDeck(context)

    /** The pick on the card, or null while nothing has been drawn. */
    val pick: StateFlow<LuckPick?> = deck.pick

    /** Whether the ceremony is up. */
    var revealing by mutableStateOf(false)
        private set

    /**
     * The track the player has now, so the card never offers what is already
     * playing. Kept here rather than passed to every action, so the card's
     * three actions need no parameters from the app's body.
     */
    var nowPlayingId: String? = null
        private set

    /**
     * The card's three actions, made once. They read [nowPlayingId] when they
     * run, so the app never has to rebuild them.
     */
    val actions: LuckCardActions = LuckCardActions(
        onOpen = { open() },
        onPlay = { pick ->
            close()
            play(pick)
        },
        onAnother = { another() },
    )

    /** A track starts a station. */
    var playRadio: (Song, QueueSource) -> Unit = { _, _ -> }

    /** A list of tracks plays as a queue. */
    var playList: (List<Song>, Int, QueueSource) -> Unit = { _, _, _ -> }

    /** A book plays from a chapter, at a place in it. */
    var playBook: (List<Song>, Int, Long) -> Unit = { _, _, _ -> }

    /** An album with nothing playable in it opens its own page. */
    var openAlbum: (browseId: String, title: String, subtitle: String, artworkUrl: String?) -> Unit =
        { _, _, _, _ -> }

    /** A book that cannot be read opens the books page. */
    var openBooks: () -> Unit = {}

    /**
     * Takes the app's current callbacks. Called from a `SideEffect` on every
     * recomposition, so what the card plays with is always the composition in
     * front of the listener rather than the one that happened to build it.
     */
    fun update(
        nowPlayingId: String?,
        playRadio: (Song, QueueSource) -> Unit,
        playList: (List<Song>, Int, QueueSource) -> Unit,
        playBook: (List<Song>, Int, Long) -> Unit,
        openAlbum: (browseId: String, title: String, subtitle: String, artworkUrl: String?) -> Unit,
        openBooks: () -> Unit,
    ) {
        this.nowPlayingId = nowPlayingId
        this.playRadio = playRadio
        this.playList = playList
        this.playBook = playBook
        this.openAlbum = openAlbum
        this.openBooks = openBooks
    }

    /**
     * Draws the card's first pick, so it has a face before anything is tapped.
     *
     * Nothing is revealed here: the ceremony belongs to the tap.
     */
    suspend fun draw() {
        deck.draw(nowPlayingId)
    }

    /**
     * Draws a fresh pick and opens the ceremony over it.
     *
     * The card is an entry point, not a first-run greeting: every tap draws
     * again, whether or not something is already on it. Nothing opens when the
     * draw comes back empty — an empty history has no card to reveal, and a
     * ceremony over nothing would be a promise the app cannot keep.
     */
    fun open() {
        scope.launch {
            deck.draw(nowPlayingId)
            revealing = deck.pick.value != null
        }
    }

    /** Draws the next pick, leaving the ceremony out of it: it has already happened. */
    fun another() {
        scope.launch { deck.draw(nowPlayingId) }
    }

    fun close() {
        revealing = false
    }

    /**
     * Starts whatever the card is offering, the way the app already plays that
     * kind: a track starts a station, an album is fetched and played from its
     * first track, an episode plays on its own, and a book continues from the
     * place it was left.
     */
    fun play(pick: LuckPick) {
        val candidate = pick.candidate
        val song = Song(
            videoId = candidate.id,
            title = candidate.title,
            artist = candidate.subtitle,
            thumbnailUrl = candidate.artworkUrl,
        )
        when (candidate.kind) {
            LuckKind.SONG -> playRadio(song, QueueSource(candidate.title, PlaybackSourceType.HOME))

            LuckKind.EPISODE -> playList(
                listOf(song.copy(isPodcast = true)),
                0,
                QueueSource(candidate.subtitle.ifBlank { candidate.title }, PlaybackSourceType.HOME),
            )

            LuckKind.ALBUM -> scope.launch {
                val songs = runCatching { YtMusicRepository.browseSongs(candidate.id) }
                    .getOrNull()
                    ?.getOrNull()
                    ?.songs
                    .orEmpty()
                if (songs.isEmpty()) {
                    // Nothing to play from it, so the album's own page is the
                    // honest fallback rather than a tap that does nothing.
                    openAlbum(candidate.id, candidate.title, candidate.subtitle, candidate.artworkUrl)
                } else {
                    playList(songs, 0, QueueSource(candidate.title, PlaybackSourceType.BROWSE, candidate.id))
                }
            }

            LuckKind.CHAPTER -> scope.launch {
                // A book opened earlier this session is already in memory; only
                // one that is not is fetched, and the archive being unreachable
                // is a page to open rather than a crash.
                val book = AudiobookCache.books[candidate.id]
                    ?: runCatching { LibriVox.book(candidate.id) }
                        .getOrNull()
                        ?.also { AudiobookCache.books[candidate.id] = it }
                val chapters = book?.tracksOf(
                    AudiobookSummary(id = candidate.id, title = candidate.title, author = candidate.subtitle),
                ).orEmpty()
                if (chapters.isEmpty()) {
                    openBooks()
                } else {
                    playBook(chapters, candidate.place?.chapterIndex ?: 0, candidate.place?.positionMs ?: 0L)
                }
            }
        }
    }
}
