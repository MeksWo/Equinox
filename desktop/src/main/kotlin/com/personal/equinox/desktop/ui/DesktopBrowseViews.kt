package com.personal.equinox.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.personal.equinox.data.LocalPlaylistManager
import com.personal.equinox.data.YtMusicRepository
import com.personal.equinox.data.model.ArtistPage
import com.personal.equinox.data.model.HomeShelf
import com.personal.equinox.data.model.LocalPlaylist
import com.personal.equinox.data.model.ROW_ART_PX
import com.personal.equinox.data.model.ShelfItem
import com.personal.equinox.data.model.Song
import com.personal.equinox.data.model.UiState
import com.personal.equinox.data.model.artworkAt
import com.personal.equinox.data.model.toSong
import com.personal.equinox.desktop.data.DesktopHosts
import com.personal.equinox.desktop.data.DesktopLocalLibrary
import com.personal.equinox.desktop.data.DesktopSettings
import com.personal.equinox.desktop.data.DesktopUpdateChecker
import com.personal.equinox.desktop.data.DesktopUpdateInfo
import com.personal.equinox.ui.components.MessageState
import com.personal.equinox.ui.components.SearchPlayingBars
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.swing.JFileChooser
import javax.swing.SwingUtilities

sealed interface DetailTarget {
    data class Collection(
        val browseId: String,
        val title: String,
        val subtitle: String = "",
        val thumbnailUrl: String? = null,
    ) : DetailTarget

    data class Artist(
        val browseId: String,
        val name: String,
        val thumbnailUrl: String? = null,
    ) : DetailTarget

    data class MoodCategory(
        val browseId: String,
        val params: String?,
        val title: String,
    ) : DetailTarget

    data class LocalPlaylistTarget(val playlistId: String) : DetailTarget
}

@Composable
fun DesktopDetailView(
    target: DetailTarget,
    currentSong: Song?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onPlaySongs: (List<Song>, Int, String?) -> Unit,
    onSongMenu: (Song) -> Unit,
    onOpenShelfItem: (ShelfItem) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    when (target) {
        is DetailTarget.LocalPlaylistTarget -> {
            val playlists by LocalPlaylistManager.playlists.collectAsState()
            val pl = playlists.firstOrNull { it.id == target.playlistId }
            if (pl == null) {
                Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    MessageState("Playlist not found", actionLabel = "Go back", onAction = onBack)
                }
            } else {
                LocalPlaylistDetailContent(
                    playlist = pl,
                    currentSong = currentSong,
                    isPlaying = isPlaying,
                    onBack = onBack,
                    onPlaySongs = onPlaySongs,
                    onSongMenu = onSongMenu,
                    contentPadding = contentPadding,
                    modifier = modifier,
                )
            }
        }

        is DetailTarget.Collection -> {
            var state by remember(target.browseId) { mutableStateOf<UiState<YtMusicRepository.SongPage>>(UiState.Loading) }
            var retryKey by remember { mutableStateOf(0) }
            LaunchedEffect(target.browseId, retryKey) {
                state = UiState.Loading
                state = YtMusicRepository.browseSongs(target.browseId).fold(
                    onSuccess = { UiState.Success(it) },
                    onFailure = { UiState.Error(it.message ?: "Could not load tracks") },
                )
            }
            CollectionDetailContent(
                title = (state as? UiState.Success)?.data?.header?.title ?: target.title,
                subtitle = (state as? UiState.Success)?.data?.header?.subtitle ?: target.subtitle,
                thumbnailUrl = (state as? UiState.Success)?.data?.header?.thumbnailUrl ?: target.thumbnailUrl,
                state = state,
                currentSong = currentSong,
                isPlaying = isPlaying,
                onBack = onBack,
                onRetry = { retryKey++ },
                onPlaySongs = onPlaySongs,
                onSongMenu = onSongMenu,
                contentPadding = contentPadding,
                modifier = modifier,
            )
        }

        is DetailTarget.Artist -> {
            var state by remember(target.browseId) { mutableStateOf<UiState<ArtistPage>>(UiState.Loading) }
            var retryKey by remember { mutableStateOf(0) }
            LaunchedEffect(target.browseId, retryKey) {
                state = UiState.Loading
                state = YtMusicRepository.artistPage(target.browseId).fold(
                    onSuccess = { UiState.Success(it) },
                    onFailure = { UiState.Error(it.message ?: "Could not load artist") },
                )
            }
            ArtistDetailContent(
                fallbackName = target.name,
                fallbackArt = target.thumbnailUrl,
                state = state,
                currentSong = currentSong,
                isPlaying = isPlaying,
                onBack = onBack,
                onRetry = { retryKey++ },
                onPlaySongs = onPlaySongs,
                onSongMenu = onSongMenu,
                onOpenShelfItem = onOpenShelfItem,
                contentPadding = contentPadding,
                modifier = modifier,
            )
        }

        is DetailTarget.MoodCategory -> {
            var state by remember(target.browseId, target.params) { mutableStateOf<UiState<List<HomeShelf>>>(UiState.Loading) }
            var retryKey by remember { mutableStateOf(0) }
            LaunchedEffect(target.browseId, target.params, retryKey) {
                state = UiState.Loading
                state = YtMusicRepository.moodGenreShelves(target.browseId, target.params).fold(
                    onSuccess = { UiState.Success(it) },
                    onFailure = { UiState.Error(it.message ?: "Could not load category") },
                )
            }
            MoodCategoryContent(
                title = target.title,
                state = state,
                onBack = onBack,
                onRetry = { retryKey++ },
                onOpenShelfItem = onOpenShelfItem,
                contentPadding = contentPadding,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun CollectionDetailContent(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    state: UiState<YtMusicRepository.SongPage>,
    currentSong: Song?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onPlaySongs: (List<Song>, Int, String?) -> Unit,
    onSongMenu: (Song) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val songs = (state as? UiState.Success)?.data?.songs.orEmpty()
    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            DetailHeader(
                title = title,
                subtitle = buildString {
                    if (subtitle.isNotBlank()) append(subtitle)
                    if (songs.isNotEmpty()) {
                        if (isNotEmpty()) append(" · ")
                        append("${songs.size} tracks")
                    }
                },
                thumbnailUrl = thumbnailUrl,
                onBack = onBack,
                onPlayAll = if (songs.isNotEmpty()) ({ onPlaySongs(songs, 0, title) }) else null,
                onShuffle = if (songs.size > 1) ({ onPlaySongs(songs.shuffled(), 0, title) }) else null,
            )
        }
        when (state) {
            UiState.Loading -> item {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp)
                }
            }
            is UiState.Error -> item {
                MessageState(state.message, actionLabel = "Retry", onAction = onRetry)
            }
            is UiState.Success -> {
                if (songs.isEmpty()) {
                    item { MessageState("No tracks found in this collection.") }
                } else {
                    itemsIndexed(songs, key = { i, s -> "${s.videoId}_$i" }) { index, song ->
                        DesktopTrackRow(
                            index = index + 1,
                            song = song,
                            isCurrent = currentSong?.videoId == song.videoId,
                            isPlaying = isPlaying,
                            onClick = { onPlaySongs(songs, index, title) },
                            onMore = { onSongMenu(song) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalPlaylistDetailContent(
    playlist: LocalPlaylist,
    currentSong: Song?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onPlaySongs: (List<Song>, Int, String?) -> Unit,
    onSongMenu: (Song) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val songs = remember(playlist.songs) { playlist.songs.map { it.toSong() } }
    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            DetailHeader(
                title = playlist.title,
                subtitle = "${songs.size} tracks · Local Playlist",
                thumbnailUrl = playlist.thumbnailUrl,
                onBack = onBack,
                onPlayAll = if (songs.isNotEmpty()) ({ onPlaySongs(songs, 0, playlist.title) }) else null,
                onShuffle = if (songs.size > 1) ({ onPlaySongs(songs.shuffled(), 0, playlist.title) }) else null,
                trailingAction = {
                    ActionButton(
                        label = "Delete",
                        primary = false,
                        onClick = {
                            LocalPlaylistManager.delete(playlist.id)
                            DesktopHosts.showToast("Deleted playlist ${playlist.title}")
                            onBack()
                        },
                    )
                },
            )
        }
        if (songs.isEmpty()) {
            item {
                MessageState("No tracks yet. Right-click or use the menu on any track to add it here.")
            }
        } else {
            itemsIndexed(songs, key = { i, s -> "${s.videoId}_$i" }) { idx, song ->
                DesktopTrackRow(
                    index = idx + 1,
                    song = song,
                    isCurrent = currentSong?.videoId == song.videoId,
                    isPlaying = isPlaying,
                    onClick = { onPlaySongs(songs, idx, playlist.title) },
                    onMore = { onSongMenu(song) },
                )
            }
        }
    }
}

@Composable
private fun ArtistDetailContent(
    fallbackName: String,
    fallbackArt: String?,
    state: UiState<ArtistPage>,
    currentSong: Song?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onPlaySongs: (List<Song>, Int, String?) -> Unit,
    onSongMenu: (Song) -> Unit,
    onOpenShelfItem: (ShelfItem) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val page = (state as? UiState.Success)?.data
    val displayName = page?.name ?: fallbackName
    val sub = listOfNotNull(page?.monthlyListenerCount, page?.subscriberCountText).joinToString(" · ")
    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            DetailHeader(
                title = displayName,
                subtitle = sub.ifBlank { "Artist" },
                thumbnailUrl = page?.thumbnailUrl ?: fallbackArt,
                onBack = onBack,
                onPlayAll = page?.songs?.takeIf { it.isNotEmpty() }?.let { list ->
                    { onPlaySongs(list, 0, displayName) }
                },
                onShuffle = page?.songs?.takeIf { it.size > 1 }?.let { list ->
                    { onPlaySongs(list.shuffled(), 0, displayName) }
                },
            )
        }
        when (state) {
            UiState.Loading -> item {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp)
                }
            }
            is UiState.Error -> item {
                MessageState(state.message, actionLabel = "Retry", onAction = onRetry)
            }
            is UiState.Success -> {
                if (state.data.songs.isNotEmpty()) {
                    item {
                        Text(
                            text = "Top Songs",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
                        )
                    }
                    itemsIndexed(state.data.songs, key = { i, s -> "${s.videoId}_$i" }) { idx, song ->
                        DesktopTrackRow(
                            index = idx + 1,
                            song = song,
                            isCurrent = currentSong?.videoId == song.videoId,
                            isPlaying = isPlaying,
                            onClick = { onPlaySongs(state.data.songs, idx, displayName) },
                            onMore = { onSongMenu(song) },
                        )
                    }
                }
                state.data.sections.forEach { shelf ->
                    if (shelf.items.isNotEmpty()) {
                        item(key = "artist_shelf_${shelf.title}") {
                            Column(modifier = Modifier.padding(top = 20.dp)) {
                                Text(
                                    text = shelf.title,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.padding(bottom = 10.dp),
                                )
                                DesktopShelfRow(
                                    items = shelf.items,
                                    onItemClick = onOpenShelfItem,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoodCategoryContent(
    title: String,
    state: UiState<List<HomeShelf>>,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenShelfItem: (ShelfItem) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 12.dp)) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.onBackground)
            }
            EclipseHorizonRule(modifier = Modifier.widthIn(max = 360.dp))
            Spacer(Modifier.height(16.dp))
        }
        when (state) {
            UiState.Loading -> item {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp)
                }
            }
            is UiState.Error -> item {
                MessageState(state.message, actionLabel = "Retry", onAction = onRetry)
            }
            is UiState.Success -> {
                state.data.forEach { shelf ->
                    if (shelf.items.isNotEmpty()) {
                        item(key = "mood_${shelf.title}") {
                            Column(modifier = Modifier.padding(bottom = 22.dp)) {
                                Text(
                                    text = shelf.title,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.padding(bottom = 10.dp),
                                )
                                DesktopShelfRow(items = shelf.items, onItemClick = onOpenShelfItem)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailHeader(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    onBack: () -> Unit,
    onPlayAll: (() -> Unit)?,
    onShuffle: (() -> Unit)?,
    trailingAction: (@Composable () -> Unit)? = null,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .size(164.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (!thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = thumbnailUrl.artworkAt(400),
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp),
                    )
                }
            }
            Spacer(Modifier.width(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onPlayAll != null) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primary)
                                .clickable(onClick = onPlayAll)
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Play", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                    if (onShuffle != null) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable(onClick = onShuffle)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Shuffle, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Shuffle", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    trailingAction?.invoke()
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        EclipseHorizonRule(modifier = Modifier.widthIn(max = 420.dp))
    }
}

@Composable
fun DesktopLocalMusicView(
    currentSong: Song?,
    isPlaying: Boolean,
    onPlaySongs: (List<Song>, Int, String?) -> Unit,
    onSongMenu: (Song) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val folders by DesktopSettings.localFolders.collectAsState()
    val allSongs by DesktopLocalLibrary.songs.collectAsState()
    val scanning by DesktopLocalLibrary.scanning.collectAsState()
    var filter by remember { mutableStateOf("") }

    val visibleSongs = remember(allSongs, filter) {
        val q = filter.trim().lowercase(Locale.US)
        if (q.isEmpty()) allSongs
        else allSongs.filter {
            it.title.lowercase(Locale.US).contains(q) ||
                it.artist.lowercase(Locale.US).contains(q) ||
                (it.albumName?.lowercase(Locale.US)?.contains(q) == true)
        }
    }

    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Local Music", style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.onBackground)
                    Text(
                        text = "${allSongs.size} audio tracks across ${folders.size} folder${if (folders.size == 1) "" else "s"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(
                        label = "Add Folder",
                        primary = true,
                        onClick = {
                            scope.launch {
                                val chosen = pickWindowsFolder()
                                if (chosen != null) {
                                    DesktopSettings.addLocalFolder(chosen)
                                    DesktopLocalLibrary.rescan()
                                }
                            }
                        },
                    )
                    ActionButton(
                        label = if (scanning) "Scanning…" else "Rescan",
                        primary = false,
                        enabled = !scanning,
                        onClick = { scope.launch { DesktopLocalLibrary.rescan() } },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            EclipseHorizonRule(modifier = Modifier.widthIn(max = 360.dp))
            Spacer(Modifier.height(14.dp))

            if (folders.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    folders.forEach { path ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(
                                onClick = {
                                    DesktopSettings.removeLocalFolder(path)
                                    scope.launch { DesktopLocalLibrary.rescan() }
                                },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Remove folder", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            if (allSongs.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = filter,
                        onValueChange = { filter = it },
                        placeholder = { Text("Filter local tracks by title, artist, or album…") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    ActionButton(
                        label = "Play All",
                        primary = true,
                        enabled = visibleSongs.isNotEmpty(),
                        onClick = { onPlaySongs(visibleSongs, 0, "Local Music") },
                    )
                    ActionButton(
                        label = "Shuffle",
                        primary = false,
                        enabled = visibleSongs.size > 1,
                        onClick = { onPlaySongs(visibleSongs.shuffled(), 0, "Local Music") },
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
        }

        if (scanning && allSongs.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.5.dp)
                }
            }
        } else if (visibleSongs.isEmpty()) {
            item {
                MessageState(
                    if (allSongs.isEmpty()) "No local audio files found. Add a folder containing FLAC, MP3, M4A, Opus, WAV, or DSD tracks."
                    else "No local tracks match \"$filter\".",
                )
            }
        } else {
            itemsIndexed(visibleSongs, key = { _, s -> s.videoId }) { idx, song ->
                DesktopTrackRow(
                    index = idx + 1,
                    song = song,
                    isCurrent = currentSong?.videoId == song.videoId,
                    isPlaying = isPlaying,
                    onClick = { onPlaySongs(visibleSongs, idx, "Local Music") },
                    onMore = { onSongMenu(song) },
                )
            }
        }
    }
}

@Composable
fun DesktopHistoryView(
    history: List<Song>,
    currentSong: Song?,
    isPlaying: Boolean,
    onPlaySongs: (List<Song>, Int, String?) -> Unit,
    onSongMenu: (Song) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            Text("Recently Played", style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(6.dp))
            EclipseHorizonRule(modifier = Modifier.widthIn(max = 360.dp))
            Spacer(Modifier.height(14.dp))
        }
        if (history.isEmpty()) {
            item { MessageState("Tracks you listen to on Equinox Desktop will appear here.") }
        } else {
            itemsIndexed(history, key = { i, s -> "${s.videoId}_$i" }) { idx, song ->
                DesktopTrackRow(
                    index = idx + 1,
                    song = song,
                    isCurrent = currentSong?.videoId == song.videoId,
                    isPlaying = isPlaying,
                    onClick = { onPlaySongs(history, idx, "Recently Played") },
                    onMore = { onSongMenu(song) },
                )
            }
        }
    }
}

@Composable
fun DesktopTrackRow(
    index: Int,
    song: Song,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onMore: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isCurrent) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f) else MaterialTheme.colorScheme.background.copy(alpha = 0f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(30.dp), contentAlignment = Alignment.Center) {
            if (isCurrent) {
                if (isPlaying) {
                    SearchPlayingBars()
                } else {
                    Icon(Icons.Rounded.PlayArrow, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                }
            } else {
                Text(
                    text = index.toString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (!song.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = song.thumbnailUrl.artworkAt(ROW_ART_PX),
                    contentDescription = song.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleSmall,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(song.artist.takeIf { it.isNotBlank() }, song.albumName?.takeIf { it.isNotBlank() }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!song.durationText.isNullOrBlank()) {
            Spacer(Modifier.width(10.dp))
            Text(
                text = song.durationText!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onMore, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "More actions", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun SongActionsDialog(
    song: Song,
    isLiked: Boolean,
    localPlaylists: List<LocalPlaylist>,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToLocalPlaylist: (String) -> Unit,
    onOpenAlbum: ((String) -> Unit)? = null,
    onOpenArtist: ((String) -> Unit)? = null,
) {
    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(18.dp)
        Column(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 400.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface)
                .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f), shape)
                .padding(18.dp),
        ) {
            Text(song.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            Spacer(Modifier.height(6.dp))

            DialogMenuRow("Play next") { onPlayNext(); onDismiss() }
            DialogMenuRow("Add to queue") { onAddToQueue(); onDismiss() }
            DialogMenuRow(if (isLiked) "Remove from liked" else "Add to liked") { onToggleLike(); onDismiss() }
            song.albumId?.let { alb ->
                if (onOpenAlbum != null) DialogMenuRow("Go to album") { onOpenAlbum(alb); onDismiss() }
            }
            song.artistId?.let { art ->
                if (onOpenArtist != null) DialogMenuRow("Go to artist") { onOpenArtist(art); onDismiss() }
            }
            if (localPlaylists.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                Text("Add to local playlist", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                localPlaylists.take(5).forEach { pl ->
                    DialogMenuRow("+ ${pl.title}") {
                        onAddToLocalPlaylist(pl.id)
                        DesktopHosts.showToast("Added to ${pl.title}")
                        onDismiss()
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogMenuRow(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun NewPlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(18.dp)
        Column(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 380.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface)
                .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f), shape)
                .padding(20.dp),
        ) {
            Text("New Local Playlist", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Playlist name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                ActionButton("Cancel", primary = false, onClick = onDismiss)
                Spacer(Modifier.width(8.dp))
                ActionButton("Create", primary = true, enabled = name.isNotBlank()) {
                    onCreate(name.trim())
                    onDismiss()
                }
            }
        }
    }
}

@Composable
fun DesktopUpdateDialog(
    info: DesktopUpdateInfo,
    onDismiss: () -> Unit,
) {
    val sizeText = info.assetSizeBytes.takeIf { it > 0L }?.let {
        String.format(Locale.US, "%.1f MB", it / (1024f * 1024f))
    }
    val meta = listOfNotNull(info.assetName, sizeText).joinToString(" · ")
    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(20.dp)
        Column(
            modifier = Modifier
                .widthIn(min = 380.dp, max = 460.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface)
                .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), shape)
                .padding(22.dp),
        ) {
            Text("Equinox v${info.version}", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(6.dp))
            EclipseHorizonRule()
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (info.notes.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                        .padding(12.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = info.notes.replace("**", "").replace("`", ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Download Update", primary = true, onClick = {
                    DesktopUpdateChecker.openDownload(info, preferReleasePage = false)
                    onDismiss()
                })
                ActionButton("GitHub Release", primary = false, onClick = {
                    DesktopUpdateChecker.openDownload(info, preferReleasePage = true)
                    onDismiss()
                })
                Spacer(Modifier.weight(1f))
                ActionButton("Later", primary = false, onClick = onDismiss)
            }
        }
    }
}

@Composable
private fun DesktopShelfRow(
    items: List<ShelfItem>,
    onItemClick: (ShelfItem) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(items, key = { "${it.browseId}_${it.videoId}_${it.title}" }) { item ->
            Column(
                modifier = Modifier
                    .width(156.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onItemClick(item) }
                    .padding(bottom = 6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(156.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!item.thumbnailUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = item.thumbnailUrl.artworkAt(360),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(32.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(item.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (item.subtitle.isNotBlank()) {
                    Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private suspend fun pickWindowsFolder(): String? = withContext(Dispatchers.IO) {
    var result: String? = null
    SwingUtilities.invokeAndWait {
        val chooser = JFileChooser().apply {
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            dialogTitle = "Select Music Folder"
            isAcceptAllFileFilterUsed = false
        }
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
            result = chooser.selectedFile?.absolutePath
        }
    }
    result
}
