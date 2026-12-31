package khaled.hassan.tune13.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import khaled.hassan.tune13.R
import khaled.hassan.tune13.data.model.PlaylistPrivacy
import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.data.spotify.AmazonMusicImporter
import khaled.hassan.tune13.data.spotify.AppleMusicImporter
import khaled.hassan.tune13.data.spotify.SpotifyImportTrack
import khaled.hassan.tune13.data.spotify.SpotifyImporter
import khaled.hassan.tune13.data.spotify.distinctTracks
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val IMPORT_LANGUAGES = listOf(
    "Tamil",
    "Telugu",
    "Kannada",
    "Malayalam",
    "Hindi",
    "English",
    "Multilingual",
    "No Preference",
    "Manual / Other",
)

/** Where a playlist being imported comes from. */
private enum class ImportSource { SPOTIFY, APPLE_MUSIC, AMAZON_MUSIC }

/**
 * How much of a playlist the service let us read: the songs that arrived, the size it states,
 * and whether something cut the read short before the end.
 */
private data class PlaylistRead(
    val read: Int,
    val declared: Int?,
    val stopped: Boolean,
    /** Songs that arrived when a service's own page limit ended the read. */
    val capped: Int? = null,
)

/**
 * Bring a playlist in from Spotify, Apple Music or Amazon Music: read its songs, match them on
 * YouTube Music, keep the result.
 *
 * The same frosted card as the addon editor, rather than a Material dialog. The "who can see
 * it" row exists only for [signedIn]: it is a YouTube Music setting, and a playlist kept on
 * this device has no audience to choose. Songs that matched nothing are listed once the
 * playlist is made, instead of being dropped without a word.
 *
 * The three services differ in what can be read from them, so the card asks for what each one
 * actually gives up. Spotify and Apple Music publish a playlist page the app can read, so both
 * take a link. Amazon publishes nothing, so it takes the playlist's track list, which the
 * listener copies off the page in a browser — and the field says so rather than leaving a link
 * box that would always fail.
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun PlaylistImportAlert(
    hazeState: HazeState,
    signedIn: Boolean,
    /** Called once the songs are matched; [privacy] is meaningful only when signed in. */
    onImported: (title: String, privacy: PlaylistPrivacy, songs: List<Song>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val contextResources = LocalResources.current
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf(ImportSource.SPOTIFY) }
    var link by remember { mutableStateOf("") }
    var playlistName by remember { mutableStateOf("") }
    var privacy by remember { mutableStateOf(PlaylistPrivacy.PRIVATE) }
    var selectedLanguage by remember { mutableStateOf("No Preference") }
    var customLanguageInput by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var unmatched by remember { mutableStateOf<List<SpotifyImportTrack>?>(null) }
    // What the dialog says about the playlist it just made when it did not read all of it.
    var notice by remember { mutableStateOf<String?>(null) }

    val amazon = source == ImportSource.AMAZON_MUSIC
    val appleMusic = source == ImportSource.APPLE_MUSIC

    /**
     * Matches [tracks] on YouTube Music and hands the result on, from whichever stage got here.
     * A service that read no songs at all is reported as an error rather than as an import of
     * nothing; the songs that matched nothing are listed instead of being dropped, and a
     * playlist the service only let us read part of says how much of it arrived.
     */
    suspend fun match(
        title: String,
        tracks: List<SpotifyImportTrack>,
        language: String?,
        read: PlaylistRead? = null,
    ) {
        try {
            // A song the playlist lists twice comes in once, whichever service it came from.
            // The count shown while reading still comes from what the service actually sent.
            val unique = distinctTracks(tracks)
            status = contextResources.getString(R.string.spotify_import_matching, 0, unique.size)
            val (songs, missed) = SpotifyImporter.resolveToSongs(unique, language) { done, total ->
                status = contextResources.getString(R.string.spotify_import_matching, done, total)
            }
            if (songs.isEmpty()) error(contextResources.getString(R.string.spotify_import_none))
            onImported(title, privacy, songs)
            // How much of the playlist was read: the count when the service said how
            // many songs it holds, a plain line when it cut us off without saying.
            val partial = read?.let { got ->
                val capped = got.capped
                when {
                    capped != null -> contextResources.getString(R.string.apple_music_import_page_cap, capped)
                    got.declared != null && got.declared > got.read ->
                        contextResources.getString(R.string.queue_playlist_added, got.read, got.declared)
                    got.stopped -> context.resources.getQuantityString(
                        R.plurals.spotify_import_partial,
                        got.read,
                        got.read,
                    )
                    else -> null
                }
            }
            if (missed.isEmpty() && partial == null) onDismiss() else {
                unmatched = missed
                notice = partial
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            status = contextResources.getString(R.string.spotify_import_failed, contextResources.getString(R.string.something_went_wrong))
            failed = true
        }
        working = false
    }

    fun start() {
        val effectiveLanguage = if (selectedLanguage == "Manual / Other") {
            customLanguageInput.trim().ifBlank { null }
        } else {
            selectedLanguage
        }
        working = true
        failed = false
        status = contextResources.getString(R.string.spotify_import_fetching)

        // Amazon's songs come from the text itself, so there is nothing to read first: they go
        // straight to matching, and the name is the one the listener typed.
        if (amazon) {
            val tracks = AmazonMusicImporter.parseTracklist(link)
            if (tracks.isEmpty()) {
                working = false
                failed = true
                status = contextResources.getString(
                    if (AmazonMusicImporter.isAmazonMusicLink(link)) R.string.amazon_music_import_link_only
                    else R.string.amazon_music_import_nothing,
                )
                return
            }
            val title = playlistName.trim().ifEmpty { contextResources.getString(R.string.amazon_music_import_default_name) }
            scope.launch { match(title, tracks, effectiveLanguage) }
            return
        }

        val appleUrl = if (appleMusic) AppleMusicImporter.extractPlaylistUrl(link) else null
        if (appleMusic && appleUrl == null) {
            working = false
            failed = true
            status = contextResources.getString(R.string.apple_music_import_invalid)
            return
        }
        val spotifyId = if (appleMusic) null else SpotifyImporter.extractPlaylistId(link)
        if (!appleMusic && spotifyId == null) {
            working = false
            failed = true
            status = contextResources.getString(R.string.spotify_import_invalid)
            return
        }

        scope.launch {
            val fetched = try {
                if (appleUrl != null) {
                    status = contextResources.getString(R.string.apple_music_import_fetching)
                    AppleMusicImporter.fetchAll(appleUrl) { read, total ->
                        status = if (total != null) {
                            contextResources.getString(R.string.apple_music_import_reading, read, total)
                        } else {
                            contextResources.getString(R.string.apple_music_import_reading_unknown, read)
                        }
                    }
                } else {
                    SpotifyImporter.fetchPlaylistTracks(spotifyId!!)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                working = false
                status = contextResources.getString(R.string.spotify_import_failed, contextResources.getString(R.string.something_went_wrong))
                failed = true
                return@launch
            }
            if (fetched.tracks.isEmpty()) {
                working = false
                status = contextResources.getString(R.string.spotify_import_empty_playlist)
                failed = true
                return@launch
            }
            match(
                title = fetched.title,
                tracks = fetched.tracks,
                language = effectiveLanguage,
                read = PlaylistRead(
                    read = fetched.tracks.size,
                    declared = fetched.declared,
                    stopped = fetched.stoppedBy != null,
                    capped = fetched.cappedAt,
                ),
            )
        }
    }

    AlertScaffold(hazeState = hazeState, onDismiss = { if (!working) onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 19.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(
                    when (source) {
                        ImportSource.SPOTIFY -> R.string.spotify_import_title
                        ImportSource.APPLE_MUSIC -> R.string.apple_music_import_title
                        ImportSource.AMAZON_MUSIC -> R.string.amazon_music_import_title
                    },
                ),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.W600),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            val missed = unmatched
            val partial = notice
            if (missed != null || partial != null) {
                if (partial != null) {
                    Text(
                        text = partial,
                        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                }
                if (!missed.isNullOrEmpty()) {
                    Text(
                        text = stringResource(R.string.spotify_import_unmatched, missed.size),
                        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        missed.forEach { track ->
                            Text(
                                text = if (track.artist.isBlank()) track.title else "${track.title} · ${track.artist}",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = status ?: stringResource(
                        when {
                            amazon -> R.string.amazon_music_import_description
                            signedIn -> R.string.spotify_import_description
                            else -> R.string.spotify_import_description_local
                        },
                    ),
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                    color = when {
                        status == null -> MaterialTheme.colorScheme.onSurface
                        failed -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.primary
                    },
                    textAlign = TextAlign.Center,
                )
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ImportSource.entries.forEach { option ->
                        val selected = option == source
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(percent = 50))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant,
                                )
                                .clickable(enabled = !working) {
                                    source = option
                                    link = ""
                                    status = null
                                    failed = false
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(
                                    when (option) {
                                        ImportSource.SPOTIFY -> R.string.import_source_spotify
                                        ImportSource.APPLE_MUSIC -> R.string.import_source_apple_music
                                        ImportSource.AMAZON_MUSIC -> R.string.import_source_amazon_music
                                    },
                                ),
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                                color = if (selected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (amazon) {
                    PillTextField(
                        value = playlistName,
                        onValueChange = { playlistName = it },
                        placeholder = stringResource(R.string.amazon_music_import_name_hint),
                        enabled = !working,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
                    )
                    Spacer(Modifier.height(8.dp))
                    TracklistField(
                        value = link,
                        onValueChange = {
                            link = it
                            if (failed) {
                                status = null
                                failed = false
                            }
                        },
                        placeholder = stringResource(R.string.amazon_music_import_list_hint),
                        enabled = !working,
                    )
                } else {
                    PillTextField(
                        value = link,
                        onValueChange = {
                            link = it
                            if (failed) {
                                status = null
                                failed = false
                            }
                        },
                        placeholder = stringResource(
                            if (appleMusic) R.string.apple_music_import_hint else R.string.spotify_import_hint,
                        ),
                        enabled = !working,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (link.isNotBlank() && !working) start() }),
                    )
                }
                Text(
                    text = stringResource(R.string.spotify_import_language_preference),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp, bottom = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    IMPORT_LANGUAGES.forEach { lang ->
                        val selected = lang == selectedLanguage
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(percent = 50))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant,
                                )
                                .clickable(enabled = !working) {
                                    selectedLanguage = lang
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = lang,
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp),
                                color = if (selected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (selectedLanguage == "Manual / Other") {
                    Spacer(Modifier.height(8.dp))
                    PillTextField(
                        value = customLanguageInput,
                        onValueChange = { customLanguageInput = it },
                        placeholder = stringResource(R.string.spotify_import_language_hint),
                        enabled = !working,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                    )
                }
                if (signedIn) {
                    Text(
                        text = stringResource(R.string.who_can_see_it),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp, bottom = 6.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PlaylistPrivacy.entries.forEach { option ->
                            val selected = option == privacy
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(percent = 50))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceVariant,
                                    )
                                    .clickable(enabled = !working) { privacy = option }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
        AlertRule()
        if (unmatched != null || notice != null) {
            AlertAction(label = stringResource(R.string.done), emphasised = true, onClick = onDismiss)
        } else {
            AlertAction(
                label = stringResource(R.string.spotify_import_button),
                emphasised = true,
                onClick = ::start,
                enabled = link.isNotBlank() && !working,
            )
            AlertRule()
            AlertAction(
                label = stringResource(R.string.cancel),
                emphasised = false,
                onClick = onDismiss,
                enabled = !working,
            )
        }
    }
}

/**
 * The tall box a pasted track list goes in.
 *
 * [PillTextField] is a fixed 40dp single line, which is right for a link and wrong for the
 * dozens of rows an Amazon Music playlist is pasted as: the text has to be visible enough to
 * check before importing, and it scrolls inside the box instead of pushing the rest of the
 * card off the screen.
 */
@Composable
private fun TracklistField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 96.dp, max = 180.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(11.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            textStyle = TextStyle(
                fontSize = 13.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onBackground,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        )
    }
}
