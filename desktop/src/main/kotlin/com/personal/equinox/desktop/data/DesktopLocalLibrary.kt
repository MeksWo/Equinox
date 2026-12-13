package com.personal.equinox.desktop.data

import com.personal.equinox.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Scans user-selected Windows folders for local audio files (FLAC, ALAC, MP3,
 * M4A, Opus, OGG, WAV, DSD/DSF/DFF) and turns them into playable Equinox [Song]s.
 */
object DesktopLocalLibrary {
    const val LOCAL_PREFIX = "local:"
    private val supportedExtensions = setOf(
        "flac", "mp3", "m4a", "aac", "opus", "ogg", "wav", "alac", "wma", "dsf", "dff", "aiff", "aif",
    )
    private val coverNames = listOf("cover.jpg", "cover.png", "folder.jpg", "folder.png", "front.jpg", "album.jpg")

    private val pathById = ConcurrentHashMap<String, File>()

    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    fun fileFor(videoId: String): File? = pathById[videoId]

    fun isLocal(videoId: String): Boolean = videoId.startsWith(LOCAL_PREFIX)

    suspend fun rescan(folders: List<String> = DesktopSettings.localFolders.value) = withContext(Dispatchers.IO) {
        _scanning.value = true
        try {
            val found = mutableListOf<Song>()
            val newMap = HashMap<String, File>()
            val coverCache = HashMap<File, String?>()

            for (folderPath in folders) {
                val root = File(folderPath)
                if (!root.isDirectory) continue
                root.walkTopDown()
                    .maxDepth(6)
                    .filter { it.isFile && it.extension.lowercase(Locale.US) in supportedExtensions }
                    .forEach { file ->
                        val id = LOCAL_PREFIX + sha1Short(file.absolutePath)
                        newMap[id] = file
                        val (artist, title) = parseFilenameMeta(file)
                        val folderCover = coverCache.getOrPut(file.parentFile) {
                            findFolderCoverUri(file.parentFile)
                        }
                        found += Song(
                            videoId = id,
                            title = title,
                            artist = artist,
                            thumbnailUrl = folderCover,
                            albumName = file.parentFile?.name?.takeUnless { it.equals("Music", ignoreCase = true) },
                        )
                    }
            }
            pathById.clear()
            pathById.putAll(newMap)
            _songs.value = found.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { "${it.artist} ${it.title}" })
        } finally {
            _scanning.value = false
        }
    }

    internal fun parseFilenameMeta(file: File): Pair<String, String> {
        val base = file.nameWithoutExtension
            .replace(Regex("^\\d{1,3}\\s*[.-]\\s*"), "")
            .trim()
        val split = base.split(" - ", limit = 2)
        return if (split.size == 2 && split[0].isNotBlank() && split[1].isNotBlank()) {
            split[0].trim() to split[1].trim()
        } else {
            val fallbackArtist = file.parentFile?.name?.takeIf {
                it.isNotBlank() && !it.equals("Music", ignoreCase = true)
            } ?: "Local Audio"
            fallbackArtist to base.ifBlank { file.name }
        }
    }

    private fun findFolderCoverUri(dir: File?): String? {
        dir ?: return null
        val match = coverNames.firstNotNullOfOrNull { name ->
            File(dir, name).takeIf { it.isFile }
        } ?: return null
        return match.toURI().toString()
    }

    private fun sha1Short(text: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
