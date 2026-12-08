package com.personal.equinox.data.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Word-timed lyrics from BetterLyrics — the backend behind the YouTube Music
 * browser extension of the same name.
 *
 * One key-less call keyed on title, artist and duration, answering with Apple
 * Music's own TTML. That combination is why it leads the chain: no track-id
 * lookup, no token to scrape, no login, and the timing is per-syllable.
 *
 * Note this is the extension's original host. The project's newer Cloudflare
 * API puts the same endpoint behind a Turnstile challenge, which a native
 * client has no way to answer.
 */
object BetterLyrics {

    private const val BASE = "https://lyrics-api.boidu.dev/getLyrics"
    private const val PORTATO = "https://lyrics-api.boidu.dev/qq/getLyrics"

    suspend fun lyrics(
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
    ): List<LyricLine>? = fetch(BASE, title, artist, durationMs, album)

    /** QQ Music's karaoke timings through BetterLyrics' Portato endpoint. */
    suspend fun portato(
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
    ): List<LyricLine>? = fetch(PORTATO, title, artist, durationMs, album)

    private suspend fun fetch(
        endpoint: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String?,
    ): List<LyricLine>? = withContext(Dispatchers.IO) {
        val url = endpoint.toHttpUrl().newBuilder()
            .addQueryParameter("s", title)
            .addQueryParameter("a", artist)
            .apply {
                val seconds = durationMs / 1000
                if (seconds > 0) addQueryParameter("d", seconds.toString())
                if (!album.isNullOrBlank()) addQueryParameter("al", album)
            }
            .build()

        val body = lyricsGet(url.toString()) ?: return@withContext null
        if (!matchesEnvelopeMetadata(body, title, artist, durationMs)) return@withContext null
        ProviderLyrics.parse(body)
    }

    /** Rejects JSON-wrapped responses whose reported song/artist/duration disagree. */
    internal fun matchesEnvelopeMetadata(
        raw: String,
        title: String,
        artist: String,
        durationMs: Long,
    ): Boolean {
        val obj = runCatching { lyricsJson.parseToJsonElement(raw) }.getOrNull()
            as? kotlinx.serialization.json.JsonObject ?: return true
        val meta = (obj["metadata"] as? kotlinx.serialization.json.JsonObject) ?: obj
        fun str(vararg keys: String): String? = keys.firstNotNullOfOrNull { k ->
            (meta[k] as? kotlinx.serialization.json.JsonPrimitive)
                ?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }
        }
        fun num(vararg keys: String): Double? = keys.firstNotNullOfOrNull { k ->
            (meta[k] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull()
        }
        val candTitle = str("trackName", "track_name", "title", "song", "name")
        val candArtist = str("artistName", "artist_name", "artist")
        val candDur = num("duration", "durationMs", "duration_ms")?.takeIf { it > 0.0 }?.let {
            if (it > 10_000.0) it / 1000.0 else it
        }
        if (candTitle == null && candArtist == null) {
            if (candDur != null && durationMs > 0L) {
                return kotlin.math.abs(candDur - durationMs / 1000.0) <= 12.0
            }
            return true
        }
        return LyricsMatcher.scoreCandidate(
            candidateTitle = candTitle ?: title,
            candidateArtist = candArtist,
            candidateDurationSec = candDur,
            wantedTitle = title,
            wantedArtist = artist,
            wantedDurationMs = durationMs,
            maxDurationDiffSec = 12.0,
            requireArtist = candArtist != null,
        ) != null
    }
}
