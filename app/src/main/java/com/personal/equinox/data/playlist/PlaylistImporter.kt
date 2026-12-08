package com.personal.equinox.data.playlist

import android.net.Uri
import com.personal.equinox.data.DebugLog as Log
import com.personal.equinox.data.Http
import com.personal.equinox.data.LocalPlaylistManager
import com.personal.equinox.data.YtMusicRepository
import com.personal.equinox.data.innertube.Innertube
import com.personal.equinox.data.innertube.InnertubeParser
import com.personal.equinox.data.model.LocalPlaylist
import com.personal.equinox.data.model.PlaylistPrivacy
import com.personal.equinox.data.model.SearchFilter
import com.personal.equinox.data.model.Song
import com.personal.equinox.data.model.durationMillis
import com.personal.equinox.data.sources.TrackMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Request
import java.util.regex.Pattern

enum class PlaylistSourceType(val displayName: String) {
    SPOTIFY("Spotify"),
    YOUTUBE_MUSIC("YouTube Music"),
    UNKNOWN("Unknown"),
}

enum class ImportDestination {
    LOCAL,
    YOUTUBE_MUSIC,
}

data class ImportTrack(
    val title: String,
    val artist: String,
    val durationMs: Long,
    val originalId: String? = null,
    val resolvedSong: Song? = null,
)

data class ImportPreview(
    val title: String,
    val author: String,
    val description: String?,
    val thumbnailUrl: String?,
    val totalTracks: Int,
    val source: PlaylistSourceType,
    val originalUrl: String,
    val tracks: List<ImportTrack>,
    val isTruncated: Boolean = false,
)

data class ImportResult(
    val localPlaylist: LocalPlaylist? = null,
    val ytPlaylistId: String? = null,
    val title: String,
    val totalTracks: Int,
    val matchedTracks: Int,
)

object PlaylistImporter {

    private const val TAG = "PlaylistImporter"
    private const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val SPOTIFY_ID_REGEX = Pattern.compile("""[a-zA-Z0-9]{22}""")
    private val NEXT_DATA_REGEX = Pattern.compile("""<script id="__NEXT_DATA__"[^>]*>(.*?)</script>""", Pattern.DOTALL)

    /**
     * Determines whether the raw URL/ID is supported (Spotify or YouTube Music).
     */
    fun detectSource(input: String): PlaylistSourceType {
        val trimmed = input.trim()
        if (trimmed.contains("spotify.com") || trimmed.startsWith("spotify:")) {
            return PlaylistSourceType.SPOTIFY
        }
        if (trimmed.contains("youtube.com") || trimmed.contains("youtu.be") ||
            trimmed.startsWith("PL") || trimmed.startsWith("VLPL") || trimmed.startsWith("RD")
        ) {
            return PlaylistSourceType.YOUTUBE_MUSIC
        }
        if (SPOTIFY_ID_REGEX.matcher(trimmed).matches()) {
            return PlaylistSourceType.SPOTIFY
        }
        return PlaylistSourceType.UNKNOWN
    }

    /**
     * Extracts a Spotify playlist or album ID from URLs, URIs, or raw strings.
     */
    fun extractSpotifyId(input: String): Pair<String, String>? { // Pair(type, id) e.g. ("playlist", "37i9dQZF1DXcBWIGoYBM5M")
        val trimmed = input.trim()
        if (trimmed.startsWith("spotify:playlist:")) {
            return "playlist" to trimmed.removePrefix("spotify:playlist:").take(22)
        }
        if (trimmed.startsWith("spotify:album:")) {
            return "album" to trimmed.removePrefix("spotify:album:").take(22)
        }

        val uri = runCatching { Uri.parse(trimmed) }.getOrNull()
        if (uri != null && uri.host?.contains("spotify.com") == true) {
            val segments = uri.pathSegments
            val typeIndex = segments.indexOfFirst { it == "playlist" || it == "album" }
            if (typeIndex != -1 && typeIndex + 1 < segments.size) {
                val type = segments[typeIndex]
                val id = segments[typeIndex + 1].take(22)
                return type to id
            }
        }

        if (SPOTIFY_ID_REGEX.matcher(trimmed).matches()) {
            return "playlist" to trimmed
        }
        return null
    }

    /**
     * Extracts YouTube Music / YouTube playlist ID from URLs or raw strings.
     */
    fun extractYouTubePlaylistId(input: String): String? {
        val trimmed = input.trim()
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull()
        if (uri != null) {
            val listParam = uri.getQueryParameter("list")?.trim()
            if (!listParam.isNullOrEmpty()) {
                return listParam
            }
            val segments = uri.pathSegments
            val playlistIndex = segments.indexOf("playlist")
            if (playlistIndex != -1 && playlistIndex + 1 < segments.size) {
                return segments[playlistIndex + 1].trim()
            }
        }
        if (trimmed.startsWith("PL") || trimmed.startsWith("RD") || trimmed.startsWith("VLPL")) {
            return trimmed.removePrefix("VL")
        }
        return null
    }

    /**
     * Fetches metadata and track list preview for the playlist.
     */
    suspend fun fetchPreview(input: String): Result<ImportPreview> = withContext(Dispatchers.IO) {
        runCatching {
            when (detectSource(input)) {
                PlaylistSourceType.YOUTUBE_MUSIC -> fetchYouTubePreview(input)
                PlaylistSourceType.SPOTIFY -> fetchSpotifyPreview(input)
                PlaylistSourceType.UNKNOWN -> error("Unsupported playlist URL or identifier. Please provide a Spotify or YouTube Music link.")
            }
        }
    }

    private suspend fun fetchYouTubePreview(input: String): ImportPreview {
        val listId = extractYouTubePlaylistId(input)
            ?: error("Could not find a valid YouTube playlist ID in '$input'")
        val browseId = if (listId.startsWith("VL")) listId else "VL$listId"

        val page = YtMusicRepository.browseSongs(browseId).getOrThrow()
        val allSongs = YtMusicRepository.allSongs(browseId).getOrDefault(page.songs)

        val title = page.header?.title?.ifBlank { "YouTube Music Playlist" } ?: "YouTube Music Playlist"
        val author = page.header?.subtitle.orEmpty()
        val cover = page.header?.thumbnailUrl ?: allSongs.firstOrNull()?.thumbnailUrl

        val tracks = allSongs.map { song ->
            ImportTrack(
                title = song.title,
                artist = song.artist,
                durationMs = song.durationMillis(),
                originalId = song.videoId,
                resolvedSong = song,
            )
        }

        return ImportPreview(
            title = title,
            author = author,
            description = page.description,
            thumbnailUrl = cover,
            totalTracks = tracks.size,
            source = PlaylistSourceType.YOUTUBE_MUSIC,
            originalUrl = input.trim(),
            tracks = tracks,
        )
    }

    private suspend fun fetchSpotifyPreview(input: String): ImportPreview {
        val (type, id) = extractSpotifyId(input)
            ?: error("Could not find a valid Spotify playlist or album ID in '$input'")

        val embedUrl = "https://open.spotify.com/embed/$type/$id"
        val request = Request.Builder()
            .url(embedUrl)
            .header("User-Agent", BROWSER_UA)
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()

        val response = Http.client.newCall(request).execute()
        if (!response.isSuccessful) {
            error("Failed to load Spotify playlist (HTTP ${response.code}). Make sure the playlist is public.")
        }

        val html = response.body?.string().orEmpty()
        val matcher = NEXT_DATA_REGEX.matcher(html)
        if (!matcher.find()) {
            error("Could not parse Spotify playlist data. Spotify page structure may have changed or the playlist is private.")
        }

        val jsonText = matcher.group(1) ?: error("Empty Spotify data")
        val root = json.parseToJsonElement(jsonText).jsonObject
        val pageProps = root["props"]?.jsonObject?.get("pageProps")?.jsonObject
        val state = pageProps?.get("state")?.jsonObject
        val dataObj = state?.get("data")?.jsonObject
        val entity = dataObj?.get("entity")?.jsonObject
            ?: error("Spotify entity not found in page data")

        val title = entity["title"]?.jsonPrimitive?.contentOrNull
            ?: entity["name"]?.jsonPrimitive?.contentOrNull
            ?: "Spotify Playlist"
        val subtitle = entity["subtitle"]?.jsonPrimitive?.contentOrNull.orEmpty()

        val coverSources = entity["coverArt"]?.jsonObject?.get("sources")?.jsonArray
        val coverUrl = coverSources?.firstOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull

        val rawTracks = entity["trackList"]?.jsonArray.orEmpty()
        val tracks = rawTracks.mapNotNull { element ->
            val obj = element.jsonObject
            val trackTitle = obj["title"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
            val trackArtist = obj["subtitle"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val durationMs = obj["duration"]?.jsonPrimitive?.longOrNull ?: 0L
            val uri = obj["uri"]?.jsonPrimitive?.contentOrNull

            ImportTrack(
                title = trackTitle,
                artist = trackArtist,
                durationMs = durationMs,
                originalId = uri,
                resolvedSong = null,
            )
        }

        if (tracks.isEmpty()) {
            error("No tracks found in this Spotify playlist. Make sure the playlist is public and non-empty.")
        }

        return ImportPreview(
            title = title,
            author = subtitle,
            description = null,
            thumbnailUrl = coverUrl,
            totalTracks = tracks.size,
            source = PlaylistSourceType.SPOTIFY,
            originalUrl = input.trim(),
            tracks = tracks,
            isTruncated = tracks.size >= 100,
        )
    }

    /**
     * Matches tracks if necessary and saves the playlist to the chosen destination.
     */
    suspend fun importPlaylist(
        preview: ImportPreview,
        destination: ImportDestination,
        customTitle: String? = null,
        onProgress: (current: Int, total: Int, currentTrackName: String) -> Unit,
    ): Result<ImportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val finalTitle = customTitle?.trim()?.ifBlank { preview.title } ?: preview.title
            val total = preview.tracks.size
            val resolvedSongs = mutableListOf<Song>()

            for ((index, track) in preview.tracks.withIndex()) {
                val trackDisplay = if (track.artist.isNotBlank()) "${track.artist} - ${track.title}" else track.title
                onProgress(index + 1, total, trackDisplay)

                if (track.resolvedSong != null) {
                    resolvedSongs.add(track.resolvedSong)
                } else {
                    // Match Spotify track to YouTube Music
                    val song = resolveTrack(track)
                    if (song != null) {
                        resolvedSongs.add(song)
                    }
                    // Small delay to prevent hitting search rate limits
                    delay(80)
                }
            }

            if (resolvedSongs.isEmpty()) {
                error("Could not match any tracks for import.")
            }

            when (destination) {
                ImportDestination.LOCAL -> {
                    val local = LocalPlaylistManager.create(
                        title = finalTitle,
                        songs = resolvedSongs,
                        description = preview.description.orEmpty(),
                        thumbnailUrl = preview.thumbnailUrl,
                        source = preview.source.displayName,
                        originalUrl = preview.originalUrl,
                    )
                    ImportResult(
                        localPlaylist = local,
                        ytPlaylistId = null,
                        title = finalTitle,
                        totalTracks = total,
                        matchedTracks = resolvedSongs.size,
                    )
                }
                ImportDestination.YOUTUBE_MUSIC -> {
                    val ytId = YtMusicRepository.createPlaylist(
                        title = finalTitle,
                        privacy = PlaylistPrivacy.PRIVATE,
                        videoIds = resolvedSongs.map { it.videoId },
                    ).getOrThrow()

                    ImportResult(
                        localPlaylist = null,
                        ytPlaylistId = ytId,
                        title = finalTitle,
                        totalTracks = total,
                        matchedTracks = resolvedSongs.size,
                    )
                }
            }
        }
    }

    private suspend fun resolveTrack(track: ImportTrack): Song? {
        val target = TrackMatcher.Target(
            title = track.title,
            artist = track.artist,
            durationSec = if (track.durationMs > 0) (track.durationMs / 1000).toInt() else null,
        )
        val queries = TrackMatcher.queries(target)
        val searchQueries = (queries + listOfNotNull(
            if (track.artist.isNotBlank()) "${track.title} ${track.artist}" else null,
            track.title,
        )).distinct()

        for (q in searchQueries) {
            val candidates = runCatching {
                val response = Innertube.search(q, SearchFilter.SONGS.params)
                InnertubeParser.parseSearchSongs(response)
            }.getOrDefault(emptyList())

            if (candidates.isNotEmpty()) {
                val matched = TrackMatcher.best(candidates, target) ?: candidates.firstOrNull()
                if (matched != null) return matched
            }
        }

        // Fallback: search without filter if SONGS filter was too strict
        val fallbackQuery = searchQueries.firstOrNull() ?: track.title
        val fallbackCandidates = runCatching {
            val response = Innertube.search(fallbackQuery, null)
            InnertubeParser.parseSearchSongs(response)
        }.getOrDefault(emptyList())

        return TrackMatcher.best(fallbackCandidates, target) ?: fallbackCandidates.firstOrNull()
    }
}
