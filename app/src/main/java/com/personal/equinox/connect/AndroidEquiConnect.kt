package com.personal.equinox.connect

import android.content.Context
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.personal.equinox.data.model.Song
import com.personal.equinox.data.settings.AppSettings
import com.personal.equinox.playback.PlayerState
import com.personal.equinox.playback.QueueShuffle
import com.personal.equinox.playback.playSongs
import com.personal.equinox.playback.toMediaItem
import com.personal.equinox.playback.toggleShuffle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Android-side singleton manager for Spotify-style Equi Connect:
 * - Auto-discovers Equinox Desktop and other Equinox devices on the same Wi-Fi (plus emulator gateway).
 * - Continuously mirrors live playback state both ways.
 * - Routes Play/Pause/Next/Prev/Seek/Volume/Track selection to the active output device.
 * - Transfers audio output between this phone and any peer with one tap.
 */
object AndroidEquiConnect {
    const val DESKTOP_REPO_URL = "https://github.com/MeksWo/Equinox-Desktop"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var mediaController: MediaController? = null
    @Volatile
    private var latestPlayerState: PlayerState = PlayerState()
    @Volatile
    private var lastSyncedPositionMs: Long = 0L
    @Volatile
    private var lastSyncedPositionAtMs: Long = 0L

    private var multicastLock: WifiManager.MulticastLock? = null

    private val _sheetVisible = MutableStateFlow(false)
    val sheetVisible: StateFlow<Boolean> = _sheetVisible.asStateFlow()

    private val bridge = object : EquiConnectBridge {
        override fun deviceId(): String = AppSettings.equiConnectDeviceId.value.ifBlank { "and-equinox" }
        override fun deviceName(): String = AppSettings.equiConnectDeviceName.value.ifBlank { "Equinox Android" }
        override fun platform(): EquiDevicePlatform = EquiDevicePlatform.ANDROID

        override fun captureSnapshot(): EquiPlaybackSnapshot {
            val st = latestPlayerState
            val pos = currentPositionEstimate(st)
            return EquiPlaybackSnapshot(
                deviceId = deviceId(),
                deviceName = deviceName(),
                platform = EquiDevicePlatform.ANDROID,
                currentTrack = st.song?.toEquiTrack(),
                queue = st.queue.take(40).map { it.toEquiTrack() },
                queueIndex = st.queueIndex,
                isPlaying = st.isPlaying,
                positionMs = pos,
                durationMs = st.durationMs,
                volume = readMediaVolume(),
                shuffleEnabled = QueueShuffle.enabled.value,
                repeatMode = st.repeatMode,
                updatedAtMs = System.currentTimeMillis(),
            )
        }

        override fun applyRemoteCommand(command: EquiCommand) {
            val ctrl = mediaController ?: return
            when (command.type) {
                EquiCommandType.PLAY_PAUSE -> runOnMain {
                    if (ctrl.isPlaying) ctrl.pause() else ctrl.play()
                }
                EquiCommandType.PLAY -> runOnMain { ctrl.play() }
                EquiCommandType.PAUSE -> runOnMain { ctrl.pause() }
                EquiCommandType.NEXT -> runOnMain { ctrl.seekToNext() }
                EquiCommandType.PREVIOUS -> runOnMain { ctrl.seekToPrevious() }
                EquiCommandType.SEEK -> runOnMain {
                    val target = command.positionMs.coerceAtLeast(0L)
                    ctrl.seekTo(target)
                    recordPositionAnchor(target)
                }
                EquiCommandType.SET_VOLUME -> setMediaVolume(command.volume)
                EquiCommandType.TOGGLE_SHUFFLE -> runOnMain { ctrl.toggleShuffle() }
                EquiCommandType.CYCLE_REPEAT -> runOnMain {
                    val next = when (ctrl.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                    AppSettings.setRepeatMode(next)
                    ctrl.repeatMode = next
                }
                EquiCommandType.JUMP_TO -> runOnMain {
                    if (command.queueIndex in 0 until ctrl.mediaItemCount) {
                        ctrl.seekToDefaultPosition(command.queueIndex)
                        ctrl.play()
                    }
                }
                EquiCommandType.ADD_TO_QUEUE -> command.track?.let { t ->
                    runOnMain { ctrl.addMediaItem(t.toSong().toMediaItem()) }
                }
                EquiCommandType.PLAY_NEXT -> command.track?.let { t ->
                    runOnMain {
                        val nextIdx = (ctrl.currentMediaItemIndex + 1).coerceIn(0, ctrl.mediaItemCount)
                        ctrl.addMediaItem(nextIdx, t.toSong().toMediaItem())
                    }
                }
                EquiCommandType.PLAY_SONGS, EquiCommandType.HANDOFF -> {
                    val songs = command.queue.map { it.toSong() }
                        .ifEmpty { listOfNotNull(command.track?.toSong()) }
                    if (songs.isNotEmpty()) {
                        val idx = command.queueIndex.coerceIn(0, songs.lastIndex)
                        scope.launch(Dispatchers.Main) {
                            runCatching {
                                ctrl.playSongs(
                                    songs = songs,
                                    startIndex = idx,
                                    startPositionMs = command.positionMs.coerceAtLeast(0L),
                                    autoPlay = command.isPlaying,
                                )
                                recordPositionAnchor(command.positionMs.coerceAtLeast(0L))
                            }
                            if (command.type == EquiCommandType.HANDOFF) {
                                showToast("Playing on ${deviceName()}")
                            }
                        }
                    }
                }
            }
        }

        override fun syncFromJamState(
            track: EquiTrackDto?,
            queue: List<EquiTrackDto>,
            queueIndex: Int,
            isPlaying: Boolean,
            targetPositionMs: Long,
        ) {
            val ctrl = mediaController ?: return
            val target = track ?: return
            val cur = latestPlayerState.song
            if (cur?.videoId != target.videoId) {
                val songs = queue.map { it.toSong() }.ifEmpty { listOf(target.toSong()) }
                val idx = songs.indexOfFirst { it.videoId == target.videoId }.takeIf { it >= 0 }
                    ?: queueIndex.coerceIn(0, songs.lastIndex)
                scope.launch(Dispatchers.Main) {
                    runCatching {
                        ctrl.playSongs(
                            songs = songs,
                            startIndex = idx,
                            startPositionMs = targetPositionMs,
                            autoPlay = isPlaying,
                        )
                    }
                }
            } else {
                runOnMain {
                    if (ctrl.isPlaying != isPlaying) {
                        if (isPlaying) ctrl.play() else ctrl.pause()
                    }
                    if (abs(ctrl.currentPosition - targetPositionMs) > 1_500L) {
                        ctrl.seekTo(targetPositionMs.coerceAtLeast(0L))
                    }
                }
            }
        }
    }

    val lan: EquiConnectLanEngine = EquiConnectLanEngine(
        bridge = bridge,
        savedHostProvider = { AppSettings.equiConnectLastHost.value },
        onHostDiscovered = { host -> AppSettings.setEquiConnectLastHost(host) },
        activeJamCodeProvider = { jam.activeHostedLanRoomCode() },
        localJamGetHandler = { code -> jam.handleIncomingLanGet(code) },
        localJamJoinHandler = { code, member -> jam.handleIncomingLanJoin(code, member) },
        localJamCommandHandler = { code, cmd -> jam.handleIncomingLanCommand(code, cmd) },
    )

    val jam: EquiConnectJamEngine = EquiConnectJamEngine(
        bridge = bridge,
        relayUrlProvider = { AppSettings.equiConnectRelayUrl.value },
        lanPeersProvider = { lan.peers.value },
        lanAddressProvider = { lan.localLanIpHint() },
        onNotify = ::showToast,
    )

    val peers: StateFlow<List<EquiPeerDevice>> get() = lan.peers
    val activeTargetPeerId: StateFlow<String?> get() = lan.activeTargetPeerId
    val activeRemoteState: StateFlow<EquiPlaybackSnapshot?> get() = lan.activeRemoteState

    fun isRemoteControlling(): Boolean = lan.activeTargetPeerId.value != null

    fun activePeer(): EquiPeerDevice? = lan.activeRemotePeer()

    fun attach(context: Context, controller: MediaController?) {
        appContext = context.applicationContext
        mediaController = controller
        if (AppSettings.equiConnectEnabled.value) {
            acquireMulticastLock(context.applicationContext)
            lan.start()
        } else {
            lan.stop()
            releaseMulticastLock()
        }
    }

    fun updatePlayerState(state: PlayerState) {
        latestPlayerState = state
        recordPositionAnchor(state.position.positionMs)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        AppSettings.setEquiConnectEnabled(enabled)
        if (enabled) {
            acquireMulticastLock(context.applicationContext)
            lan.start()
        } else {
            lan.stop()
            releaseMulticastLock()
        }
    }

    fun openSheet() {
        _sheetVisible.value = true
    }

    fun dismissSheet() {
        _sheetVisible.value = false
    }

    fun switchToThisPhone() {
        scope.launch {
            lan.switchOutputToLocal()
                .onSuccess { showToast("Playing on this phone") }
                .onFailure { showToast(it.message ?: "Could not switch playback") }
        }
    }

    fun switchToPeer(peer: EquiPeerDevice) {
        scope.launch {
            lan.switchOutputToPeer(peer)
                .onSuccess { showToast("Listening on ${peer.deviceName}") }
                .onFailure { showToast(it.message ?: "Could not connect to ${peer.deviceName}") }
        }
    }

    fun sendToActiveRemote(command: EquiCommand) {
        scope.launch {
            lan.sendToActiveRemote(command.copy(senderName = bridge.deviceName()))
                .onFailure { showToast(it.message ?: "Device unreachable") }
        }
    }

    fun playSongsOnActiveRemote(songs: List<Song>, startIndex: Int) {
        if (songs.isEmpty()) return
        val dtos = songs.take(40).map { it.toEquiTrack() }
        val idx = startIndex.coerceIn(0, dtos.lastIndex)
        scope.launch {
            lan.playSongsOnActiveRemote(dtos, idx)
                .onFailure { showToast(it.message ?: "Device unreachable") }
        }
    }

    fun probeHost(hostInput: String, onResult: (Result<EquiPeerDevice>) -> Unit = {}) {
        scope.launch {
            val res = lan.probeDirectHost(hostInput)
            res.onSuccess { peer ->
                showToast("Connected to ${peer.deviceName}")
            }
            runOnMain { onResult(res) }
        }
    }

    private fun recordPositionAnchor(posMs: Long) {
        lastSyncedPositionMs = posMs.coerceAtLeast(0L)
        lastSyncedPositionAtMs = System.currentTimeMillis()
    }

    private fun currentPositionEstimate(st: PlayerState): Long {
        val reported = st.position.positionMs.coerceAtLeast(0L)
        // While foregrounded, PlaybackPosition ticks every 500ms; if backgrounded, extrapolate smoothly.
        val now = System.currentTimeMillis()
        if (reported != lastSyncedPositionMs) {
            lastSyncedPositionMs = reported
            lastSyncedPositionAtMs = now
            return reported
        }
        if (!st.isPlaying || lastSyncedPositionAtMs <= 0L) return reported
        val delta = (now - lastSyncedPositionAtMs).coerceIn(0L, 600_000L)
        val est = reported + delta
        return if (st.durationMs > 0L) est.coerceIn(0L, st.durationMs) else est
    }

    private fun readMediaVolume(): Float {
        val ctx = appContext ?: return 0.85f
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return 0.85f
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return (am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max.toFloat()).coerceIn(0f, 1f)
    }

    private fun setMediaVolume(level: Float) {
        val ctx = appContext ?: return
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = (level.coerceIn(0f, 1f) * max).roundToInt().coerceIn(0, max)
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
    }

    private fun acquireMulticastLock(context: Context) {
        if (multicastLock?.isHeld == true) return
        runCatching {
            val wm = context.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            val lock = wm.createMulticastLock("equinox_equi_connect").apply {
                setReferenceCounted(false)
                acquire()
            }
            multicastLock = lock
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        multicastLock = null
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching(block)
        } else {
            mainHandler.post { runCatching(block) }
        }
    }

    private fun showToast(msg: String) {
        val ctx = appContext ?: return
        runOnMain { Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() }
    }
}
