package com.personal.equinox.connect

import android.content.Context
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.media3.common.Player
import androidx.media3.session.MediaController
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
 * Android-side singleton manager for **Equi Connect**:
 * - Auto-discovers Equinox Desktop (Windows) and other Equinox Android devices on the same Wi-Fi (no QR needed).
 * - Exposes remote control (Play/Pause/Next/Prev/Seek/Volume) and 1-tap Handoff in both directions.
 * - Supports joining/hosting Equi Connect Music Jam rooms (Same Wi-Fi & Worldwide).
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

    private var multicastLock: WifiManager.MulticastLock? = null

    private val _sheetVisible = MutableStateFlow(false)
    val sheetVisible: StateFlow<Boolean> = _sheetVisible.asStateFlow()

    private val bridge = object : EquiConnectBridge {
        override fun deviceId(): String = AppSettings.equiConnectDeviceId.value.ifBlank { "and-equinox" }
        override fun deviceName(): String = AppSettings.equiConnectDeviceName.value.ifBlank { "Equinox Android" }
        override fun platform(): EquiDevicePlatform = EquiDevicePlatform.ANDROID

        override fun captureSnapshot(): EquiPlaybackSnapshot {
            val st = latestPlayerState
            return EquiPlaybackSnapshot(
                deviceId = deviceId(),
                deviceName = deviceName(),
                platform = EquiDevicePlatform.ANDROID,
                currentTrack = st.song?.toEquiTrack(),
                queue = st.queue.take(40).map { it.toEquiTrack() },
                queueIndex = st.queueIndex,
                isPlaying = st.isPlaying,
                positionMs = st.position.positionMs,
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
                EquiCommandType.SEEK -> runOnMain { ctrl.seekTo(command.positionMs.coerceAtLeast(0L)) }
                EquiCommandType.SET_VOLUME -> setMediaVolume(command.volume)
                EquiCommandType.TOGGLE_SHUFFLE -> runOnMain { ctrl.toggleShuffle() }
                EquiCommandType.CYCLE_REPEAT -> runOnMain {
                    ctrl.repeatMode = when (ctrl.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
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
                EquiCommandType.HANDOFF -> {
                    val songs = command.queue.map { it.toSong() }
                        .ifEmpty { listOfNotNull(command.track?.toSong()) }
                    if (songs.isNotEmpty()) {
                        val idx = command.queueIndex.coerceIn(0, songs.lastIndex)
                        scope.launch(Dispatchers.Main) {
                            runCatching {
                                ctrl.playSongs(
                                    songs = songs,
                                    startIndex = idx,
                                    startPositionMs = command.positionMs,
                                    autoPlay = command.isPlaying,
                                )
                            }
                            showToast("Continuing from ${command.senderName.ifBlank { "Equinox Desktop" }}")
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

    fun sendToPeer(peer: EquiPeerDevice, command: EquiCommand) {
        scope.launch {
            lan.sendCommand(peer, command.copy(senderName = bridge.deviceName()))
                .onFailure { showToast("Could not reach ${peer.deviceName}") }
        }
    }

    fun handoffToPeer(peer: EquiPeerDevice) {
        scope.launch {
            lan.handoffToPeer(peer)
                .onSuccess { showToast("Handed off playback to ${peer.deviceName}") }
                .onFailure { showToast(it.message ?: "Handoff failed") }
        }
    }

    fun pullFromPeer(peer: EquiPeerDevice) {
        scope.launch {
            lan.pullFromPeer(peer)
                .onSuccess { showToast("Playing here from ${peer.deviceName}") }
                .onFailure { showToast(it.message ?: "Could not pull playback") }
        }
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
