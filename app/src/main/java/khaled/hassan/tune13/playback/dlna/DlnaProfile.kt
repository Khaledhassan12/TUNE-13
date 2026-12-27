package khaled.hassan.tune13.playback.dlna

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * What one renderer will be sent, and why — the answer to "which container does
 * this particular television decode", asked of the television.
 *
 * LG alone ships at least four different DLNA stacks across the sets still in
 * use: NetCast (the pre-webOS smart TVs), webOS 1 through 6, and the current
 * webOS releases. They do not agree on containers — a set from 2012 tends to
 * take MP3, AAC and WMA and nothing else, while a recent one plays FLAC and
 * Opus inside an MKV — and the model name does not settle it either, because
 * the same generation shipped in several tiers. Guessing from the name is
 * therefore the wrong instrument, and the app does not have to: every UPnP
 * renderer publishes a ConnectionManager whose `GetProtocolInfo` lists exactly
 * the formats it accepts. So this asks.
 *
 * What comes back is a list of entries like
 *
 * ```
 * http-get:*:audio/mp4:DLNA.ORG_PN=AAC_ISO_320;DLNA.ORG_OP=01;DLNA.ORG_FLAGS=…
 * http-get:*:audio/mpeg:DLNA.ORG_PN=MP3;DLNA.ORG_OP=01;DLNA.ORG_FLAGS=…
 * ```
 *
 * and the app keeps only the ones it can actually produce from YouTube without
 * transcoding, in the order it should try them. That is a short list: AAC in
 * MP4, which YouTube serves as itags 139/140/141, and — as a long shot — the
 * Opus-in-WebM this phone plays, which some renderers take and a television
 * generally does not.
 *
 * A renderer that answers nothing, or that publishes no ConnectionManager at
 * all, is not written off: it gets AAC first (the one container that is
 * effectively universal) and the phone's own stream second, and the speaker
 * falls through to the next entry when the first is dropped. That fall-through
 * is what makes a thin or missing answer survivable rather than fatal.
 *
 * Everything here is on the LAN and free: one SOAP call, cached per device for
 * the life of the process.
 */
internal data class DlnaProfile(
    /** Containers to try, best first. Empty only when nothing at all can be produced. */
    val containers: List<String>,
    /** Where [containers] came from, for the log: what was advertised, or that nothing was. */
    val source: String,
) {
    companion object {
        private const val TAG = "Tune13Dlna"

        /** AAC in MP4 — what YouTube serves and what every DLNA renderer decodes. */
        const val AAC_MP4 = "audio/mp4"

        /** Opus in WebM — what this phone plays, and a renderer's last chance. */
        const val WEBM_OPUS = "audio/webm"

        /** MIME types that mean AAC in MP4, as renderers spell them. */
        private val AAC_MIMES = setOf("audio/mp4", "audio/m4a", "audio/x-m4a", "audio/aac", "audio/x-aac")

        /** MIME types that mean the WebM/Opus family this phone's own stream is in. */
        private val WEBM_MIMES = setOf(
            "audio/webm", "audio/x-webm", "audio/opus", "audio/ogg", "audio/x-ogg", "audio/vorbis",
        )

        /** A renderer that cannot be asked gets both, best first. */
        private val UNKNOWN = listOf(AAC_MP4, WEBM_OPUS)

        /**
         * [sink] as returned by [Upnp.sinkProtocolInfo]: the renderer's own list,
         * an empty list when it advertises nothing, or null when it could not be
         * asked.
         */
        fun from(sink: List<String>?): DlnaProfile = when {
            sink == null -> DlnaProfile(UNKNOWN, "no protocol list (asking failed)")
            sink.isEmpty() -> DlnaProfile(UNKNOWN, "no protocol list (advertises nothing)")
            else -> {
                val aac = sink.any { entry ->
                    entryMime(entry) in AAC_MIMES ||
                        entry.contains("AAC_ISO", ignoreCase = true) ||
                        entry.contains("AAC_ADTS", ignoreCase = true)
                }
                val webm = sink.any { entry -> entryMime(entry) in WEBM_MIMES }
                val seen = sink.mapNotNull(::entryMime).distinct().take(8).joinToString()
                when {
                    aac && webm -> DlnaProfile(UNKNOWN, "advertises AAC and WebM")
                    aac -> DlnaProfile(listOf(AAC_MP4), "advertises AAC")
                    // Advertises WebM and no AAC: that order is the renderer's own
                    // preference, so follow it and keep AAC behind it.
                    webm -> DlnaProfile(listOf(WEBM_OPUS, AAC_MP4), "advertises WebM, not AAC")
                    // MP3, WMA, LPCM and the like: nothing this app can produce from
                    // YouTube without transcoding. One long shot at AAC anyway,
                    // because these lists are routinely incomplete.
                    else -> DlnaProfile(listOf(AAC_MP4), "advertises nothing usable ($seen)")
                }
            }
        }

        /** The MIME type in one `protocol:network:mime:features` entry. */
        private fun entryMime(entry: String): String? {
            val parts = entry.split(':')
            if (parts.size < 3) return null
            return parts[2].substringBefore(';').trim().lowercase().ifEmpty { null }
        }
    }
}

/**
 * [DlnaProfile]s by device, fetched once each.
 *
 * Asking costs a SOAP round trip on the LAN — a few milliseconds on a healthy
 * renderer, a socket timeout on one that is asleep — so it happens when a
 * renderer is picked rather than while the output drawer is being listed, and
 * the answer is kept: a television's decoders do not change between tracks.
 */
internal object DlnaProfiles {
    private const val TAG = "Tune13Dlna"

    private val cache = ConcurrentHashMap<String, DlnaProfile>()

    suspend fun of(device: DlnaDevice): DlnaProfile = withContext(Dispatchers.IO) {
        cache[device.id] ?: run {
            val url = device.connectionManagerUrl
            val sink = if (url == null) null else runCatching { Upnp.sinkProtocolInfo(url) }
                .onFailure { Log.w(TAG, "could not ask ${device.name} what it plays", it) }
                .getOrNull()
            DlnaProfile.from(sink).also { profile ->
                Log.i(
                    TAG,
                    "${device.name} (${device.manufacturer.orEmpty()} ${device.modelName.orEmpty()}) " +
                        "-> ${profile.source}: ${profile.containers.joinToString()}",
                )
                cache[device.id] = profile
            }
        }
    }

    /** Forget what a device said, so the next cast asks it again. */
    fun forget(id: String) {
        cache.remove(id)
    }
}
