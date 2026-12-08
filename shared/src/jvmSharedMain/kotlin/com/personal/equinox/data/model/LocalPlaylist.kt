package com.personal.equinox.data.model

import kotlinx.serialization.Serializable

/**
 * A lightweight serializable representation of a song stored in a local playlist.
 */
@Serializable
data class LocalSong(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String? = null,
    val durationText: String? = null,
    val albumName: String? = null,
    val artistId: String? = null,
    val albumId: String? = null,
    val isExplicit: Boolean? = null,
    val isVideo: Boolean = false,
) {
    fun toSong(): Song = Song(
        videoId = videoId,
        title = title,
        artist = artist,
        thumbnailUrl = thumbnailUrl,
        durationText = durationText,
        albumName = albumName,
        artistId = artistId,
        albumId = albumId,
        isExplicit = isExplicit,
        isVideo = isVideo,
    )
}

fun Song.toLocalSong(): LocalSong = LocalSong(
    videoId = videoId,
    title = title,
    artist = artist,
    thumbnailUrl = thumbnailUrl,
    durationText = durationText,
    albumName = albumName,
    artistId = artistId,
    albumId = albumId,
    isExplicit = isExplicit,
    isVideo = isVideo,
)

/**
 * A user-created or imported playlist stored locally on device.
 * Independent of YouTube Music account sign-in.
 */
@Serializable
data class LocalPlaylist(
    val id: String,
    val title: String,
    val description: String = "",
    val thumbnailUrl: String? = null,
    val source: String = "Equinox", // "Spotify", "YouTube Music", "Equinox"
    val originalUrl: String? = null,
    val songs: List<LocalSong> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val browseId: String get() = "local:playlist:$id"

    fun toSongList(): List<Song> = songs.map { it.toSong() }

    fun toUserPlaylist(): UserPlaylist = UserPlaylist(
        playlistId = id,
        title = title,
        subtitle = "${songs.size} ${if (songs.size == 1) "song" else "songs"}",
        thumbnailUrl = thumbnailUrl ?: songs.firstOrNull()?.thumbnailUrl,
    )

    fun toShelfItem(): ShelfItem = ShelfItem(
        title = title,
        subtitle = "${songs.size} ${if (songs.size == 1) "song" else "songs"} • $source",
        thumbnailUrl = thumbnailUrl ?: songs.firstOrNull()?.thumbnailUrl,
        videoId = null,
        browseId = browseId,
    )
}
