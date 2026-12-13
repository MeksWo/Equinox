package com.personal.equinox.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.personal.equinox.data.LocalPlaylistManager
import com.personal.equinox.data.YtMusicRepository
import com.personal.equinox.data.model.BrowseItem
import com.personal.equinox.data.model.BrowseType
import com.personal.equinox.data.model.EntityType
import com.personal.equinox.data.model.HomeShelf
import com.personal.equinox.data.model.LibraryPage
import com.personal.equinox.data.model.MoodGenreSection
import com.personal.equinox.data.model.ROW_ART_PX
import com.personal.equinox.data.model.SearchFilter
import com.personal.equinox.data.model.SearchHistoryEntity
import com.personal.equinox.data.model.SearchResult
import com.personal.equinox.data.model.ShelfItem
import com.personal.equinox.data.model.Song
import com.personal.equinox.data.model.UiState
import com.personal.equinox.data.model.artworkAt
import com.personal.equinox.data.settings.LastPlayerScreen
import com.personal.equinox.desktop.DesktopBuildInfo
import com.personal.equinox.desktop.data.DesktopAuthStore
import com.personal.equinox.desktop.data.DesktopHosts
import com.personal.equinox.desktop.data.DesktopLocalLibrary
import com.personal.equinox.desktop.data.DesktopPaths
import com.personal.equinox.desktop.data.DesktopSettings
import com.personal.equinox.desktop.data.DesktopUpdateChecker
import com.personal.equinox.desktop.data.DesktopUpdateState
import com.personal.equinox.desktop.playback.DesktopPlayerController
import com.personal.equinox.sharedui.resources.Res
import com.personal.equinox.sharedui.resources.ic_logo
import com.personal.equinox.ui.LocalPullToRefreshEnabled
import com.personal.equinox.ui.icons.EquinoxIcons
import com.personal.equinox.ui.player.NowPlayingScreen
import com.personal.equinox.ui.player.PlayerBack
import com.personal.equinox.ui.player.RepeatModes
import com.personal.equinox.ui.player.ThinSlider
import com.personal.equinox.ui.screens.ExploreScreen
import com.personal.equinox.ui.screens.HomeScreen
import com.personal.equinox.ui.screens.LibraryLink
import com.personal.equinox.ui.screens.LibraryScreen
import com.personal.equinox.ui.screens.SearchScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.painterResource
import java.util.Locale

enum class DesktopTab(val label: String) {
    HOME("For You"),
    EXPLORE("Explore"),
    LIBRARY("Library"),
    SEARCH("Search"),
    LOCAL("Local Music"),
    HISTORY("History"),
    SETTINGS("Settings"),
}

private val searchHistoryJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EquinoxDesktopApp(
    controller: DesktopPlayerController,
    searchFocusRequester: FocusRequester,
    playerExpanded: Boolean,
    onPlayerExpandedChange: (Boolean) -> Unit,
    onSearchActiveChanged: (Boolean) -> Unit,
    onBackRequested: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val themeMode by DesktopSettings.themeMode.collectAsState()
    val colorTheme by DesktopSettings.colorTheme.collectAsState()
    val font by DesktopSettings.font.collectAsState()
    val reduceAnimation by DesktopSettings.reduceAnimation.collectAsState()

    val signedIn by DesktopAuthStore.signedIn.collectAsState()
    val account by DesktopAuthStore.account.collectAsState()
    val localPlaylists by LocalPlaylistManager.playlists.collectAsState()
    val localSongs by DesktopLocalLibrary.songs.collectAsState()
    val updateState by DesktopUpdateChecker.state.collectAsState()
    val toastMessage by DesktopHosts.toastMessage.collectAsState()

    val currentSong by controller.currentSong.collectAsState()
    val isPlaying by controller.isPlaying.collectAsState()
    val isLoading by controller.isLoading.collectAsState()
    val durationMs by controller.durationMs.collectAsState()
    val queue by controller.queue.collectAsState()
    val queueIndex by controller.queueIndex.collectAsState()
    val repeatMode by controller.repeatMode.collectAsState()
    val shuffleEnabled by controller.shuffleEnabled.collectAsState()
    val autoplayEnabled by controller.autoplayEnabled.collectAsState()
    val lyrics by controller.lyrics.collectAsState()
    val lyricsSource by controller.lyricsSource.collectAsState()
    val lyricsProviderStates by controller.lyricsProviderStates.collectAsState()
    val lyricsUnavailable by controller.lyricsUnavailable.collectAsState()
    val likedIds by controller.likedIds.collectAsState()
    val history by controller.history.collectAsState()
    val outputFormat by controller.outputFormat.collectAsState()
    val volume by DesktopSettings.volume.collectAsState()

    // --- Navigation state ---
    var activeTab by remember { mutableStateOf(DesktopTab.HOME) }
    var detailStack by remember { mutableStateOf<List<DetailTarget>>(emptyList()) }
    var activeSongMenu by remember { mutableStateOf<Song?>(null) }
    var newPlaylistOpen by remember { mutableStateOf(false) }
    var lyricsOffsetOpen by remember { mutableStateOf(false) }
    var authRefreshTick by remember { mutableIntStateOf(0) }

    // --- Feed states ---
    var homeState by remember { mutableStateOf<UiState<List<HomeShelf>>>(UiState.Loading) }
    var homeContinuation by remember { mutableStateOf<String?>(null) }
    var homeLoadingMore by remember { mutableStateOf(false) }

    var exploreState by remember { mutableStateOf<UiState<List<MoodGenreSection>>>(UiState.Loading) }
    var libraryState by remember { mutableStateOf<UiState<LibraryPage>>(UiState.Loading) }

    // --- Search state ---
    var searchQuery by remember { mutableStateOf("") }
    var searchFilter by remember { mutableStateOf(SearchFilter.ALL) }
    var searchResults by remember { mutableStateOf<UiState<List<SearchResult>>?>(null) }
    var searchContinuation by remember { mutableStateOf<String?>(null) }
    var searchLoadingMore by remember { mutableStateOf(false) }
    var searchSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var searchTypeahead by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var searchScrollReset by remember { mutableIntStateOf(0) }
    var searchHistory by remember {
        mutableStateOf(
            runCatching {
                if (DesktopPaths.searchHistoryFile.isFile) {
                    searchHistoryJson.decodeFromString<List<SearchHistoryEntity>>(DesktopPaths.searchHistoryFile.readText())
                } else emptyList()
            }.getOrDefault(emptyList()),
        )
    }

    val homeListState = rememberLazyListState()
    val exploreListState = rememberLazyListState()
    val libraryListState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    val pullState = rememberPullToRefreshState()

    fun saveSearchHistory(next: List<SearchHistoryEntity>) {
        searchHistory = next
        scope.launch {
            runCatching { DesktopPaths.searchHistoryFile.writeText(searchHistoryJson.encodeToString(next)) }
        }
    }

    fun recordSearchEntity(entity: SearchHistoryEntity) {
        val next = (listOf(entity) + searchHistory.filterNot { it.id == entity.id }).take(25)
        saveSearchHistory(next)
    }

    fun runSearch(query: String = searchQuery, filter: SearchFilter = searchFilter) {
        val q = query.trim()
        if (q.isEmpty()) {
            searchResults = null
            searchContinuation = null
            return
        }
        activeTab = DesktopTab.SEARCH
        detailStack = emptyList()
        searchResults = UiState.Loading
        searchScrollReset++
        scope.launch {
            YtMusicRepository.searchPage(q, filter, anonymous = !signedIn).fold(
                onSuccess = { page ->
                    searchResults = UiState.Success(page.rows)
                    searchContinuation = page.continuation
                },
                onFailure = { err ->
                    searchResults = UiState.Error(err.message ?: "Search failed")
                },
            )
        }
    }

    fun openShelfItem(item: ShelfItem, shelfTitle: String = "") {
        val vid = item.videoId
        val bid = item.browseId
        when {
            !vid.isNullOrBlank() -> {
                val song = Song(
                    videoId = vid,
                    title = item.title,
                    artist = item.subtitle,
                    thumbnailUrl = item.thumbnailUrl,
                    isVideo = item.isVideo,
                )
                controller.play(listOf(song), 0, sourceLabel = shelfTitle.ifBlank { null })
            }
            !bid.isNullOrBlank() && bid.startsWith("local:") -> {
                activeTab = DesktopTab.LOCAL
                detailStack = emptyList()
            }
            !bid.isNullOrBlank() && bid.startsWith("lp_") -> {
                detailStack = detailStack + DetailTarget.LocalPlaylistTarget(bid)
            }
            !bid.isNullOrBlank() && (bid.startsWith("UC") || bid.startsWith("MPAD")) -> {
                detailStack = detailStack + DetailTarget.Artist(bid, item.title, item.thumbnailUrl)
            }
            !bid.isNullOrBlank() -> {
                detailStack = detailStack + DetailTarget.Collection(bid, item.title, item.subtitle, item.thumbnailUrl)
            }
        }
    }

    fun openBrowseItem(item: BrowseItem) {
        recordSearchEntity(
            SearchHistoryEntity(
                id = item.browseId,
                title = item.title,
                subtitle = item.subtitle,
                artworkUrl = item.thumbnailUrl,
                entityType = when (item.type) {
                    BrowseType.ALBUM -> EntityType.ALBUM
                    BrowseType.ARTIST -> EntityType.ARTIST
                    BrowseType.PLAYLIST -> EntityType.PLAYLIST
                    else -> EntityType.OTHER
                },
            ),
        )
        if (item.type == BrowseType.ARTIST) {
            detailStack = detailStack + DetailTarget.Artist(item.browseId, item.title, item.thumbnailUrl)
        } else {
            detailStack = detailStack + DetailTarget.Collection(item.browseId, item.title, item.subtitle, item.thumbnailUrl)
        }
    }

    fun loadHome() {
        homeState = UiState.Loading
        scope.launch {
            YtMusicRepository.home().fold(
                onSuccess = { feed ->
                    homeState = UiState.Success(feed.shelves)
                    homeContinuation = feed.continuation
                },
                onFailure = { err ->
                    homeState = UiState.Error(err.message ?: "Could not load YouTube Music home")
                },
            )
        }
    }

    fun loadExplore() {
        exploreState = UiState.Loading
        scope.launch {
            YtMusicRepository.moodAndGenres().fold(
                onSuccess = { exploreState = UiState.Success(it) },
                onFailure = { exploreState = UiState.Error(it.message ?: "Could not load Explore") },
            )
        }
    }

    fun loadLibrary() {
        if (!signedIn) {
            libraryState = UiState.Success(LibraryPage(likedSongs = emptyList(), librarySongs = emptyList(), shelves = emptyList()))
            return
        }
        libraryState = UiState.Loading
        scope.launch {
            YtMusicRepository.library().fold(
                onSuccess = { libraryState = UiState.Success(it) },
                onFailure = { libraryState = UiState.Error(it.message ?: "Could not load Library") },
            )
        }
    }

    // Initial startup loads
    LaunchedEffect(authRefreshTick) {
        loadHome()
        loadExplore()
        loadLibrary()
        DesktopAuthStore.refreshAccount()
    }
    LaunchedEffect(Unit) {
        DesktopLocalLibrary.rescan()
        if (DesktopSettings.autoCheckUpdates.value) {
            delay(2_500L)
            DesktopUpdateChecker.check(manual = false)
        }
    }

    // Debounced search suggestions + typeahead
    LaunchedEffect(searchQuery) {
        onSearchActiveChanged(searchQuery.isNotBlank() || activeTab == DesktopTab.SEARCH)
        val q = searchQuery.trim()
        if (q.length < 2) {
            searchSuggestions = emptyList()
            searchTypeahead = emptyList()
            return@LaunchedEffect
        }
        delay(220L)
        launch {
            YtMusicRepository.searchSuggestions(q).onSuccess { searchSuggestions = it }
        }
        launch {
            YtMusicRepository.searchTypeahead(q).onSuccess { searchTypeahead = it.rows }
        }
    }

    // Auto-dismiss toasts
    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(3_200L)
            DesktopHosts.clearToast()
        }
    }

    EquinoxDesktopTheme(themeMode = themeMode, colorTheme = colorTheme, font = font) {
        CompositionLocalProvider(LocalPullToRefreshEnabled provides false) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
            ) {
                val windowW = maxWidth
                val windowH = maxHeight

                Column(modifier = Modifier.fillMaxSize()) {
                    // Main Workspace (Left Rail + Content Area)
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        DesktopSidebar(
                            activeTab = activeTab,
                            hasDetail = detailStack.isNotEmpty(),
                            searchQuery = searchQuery,
                            searchFocusRequester = searchFocusRequester,
                            signedIn = signedIn,
                            accountName = account?.name,
                            localTrackCount = localSongs.size,
                            localPlaylists = localPlaylists,
                            updateAvailable = updateState is DesktopUpdateState.Available,
                            onSearchQueryChange = { q ->
                                searchQuery = q
                                if (q.isNotBlank() && activeTab != DesktopTab.SEARCH) {
                                    activeTab = DesktopTab.SEARCH
                                    detailStack = emptyList()
                                }
                            },
                            onSearchSubmit = { runSearch() },
                            onSelectTab = { tab ->
                                activeTab = tab
                                detailStack = emptyList()
                            },
                            onOpenLocalPlaylist = { plId ->
                                detailStack = listOf(DetailTarget.LocalPlaylistTarget(plId))
                            },
                            onNewPlaylist = { newPlaylistOpen = true },
                        )

                        VerticalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))

                        // Content Pane
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            val pagePadding = PaddingValues(horizontal = 28.dp, vertical = 22.dp)
                            val activeDetail = detailStack.lastOrNull()
                            if (activeDetail != null) {
                                DesktopDetailView(
                                    target = activeDetail,
                                    currentSong = currentSong,
                                    isPlaying = isPlaying,
                                    onBack = { detailStack = detailStack.dropLast(1) },
                                    onPlaySongs = { list, idx, src -> controller.play(list, idx, src) },
                                    onSongMenu = { activeSongMenu = it },
                                    onOpenShelfItem = { openShelfItem(it) },
                                    contentPadding = pagePadding,
                                )
                            } else {
                                when (activeTab) {
                                    DesktopTab.HOME -> {
                                        Column(modifier = Modifier.fillMaxSize()) {
                                            PageTopHeader("For You")
                                            HomeScreen(
                                                state = homeState,
                                                listState = homeListState,
                                                onItemClick = { item, shelfTitle -> openShelfItem(item, shelfTitle) },
                                                onRetry = ::loadHome,
                                                refreshing = false,
                                                onRefresh = ::loadHome,
                                                pullState = pullState,
                                                contentPadding = PaddingValues(bottom = 24.dp),
                                                title = null,
                                                signedIn = signedIn,
                                                onSignIn = { activeTab = DesktopTab.SETTINGS },
                                                onItemLongPress = { item ->
                                                    item.videoId?.let { vid ->
                                                        activeSongMenu = Song(vid, item.title, item.subtitle, item.thumbnailUrl, isVideo = item.isVideo)
                                                    }
                                                },
                                                onLoadMore = homeContinuation?.let { token ->
                                                    {
                                                        if (!homeLoadingMore) {
                                                            homeLoadingMore = true
                                                            scope.launch {
                                                                YtMusicRepository.moreHome(token).onSuccess { more ->
                                                                    val existing = (homeState as? UiState.Success)?.data.orEmpty()
                                                                    homeState = UiState.Success(existing + more.shelves)
                                                                    homeContinuation = more.continuation
                                                                }
                                                                homeLoadingMore = false
                                                            }
                                                        }
                                                    }
                                                },
                                                loadingMore = homeLoadingMore,
                                                leadHero = false,
                                                currentSong = currentSong,
                                                isPlaying = isPlaying,
                                                artworkMotion = !reduceAnimation,
                                            )
                                        }
                                    }

                                    DesktopTab.EXPLORE -> {
                                        Column(modifier = Modifier.fillMaxSize()) {
                                            PageTopHeader("Explore")
                                            ExploreScreen(
                                                state = exploreState,
                                                listState = exploreListState,
                                                onCategoryClick = { mood ->
                                                    detailStack = detailStack + DetailTarget.MoodCategory(
                                                        browseId = mood.browseId,
                                                        params = mood.params,
                                                        title = mood.title,
                                                    )
                                                },
                                                onRetry = ::loadExplore,
                                                refreshing = false,
                                                onRefresh = ::loadExplore,
                                                pullState = pullState,
                                                contentPadding = PaddingValues(bottom = 24.dp),
                                                showTitle = false,
                                            )
                                        }
                                    }

                                    DesktopTab.LIBRARY -> {
                                        val links = remember(localSongs.size) {
                                            listOf(
                                                LibraryLink(
                                                    item = ShelfItem(
                                                        title = "Local Music",
                                                        subtitle = "${localSongs.size} tracks on this PC",
                                                        thumbnailUrl = null,
                                                        videoId = null,
                                                        browseId = "local:pc",
                                                    ),
                                                    icon = Icons.Rounded.Folder,
                                                ),
                                            )
                                        }
                                        Column(modifier = Modifier.fillMaxSize()) {
                                            PageTopHeader("Library")
                                            LibraryScreen(
                                                signedIn = signedIn,
                                                state = libraryState,
                                                listState = libraryListState,
                                                onShelfItemClick = { openShelfItem(it, "Library") },
                                                onShelfItemLongPress = { item ->
                                                    item.videoId?.let { vid ->
                                                        activeSongMenu = Song(vid, item.title, item.subtitle, item.thumbnailUrl)
                                                    }
                                                },
                                                onNewPlaylist = { newPlaylistOpen = true },
                                                onShowAll = { shelf ->
                                                    shelf.items.firstOrNull()?.let { openShelfItem(it, shelf.title) }
                                                },
                                                replay = {},
                                                onSignIn = { activeTab = DesktopTab.SETTINGS },
                                                onRetry = ::loadLibrary,
                                                refreshing = false,
                                                onRefresh = ::loadLibrary,
                                                pullState = pullState,
                                                contentPadding = PaddingValues(bottom = 24.dp),
                                                links = links,
                                                deviceItems = emptyList(),
                                                showTitle = false,
                                            )
                                        }
                                    }

                                    DesktopTab.SEARCH -> {
                                        Column(modifier = Modifier.fillMaxSize()) {
                                            PageTopHeader(if (searchQuery.isBlank()) "Search" else "Search · $searchQuery")
                                            SearchScreen(
                                                query = searchQuery,
                                                onQueryChange = { searchQuery = it },
                                                filter = searchFilter,
                                                currentSong = currentSong,
                                                isPlaying = isPlaying,
                                                onFilterChange = { f ->
                                                    searchFilter = f
                                                    if (searchQuery.isNotBlank()) runSearch(searchQuery, f)
                                                },
                                                results = searchResults,
                                                loadingMore = searchLoadingMore,
                                                onLoadMore = {
                                                    val tok = searchContinuation ?: return@SearchScreen
                                                    if (searchLoadingMore) return@SearchScreen
                                                    searchLoadingMore = true
                                                    scope.launch {
                                                        YtMusicRepository.searchContinuation(tok, searchFilter).onSuccess { more ->
                                                            val cur = (searchResults as? UiState.Success)?.data.orEmpty()
                                                            searchResults = UiState.Success(cur + more.rows)
                                                            searchContinuation = more.continuation
                                                        }
                                                        searchLoadingMore = false
                                                    }
                                                },
                                                listState = searchListState,
                                                scrollResetTrigger = searchScrollReset,
                                                focusRequested = false,
                                                onFocusHandled = {},
                                                onSongClick = { songs, idx ->
                                                    songs.getOrNull(idx)?.let { s ->
                                                        recordSearchEntity(
                                                            SearchHistoryEntity(
                                                                id = s.videoId,
                                                                title = s.title,
                                                                subtitle = "Song · ${s.artist}",
                                                                artworkUrl = s.thumbnailUrl,
                                                                entityType = EntityType.TRACK,
                                                            ),
                                                        )
                                                    }
                                                    controller.play(songs, idx, sourceLabel = "Search")
                                                },
                                                onSongLongPress = { activeSongMenu = it },
                                                onSongSwipe = { controller.playNext(it) },
                                                onTopResultPlay = { controller.play(listOf(it), 0, sourceLabel = "Search") },
                                                onTopResultPlaylist = { controller.play(listOf(it), 0, sourceLabel = "Search") },
                                                onBrowseClick = ::openBrowseItem,
                                                history = searchHistory,
                                                suggestions = searchSuggestions,
                                                typeaheadResults = searchTypeahead,
                                                onSubmit = { runSearch() },
                                                onSuggestionClick = { sug ->
                                                    searchQuery = sug
                                                    runSearch(sug)
                                                },
                                                onHistoryClick = { ent ->
                                                    when (ent.entityType) {
                                                        EntityType.TRACK -> controller.play(
                                                            listOf(Song(ent.id, ent.title, ent.subtitle.removePrefix("Song · "), ent.artworkUrl)),
                                                            0,
                                                        )
                                                        EntityType.ARTIST -> detailStack = detailStack + DetailTarget.Artist(ent.id, ent.title, ent.artworkUrl)
                                                        else -> detailStack = detailStack + DetailTarget.Collection(ent.id, ent.title, ent.subtitle, ent.artworkUrl)
                                                    }
                                                },
                                                onHistoryRemove = { id -> saveSearchHistory(searchHistory.filterNot { it.id == id }) },
                                                onHistoryClear = { saveSearchHistory(emptyList()) },
                                                onTypeaheadLongPress = { activeSongMenu = it },
                                                contentPadding = PaddingValues(bottom = 24.dp),
                                                topPadding = 0.dp,
                                                showField = false,
                                            )
                                        }
                                    }

                                    DesktopTab.LOCAL -> DesktopLocalMusicView(
                                        currentSong = currentSong,
                                        isPlaying = isPlaying,
                                        onPlaySongs = { list, idx, src -> controller.play(list, idx, src) },
                                        onSongMenu = { activeSongMenu = it },
                                        contentPadding = pagePadding,
                                    )

                                    DesktopTab.HISTORY -> DesktopHistoryView(
                                        history = history,
                                        currentSong = currentSong,
                                        isPlaying = isPlaying,
                                        onPlaySongs = { list, idx, src -> controller.play(list, idx, src) },
                                        onSongMenu = { activeSongMenu = it },
                                        contentPadding = pagePadding,
                                    )

                                    DesktopTab.SETTINGS -> DesktopSettingsView(
                                        controller = controller,
                                        onSignedInChanged = { authRefreshTick++ },
                                        contentPadding = pagePadding,
                                    )
                                }
                            }
                        }
                    }

                    // Bottom Persistent Smoked Obsidian Mini-Player Bar
                    DesktopMiniPlayerBar(
                        song = currentSong,
                        isPlaying = isPlaying,
                        isLoading = isLoading,
                        controller = controller,
                        durationMs = durationMs,
                        shuffleEnabled = shuffleEnabled,
                        repeatMode = repeatMode,
                        volume = volume,
                        formatSummary = outputFormat.summary,
                        onExpand = {
                            if (currentSong != null) {
                                DesktopSettings.setLastPlayerScreen(LastPlayerScreen.MAIN)
                                onPlayerExpandedChange(true)
                            }
                        },
                        onOpenLyrics = {
                            if (currentSong != null) {
                                DesktopSettings.setLastPlayerScreen(LastPlayerScreen.LYRICS)
                                onPlayerExpandedChange(true)
                            }
                        },
                        onOpenQueue = {
                            if (currentSong != null) {
                                DesktopSettings.setLastPlayerScreen(LastPlayerScreen.QUEUE)
                                onPlayerExpandedChange(true)
                            }
                        },
                    )
                }

                // Full-Window Expanded Now Playing Overlay (uses :sharedUi's real LandscapePlayer!)
                val playingTrack = currentSong
                AnimatedVisibility(
                    visible = playerExpanded && playingTrack != null,
                    enter = fadeIn() + slideInVertically { it / 12 },
                    exit = fadeOut() + slideOutVertically { it / 12 },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (playingTrack != null) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            NowPlayingScreen(
                                song = playingTrack,
                                isPlaying = isPlaying,
                                isLoading = isLoading,
                                position = controller.position,
                                durationMs = durationMs,
                                audioVersionSwitching = false,
                                qualityUpgraded = false,
                                queue = queue,
                                queueIndex = queueIndex,
                                hasPrevious = queueIndex > 0 || repeatMode == RepeatModes.ALL,
                                hasNext = queueIndex + 1 < queue.size || repeatMode == RepeatModes.ALL,
                                repeatMode = repeatMode,
                                shuffleEnabled = shuffleEnabled,
                                autoplayEnabled = autoplayEnabled,
                                signedIn = signedIn,
                                accountName = account?.name,
                                likeStatus = controller.likeStatusFor(playingTrack.videoId),
                                onToggleLike = { controller.toggleLike(playingTrack) },
                                onPlayPause = controller::togglePlayPause,
                                onNext = controller::next,
                                onPrevious = controller::previous,
                                onSeek = controller::seekTo,
                                onSeekFraction = controller::seekFraction,
                                onToggleShuffle = controller::toggleShuffle,
                                onCycleRepeat = controller::cycleRepeat,
                                onToggleAutoplay = controller::toggleAutoplay,
                                onJumpTo = controller::jumpTo,
                                onRemoveFromQueue = controller::removeFromQueue,
                                onMoveInQueue = controller::moveInQueue,
                                onClearQueue = {
                                    controller.clearQueue()
                                    onPlayerExpandedChange(false)
                                },
                                onOpenMenu = { activeSongMenu = playingTrack },
                                onOpenAlbum = { albumId ->
                                    onPlayerExpandedChange(false)
                                    detailStack = detailStack + DetailTarget.Collection(albumId, playingTrack.albumName ?: "Album", playingTrack.artist, playingTrack.thumbnailUrl)
                                },
                                onOpenArtist = { artistId, artistName ->
                                    onPlayerExpandedChange(false)
                                    if (!artistId.isNullOrBlank()) {
                                        detailStack = detailStack + DetailTarget.Artist(artistId, artistName)
                                    } else {
                                        scope.launch {
                                            YtMusicRepository.findArtistPageId(artistName).onSuccess { resolved ->
                                                if (!resolved.isNullOrBlank()) {
                                                    detailStack = detailStack + DetailTarget.Artist(resolved, artistName)
                                                }
                                            }
                                        }
                                    }
                                },
                                onOpenPlaybackSource = { onPlayerExpandedChange(false) },
                                lyrics = lyrics,
                                lyricsSource = lyricsSource,
                                lyricsProviderStates = lyricsProviderStates,
                                onSelectLyricsProvider = controller::selectLyricsProvider,
                                lyricsUnavailable = lyricsUnavailable,
                                lyricsOffsetOpen = lyricsOffsetOpen,
                                onDismissLyricsOffset = { lyricsOffsetOpen = false },
                                windowWidth = windowW,
                                windowHeight = windowH,
                                menuOpen = { activeSongMenu != null },
                            )

                            // Top-left Collapse Player pill
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(16.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.48f))
                                    .border(0.75.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
                                    .clickable {
                                        if (!PlayerBack.dispatch()) onPlayerExpandedChange(false)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Minimize player", tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Back", style = MaterialTheme.typography.labelMedium, color = Color.White)
                                }
                            }
                        }
                    }
                }

                // Song Action Menu
                activeSongMenu?.let { song ->
                    SongActionsDialog(
                        song = song,
                        isLiked = song.videoId in likedIds,
                        localPlaylists = localPlaylists,
                        onDismiss = { activeSongMenu = null },
                        onPlayNext = { controller.playNext(song) },
                        onAddToQueue = { controller.addToQueue(song) },
                        onToggleLike = { controller.toggleLike(song) },
                        onAddToLocalPlaylist = { plId -> LocalPlaylistManager.addSongs(plId, listOf(song)) },
                        onOpenAlbum = { albumId ->
                            onPlayerExpandedChange(false)
                            detailStack = detailStack + DetailTarget.Collection(albumId, song.albumName ?: "Album", song.artist, song.thumbnailUrl)
                        },
                        onOpenArtist = { artistId ->
                            onPlayerExpandedChange(false)
                            detailStack = detailStack + DetailTarget.Artist(artistId, song.artist)
                        },
                    )
                }

                // New Local Playlist Dialog
                if (newPlaylistOpen) {
                    NewPlaylistDialog(
                        onDismiss = { newPlaylistOpen = false },
                        onCreate = { name ->
                            val created = LocalPlaylistManager.create(name)
                            DesktopHosts.showToast("Created playlist ${created.title}")
                        },
                    )
                }

                // GitHub Update Available Dialog
                (updateState as? DesktopUpdateState.Available)?.let { avail ->
                    DesktopUpdateDialog(
                        info = avail.info,
                        onDismiss = { DesktopUpdateChecker.dismiss() },
                    )
                }

                // Non-blocking Toast Pill
                AnimatedVisibility(
                    visible = toastMessage != null,
                    enter = fadeIn() + slideInVertically { it / 2 },
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 24.dp, bottom = 92.dp),
                ) {
                    toastMessage?.let { msg ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PageTopHeader(title: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 10.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        EclipseHorizonRule(modifier = Modifier.widthIn(max = 320.dp))
    }
}

@Composable
private fun DesktopSidebar(
    activeTab: DesktopTab,
    hasDetail: Boolean,
    searchQuery: String,
    searchFocusRequester: FocusRequester,
    signedIn: Boolean,
    accountName: String?,
    localTrackCount: Int,
    localPlaylists: List<com.personal.equinox.data.model.LocalPlaylist>,
    updateAvailable: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onSelectTab: (DesktopTab) -> Unit,
    onOpenLocalPlaylist: (String) -> Unit,
    onNewPlaylist: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(236.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 14.dp, vertical = 18.dp),
    ) {
        // Brand wordmark + Alpha tag
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Image(
                painter = painterResource(Res.drawable.ic_logo),
                contentDescription = "Equinox",
                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface),
                contentScale = ContentScale.Fit,
                modifier = Modifier.height(28.dp),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(0.6.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "ALPHA",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, letterSpacing = 0.8.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        EclipseHorizonRule(modifier = Modifier.padding(horizontal = 6.dp))
        Spacer(Modifier.height(14.dp))

        // Global Search Input (Ctrl+K)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(11.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f))
                .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(11.dp))
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = "Search",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (searchQuery.isEmpty()) {
                    Text(
                        text = "Search (Ctrl+K)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(searchFocusRequester),
                )
            }
            if (searchQuery.isNotEmpty()) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Clear search",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(15.dp)
                        .clickable { onSearchQueryChange("") },
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // Primary Navigation
        SidebarNavItem("For You", EquinoxIcons.Home, !hasDetail && activeTab == DesktopTab.HOME) { onSelectTab(DesktopTab.HOME) }
        SidebarNavItem("Explore", EquinoxIcons.TabExplore, !hasDetail && activeTab == DesktopTab.EXPLORE) { onSelectTab(DesktopTab.EXPLORE) }
        SidebarNavItem("Library", EquinoxIcons.TabLibrary, !hasDetail && activeTab == DesktopTab.LIBRARY) { onSelectTab(DesktopTab.LIBRARY) }
        SidebarNavItem(
            label = if (localTrackCount > 0) "Local Music ($localTrackCount)" else "Local Music",
            icon = Icons.Rounded.Folder,
            selected = !hasDetail && activeTab == DesktopTab.LOCAL,
        ) { onSelectTab(DesktopTab.LOCAL) }
        SidebarNavItem("History", Icons.Rounded.History, !hasDetail && activeTab == DesktopTab.HISTORY) { onSelectTab(DesktopTab.HISTORY) }
        SidebarNavItem(
            label = if (updateAvailable) "Settings · Update" else "Settings",
            icon = Icons.Rounded.Settings,
            selected = !hasDetail && activeTab == DesktopTab.SETTINGS,
        ) { onSelectTab(DesktopTab.SETTINGS) }

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        Spacer(Modifier.height(12.dp))

        // Local Playlists list
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "PLAYLISTS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                Icons.Rounded.Add,
                contentDescription = "New playlist",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onNewPlaylist),
            )
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(localPlaylists, key = { it.id }) { pl ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { onOpenLocalPlaylist(pl.id) }
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = pl.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Bottom Account / Version Chip
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onSelectTab(DesktopTab.SETTINGS) }
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Person, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (signedIn) (accountName ?: "YouTube Music") else "Guest Mode",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = DesktopBuildInfo.DISPLAY_VERSION,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SidebarNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(11.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.W600 else FontWeight.W500,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DesktopMiniPlayerBar(
    song: Song?,
    isPlaying: Boolean,
    isLoading: Boolean,
    controller: DesktopPlayerController,
    durationMs: Long,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    volume: Float,
    formatSummary: String,
    onExpand: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val posMs = controller.position.positionMs
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableStateOf(0f) }
    val progress = when {
        dragging -> dragFraction
        durationMs > 0L -> (posMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(80.dp)
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left: Track Info + Expand trigger
            Row(
                modifier = Modifier
                    .weight(0.32f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = song != null, onClick = onExpand)
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    if (song?.thumbnailUrl != null) {
                        AsyncImage(
                            model = song.thumbnailUrl.artworkAt(ROW_ART_PX),
                            contentDescription = song.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song?.title ?: "Nothing playing",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            song == null -> "Pick any track from For You, Search, or Local Music"
                            formatSummary.isNotBlank() -> "${song.artist} · $formatSummary"
                            else -> song.artist
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Center: Transport + Scrubber
            Column(
                modifier = Modifier.weight(0.40f).padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = controller::toggleShuffle, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Rounded.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (shuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    IconButton(onClick = controller::previous, enabled = song != null, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
                    }
                    // Eclipse Play Disc
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable(enabled = song != null, onClick = controller::togglePlayPause),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    IconButton(onClick = controller::next, enabled = song != null, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
                    }
                    IconButton(onClick = controller::cycleRepeat, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = if (repeatMode == RepeatModes.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            contentDescription = "Repeat",
                            tint = if (repeatMode != RepeatModes.OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatClock(if (dragging) (dragFraction * durationMs).toLong() else posMs),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(38.dp),
                    )
                    ThinSlider(
                        value = progress,
                        onValueChange = { f ->
                            if (song != null && durationMs > 0L) {
                                dragging = true
                                dragFraction = f
                            }
                        },
                        onValueChangeFinished = {
                            if (dragging) {
                                controller.seekFraction(dragFraction)
                                dragging = false
                            }
                        },
                        loading = isLoading,
                        idleHeight = 4.dp,
                        activeHeight = 7.dp,
                        activeColor = MaterialTheme.colorScheme.primary,
                        inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f),
                        markerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    Text(
                        text = formatClock(durationMs),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(38.dp),
                    )
                }
            }

            // Right: Lyrics, Queue, Volume, Expand
            Row(
                modifier = Modifier.weight(0.28f),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onOpenLyrics, enabled = song != null, modifier = Modifier.size(34.dp)) {
                    Icon(EquinoxIcons.LyricsQuote, contentDescription = "Lyrics", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onOpenQueue, enabled = song != null, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "Queue", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
                IconButton(
                    onClick = { controller.setVolume(if (volume > 0.01f) 0f else 0.85f) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = when {
                            volume <= 0.01f -> Icons.AutoMirrored.Rounded.VolumeOff
                            volume < 0.5f -> Icons.AutoMirrored.Rounded.VolumeDown
                            else -> Icons.AutoMirrored.Rounded.VolumeUp
                        },
                        contentDescription = "Mute",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                ThinSlider(
                    value = volume,
                    onValueChange = controller::setVolume,
                    idleHeight = 4.dp,
                    activeHeight = 7.dp,
                    activeColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.90f),
                    inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f),
                    markerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                    modifier = Modifier.width(92.dp).padding(horizontal = 4.dp),
                )
                IconButton(onClick = onExpand, enabled = song != null, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Expand player", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

private fun formatClock(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val m = totalSec / 60L
    val s = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", m, s)
}
