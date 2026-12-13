package com.personal.equinox.desktop.playback

import com.personal.equinox.data.YtMusicRepository
import com.personal.equinox.data.innertube.InnerTubeXResolver
import com.personal.equinox.data.innertube.StreamResolver
import com.personal.equinox.data.lyrics.LyricLine
import com.personal.equinox.data.lyrics.LyricsRepository
import com.personal.equinox.data.lyrics.LyricsSource
import com.personal.equinox.data.model.LikeStatus
import com.personal.equinox.data.model.LocalSong
import com.personal.equinox.data.model.Song
import com.personal.equinox.data.model.toLocalSong
import com.personal.equinox.data.model.toSong
import com.personal.equinox.desktop.audio.LocalStreamProxy
import com.personal.equinox.desktop.audio.MpvAudioEngine
import com.personal.equinox.desktop.data.DesktopAuthStore
import com.personal.equinox.desktop.data.DesktopLocalLibrary
import com.personal.equinox.desktop.data.DesktopPaths
import com.personal.equinox.desktop.data.DesktopSettings
import com.personal.equinox.playback.PlaybackPosition
import com.personal.equinox.ui.LyricsProviderState
import com.personal.equinox.ui.player.AudioOutputDevice
import com.personal.equinox.ui.player.OutputFormatUi
import com.personal.equinox.ui.player.RepeatModes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToLong

/**
 * Single playback, queue, synced lyrics, history, and likes owner for Equinox Desktop.
 * Connects `:shared`'s [StreamResolver], [YtMusicRepository], and [LyricsRepository]
 * to our in-process [MpvAudioEngine].
 */
class DesktopPlayerController(
    private val onShowMessage: (String) -> Unit,
) : AutoCloseable {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val position = PlaybackPosition()

    private val _queue = MutableStateFlow<List<Song>>(emptyList())
    val queue: StateFlow<List<Song>> = _queue.asStateFlow()

    private val _queueIndex = MutableStateFlow(-1)
    val queueIndex: StateFlow<Int> = _queueIndex.asStateFlow()

    private val _currentSong = MutableStateFlow<Song?>(null)
    val currentSong: StateFlow<Song?> = _currentSong.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatModes.OFF)
    val repeatMode: StateFlow<Int> = _repeatMode.asStateFlow()

    private val _shuffleEnabled = MutableStateFlow(false)
    val shuffleEnabled: StateFlow<Boolean> = _shuffleEnabled.asStateFlow()

    private val _autoplayEnabled = MutableStateFlow(true)
    val autoplayEnabled: StateFlow<Boolean> = _autoplayEnabled.asStateFlow()

    private val _playbackSourceLabel = MutableStateFlow<String?>(null)
    val playbackSourceLabel: StateFlow<String?> = _playbackSourceLabel.asStateFlow()

    private val _outputFormat = MutableStateFlow(OutputFormatUi())
    val outputFormat: StateFlow<OutputFormatUi> = _outputFormat.asStateFlow()

    private val _audioDevices = MutableStateFlow<List<AudioOutputDevice>>(emptyList())
    val audioDevices: StateFlow<List<AudioOutputDevice>> = _audioDevices.asStateFlow()

    // --- Lyrics state ---
    private val _lyrics = MutableStateFlow<List<LyricLine>?>(null)
    val lyrics: StateFlow<List<LyricLine>?> = _lyrics.asStateFlow()

    private val _lyricsSource = MutableStateFlow<LyricsSource?>(null)
    val lyricsSource: StateFlow<LyricsSource?> = _lyricsSource.asStateFlow()

    private val _lyricsProviderStates = MutableStateFlow<Map<LyricsSource, LyricsProviderState>>(emptyMap())
    val lyricsProviderStates: StateFlow<Map<LyricsSource, LyricsProviderState>> = _lyricsProviderStates.asStateFlow()

    private val _lyricsUnavailable = MutableStateFlow(false)
    val lyricsUnavailable: StateFlow<Boolean> = _lyricsUnavailable.asStateFlow()

    // --- Local likes & listening history ---
    private val _likedIds = MutableStateFlow<Set<String>>(emptySet())
    val likedIds: StateFlow<Set<String>> = _likedIds.asStateFlow()

    private val _history = MutableStateFlow<List<Song>>(emptyList())
    val history: StateFlow<List<Song>> = _history.asStateFlow()

    private var playJob: Job? = null
    private var lyricsJob: Job? = null
    private var radioJob: Job? = null
    private var tickerJob: Job? = null

    private val streamProxy = LocalStreamProxy()

    val engine: MpvAudioEngine = MpvAudioEngine(
        onTrackEnded = { scope.launch { handleTrackEnded() } },
        onPlaybackError = { msg ->
            _isLoading.value = false
            _isPlaying.value = false
            onShowMessage(msg)
        },
        onMetadataUpdated = { title, artist, durMs ->
            if (durMs > 0L) _durationMs.value = durMs
            val cur = _currentSong.value
            if (cur != null && DesktopLocalLibrary.isLocal(cur.videoId)) {
                val updated = cur.copy(
                    title = title?.takeIf { it.isNotBlank() && !it.endsWith(".flac", true) && !it.endsWith(".mp3", true) } ?: cur.title,
                    artist = artist?.takeIf { it.isNotBlank() } ?: cur.artist,
                )
                if (updated != cur) _currentSong.value = updated
            }
            _outputFormat.value = engine.currentOutputFormat()
        },
    )

    init {
        loadPersistedLists()
        if (engine.isAvailable) {
            engine.setVolume(DesktopSettings.volume.value)
            engine.setWasapiExclusive(DesktopSettings.wasapiExclusive.value)
            engine.setAudioDevice(DesktopSettings.audioDeviceName.value)
            engine.applyEqualizer(DesktopSettings.eqEnabled.value, DesktopSettings.eqBandsDb.value)
            refreshAudioDevices()
        }
        startPositionTicker()
    }

    private fun startPositionTicker() {
        tickerJob = scope.launch {
            var formatTick = 0
            while (isActive) {
                if (engine.isAvailable && _currentSong.value != null) {
                    val pos = engine.currentPositionMs()
                    val dur = engine.currentDurationMs()
                    val paused = engine.isPaused()
                    val idle = engine.isCoreIdle()
                    withContext(Dispatchers.Main) {
                        if (dur > 0L && dur != _durationMs.value) {
                            _durationMs.value = dur
                        }
                        if (_isLoading.value && pos > 0L) {
                            _isLoading.value = false
                        }
                        position.advancing = !paused && !idle && !_isLoading.value
                        position.report(pos, System.nanoTime())
                    }
                    if (++formatTick % 8 == 0) {
                        _outputFormat.value = engine.currentOutputFormat()
                    }
                }
                delay(150L)
            }
        }
    }

    fun refreshAudioDevices() {
        if (!engine.isAvailable) return
        _audioDevices.value = engine.toOutputDevices()
    }

    fun selectAudioDeviceById(id: Int?) {
        if (!engine.isAvailable) return
        val name = engine.selectAudioDeviceById(id)
        DesktopSettings.setAudioDeviceName(name)
        refreshAudioDevices()
    }

    fun selectAudioDeviceByName(name: String) {
        if (!engine.isAvailable) return
        engine.setAudioDevice(name)
        DesktopSettings.setAudioDeviceName(name)
        refreshAudioDevices()
    }

    fun setWasapiExclusive(enabled: Boolean) {
        DesktopSettings.setWasapiExclusive(enabled)
        engine.setWasapiExclusive(enabled)
        _outputFormat.value = engine.currentOutputFormat()
    }

    fun applyEqualizer(enabled: Boolean, bandsDb: List<Float>) {
        DesktopSettings.setEqEnabled(enabled)
        DesktopSettings.setEqBands(bandsDb)
        engine.applyEqualizer(enabled, bandsDb)
    }

    fun setVolume(level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        DesktopSettings.setVolume(clamped)
        engine.setVolume(clamped)
    }

    fun play(songs: List<Song>, startIndex: Int = 0, sourceLabel: String? = null) {
        if (songs.isEmpty()) return
        val idx = startIndex.coerceIn(0, songs.lastIndex)
        _queue.value = songs
        _queueIndex.value = idx
        _playbackSourceLabel.value = sourceLabel
        playAtIndex(idx, fetchRadioIfSingle = songs.size == 1)
    }

    fun playNext(song: Song) {
        val list = _queue.value.toMutableList()
        if (list.isEmpty()) {
            play(listOf(song), 0)
            return
        }
        val insertAt = (_queueIndex.value + 1).coerceIn(0, list.size)
        list.add(insertAt, song)
        _queue.value = list
        onShowMessage("Playing next: ${song.title}")
    }

    fun addToQueue(song: Song) {
        val list = _queue.value
        if (list.isEmpty()) {
            play(listOf(song), 0)
            return
        }
        _queue.value = list + song
        onShowMessage("Added to queue: ${song.title}")
    }

    fun jumpTo(index: Int) {
        if (index !in _queue.value.indices) return
        _queueIndex.value = index
        playAtIndex(index, fetchRadioIfSingle = false)
    }

    fun removeFromQueue(index: Int) {
        val list = _queue.value.toMutableList()
        if (index !in list.indices) return
        val curIdx = _queueIndex.value
        list.removeAt(index)
        _queue.value = list
        when {
            list.isEmpty() -> clearQueue()
            index < curIdx -> _queueIndex.value = curIdx - 1
            index == curIdx -> {
                val next = curIdx.coerceAtMost(list.lastIndex)
                _queueIndex.value = next
                playAtIndex(next, fetchRadioIfSingle = false)
            }
        }
    }

    fun moveInQueue(from: Int, to: Int) {
        val list = _queue.value.toMutableList()
        if (from !in list.indices || to !in list.indices || from == to) return
        val item = list.removeAt(from)
        list.add(to, item)
        val cur = _queueIndex.value
        val newCur = when {
            cur == from -> to
            from < cur && to >= cur -> cur - 1
            from > cur && to <= cur -> cur + 1
            else -> cur
        }
        _queue.value = list
        _queueIndex.value = newCur
    }

    fun clearQueue() {
        playJob?.cancel()
        lyricsJob?.cancel()
        engine.stop()
        _queue.value = emptyList()
        _queueIndex.value = -1
        _currentSong.value = null
        _isPlaying.value = false
        _isLoading.value = false
        _durationMs.value = 0L
        _lyrics.value = null
        _lyricsSource.value = null
        position.seeks++
        position.report(0L)
    }

    fun togglePlayPause() {
        val cur = _currentSong.value ?: return
        if (!engine.isAvailable) {
            onShowMessage("libmpv-2.dll is unavailable: ${engine.unavailableReason ?: "missing"}")
            return
        }
        val nowPlaying = !_isPlaying.value
        _isPlaying.value = nowPlaying
        engine.setPaused(!nowPlaying)
        if (nowPlaying && engine.isCoreIdle()) {
            playAtIndex(_queueIndex.value.coerceAtLeast(0), fetchRadioIfSingle = false)
        }
    }

    fun seekTo(ms: Long) {
        val dur = _durationMs.value
        val target = if (dur > 0L) ms.coerceIn(0L, dur) else ms.coerceAtLeast(0L)
        position.seeks++
        position.report(target, System.nanoTime())
        engine.seekMs(target)
    }

    fun seekFraction(fraction: Float) {
        val dur = _durationMs.value
        if (dur <= 0L) return
        seekTo((fraction.coerceIn(0f, 1f) * dur).roundToLong())
    }

    fun next() {
        val q = _queue.value
        if (q.isEmpty()) return
        val cur = _queueIndex.value
        val nextIdx = when {
            _shuffleEnabled.value && q.size > 1 -> (q.indices - cur).random()
            cur + 1 < q.size -> cur + 1
            _repeatMode.value == RepeatModes.ALL -> 0
            else -> return
        }
        _queueIndex.value = nextIdx
        playAtIndex(nextIdx, fetchRadioIfSingle = false)
    }

    fun previous() {
        if (position.positionMs > 3_500L) {
            seekTo(0L)
            return
        }
        val q = _queue.value
        if (q.isEmpty()) return
        val cur = _queueIndex.value
        val prevIdx = when {
            cur > 0 -> cur - 1
            _repeatMode.value == RepeatModes.ALL -> q.lastIndex
            else -> {
                seekTo(0L)
                return
            }
        }
        _queueIndex.value = prevIdx
        playAtIndex(prevIdx, fetchRadioIfSingle = false)
    }

    fun toggleShuffle() { _shuffleEnabled.value = !_shuffleEnabled.value }

    fun cycleRepeat() {
        _repeatMode.value = when (_repeatMode.value) {
            RepeatModes.OFF -> RepeatModes.ALL
            RepeatModes.ALL -> RepeatModes.ONE
            else -> RepeatModes.OFF
        }
    }

    fun toggleAutoplay() { _autoplayEnabled.value = !_autoplayEnabled.value }

    fun likeStatusFor(videoId: String): LikeStatus =
        if (videoId in _likedIds.value) LikeStatus.LIKE else LikeStatus.INDIFFERENT

    fun toggleLike(song: Song) {
        val current = _likedIds.value
        val nowLiked = song.videoId !in current
        _likedIds.value = if (nowLiked) current + song.videoId else current - song.videoId
        saveLikedIds()
        if (DesktopAuthStore.signedIn.value && !DesktopLocalLibrary.isLocal(song.videoId)) {
            scope.launch {
                YtMusicRepository.rate(
                    song.videoId,
                    if (nowLiked) LikeStatus.LIKE else LikeStatus.INDIFFERENT,
                )
            }
        }
    }

    fun selectLyricsProvider(source: LyricsSource) {
        val song = _currentSong.value ?: return
        loadLyricsFor(song, forcedOrder = listOf(source), forcedSources = setOf(source))
    }

    private fun playAtIndex(index: Int, fetchRadioIfSingle: Boolean) {
        val song = _queue.value.getOrNull(index) ?: return
        playJob?.cancel()
        lyricsJob?.cancel()

        _currentSong.value = song
        _isLoading.value = true
        _isPlaying.value = true
        _durationMs.value = parseDurationText(song.durationText)
        _lyrics.value = null
        _lyricsSource.value = null
        _lyricsUnavailable.value = false
        _lyricsProviderStates.value = emptyMap()
        position.seeks++
        position.advancing = false
        position.report(0L, System.nanoTime())
        recordHistory(song)

        if (!engine.isAvailable) {
            _isLoading.value = false
            _isPlaying.value = false
            onShowMessage("Audio engine unavailable (missing libmpv-2.dll)")
            return
        }

        playJob = scope.launch {
            try {
                if (DesktopLocalLibrary.isLocal(song.videoId)) {
                    val file = DesktopLocalLibrary.fileFor(song.videoId)
                        ?: error("Local file not found on disk")
                    engine.load(file.absolutePath, mediaTitle = "${song.artist} - ${song.title}")
                } else {
                    val streamUrl = StreamResolver.resolve(song.videoId)
                    val headers = StreamResolver.mediaHeadersFor(streamUrl)
                    val localUrl = streamProxy.register(streamUrl, headers)
                    engine.load(localUrl, mediaTitle = "${song.artist} - ${song.title}")
                }
                loadLyricsFor(song)
                if (fetchRadioIfSingle && _autoplayEnabled.value && !DesktopLocalLibrary.isLocal(song.videoId)) {
                    appendAutoplayRadio(song.videoId)
                }
                // Warm next track stream URL in background for instant skipping
                val nextTrack = _queue.value.getOrNull(index + 1)
                if (nextTrack != null && !DesktopLocalLibrary.isLocal(nextTrack.videoId)) {
                    launch { runCatching { StreamResolver.resolve(nextTrack.videoId) } }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _isLoading.value = false
                _isPlaying.value = false
                onShowMessage("Could not play ${song.title}: ${e.message ?: "stream error"}")
            }
        }
    }

    private suspend fun handleTrackEnded() {
        val q = _queue.value
        val cur = _queueIndex.value
        if (q.isEmpty() || cur !in q.indices) return
        if (_repeatMode.value == RepeatModes.ONE) {
            playAtIndex(cur, fetchRadioIfSingle = false)
            return
        }
        val nextIdx = when {
            _shuffleEnabled.value && q.size > 1 -> (q.indices - cur).random()
            cur + 1 < q.size -> cur + 1
            _repeatMode.value == RepeatModes.ALL -> 0
            else -> -1
        }
        if (nextIdx >= 0) {
            _queueIndex.value = nextIdx
            playAtIndex(nextIdx, fetchRadioIfSingle = false)
        } else if (_autoplayEnabled.value) {
            val seed = q[cur]
            if (!DesktopLocalLibrary.isLocal(seed.videoId)) {
                val radio = YtMusicRepository.radio(seed.videoId).getOrDefault(emptyList())
                    .filterNot { r -> q.any { it.videoId == r.videoId } }
                if (radio.isNotEmpty()) {
                    val startAt = q.size
                    _queue.value = q + radio
                    _queueIndex.value = startAt
                    playAtIndex(startAt, fetchRadioIfSingle = false)
                    return
                }
            }
            _isPlaying.value = false
        } else {
            _isPlaying.value = false
        }
    }

    private fun appendAutoplayRadio(videoId: String) {
        radioJob?.cancel()
        radioJob = scope.launch {
            val radio = YtMusicRepository.radio(videoId).getOrDefault(emptyList())
            val existing = _queue.value.mapTo(hashSetOf()) { it.videoId }
            val additions = radio.filter { it.videoId !in existing }.take(20)
            if (additions.isNotEmpty() && _currentSong.value?.videoId == videoId) {
                _queue.value = _queue.value + additions
            }
        }
    }

    private fun loadLyricsFor(
        song: Song,
        forcedOrder: List<LyricsSource>? = null,
        forcedSources: Set<LyricsSource>? = null,
    ) {
        if (!DesktopSettings.syncedLyrics.value) return
        lyricsJob?.cancel()
        lyricsJob = scope.launch {
            val order = forcedOrder ?: DesktopSettings.lyricsSourceOrder.value
            val sources = forcedSources ?: order.toSet()
            _lyricsProviderStates.value = sources.associateWith { LyricsProviderState.NOT_FETCHED }
            _lyricsUnavailable.value = false

            // Wait briefly for libmpv duration to arrive if we don't have duration yet
            var dur = _durationMs.value
            if (dur <= 0L) {
                delay(900L)
                dur = _durationMs.value
            }

            val result = runCatching {
                LyricsRepository.lyrics(
                    videoId = song.videoId,
                    title = song.title,
                    artist = song.artist,
                    durationMs = dur,
                    album = song.albumName,
                    sources = sources,
                    order = order,
                    onSourceStarted = { src ->
                        _lyricsProviderStates.value = _lyricsProviderStates.value + (src to LyricsProviderState.FETCHING)
                    },
                    onSourceResult = { src, res ->
                        val st = if (res != null && res.lines.isNotEmpty()) {
                            LyricsProviderState.FOUND
                        } else {
                            LyricsProviderState.NOT_FOUND
                        }
                        _lyricsProviderStates.value = _lyricsProviderStates.value + (src to st)
                    },
                    onSourceCancelled = { src ->
                        _lyricsProviderStates.value = _lyricsProviderStates.value + (src to LyricsProviderState.NOT_FETCHED)
                    },
                )
            }.getOrNull()

            if (_currentSong.value?.videoId == song.videoId) {
                if (result != null && result.lines.isNotEmpty()) {
                    _lyrics.value = result.lines
                    _lyricsSource.value = result.source
                    _lyricsUnavailable.value = false
                } else {
                    _lyrics.value = null
                    _lyricsSource.value = null
                    _lyricsUnavailable.value = true
                }
            }
        }
    }

    private fun recordHistory(song: Song) {
        val updated = (listOf(song) + _history.value.filterNot { it.videoId == song.videoId }).take(100)
        _history.value = updated
        scope.launch {
            runCatching {
                val serial = updated.map { it.toLocalSong() }
                DesktopPaths.historyFile.writeText(json.encodeToString(serial))
            }
        }
    }

    private fun loadPersistedLists() {
        if (DesktopPaths.historyFile.isFile) {
            runCatching {
                val saved = json.decodeFromString<List<LocalSong>>(DesktopPaths.historyFile.readText())
                _history.value = saved.map { it.toSong() }
            }
        }
        if (DesktopPaths.likedFile.isFile) {
            runCatching {
                _likedIds.value = json.decodeFromString<List<String>>(DesktopPaths.likedFile.readText()).toSet()
            }
        }
    }

    private fun saveLikedIds() {
        val snapshot = _likedIds.value.toList()
        scope.launch {
            runCatching { DesktopPaths.likedFile.writeText(json.encodeToString(snapshot)) }
        }
    }

    override fun close() {
        tickerJob?.cancel()
        playJob?.cancel()
        lyricsJob?.cancel()
        radioJob?.cancel()
        engine.close()
        streamProxy.close()
    }

    companion object {
        internal fun parseDurationText(raw: String?): Long {
            val parts = raw?.trim()?.split(":")?.mapNotNull { it.toLongOrNull() } ?: return 0L
            return when (parts.size) {
                2 -> (parts[0] * 60L + parts[1]) * 1000L
                3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
                else -> 0L
            }
        }
    }
}
