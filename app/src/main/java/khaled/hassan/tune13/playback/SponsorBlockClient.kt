package khaled.hassan.tune13.playback

import khaled.hassan.tune13.data.Http
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.util.Collections

data class SkipSegment(
    val startMs: Long,
    val endMs: Long,
    val category: String,
    val uuid: String = "",
) {
    val stableKey: String
        get() = uuid.ifEmpty { "$category:$startMs-$endMs" }
}

@Serializable
private data class SponsorBlockVideoDto(
    val videoID: String = "",
    val segments: List<SponsorBlockSegmentDto> = emptyList(),
)

@Serializable
private data class SponsorBlockSegmentDto(
    val segment: List<Double> = emptyList(),
    val category: String = "",
    val UUID: String = "",
)

/**
 * Fetches and parses SponsorBlock skip segments for YouTube tracks so non-music
 * intros, outros, and off-topic sections can be skipped automatically.
 *
 * Asked privately: the server is sent only the first [HASH_PREFIX_LENGTH]
 * characters of the video ID's SHA-256, answers with every video sharing that
 * prefix, and the song's own segments are picked out here — so SponsorBlock
 * never learns which song is playing.
 */
object SponsorBlockClient {

    private const val ENDPOINT = "https://sponsor.ajay.app/api/skipSegments"
    private const val CATEGORIES =
        """["music_offtopic","sponsor","intro","outro","selfpromo","interaction"]"""
    private const val HASH_PREFIX_LENGTH = 4
    private const val END_GUARD_MS = 250L
    private const val MAX_CACHE_ENTRIES = 32

    private val json = Json { ignoreUnknownKeys = true }

    private val cache: MutableMap<String, List<SkipSegment>> =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, List<SkipSegment>>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<SkipSegment>>?): Boolean =
                    size > MAX_CACHE_ENTRIES
            },
        )

    fun isEligibleVideoId(videoId: String?, localUri: String?): Boolean {
        if (!localUri.isNullOrBlank()) return false
        val id = videoId?.trim().orEmpty()
        return id.length == 11 && !id.contains(':')
    }

    /** The start of the SHA-256 of [videoId], lowercase hex: all the server is told. */
    fun hashPrefix(videoId: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(videoId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(HASH_PREFIX_LENGTH)

    /** [videoId]'s segments out of a hash-prefix answer, which lists every video sharing the prefix. */
    fun parsePrivateSkipSegments(rawJson: String, videoId: String): List<SkipSegment> {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("[")) return emptyList()
        val videos = runCatching {
            json.decodeFromString<List<SponsorBlockVideoDto>>(trimmed)
        }.getOrNull() ?: return emptyList()
        return toSegments(videos.firstOrNull { it.videoID == videoId }?.segments.orEmpty())
    }

    fun parseSkipSegments(rawJson: String): List<SkipSegment> {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("[")) return emptyList()
        val parsed = runCatching {
            json.decodeFromString<List<SponsorBlockSegmentDto>>(trimmed)
        }.getOrNull() ?: return emptyList()
        return toSegments(parsed)
    }

    private fun toSegments(parsed: List<SponsorBlockSegmentDto>): List<SkipSegment> {
        return parsed.mapNotNull { dto ->
            if (dto.segment.size < 2) return@mapNotNull null
            val startMs = (dto.segment[0] * 1000.0).toLong().coerceAtLeast(0L)
            val endMs = (dto.segment[1] * 1000.0).toLong()
            if (endMs <= startMs) return@mapNotNull null
            SkipSegment(
                startMs = startMs,
                endMs = endMs,
                category = dto.category,
                uuid = dto.UUID,
            )
        }.sortedBy { it.startMs }
    }

    fun findSegmentToSkip(
        positionMs: Long,
        segments: List<SkipSegment>,
        skippedKeys: Set<String>,
    ): SkipSegment? {
        if (positionMs < 0L || segments.isEmpty()) return null
        return segments.firstOrNull { seg ->
            // The guard keeps a skip from landing in the last fraction of a segment.
            // Applied to a segment shorter than itself it collapsed the range to
            // nothing, so a sub-second segment — an outro tail, the last second of a
            // track — was never skipped at all. A segment shorter than the guard is
            // skipped whole instead.
            val effectiveEnd = if (seg.endMs - seg.startMs > END_GUARD_MS) {
                seg.endMs - END_GUARD_MS
            } else {
                seg.endMs
            }
            positionMs in seg.startMs until effectiveEnd && seg.stableKey !in skippedKeys
        }
    }

    fun fetchSegments(videoId: String): List<SkipSegment> {
        cache[videoId]?.let { return it }
        val url = "$ENDPOINT/${hashPrefix(videoId)}?categories=$CATEGORIES"
        val request = Request.Builder().url(url).build()
        val segments = runCatching {
            Http.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList()
                val body = response.body?.string().orEmpty()
                parsePrivateSkipSegments(body, videoId)
            }
        }.getOrDefault(emptyList())
        cache[videoId] = segments
        return segments
    }
}
