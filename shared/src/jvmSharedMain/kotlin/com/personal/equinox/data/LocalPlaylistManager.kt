package com.personal.equinox.data

import com.personal.equinox.data.model.LocalPlaylist
import com.personal.equinox.data.model.Song
import com.personal.equinox.data.model.toLocalSong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Persistent offline JSON storage for user-created and imported local playlists
 * (`files/equinox_local_playlists.json`), shared across `:sharedUi` and `:app`.
 */
object LocalPlaylistManager {

    private const val FILE_NAME = "equinox_local_playlists.json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()
    private var storageFile: File? = null

    private val _playlists = MutableStateFlow<List<LocalPlaylist>>(emptyList())
    val playlists: StateFlow<List<LocalPlaylist>> = _playlists.asStateFlow()

    fun init(filesDir: File) {
        synchronized(lock) {
            storageFile = File(filesDir, FILE_NAME)
            _playlists.value = loadFromDisk()
        }
    }

    fun get(id: String): LocalPlaylist? =
        _playlists.value.firstOrNull { it.id == id }

    fun create(
        title: String,
        songs: List<Song> = emptyList(),
        description: String = "",
        thumbnailUrl: String? = null,
        source: String = "Equinox",
        originalUrl: String? = null,
    ): LocalPlaylist {
        val now = System.currentTimeMillis()
        val localSongs = songs.map { it.toLocalSong() }
        val created = LocalPlaylist(
            id = "lp_${UUID.randomUUID().toString().replace("-", "").take(12)}",
            title = title.trim().ifBlank { "Playlist" },
            description = description,
            thumbnailUrl = thumbnailUrl ?: localSongs.firstOrNull()?.thumbnailUrl,
            source = source,
            originalUrl = originalUrl,
            songs = localSongs,
            createdAt = now,
            updatedAt = now,
        )
        mutate { listOf(created) + it }
        return created
    }

    fun addSongs(playlistId: String, newSongs: List<Song>) {
        if (newSongs.isEmpty()) return
        mutate { list ->
            list.map { pl ->
                if (pl.id != playlistId) {
                    pl
                } else {
                    val existingIds = pl.songs.mapTo(hashSetOf()) { it.videoId }
                    val additions = newSongs.filter { it.videoId !in existingIds }.map { it.toLocalSong() }
                    if (additions.isEmpty()) pl
                    else {
                        val combined = pl.songs + additions
                        pl.copy(
                            songs = combined,
                            thumbnailUrl = pl.thumbnailUrl ?: combined.firstOrNull()?.thumbnailUrl,
                            updatedAt = System.currentTimeMillis(),
                        )
                    }
                }
            }
        }
    }

    fun removeSong(playlistId: String, videoId: String) {
        mutate { list ->
            list.map { pl ->
                if (pl.id != playlistId) {
                    pl
                } else {
                    val remaining = pl.songs.filterNot { it.videoId == videoId }
                    pl.copy(
                        songs = remaining,
                        updatedAt = System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    fun rename(playlistId: String, newTitle: String) {
        val cleaned = newTitle.trim()
        if (cleaned.isEmpty()) return
        mutate { list ->
            list.map { pl ->
                if (pl.id != playlistId) pl
                else pl.copy(title = cleaned, updatedAt = System.currentTimeMillis())
            }
        }
    }

    fun delete(playlistId: String) {
        mutate { list -> list.filterNot { it.id == playlistId } }
    }

    private fun mutate(transform: (List<LocalPlaylist>) -> List<LocalPlaylist>) {
        synchronized(lock) {
            val next = transform(_playlists.value)
            _playlists.value = next
            saveToDisk(next)
        }
    }

    private fun loadFromDisk(): List<LocalPlaylist> {
        val file = storageFile ?: return emptyList()
        if (!file.exists()) return emptyList()
        return runCatching {
            val text = file.readText()
            if (text.isBlank()) emptyList()
            else json.decodeFromString(ListSerializer(LocalPlaylist.serializer()), text)
        }.getOrDefault(emptyList())
    }

    private fun saveToDisk(items: List<LocalPlaylist>) {
        val file = storageFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(json.encodeToString(ListSerializer(LocalPlaylist.serializer()), items))
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }
}
