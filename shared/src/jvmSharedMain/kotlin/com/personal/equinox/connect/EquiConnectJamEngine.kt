package com.personal.equinox.connect

import com.personal.equinox.data.Http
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

sealed interface EquiJamStatus {
    data object Idle : EquiJamStatus
    data object Connecting : EquiJamStatus
    data class Active(
        val room: EquiJamRoomState,
        val isHost: Boolean,
        val shareHint: String,
    ) : EquiJamStatus
    data class Error(val message: String) : EquiJamStatus
}

/**
 * Equi Connect Music Jam engine supporting:
 * 1. **Worldwide Internet Jam** via any Firebase Realtime Database URL
 *    (`https://<project>.firebasedatabase.app` or `https://<project>.firebaseio.com`) over HTTPS REST.
 * 2. **Zero-Config Same-Wi-Fi LAN Jam** directly hosted over [EquiConnectLanEngine].
 */
class EquiConnectJamEngine(
    private val bridge: EquiConnectBridge,
    private val relayUrlProvider: () -> String,
    private val lanPeersProvider: () -> List<EquiPeerDevice>,
    private val lanAddressProvider: () -> String,
    private val onNotify: (String) -> Unit = {},
) : AutoCloseable {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val client = Http.client.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .build()

    private val _status = MutableStateFlow<EquiJamStatus>(EquiJamStatus.Idle)
    val status: StateFlow<EquiJamStatus> = _status.asStateFlow()

    @Volatile
    private var hostedLanRoom: EquiJamRoomState? = null
    @Volatile
    private var joinedLanHostBaseUrl: String? = null
    @Volatile
    private var lastSyncedTrackId: String? = null
    @Volatile
    private var lastAppliedRevision: Long = -1L
    private var syncJob: Job? = null

    fun activeHostedLanRoomCode(): String? = hostedLanRoom?.roomCode

    fun handleIncomingLanGet(roomCode: String): EquiJamRoomState? {
        val room = hostedLanRoom ?: return null
        if (!room.roomCode.equals(roomCode, ignoreCase = true)) return null
        val fresh = buildFreshHostedRoom(room)
        hostedLanRoom = fresh
        return fresh
    }

    fun handleIncomingLanJoin(roomCode: String, member: EquiJamMember): EquiJamRoomState? {
        val room = hostedLanRoom ?: return null
        if (!room.roomCode.equals(roomCode, ignoreCase = true)) return null
        val now = System.currentTimeMillis()
        val updatedMembers = room.members + (member.id to member.copy(lastSeenMs = now))
        val updated = buildFreshHostedRoom(room.copy(members = updatedMembers))
        hostedLanRoom = updated
        publishHostActive(updated)
        return updated
    }

    fun handleIncomingLanCommand(roomCode: String, command: EquiCommand): EquiJamRoomState? {
        val room = hostedLanRoom ?: return null
        if (!room.roomCode.equals(roomCode, ignoreCase = true)) return null
        if (!room.allowGuestControl && command.senderName != room.hostName) return room
        bridge.applyRemoteCommand(command)
        val updated = buildFreshHostedRoom(
            room.copy(
                revision = room.revision + 1L,
                updatedBy = command.senderName.ifBlank { "Guest" },
            ),
        )
        hostedLanRoom = updated
        publishHostActive(updated)
        return updated
    }

    fun startJam(preferWorldwide: Boolean, allowGuestControl: Boolean = true) {
        leaveJam(silent = true)
        val relay = normalizeFirebaseRelayUrl(relayUrlProvider())
        val mode = if (preferWorldwide && relay != null) EquiJamMode.WORLDWIDE else EquiJamMode.LAN
        if (preferWorldwide && relay == null) {
            onNotify("Global relay not configured yet. Starting Same Wi-Fi Jam instead.")
        }

        val code = generateRoomCode()
        val now = System.currentTimeMillis()
        val snap = bridge.captureSnapshot()
        val hostMember = EquiJamMember(
            id = bridge.deviceId(),
            name = bridge.deviceName(),
            platform = bridge.platform(),
            isHost = true,
            joinedAtMs = now,
            lastSeenMs = now,
        )
        val initial = EquiJamRoomState(
            roomCode = code,
            hostId = bridge.deviceId(),
            hostName = bridge.deviceName(),
            mode = mode,
            track = snap.currentTrack,
            queue = snap.queue,
            queueIndex = snap.queueIndex,
            isPlaying = snap.isPlaying,
            positionMs = snap.positionMs,
            updatedAtMs = now,
            allowGuestControl = allowGuestControl,
            revision = 1L,
            updatedBy = bridge.deviceName(),
            members = mapOf(hostMember.id to hostMember),
        )

        if (mode == EquiJamMode.LAN) {
            hostedLanRoom = initial
            publishHostActive(initial)
            startHostSyncLoop(mode = EquiJamMode.LAN, relayBase = null)
        } else {
            _status.value = EquiJamStatus.Connecting
            scope.launch {
                val pushed = pushRoomToFirebase(relay!!, initial)
                if (pushed.isSuccess) {
                    publishHostActive(initial)
                    startHostSyncLoop(mode = EquiJamMode.WORLDWIDE, relayBase = relay)
                } else {
                    _status.value = EquiJamStatus.Error(
                        "Could not start Worldwide Jam: ${pushed.exceptionOrNull()?.message ?: "network error"}",
                    )
                }
            }
        }
    }

    fun joinJam(rawInput: String, directPeer: EquiPeerDevice? = null) {
        leaveJam(silent = true)
        val normalizedCode = normalizeRoomCode(rawInput)
        if (normalizedCode == null && directPeer == null) {
            _status.value = EquiJamStatus.Error("Enter a valid Equi Connect room code (e.g. EQX-4829)")
            return
        }
        val code = normalizedCode ?: directPeer?.beacon?.jamRoomCode.orEmpty()
        if (code.isBlank()) {
            _status.value = EquiJamStatus.Error("No active Jam room code found")
            return
        }

        _status.value = EquiJamStatus.Connecting
        scope.launch {
            // 1. Check direct LAN peer first if supplied or discovered on Wi-Fi
            val lanHost = directPeer ?: lanPeersProvider().firstOrNull {
                it.beacon.jamRoomCode.equals(code, ignoreCase = true)
            }
            if (lanHost != null) {
                val me = EquiJamMember(
                    id = bridge.deviceId(),
                    name = bridge.deviceName(),
                    platform = bridge.platform(),
                    isHost = false,
                    joinedAtMs = System.currentTimeMillis(),
                    lastSeenMs = System.currentTimeMillis(),
                )
                val joined = joinLanRoom(lanHost.baseUrl, code, me)
                if (joined.isSuccess) {
                    val room = joined.getOrThrow()
                    joinedLanHostBaseUrl = lanHost.baseUrl
                    _status.value = EquiJamStatus.Active(
                        room = room,
                        isHost = false,
                        shareHint = "Connected via Wi-Fi to ${room.hostName}",
                    )
                    applyRoomToLocalPlayer(room)
                    startGuestSyncLoop(roomCode = code, mode = EquiJamMode.LAN, baseUrl = lanHost.baseUrl)
                    return@launch
                }
            }

            // 2. Try Worldwide Firebase Realtime Database relay
            val relay = normalizeFirebaseRelayUrl(relayUrlProvider())
            if (relay == null) {
                _status.value = EquiJamStatus.Error(
                    "Room $code not found on your Wi-Fi. Add your free Firebase Relay URL in Settings to join Worldwide rooms.",
                )
                return@launch
            }
            val fetched = fetchRoomFromFirebase(relay, code)
            val room = fetched.getOrNull()
            if (room == null) {
                _status.value = EquiJamStatus.Error("Worldwide Jam room $code was not found or has ended.")
                return@launch
            }
            val now = System.currentTimeMillis()
            val me = EquiJamMember(
                id = bridge.deviceId(),
                name = bridge.deviceName(),
                platform = bridge.platform(),
                isHost = false,
                joinedAtMs = now,
                lastSeenMs = now,
            )
            registerFirebaseMember(relay, code, me)
            val updated = room.copy(members = room.members + (me.id to me))
            _status.value = EquiJamStatus.Active(
                room = updated,
                isHost = false,
                shareHint = "Worldwide Jam · Host: ${room.hostName}",
            )
            applyRoomToLocalPlayer(updated)
            startGuestSyncLoop(roomCode = code, mode = EquiJamMode.WORLDWIDE, baseUrl = relay)
        }
    }

    fun setAllowGuestControl(allowed: Boolean) {
        val active = _status.value as? EquiJamStatus.Active ?: return
        if (!active.isHost) return
        val updated = active.room.copy(allowGuestControl = allowed, revision = active.room.revision + 1L)
        if (updated.mode == EquiJamMode.LAN) {
            hostedLanRoom = updated
            publishHostActive(updated)
        } else {
            val relay = normalizeFirebaseRelayUrl(relayUrlProvider()) ?: return
            scope.launch {
                pushRoomToFirebase(relay, updated)
                publishHostActive(updated)
            }
        }
    }

    fun sendJamAction(command: EquiCommand) {
        val active = _status.value as? EquiJamStatus.Active ?: return
        if (active.isHost) {
            bridge.applyRemoteCommand(command)
            return
        }
        if (!active.room.allowGuestControl) {
            onNotify("Only the host can control playback in this Jam")
            return
        }
        scope.launch {
            if (active.room.mode == EquiJamMode.LAN) {
                val base = joinedLanHostBaseUrl ?: return@launch
                sendLanJamCommand(base, active.room.roomCode, command.copy(senderName = bridge.deviceName()))
            } else {
                val relay = normalizeFirebaseRelayUrl(relayUrlProvider()) ?: return@launch
                if (command.type == EquiCommandType.ADD_TO_QUEUE && command.track != null) {
                    val cur = fetchRoomFromFirebase(relay, active.room.roomCode).getOrNull() ?: return@launch
                    val next = cur.copy(
                        queue = cur.queue + command.track,
                        revision = cur.revision + 1L,
                        updatedBy = bridge.deviceName(),
                        updatedAtMs = System.currentTimeMillis(),
                    )
                    pushRoomToFirebase(relay, next)
                }
            }
        }
    }

    fun leaveJam(silent: Boolean = false) {
        syncJob?.cancel()
        syncJob = null
        val prev = _status.value as? EquiJamStatus.Active
        hostedLanRoom = null
        joinedLanHostBaseUrl = null
        lastSyncedTrackId = null
        lastAppliedRevision = -1L
        _status.value = EquiJamStatus.Idle

        if (prev != null && prev.room.mode == EquiJamMode.WORLDWIDE) {
            val relay = normalizeFirebaseRelayUrl(relayUrlProvider())
            if (relay != null) {
                scope.launch {
                    if (prev.isHost) {
                        deleteFirebasePath("$relay/equi_jam/${prev.room.roomCode}.json")
                    } else {
                        deleteFirebasePath("$relay/equi_jam/${prev.room.roomCode}/members/${bridge.deviceId()}.json")
                    }
                }
            }
        }
        if (!silent && prev != null) {
            onNotify("Left Equi Connect Jam (${prev.room.roomCode})")
        }
    }

    private fun startHostSyncLoop(mode: EquiJamMode, relayBase: String?) {
        syncJob?.cancel()
        syncJob = scope.launch {
            var lastVideoId: String? = null
            var lastPlaying: Boolean? = null
            var lastQueueSize = -1
            var lastPushMs = 0L

            while (isActive) {
                val active = _status.value as? EquiJamStatus.Active ?: break
                val snap = bridge.captureSnapshot()
                val now = System.currentTimeMillis()
                val changed = snap.currentTrack?.videoId != lastVideoId ||
                    snap.isPlaying != lastPlaying ||
                    snap.queue.size != lastQueueSize
                val heartbeatDue = now - lastPushMs >= if (mode == EquiJamMode.WORLDWIDE) 2_500L else 1_500L

                if (changed || heartbeatDue) {
                    val existingRoom = if (mode == EquiJamMode.WORLDWIDE && relayBase != null) {
                        fetchRoomFromFirebase(relayBase, active.room.roomCode).getOrNull() ?: active.room
                    } else {
                        hostedLanRoom ?: active.room
                    }
                    // If a guest appended a track to Worldwide queue, merge it onto host!
                    if (mode == EquiJamMode.WORLDWIDE && existingRoom.revision > active.room.revision && existingRoom.updatedBy != bridge.deviceName()) {
                        val extra = existingRoom.queue.filter { t -> snap.queue.none { it.videoId == t.videoId } }
                        extra.forEach { t ->
                            bridge.applyRemoteCommand(EquiCommand(type = EquiCommandType.ADD_TO_QUEUE, track = t, senderName = existingRoom.updatedBy))
                        }
                    }
                    val fresh = buildFreshHostedRoom(
                        existingRoom.copy(
                            revision = if (changed) existingRoom.revision + 1L else existingRoom.revision,
                            updatedBy = if (changed) bridge.deviceName() else existingRoom.updatedBy,
                        ),
                    )
                    if (mode == EquiJamMode.LAN) {
                        hostedLanRoom = fresh
                    } else if (relayBase != null) {
                        pushRoomToFirebase(relayBase, fresh)
                    }
                    publishHostActive(fresh)
                    lastVideoId = snap.currentTrack?.videoId
                    lastPlaying = snap.isPlaying
                    lastQueueSize = snap.queue.size
                    lastPushMs = now
                }
                delay(700L)
            }
        }
    }

    private fun startGuestSyncLoop(roomCode: String, mode: EquiJamMode, baseUrl: String) {
        syncJob?.cancel()
        syncJob = scope.launch {
            var heartbeatTick = 0
            while (isActive) {
                val fetched = if (mode == EquiJamMode.LAN) {
                    fetchLanRoom(baseUrl, roomCode)
                } else {
                    fetchRoomFromFirebase(baseUrl, roomCode)
                }
                val room = fetched.getOrNull()
                if (room != null) {
                    _status.value = EquiJamStatus.Active(
                        room = room,
                        isHost = false,
                        shareHint = if (mode == EquiJamMode.WORLDWIDE) {
                            "Worldwide Jam · Host: ${room.hostName}"
                        } else {
                            "Same Wi-Fi Jam · Host: ${room.hostName}"
                        },
                    )
                    applyRoomToLocalPlayer(room)
                    if (++heartbeatTick % 4 == 0) {
                        val me = EquiJamMember(
                            id = bridge.deviceId(),
                            name = bridge.deviceName(),
                            platform = bridge.platform(),
                            isHost = false,
                            joinedAtMs = room.members[bridge.deviceId()]?.joinedAtMs ?: System.currentTimeMillis(),
                            lastSeenMs = System.currentTimeMillis(),
                        )
                        if (mode == EquiJamMode.LAN) {
                            joinLanRoom(baseUrl, roomCode, me)
                        } else {
                            registerFirebaseMember(baseUrl, roomCode, me)
                        }
                    }
                }
                delay(if (mode == EquiJamMode.WORLDWIDE) 1_600L else 1_200L)
            }
        }
    }

    private fun buildFreshHostedRoom(base: EquiJamRoomState): EquiJamRoomState {
        val snap = bridge.captureSnapshot()
        val now = System.currentTimeMillis()
        val hostMember = EquiJamMember(
            id = bridge.deviceId(),
            name = bridge.deviceName(),
            platform = bridge.platform(),
            isHost = true,
            joinedAtMs = base.members[bridge.deviceId()]?.joinedAtMs ?: now,
            lastSeenMs = now,
        )
        val activeMembers = base.members.filterValues { now - it.lastSeenMs < MEMBER_TTL_MS } + (hostMember.id to hostMember)
        return base.copy(
            track = snap.currentTrack,
            queue = snap.queue,
            queueIndex = snap.queueIndex,
            isPlaying = snap.isPlaying,
            positionMs = snap.positionMs,
            updatedAtMs = now,
            members = activeMembers,
        )
    }

    private fun publishHostActive(room: EquiJamRoomState) {
        val hint = if (room.mode == EquiJamMode.WORLDWIDE) {
            "Share code ${room.roomCode} with anyone in the world"
        } else {
            "Same Wi-Fi (${lanAddressProvider()}) · Code ${room.roomCode}"
        }
        _status.value = EquiJamStatus.Active(room = room, isHost = true, shareHint = hint)
    }

    private fun applyRoomToLocalPlayer(room: EquiJamRoomState) {
        val track = room.track ?: return
        val now = System.currentTimeMillis()
        val elapsedSinceUpdate = if (room.isPlaying && room.updatedAtMs > 0L) {
            (now - room.updatedAtMs).coerceIn(0L, 12_000L)
        } else {
            0L
        }
        val expectedPosMs = (room.positionMs + elapsedSinceUpdate).coerceAtLeast(0L)
        val local = bridge.captureSnapshot()
        val trackChanged = local.currentTrack?.videoId != track.videoId
        val playChanged = local.isPlaying != room.isPlaying
        val driftMs = abs(local.positionMs - expectedPosMs)

        if (trackChanged || playChanged || driftMs > DRIFT_TOLERANCE_MS || room.revision != lastAppliedRevision && trackChanged) {
            lastSyncedTrackId = track.videoId
            lastAppliedRevision = room.revision
            bridge.syncFromJamState(
                track = track,
                queue = room.queue.ifEmpty { listOf(track) },
                queueIndex = room.queueIndex.coerceAtLeast(0),
                isPlaying = room.isPlaying,
                targetPositionMs = expectedPosMs,
            )
        }
    }

    private suspend fun fetchLanRoom(baseUrl: String, code: String): Result<EquiJamRoomState> = withContext(Dispatchers.IO) {
        runCatching {
            val (host, port) = EquiConnectLanEngine.parseLanBaseUrl(baseUrl) ?: error("Invalid LAN host")
            val raw = EquiConnectLanEngine.lanHttpRequest(host, port, "GET", "/equi/jam/$code", null)
            json.decodeFromString<EquiJamRoomState>(raw)
        }
    }

    private suspend fun joinLanRoom(baseUrl: String, code: String, member: EquiJamMember): Result<EquiJamRoomState> = withContext(Dispatchers.IO) {
        runCatching {
            val (host, port) = EquiConnectLanEngine.parseLanBaseUrl(baseUrl) ?: error("Invalid LAN host")
            val raw = EquiConnectLanEngine.lanHttpRequest(host, port, "POST", "/equi/jam/$code/join", json.encodeToString(member))
            json.decodeFromString<EquiJamRoomState>(raw)
        }
    }

    private suspend fun sendLanJamCommand(baseUrl: String, code: String, cmd: EquiCommand): Result<EquiJamRoomState> = withContext(Dispatchers.IO) {
        runCatching {
            val (host, port) = EquiConnectLanEngine.parseLanBaseUrl(baseUrl) ?: error("Invalid LAN host")
            val raw = EquiConnectLanEngine.lanHttpRequest(host, port, "POST", "/equi/jam/$code/command", json.encodeToString(cmd))
            json.decodeFromString<EquiJamRoomState>(raw)
        }
    }

    private suspend fun pushRoomToFirebase(relayBase: String, room: EquiJamRoomState): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = json.encodeToString(room).toRequestBody(jsonMediaType)
            val req = Request.Builder().url("$relayBase/equi_jam/${room.roomCode}.json").put(body).build()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) error("Firebase HTTP ${r.code}")
            }
        }
    }

    private suspend fun fetchRoomFromFirebase(relayBase: String, code: String): Result<EquiJamRoomState?> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("$relayBase/equi_jam/$code.json").get().build()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) error("Firebase HTTP ${r.code}")
                val raw = r.body.string().trim()
                if (raw.isBlank() || raw == "null") null else json.decodeFromString<EquiJamRoomState>(raw)
            }
        }
    }

    private suspend fun registerFirebaseMember(relayBase: String, code: String, member: EquiJamMember): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = json.encodeToString(member).toRequestBody(jsonMediaType)
            val req = Request.Builder()
                .url("$relayBase/equi_jam/$code/members/${member.id}.json")
                .put(body)
                .build()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) error("Firebase HTTP ${r.code}")
            }
        }
    }

    private suspend fun deleteFirebasePath(url: String) = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(url).delete().build()
            client.newCall(req).execute().close()
        }
    }

    override fun close() {
        leaveJam(silent = true)
    }

    companion object {
        private const val DRIFT_TOLERANCE_MS = 1_500L
        private const val MEMBER_TTL_MS = 25_000L
        private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private val rng = SecureRandom()

        fun generateRoomCode(): String {
            val suffix = buildString(4) {
                repeat(4) { append(CODE_ALPHABET[rng.nextInt(CODE_ALPHABET.length)]) }
            }
            return "EQX-$suffix"
        }

        fun normalizeRoomCode(raw: String): String? {
            val cleaned = raw.trim().uppercase(Locale.US).replace(" ", "")
            val core = cleaned.removePrefix("EQX-")
            if (core.length !in 4..8 || core.any { !it.isLetterOrDigit() }) return null
            return "EQX-$core"
        }

        /**
         * Validates that a Worldwide relay URL is a strict HTTPS Firebase Realtime Database URL
         * (`*.firebasedatabase.app` or `*.firebaseio.com`) to avoid SSRF / plaintext leaks.
         */
        fun normalizeFirebaseRelayUrl(raw: String): String? {
            val trimmed = raw.trim().trimEnd('/')
            if (!trimmed.startsWith("https://", ignoreCase = true)) return null
            val host = trimmed.removePrefix("https://").substringBefore('/').lowercase(Locale.US)
            if (host.isBlank() || '@' in host || ' ' in host) return null
            val validHost = host.endsWith(".firebasedatabase.app") || host.endsWith(".firebaseio.com")
            if (!validHost) return null
            return "https://$host"
        }
    }
}
