package com.personal.equinox.connect

import com.personal.equinox.data.model.Song
import kotlinx.serialization.Serializable

@Serializable
enum class EquiDevicePlatform {
    WINDOWS,
    ANDROID,
    TV,
}

@Serializable
data class EquiTrackDto(
    val videoId: String,
    val title: String,
    val artist: String = "",
    val thumbnailUrl: String? = null,
    val durationText: String? = null,
    val albumName: String? = null,
    val isVideo: Boolean = false,
)

fun Song.toEquiTrack(): EquiTrackDto = EquiTrackDto(
    videoId = videoId,
    title = title,
    artist = artist,
    thumbnailUrl = thumbnailUrl,
    durationText = durationText,
    albumName = albumName,
    isVideo = isVideo,
)

fun EquiTrackDto.toSong(): Song = Song(
    videoId = videoId,
    title = title,
    artist = artist,
    thumbnailUrl = thumbnailUrl,
    durationText = durationText,
    albumName = albumName,
    isVideo = isVideo,
)

@Serializable
data class EquiDeviceBeacon(
    val protocol: Int = EQUI_CONNECT_PROTOCOL_VERSION,
    val deviceId: String,
    val deviceName: String,
    val platform: EquiDevicePlatform,
    val httpPort: Int,
    val nowPlayingTitle: String? = null,
    val nowPlayingArtist: String? = null,
    val nowPlayingVideoId: String? = null,
    val nowPlayingArt: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 0.85f,
    val jamRoomCode: String? = null,
    val sentAtMs: Long = 0L,
)

@Serializable
data class EquiPlaybackSnapshot(
    val deviceId: String,
    val deviceName: String,
    val platform: EquiDevicePlatform,
    val currentTrack: EquiTrackDto? = null,
    val queue: List<EquiTrackDto> = emptyList(),
    val queueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 0.85f,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = 0,
    val updatedAtMs: Long = 0L,
) {
    /** Smoothly estimates current position from the last snapshot timestamp while playing. */
    fun interpolatedPositionMs(nowMs: Long = System.currentTimeMillis()): Long {
        if (!isPlaying || updatedAtMs <= 0L) return positionMs.coerceAtLeast(0L)
        val delta = (nowMs - updatedAtMs).coerceIn(0L, 6_000L)
        val est = positionMs + delta
        return if (durationMs > 0L) est.coerceIn(0L, durationMs) else est.coerceAtLeast(0L)
    }
}

data class EquiPeerDevice(
    val beacon: EquiDeviceBeacon,
    val hostAddress: String,
    val lastSeenMs: Long,
    val snapshot: EquiPlaybackSnapshot? = null,
    val viaMailbox: Boolean = false,
) {
    val deviceId: String get() = beacon.deviceId
    val deviceName: String get() = beacon.deviceName
    val platform: EquiDevicePlatform get() = beacon.platform
    val baseUrl: String get() = "http://$hostAddress:${beacon.httpPort}"
    val isPlaying: Boolean get() = snapshot?.isPlaying ?: beacon.isPlaying
    val activeTitle: String? get() = snapshot?.currentTrack?.title ?: beacon.nowPlayingTitle
    val activeArtist: String? get() = snapshot?.currentTrack?.artist ?: beacon.nowPlayingArtist
    val activeVideoId: String? get() = snapshot?.currentTrack?.videoId ?: beacon.nowPlayingVideoId
    val activeVolume: Float get() = snapshot?.volume ?: beacon.volume
}

@Serializable
enum class EquiCommandType {
    PLAY_PAUSE,
    PLAY,
    PAUSE,
    NEXT,
    PREVIOUS,
    SEEK,
    SET_VOLUME,
    TOGGLE_SHUFFLE,
    CYCLE_REPEAT,
    HANDOFF,
    PLAY_SONGS,
    ADD_TO_QUEUE,
    PLAY_NEXT,
    JUMP_TO,
}

@Serializable
data class EquiCommand(
    val type: EquiCommandType,
    val positionMs: Long = 0L,
    val volume: Float = 0.85f,
    val queueIndex: Int = 0,
    val track: EquiTrackDto? = null,
    val queue: List<EquiTrackDto> = emptyList(),
    val isPlaying: Boolean = true,
    val senderName: String = "",
)

@Serializable
data class EquiHeartbeatRequest(
    val snapshot: EquiPlaybackSnapshot,
    val httpPort: Int,
    val jamRoomCode: String? = null,
)

@Serializable
data class EquiHeartbeatResponse(
    val snapshot: EquiPlaybackSnapshot,
    val httpPort: Int,
    val pendingCommands: List<EquiCommand> = emptyList(),
    val jamRoomCode: String? = null,
)

@Serializable
enum class EquiJamMode {
    LAN,
    WORLDWIDE,
}

@Serializable
data class EquiJamMember(
    val id: String,
    val name: String,
    val platform: EquiDevicePlatform = EquiDevicePlatform.WINDOWS,
    val isHost: Boolean = false,
    val joinedAtMs: Long = 0L,
    val lastSeenMs: Long = 0L,
)

@Serializable
data class EquiJamRoomState(
    val roomCode: String,
    val hostId: String,
    val hostName: String,
    val mode: EquiJamMode = EquiJamMode.LAN,
    val track: EquiTrackDto? = null,
    val queue: List<EquiTrackDto> = emptyList(),
    val queueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val allowGuestControl: Boolean = true,
    val revision: Long = 0L,
    val updatedBy: String = "",
    val members: Map<String, EquiJamMember> = emptyMap(),
)

/**
 * Platform-neutral playback bridge implemented by both Equinox Desktop and Equinox Android.
 */
interface EquiConnectBridge {
    fun deviceId(): String
    fun deviceName(): String
    fun platform(): EquiDevicePlatform
    fun captureSnapshot(): EquiPlaybackSnapshot
    fun applyRemoteCommand(command: EquiCommand)
    fun syncFromJamState(
        track: EquiTrackDto?,
        queue: List<EquiTrackDto>,
        queueIndex: Int,
        isPlaying: Boolean,
        targetPositionMs: Long,
    )
}

const val EQUI_CONNECT_PROTOCOL_VERSION = 2
const val EQUI_CONNECT_UDP_PORT = 45820
const val EQUI_CONNECT_MULTICAST_GROUP = "239.255.45.82"
const val EQUI_CONNECT_DEFAULT_HTTP_PORT = 45821
